"""F-12 on an isolated demo seeded with fefo-test.sql and packing-test.sql."""
import argparse
from pathlib import Path
import runpy
from time import monotonic, sleep
from settings import DEFAULT_ENV, Settings

Api = runpy.run_path(str(Path(__file__).with_name("check-catalog.py")))["Api"]
ORDERS = "api/v1/orders"
WAVES = "api/v1/waves"
PACK = "api/v1/packing"


def run(settings):
    client, manager, picker = [Api(settings, role) for role in ("CLIENT", "CHEF_ENTREPOT", "PREPARATEUR")]
    sites = client.call(ORDERS + "/context")["warehouses"]
    site = next(w["id"] for w in sites if w["name"] == "Depot A")
    worker = manager.call(f"{WAVES}/options?warehouse={site}")["pickers"][0]["id"]
    products = client.call(ORDERS + "/products?q=FEFO-")["items"]
    items = [dict(articleId=p["id"], quantity=2) for p in products]
    assert len(items) == 2
    basket = client.call(ORDERS + "/selection", dict(warehouseId=site, items=items))
    address = dict(destinataire="Test", rue="1 Example", ville="Fes", codePostal="30000", pays="Maroc")
    review = client.call(ORDERS + "/review", dict(token=basket["token"], address=address, carrier="Test"))
    oid = client.call(ORDERS, dict(token=review["basket"]["token"]))["id"]
    for action in ("reserve", "validate"):
        client.call(f"{ORDERS}/{oid}/{action}", method="POST", expected=204)
    wid = manager.call(WAVES, dict(warehouse=site, picker=worker, orders=[oid]))
    wave = next(w for w in picker.call(WAVES)["items"] if w["id"] == wid)
    for pick in wave["picks"]:
        picker.call(f"{WAVES}/{wid}/picks/{pick['id']}", method="POST", expected=204)
    client.call(PACK, expected=403)
    job = next(j for j in picker.call(PACK)["items"] if j["id"] == oid)
    a, b = [dict(lineId=l["id"], quantity=1) for l in job["lines"]]
    path = f"{PACK}/{oid}"
    picker.call(path, dict(boxes=[dict(measured=50, items=[a])]), 400)
    picker.call(path, dict(boxes=[dict(measured=100, items=[a, a])]), 400)
    data = dict(boxes=[dict(measured=105, items=[a, b]), dict(measured=53, items=[a]),
                       dict(measured=50, items=[b])])
    manager.call(path, data, 403)
    result = picker.call(path, data)
    picker.call(path, data, 409)
    assert result["state"] == "COLIS_BLOQUE"
    first, second, third = result["parcels"]
    assert first["reason"].startswith("Incompatible") and first["expected"] == 100
    assert "5%" in second["reason"] and not third["blocked"]
    print("Quantity rejection, +5% boundary, excess weight, hazard matrix and split OK")
    release = path + "/parcels/{}/release"
    reason = dict(justification="Reviewed in test")
    picker.call(release.format(first["id"]), reason, 403)
    manager.call(release.format(first["id"]), dict(justification="   "), 400)
    assert manager.call(release.format(first["id"]), reason)["state"] == "COLIS_BLOQUE"
    manager.call(release.format(first["id"]), reason, 409)
    assert manager.call(release.format(second["id"]), reason)["state"] == "COLISEE"
    packed = next(j for j in picker.call(PACK + "?state=COLISEE")["items"] if j["id"] == oid)
    assert all(not p.get("justification") for p in packed["parcels"])
    limit = monotonic() + 15
    while monotonic() < limit:
        order = next(o for o in client.call(ORDERS)["items"] if o["id"] == oid)
        if len(order["packingAlerts"]) == 2:
            break
        sleep(0.25)
    assert order["status"] == "COLISEE"
    assert [a["parcelId"] for a in order["packingAlerts"]] == [first["id"], second["id"]]
    print("Manager release, duplicate protection, privacy and JMS client alerts OK")
    for api in (client, manager, picker):
        api.login.sign_out()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disposable-env", type=Path, required=True)
    path = parser.parse_args().disposable_env
    if not __debug__ or not path.is_file() or path.resolve() == DEFAULT_ENV.resolve():
        parser.error("Use a disposable test configuration with assertions enabled.")
    run(Settings.load(path))
