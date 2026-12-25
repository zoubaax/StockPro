"""F-07 write checks. Use an isolated demo deployment with both demo clients."""
import argparse
import runpy
from pathlib import Path
from uuid import uuid4

from settings import DEFAULT_ENV, Settings

Api = runpy.run_path(str(Path(__file__).with_name("check-catalog.py")))["Api"]
ORDERS = "api/v1/orders"
ARTICLES = "api/v1/articles"


def run(settings):
    for account in settings.accounts:
        if account.role != "CLIENT":
            denied = Api(settings, account.role)
            denied.call(ORDERS, expected=403)
            denied.call(ORDERS + "/selection", dict(warehouseId=1, items=[dict(articleId=1, quantity=1)]), 403)
            denied.login.sign_out()

    admin = Api(settings, "ADMIN")
    client = Api(settings, "CLIENT")
    other_session = Api(settings, "CLIENT")
    context = client.call(ORDERS + "/context")
    assert context["client"] == "Alpha"
    clients = {c["name"]: c["id"] for c in admin.call(ARTICLES + "/clients")}
    ref = uuid4().hex[:10]

    def create(name, suffix):
        code = ref + suffix
        admin.call(ARTICLES, dict(clientId=clients[name], reference=code, designation=code,
            lengthMm=10, widthMm=10, heightMm=10, weightG=100, lot=code))
        return admin.call(ARTICLES + "?reference=" + code)["items"][0]["id"]

    first, second, foreign = create("Alpha", "1"), create("Alpha", "2"), create("Beta", "3")
    products = client.call(ORDERS + "/products?q=" + ref)
    assert {p["id"] for p in products["items"]} == {first, second}
    assert client.call(ORDERS + "/products")["items"]
    warehouse = context["warehouses"][0]["id"]
    select = ORDERS + "/selection"
    line = dict(articleId=first, quantity=2)
    body = dict(warehouseId=warehouse, items=[line, dict(articleId=second, quantity=3)])
    client.call(select, dict(body, items=[line, dict(articleId=foreign, quantity=1)]), 403)
    for invalid in ([], [line, line], [dict(line, quantity=0)], [None]):
        client.call(select, dict(body, items=invalid), 400)
    basket = client.call(select, body)
    client.call(ORDERS, dict(token=basket["token"]), 409)
    address = dict(destinataire="Receiver", rue="10 Example", ville="Fès", codePostal="30000", pays="Maroc")
    delivery = dict(token=basket["token"], address=address, carrier="Test carrier")
    client.call(ORDERS + "/review", dict(delivery, carrier=" "), 400)
    client.call(ORDERS + "/review", dict(delivery, address={}), 400)
    review = client.call(ORDERS + "/review", delivery)
    confirm = dict(token=review["basket"]["token"])
    other_session.call(ORDERS, confirm, 409)
    client.call(ORDERS, dict(token=basket["token"]), 409)
    client.call(ORDERS + "/discard", confirm, 204)
    client.call(ORDERS, confirm, 409)
    delivery["token"] = client.call(select, body)["token"]
    confirm = dict(token=client.call(ORDERS + "/review", delivery)["basket"]["token"])
    saved = client.call(ORDERS, confirm)
    client.call(ORDERS, confirm, 409)
    assert saved["address"] == address and saved["carrier"] == delivery["carrier"]
    assert saved["status"] == "EN_ATTENTE_RESERVATION"
    assert sum(l["quantity"] for l in saved["lines"]) == 5
    assert other_session.call(ORDERS)["items"][0] == saved
    assert all(r["reserved"] == r["quantity"] == 0 for r in client.call(ARTICLES + "?reference=" + ref)["items"])
    for user in (admin, client, other_session):
        user.login.sign_out()
    print("Roles, ownership, draft isolation, validation, replay, persistence and unchanged stock OK")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disposable-env", type=Path, required=True)
    args = parser.parse_args()
    if not __debug__ or not args.disposable_env.is_file() or args.disposable_env.resolve() == DEFAULT_ENV.resolve():
        parser.error("Use a disposable test configuration with assertions enabled.")
    run(Settings.load(args.disposable_env))
