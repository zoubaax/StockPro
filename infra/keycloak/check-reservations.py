"""F-08 checks for a disposable deployment initialized with fefo-test.sql."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone
from pathlib import Path
import runpy
from threading import Barrier

from settings import DEFAULT_ENV, Settings

Api = runpy.run_path(str(Path(__file__).with_name("check-catalog.py")))["Api"]
ORDERS = "api/v1/orders"


def run(settings):
    client = Api(settings, "CLIENT")
    peer = Api(settings, "CLIENT")
    context = client.call(ORDERS + "/context")
    site = next(w["id"] for w in context["warehouses"] if w["name"] == "Depot A")
    products = {p["reference"]: p["id"] for p in client.call(ORDERS + "/products?q=FEFO-")["items"]}

    def create(quantity, extra=False):
        items = [dict(articleId=products["FEFO-A"], quantity=quantity)]
        if extra:
            items.append(dict(articleId=products["FEFO-B"], quantity=1))
        basket = client.call(ORDERS + "/selection", dict(warehouseId=site, items=items))
        address = dict(destinataire="Tester", rue="1 Example", ville="Fes", codePostal="30000", pays="Maroc")
        review = client.call(ORDERS + "/review", dict(token=basket["token"], address=address, carrier="Demo"))
        return client.call(ORDERS, dict(token=review["basket"]["token"]))["id"]

    def read(order):
        return next(o for o in client.call(ORDERS)["items"] if o["id"] == order)

    def stock():
        rows = client.call("api/v1/articles?reference=FEFO-A&size=100")["items"]
        return sum(r["quantity"] for r in rows), sum(r["reserved"] for r in rows)

    def post(order, action, status=204):
        client.call(f"{ORDERS}/{order}/{action}", method="POST", expected=status)

    assert stock() == (69, 0)
    first = create(5)
    for account in settings.accounts:
        if account.role != "CLIENT":
            denied = Api(settings, account.role)
            for action in ("reserve", "validate", "cancel"):
                denied.call(f"{ORDERS}/{first}/{action}", method="POST", expected=403)
            denied.login.sign_out()
    post(0, "reserve", 403)
    post(create(1, extra=True), "reserve", 409)
    post(create(10), "reserve", 409)
    assert stock() == (69, 0)
    post(first, "reserve")
    post(first, "reserve", 409)
    held = read(first)
    assert [(a["lot"], a["quantity"]) for a in held["allocations"]] == [("FIRST", 3), ("LATER", 2)]
    until = datetime.fromisoformat(held["expiresAt"].replace("Z", "+00:00"))
    assert abs(until - datetime.now(timezone.utc) - timedelta(hours=24)) < timedelta(seconds=30)
    assert stock() == (69, 5)
    post(first, "cancel")
    post(first, "cancel", 409)
    assert stock() == (69, 0)
    print("Roles, shortages, FEFO split, 24h deadline and release OK")

    left, right = create(9), create(9)
    barrier = Barrier(2)

    def compete(api, order):
        barrier.wait(timeout=10)
        try:
            api.call(f"{ORDERS}/{order}/reserve", method="POST", expected=204)
            return True
        except RuntimeError as exc:
            if "HTTP 409," not in str(exc):
                raise
            return False

    with ThreadPoolExecutor(max_workers=2) as pool:
        results = list(pool.map(compete, (client, peer), (left, right)))
    assert sum(results) == 1 and stock() == (69, 9)
    winner = left if results[0] else right
    assert [a["lot"] for a in read(winner)["allocations"]] == ["FIRST", "LATER", "UNDATED"]
    post(winner, "cancel")
    last = create(1)
    post(last, "reserve")
    post(last, "validate")
    post(last, "cancel", 409)
    assert read(last)["status"] == "VALIDEE" and stock() == (69, 1)
    client.login.sign_out()
    peer.login.sign_out()
    print("Concurrent last stock, undated lots, validation and unchanged physical balances OK")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disposable-env", type=Path, required=True)
    args = parser.parse_args()
    if not __debug__ or not args.disposable_env.is_file() or args.disposable_env.resolve() == DEFAULT_ENV.resolve():
        parser.error("Use a disposable test configuration with assertions enabled.")
    run(Settings.load(args.disposable_env))
