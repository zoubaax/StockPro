"""Write tests for a disposable StockPro deployment seeded with demo.sql only."""
import argparse
import base64
import json
import runpy
from pathlib import Path
from urllib.request import Request
from urllib.error import HTTPError
from uuid import uuid4

from settings import Settings

LoginCheck = runpy.run_path(str(Path(__file__).with_name("check-login.py")))["LoginCheck"]


class Api:
    def __init__(self, settings, role):
        self.login = LoginCheck(settings)
        self.login.sign_in(next(a for a in settings.accounts if a.role == role))
        self.base = settings.app

    def call(self, route, body=None, expected=200, method=None, mime="application/json"):
        headers = {"Content-Type": mime, "X-StockPro-Request": "1"}
        if body is not None and not isinstance(body, bytes):
            body = json.dumps(body).encode()
        req = Request(self.base + "/" + route, body, headers, method=method)
        try:
            response = self.login.browser.client.open(req, timeout=15)
        except HTTPError as error:
            response = error
        with response:
            data = response.read()
            if response.status != expected:
                raise RuntimeError(f"{route}: HTTP {response.status}, expected {expected}")
            if data and response.status < 400:
                return json.loads(data) if response.headers.get_content_type() == "application/json" else data

    def upload(self, article, data, status):
        body = (b'--StockProTest\r\nContent-Disposition: form-data; name="file"; filename="proof.png"\r\n'
                b'Content-Type: image/png\r\n\r\n' + data + b'\r\n--StockProTest--\r\n')
        return self.call(f"uploads?article={article}", body, status, mime="multipart/form-data; boundary=StockProTest")


def main(settings):
    admin = Api(settings, "ADMIN")
    client = Api(settings, "CLIENT")
    manager = Api(settings, "CHEF_ENTREPOT")
    articles = "api/v1/articles"
    sites = "api/v1/warehouses"
    suffix = uuid4().hex[:8]
    alpha, beta = admin.call(articles + "/clients")[:2]
    a, b = admin.call(sites)[:2]
    manager.call(f"{sites}/{b['id']}/locations", expected=403)
    manager.call(f"{sites}/{b['id']}/zones", {"code": suffix}, 403)
    client.call(sites, expected=403)
    zone = manager.call(f"{sites}/{a['id']}/zones", {"code": suffix})
    aisle = manager.call(f"{sites}/zones/{zone}/aisles", {"code": suffix})
    location = dict(code=suffix, type="PICKING", weightG=100000, volumeMm3=1000000)
    location_id = manager.call(f"{sites}/aisles/{aisle}/locations", location)
    manager.call(f"{sites}/locations/{location_id}", dict(location, version=0, weightG=200000), 204, "PUT")
    manager.call(f"{sites}/locations/{location_id}", dict(location, version=0), 409, "PUT")
    manager.call(f"{sites}/aisles/{aisle}/locations", location, 409)
    print("Warehouse scope and uniqueness OK")
    draft = dict(clientId=alpha["id"], reference=suffix, designation="Example", lengthMm=10,
                 widthMm=20, heightMm=30, weightG=40, lot=suffix, expiry="2030-01-01")
    client.call(articles, draft, 403)
    admin.call(articles, dict(draft, weightG=-1), 400)
    article = admin.call(articles, draft)
    admin.call(articles, draft, 409)
    other = admin.call(articles, dict(draft, clientId=beta["id"]))
    client.call(f"{articles}?client={beta['id']}", expected=403)
    client.call(f"{articles}/{other}/history", expected=403)
    client.call(f"{articles}/{other}/documents", expected=403)
    manager.call(f"{articles}/{other}/history", expected=403)
    page = admin.call(f"{articles}?reference={suffix}&size=1")
    assert page["more"] and len(page["items"]) == 1
    rows = client.call(f"{articles}?reference={suffix}&lot={suffix}&expiry=2030-01-01&quantity=0")["items"]
    assert len(rows) == 1 and rows[0]["id"] == article
    item = rows[0]
    path = f"{articles}/{article}"
    update = dict(draft, designation="Updated", version=item["version"], lotId=item["lotId"], lotVersion=item["lotVersion"])
    admin.call(path, update, 204, "PUT")
    admin.call(path, update, 409, "PUT")
    admin.call(path + "/lots", dict(lot=suffix + "-2", version=1), 204)
    assert len(client.call(articles + "?reference=" + suffix)["items"]) == 2
    assert client.call(path + "/history")["items"] == []
    print("Article validation, isolation, pagination and optimistic locking OK")
    png = base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=")
    admin.upload(article, b"not an image", 415)
    client.upload(article, png, 403)
    doc = admin.upload(article, png, 201)
    assert client.call(f"{path}/documents/{doc['id']}") == png
    client.call(f"{articles}/{other}/documents/{doc['id']}", expected=403)
    admin.call(path + "/archive?version=1", {}, 204)
    assert not client.call(f"{articles}?reference={suffix}")["items"]
    assert client.call(f"{articles}?reference={suffix}&archived=true")["items"][0]["archived"]
    print("Upload, download and archive OK")
    for user in (admin, client, manager):
        user.login.sign_out()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disposable-env", type=Path, required=True)
    args = parser.parse_args()
    if not __debug__:
        parser.error("Run without -O so test assertions are enabled.")
    if not args.disposable_env.is_file() or args.disposable_env.resolve() == Path(".env").resolve():
        parser.error("Provide a separate, disposable test configuration.")
    main(Settings.load(args.disposable_env))
