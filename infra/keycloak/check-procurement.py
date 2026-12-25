"""F-15: write tests for a disposable deployment with both services and demo.sql."""
import argparse
from pathlib import Path
import runpy
from uuid import uuid4

from settings import DEFAULT_ENV, Settings

Api = runpy.run_path(str(Path(__file__).with_name("check-catalog.py")))["Api"]
ARTICLES = "api/v1/procurement/articles"
SUPPLIERS = "api/v1/procurement/suppliers"


def run(settings):
    buyer = Api(settings, "ACHETEUR")
    admin = Api(settings, "ADMIN")
    client = Api(settings, "CLIENT")
    code = uuid4().hex[:8]
    draft = dict(code=code, name="Atlas " + code, email="sales@example.org", active=True)
    client.call(SUPPLIERS, expected=403)
    admin.call(SUPPLIERS, draft, 403)
    client.call(ARTICLES, expected=403)
    buyer.call("api/v1/articles", expected=403)
    print("Buyer access and separation from stock administration OK")

    buyer.call(SUPPLIERS, dict(draft, email="invalid"), 400)
    supplier = buyer.call(SUPPLIERS, draft, 201)
    assert supplier["code"] == code.upper()
    buyer.call(SUPPLIERS, dict(draft, code=" " + code.upper()), 409)
    other = buyer.call(SUPPLIERS, dict(draft, code=code + "-2", name="Other"), 201)
    assert buyer.call(SUPPLIERS + "?q=atlas%20" + code)["items"] == [supplier]
    path = SUPPLIERS + "/" + str(supplier["id"])
    catalog = path + "/offers"
    second = SUPPLIERS + "/" + str(other["id"]) + "/offers"
    offer = dict(sku=code, designation="Box", unitPrice="2.3412", currency="MAD",
                 minQuantity=5, leadDays=0, active=True)
    for invalid in [dict(minQuantity=0), dict(leadDays=-1), dict(unitPrice=0), dict(unitPrice="1.12345"),
                    dict(currency="BAD"), dict(articleId=-1)]:
        buyer.call(catalog, dict(offer, **invalid), 400)
    first = buyer.call(catalog, offer, 201)
    assert first["unitPrice"] == "2.3412" and first["articleId"] is None
    buyer.call(catalog, offer, 409)
    buyer.call(second, offer, 201)
    item = catalog + "/" + str(first["id"])
    update = dict(offer, version=0, unitPrice="3.50")
    buyer.call(second + "/" + str(first["id"]), update, 409, "PUT")
    print("Validation, exact prices, normalized codes and supplier isolation OK")

    owner = admin.call("api/v1/articles/clients")[0]
    article = admin.call("api/v1/articles", dict(clientId=owner["id"], reference=code,
                         designation="StockPro box", lengthMm=10, widthMm=10, heightMm=10, weightG=10, lot=code))
    choice = buyer.call(ARTICLES + "?q=" + code)["items"][0]
    assert choice["id"] == article
    linked = buyer.call(item, dict(update, articleId=article, clientName="Ignored"), method="PUT")
    assert linked["clientName"] == choice["clientName"] and linked["articleReference"] == choice["reference"]
    assert linked["version"] == 1 and buyer.call(catalog + "?q=box")["items"] == [linked]
    buyer.call(item, update, 409, "PUT")
    buyer.call(item, dict(update, version=1, active=False), method="PUT")
    assert not buyer.call(catalog)["items"] and buyer.call(catalog + "?active=false")["items"]
    buyer.call(item, dict(update, version=2), method="PUT")
    for i in range(10):
        buyer.call(catalog, dict(offer, sku=code + "-" + str(i)), 201)
    assert buyer.call(catalog)["more"] and len(buyer.call(catalog + "?page=1")["items"]) == 1
    buyer.call(path, dict(draft, active=False, version=0), method="PUT")
    buyer.call(path, dict(draft, version=0), 409, "PUT")
    assert buyer.call(SUPPLIERS + "?active=false&q=" + code)["items"][0]["id"] == supplier["id"]
    buyer.call(catalog, dict(offer, sku="new"), 409)
    buyer.call(item, dict(update, version=3), 409, "PUT")
    buyer.call(path, dict(draft, version=1), method="PUT")
    assert buyer.call(catalog)["items"][0]["id"] == first["id"]
    print("Article snapshots, version conflicts, pagination, archive and restore OK")
    for api in (buyer, admin, client):
        api.login.sign_out()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disposable-env", type=Path, required=True)
    path = parser.parse_args().disposable_env
    if not __debug__ or not path.is_file() or path.resolve() == DEFAULT_ENV.resolve():
        parser.error("Use a disposable test configuration with assertions enabled.")
    run(Settings.load(path))
