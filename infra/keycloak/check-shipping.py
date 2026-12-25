"""F-13 and F-14: disposable deployment seeded with demo, receiving-demo and fefo-test.sql."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import runpy
from threading import Barrier
from time import monotonic, sleep
from uuid import uuid4
from urllib.request import Request

from settings import DEFAULT_ENV, Settings

Api = runpy.run_path(str(Path(__file__).with_name("check-catalog.py")))["Api"]
ORDERS = "api/v1/orders"
WAVES = "api/v1/waves"
PACK = "api/v1/packing"
SHIP = "api/v1/shipments"


def run(settings):
    client, manager, peer, picker = [Api(settings, role) for role in
                                     ("CLIENT", "CHEF_ENTREPOT", "CHEF_ENTREPOT", "PREPARATEUR")]
    site = next(w["id"] for w in client.call(ORDERS + "/context")["warehouses"] if w["name"] == "Depot A")
    worker = manager.call(f"{WAVES}/options?warehouse={site}")["pickers"][0]["id"]
    article = client.call(ORDERS + "/products?q=FEFO-A")["items"][0]["id"]
    code = "TRACK-" + uuid4().hex[:12]
    data = dict(carrier="  Test Freight  ", trackingNumber=" " + code + " ")

    def order():
        basket = client.call(ORDERS + "/selection",
                             dict(warehouseId=site, items=[dict(articleId=article, quantity=2)]))
        address = dict(destinataire="Test", rue="1 Example", ville="Fes", codePostal="30000", pays="Maroc")
        review = client.call(ORDERS + "/review", dict(token=basket["token"], address=address, carrier="Original"))
        oid = client.call(ORDERS, dict(token=review["basket"]["token"]))["id"]
        for action in ("reserve", "validate"):
            client.call(f"{ORDERS}/{oid}/{action}", method="POST", expected=204)
        return oid

    def balance():
        rows = client.call("api/v1/articles?reference=FEFO-A&size=100")["items"]
        return sum(r["quantity"] for r in rows), sum(r["reserved"] for r in rows)

    first, second = order(), order()
    note = f"{SHIP}/{first}/delivery-note.pdf"
    labels = f"{SHIP}/{first}/labels.pdf"

    def check_pdf(user, route):
        request = Request(user.base + "/" + route, headers={"Accept": "application/pdf"})
        with user.login.browser.client.open(request, timeout=25) as response:
            assert response.headers.get_content_type() == "application/pdf"
            assert response.headers["Content-Disposition"].startswith("attachment;")
            assert response.headers["Cache-Control"] == "no-store"
            assert response.read(5) == b"%PDF-"

    endpoint = f"{SHIP}/{first}/depart"
    manager.call(note, expected=409)
    manager.call(endpoint, data, 409)
    wid = manager.call(WAVES, dict(warehouse=site, picker=worker, orders=[first, second]))
    wave = next(w for w in picker.call(WAVES)["items"] if w["id"] == wid)
    for pick in wave["picks"]:
        picker.call(f"{WAVES}/{wid}/picks/{pick['id']}", method="POST", expected=204)
    jobs = {j["id"]: j for j in picker.call(PACK)["items"]}
    for oid in (first, second):
        line = jobs[oid]["lines"][0]
        item = dict(lineId=line["id"], quantity=1)
        result = picker.call(f"{PACK}/{oid}", dict(boxes=[
            dict(measured=60 if oid == first else 50, items=[item]), dict(measured=50, items=[item])]))
        if oid == first:
            assert result["state"] == "COLIS_BLOQUE"
            manager.call(endpoint, data, 409)
            manager.call(labels, expected=409)
            parcel = result["parcels"][0]["id"]
            manager.call(f"{PACK}/{oid}/parcels/{parcel}/release", dict(justification="Test release"))
    before = balance()
    client.call(note, expected=403)
    picker.call(labels, expected=403)
    check_pdf(manager, note)
    check_pdf(manager, labels)
    print("Packed-order PDF previews and access controls OK")
    client.call(SHIP + "/ready", expected=403)
    client.call(endpoint, data, 403)
    picker.call(endpoint, data, 403)
    manager.call(endpoint, dict(data, trackingNumber="  "), 400)
    manager.call(endpoint, dict(data, carrier=""), 400)
    ready = manager.call(SHIP + "/ready")["items"]
    assert {first, second} <= {row["orderId"] for row in ready}
    print("Packing gate, role checks and required fields OK")

    barrier = Barrier(2)

    def race(api):
        barrier.wait(timeout=10)
        try:
            return api.call(endpoint, data)
        except RuntimeError as error:
            if "HTTP 409," not in str(error):
                raise
            return None

    with ThreadPoolExecutor(2) as pool:
        results = list(pool.map(race, (manager, peer)))
    winner, = [r for r in results if r]
    assert len(winner["parcels"]) == 2 and winner["requestedCarrier"] == "Original"
    tracking = winner["shipment"]
    assert tracking["trackingNumber"] == code and tracking["carrier"] == "Test Freight"
    assert tracking["departedAt"] and "confirmedBy" not in tracking
    manager.call(f"{SHIP}/{second}/depart", dict(carrier="test freight", trackingNumber=code.lower()), 409)
    assert second in {r["orderId"] for r in manager.call(SHIP + "/ready")["items"]}
    manager.call(f"{SHIP}/{second}/depart", dict(data, carrier="Other carrier"))
    check_pdf(manager, labels)
    check_pdf(manager, note)
    check_pdf(client, note)
    client.call(labels, expected=403)
    print("Shipment PDFs, client delivery note and restricted labels OK")
    assert balance() == before
    assert first not in {r["orderId"] for r in manager.call(SHIP + "/ready")["items"]}
    assert {first, second} == {r["orderId"] for r in client.call(SHIP + "?q=" + code.lower())["items"]}
    assert first in {r["orderId"] for r in manager.call(SHIP + "?q=freight")["items"]}
    assert first in {r["id"] for r in manager.call(PACK + "?state=COLISEE")["items"]}
    limit = monotonic() + 15
    while monotonic() < limit:
        row = next(o for o in client.call(ORDERS)["items"] if o["id"] == first)
        if row["packingAlerts"]:
            break
        sleep(0.25)
    assert row["status"] == "EXPEDIEE" and row["shipment"] == tracking and row["packingAlerts"]
    print("Concurrent departure, unique tracking, unchanged stock, client history and packing alerts OK")
    for api in (client, manager, peer, picker):
        api.login.sign_out()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disposable-env", type=Path, required=True)
    path = parser.parse_args().disposable_env
    if not __debug__ or not path.is_file() or path.resolve() == DEFAULT_ENV.resolve():
        parser.error("Use a disposable test configuration with assertions enabled.")
    run(Settings.load(path))
