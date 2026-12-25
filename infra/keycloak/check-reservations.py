"""F-08 and F-09 checks for a disposable deployment initialized with fefo-test.sql."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone
from pathlib import Path
import runpy
from threading import Barrier
from time import monotonic, sleep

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

    assert stock() == (89, 0)
    first = create(5)
    for account in settings.accounts:
        if account.role != "CLIENT":
            denied = Api(settings, account.role)
            for action in ("reserve", "waitlist", "validate", "cancel"):
                denied.call(f"{ORDERS}/{first}/{action}", method="POST", expected=403)
            denied.login.sign_out()
    post(0, "reserve", 403)
    post(create(1, extra=True), "reserve", 409)
    post(create(10), "reserve", 409)
    assert stock() == (89, 0)
    post(first, "waitlist", 409)
    post(first, "reserve")
    post(first, "reserve", 409)
    held = read(first)
    assert [(a["lot"], a["quantity"]) for a in held["allocations"]] == [("FIRST", 3), ("LATER", 2)]
    until = datetime.fromisoformat(held["expiresAt"].replace("Z", "+00:00"))
    assert abs(until - datetime.now(timezone.utc) - timedelta(hours=24)) < timedelta(seconds=30)
    assert stock() == (89, 5)
    post(first, "cancel")
    post(first, "cancel", 409)
    assert stock() == (89, 0)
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
    assert sum(results) == 1 and stock() == (89, 9)
    winner = left if results[0] else right
    assert [a["lot"] for a in read(winner)["allocations"]] == ["FIRST", "LATER", "UNDATED"]
    def offer(order):
        limit = monotonic() + 15
        while monotonic() < limit:
            item = read(order)
            if item["status"] == "RESERVEE":
                until = datetime.fromisoformat(item["expiresAt"].replace("Z", "+00:00"))
                assert abs(until - datetime.now(timezone.utc) - timedelta(hours=4)) < timedelta(seconds=30)
                assert item["queuedAt"] and sum(a["quantity"] for a in item["allocations"]) == 9
                return
            sleep(0.25)
        raise AssertionError(f"No automatic offer for order {order}")

    waiting = right if results[0] else left
    follower = create(9)
    for order in (waiting, follower):
        post(order, "waitlist")
        post(order, "waitlist", 409)
        assert read(order)["status"] == "EN_LISTE_ATTENTE" and not read(order)["allocations"]
    post(winner, "cancel")
    offer(waiting)
    assert read(follower)["status"] == "EN_LISTE_ATTENTE"
    post(waiting, "cancel")
    offer(follower)
    post(follower, "cancel")
    assert stock() == (89, 0)
    print("Waitlist ownership, FIFO, automatic JMS offers and four-hour deadlines OK")
    last = create(1)
    post(last, "reserve")
    post(last, "validate")
    post(last, "cancel", 409)
    assert read(last)["status"] == "VALIDEE" and stock() == (89, 1)

    restock = create(9)
    post(restock, "reserve", 409)
    post(restock, "waitlist")
    admin, manager = Api(settings, "ADMIN"), Api(settings, "CHEF_ENTREPOT")
    rows = admin.call("api/v1/articles?reference=FEFO-A&size=100")["items"]
    lot = next(row for row in rows if row["lot"] == "FIRST")
    receipts = "api/v1/receptions"
    notice = dict(reference="F09-RESTOCK", warehouseId=site, clientId=lot["clientId"],
                  due=datetime.now().date().isoformat(),
                  lines=[dict(lotId=lot["lotId"], quantity=1, storage="RESERVE")])
    receipt = admin.call(receipts, notice)
    line = next(r for r in manager.call(receipts)["items"] if r["id"] == receipt)["lines"][0]
    checks = dict(checks=[dict(lineId=line["id"], received=1, rejected=0)])
    path = f"{receipts}/{receipt}"
    plan = manager.call(path + "/suggestions", checks)
    manager.call(path + "/confirm", dict(checks, placements=plan))
    offer(restock)
    assert stock() == (90, 10)
    post(restock, "validate")
    assert read(restock)["status"] == "VALIDEE"
    admin.login.sign_out()
    manager.login.sign_out()
    print("Receipt, automatic waitlist offer and client validation OK")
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
