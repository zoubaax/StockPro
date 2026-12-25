"""F-11 checks on a fresh disposable deployment with demo data and fefo-test.sql."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import runpy
from threading import Barrier

from settings import DEFAULT_ENV, Settings

Api = runpy.run_path(str(Path(__file__).with_name("check-catalog.py")))["Api"]
WAVES = "api/v1/waves"
ORDERS = "api/v1/orders"


def run(settings):
    client, manager, picker, peer = [Api(settings, role) for role in
                                     ("CLIENT", "CHEF_ENTREPOT", "PREPARATEUR", "PREPARATEUR")]
    sites = client.call(ORDERS + "/context")["warehouses"]
    site = next(w["id"] for w in sites if w["name"] == "Depot A")
    remote = next(w["id"] for w in sites if w["id"] != site)
    client.call(WAVES, expected=403)
    picker.call(f"{WAVES}/options?warehouse={site}", expected=403)
    manager.call(f"{WAVES}/options?warehouse={remote}", expected=403)
    options = manager.call(f"{WAVES}/options?warehouse={site}")
    worker = options["pickers"][0]["id"]
    article = client.call(ORDERS + "/products?q=FEFO-A")["items"][0]["id"]

    def order(units):
        basket = client.call(ORDERS + "/selection", dict(warehouseId=site,
                             items=[dict(articleId=article, quantity=units)]))
        address = dict(destinataire="Test", rue="1 Example", ville="Fes", codePostal="30000", pays="Maroc")
        review = client.call(ORDERS + "/review", dict(token=basket["token"], address=address, carrier="Test"))
        oid = client.call(ORDERS, dict(token=review["basket"]["token"]))["id"]
        for action in ("reserve", "validate"):
            client.call(f"{ORDERS}/{oid}/{action}", method="POST", expected=204)
        return oid

    def assign(orders, expected=200):
        return manager.call(WAVES, dict(warehouse=site, picker=worker, orders=orders), expected)

    def stock():
        rows = client.call("api/v1/articles?reference=FEFO-A&size=100")["items"]
        return sum(r["quantity"] for r in rows), sum(r["reserved"] for r in rows)

    orders = [order(q) for q in (4, 2, 1, 2)]
    assert stock() == (89, 9)
    assign([orders[0], orders[0]], 400)
    wave = assign(orders[:2])
    assign(orders[:1], 409)
    second = assign(orders[2:3])
    assign(orders[3:], 409)
    active = picker.call(WAVES)["items"]
    picks = next(w for w in active if w["id"] == wave)["picks"]
    assert sum(p["quantity"] for p in picks) == 6
    path = [(p["zone"], p["aisle"], p["location"]) for p in picks]
    assert path == sorted(path) and {p["aisle"] for p in picks} == {"A-01", "FEFO"}
    print("Warehouse, roles, wave capacity, order uniqueness and route OK")
    first = picks[0]["id"]
    endpoint = f"{WAVES}/{wave}/picks/{first}"
    manager.call(endpoint, method="POST", expected=403)
    picker.call(f"{WAVES}/{second}/picks/{first}", method="POST", expected=403)
    barrier = Barrier(2)

    def compete(api):
        barrier.wait(timeout=10)
        try:
            api.call(endpoint, method="POST", expected=204)
            return 204
        except RuntimeError as error:
            if "HTTP 409," not in str(error):
                raise
            return 409

    with ThreadPoolExecutor(2) as pool:
        assert sorted(pool.map(compete, (picker, peer))) == [204, 409]
    for pick in picks[1:]:
        picker.call(f"{WAVES}/{wave}/picks/{pick['id']}", method="POST", expected=204)
    picker.call(endpoint, method="POST", expected=409)
    assert stock() == (83, 3)
    history = manager.call(WAVES + "?completed=true")["items"]
    assert history[0]["id"] == wave and all(p["pickedAt"] for p in history[0]["picks"])
    statuses = {o["id"]: o["status"] for o in client.call(ORDERS)["items"]}
    assert [statuses[i] for i in orders] == ["PREPAREE", "PREPAREE", "EN_PREPARATION", "VALIDEE"]
    assign(orders[3:])
    print("Concurrent pick, balances, completion and picker capacity release OK")
    for api in (client, manager, picker, peer):
        api.login.sign_out()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disposable-env", type=Path, required=True)
    path = parser.parse_args().disposable_env
    if not __debug__ or not path.is_file() or path.resolve() == DEFAULT_ENV.resolve():
        parser.error("Use a disposable test configuration with assertions enabled.")
    run(Settings.load(path))
