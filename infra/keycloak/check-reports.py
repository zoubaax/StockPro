"""Verify the warehouse report and downloads against existing StockPro demo activity."""
import argparse
import io
import json
from pathlib import Path
from urllib.error import HTTPError
from urllib.parse import urlencode
from xml.etree import ElementTree
from zipfile import ZipFile

from browser import Browser, Form
from settings import DEFAULT_ENV, Settings


def sign_in(settings, role):
    account = next(account for account in settings.accounts if account.role == role)
    browser = Browser(settings.app, settings.issuer)
    login = browser.request(settings.app + "/login")
    browser.request(login.action(settings.issuer, Form(login.body)), fields={
        "username": account.username, "password": account.password,
    })
    return browser


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--env-file", type=Path, default=DEFAULT_ENV)
    parser.add_argument("--output-dir", type=Path)
    args = parser.parse_args()
    settings = Settings.load(args.env_file)
    url = settings.app + "/api/v1/warehouse-reports"

    Browser(settings.app, settings.issuer).request(url, 401)
    admin = sign_in(settings, "ADMIN")
    assert 'id="root"' in admin.request(settings.app + "/warehouse-reports").body
    options = json.loads(admin.request(url + "/options").body)
    report = json.loads(admin.request(url).body)
    assert len(report["metrics"]) == 6, report
    assert report["metrics"][-1]["value"] is not None, report["metrics"][-1]
    assert report["activity"], "Load demo warehouse activity for the default report period."
    query = "?" + urlencode({"from": report["from"], "to": report["to"]})
    assert json.loads(admin.request(url + query).body) == report
    for option, key in (("warehouses", "warehouse"), ("clients", "client"), ("families", "family")):
        if options[option]:
            selected = options[option][0]
            filtered = json.loads(admin.request(url + query + f"&{key}={selected['id']}").body)
            assert filtered[key] == selected["label"]
            assert sum(day["pickedLines"] for day in filtered["activity"]) <= sum(
                day["pickedLines"] for day in report["activity"]
            )
            if key != "client":
                assert filtered["metrics"][-1].get("value") is None
    admin.request(url + "?from=2099-01-01", 400)
    admin.request(url + "?from=2026-02-30", 400)

    downloads = {}
    for extension, mime in (
        ("pdf", "application/pdf"),
        ("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    ):
        with admin.client.open(url + "/" + extension + query, timeout=20) as response:
            assert response.headers.get_content_type() == mime
            assert response.headers["Content-Disposition"].endswith(f".{extension}")
            downloads[extension] = response.read()
    assert downloads["pdf"].startswith(b"%PDF-")
    with ZipFile(io.BytesIO(downloads["xlsx"])) as archive:
        assert archive.testzip() is None
        ns = {"s": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}
        sheets = ElementTree.fromstring(archive.read("xl/workbook.xml"))
        assert [sheet.get("name") for sheet in sheets.findall(".//s:sheet", ns)] == ["Warehouse KPIs", "Daily activity"]
        summary = ElementTree.fromstring(archive.read("xl/worksheets/sheet1.xml"))
        values = {cell.get("r"): cell.findtext("s:v", namespaces=ns) for cell in summary.findall(".//s:c", ns)}
        for index, metric in enumerate(report["metrics"], 8):
            if metric.get("value") is not None:
                assert float(values[f"B{index}"]) == float(metric["value"])
        activity = ElementTree.fromstring(archive.read("xl/worksheets/sheet2.xml"))
        activity_rows = activity.findall(".//s:row", ns)
        assert len(activity_rows) == len(report["activity"]) + 1
        for row, day in zip(activity_rows[1:], report["activity"]):
            assert [int(float(cell.findtext("s:v", namespaces=ns))) for cell in row[1:]] == [
                day["pickedLines"], day["putaways"], day["shipments"],
            ]

    manager = sign_in(settings, "CHEF_ENTREPOT")
    manager_options = json.loads(manager.request(url + "/options").body)
    assert manager_options["warehouses"]
    assert json.loads(manager.request(url).body)["metrics"][-1].get("value") is None
    outside = next(option["id"] for option in options["warehouses"]
                   if option not in manager_options["warehouses"])
    manager.request(url + f"?warehouse={outside}", 403)
    sign_in(settings, "CLIENT").request(url, 403)
    try:
        manager.client.open(url + f"/xlsx?warehouse={outside}", timeout=12)
    except HTTPError as error:
        assert error.code == 403
    else:
        raise AssertionError("Manager could export a warehouse outside their scope.")

    if args.output_dir:
        args.output_dir.mkdir(parents=True, exist_ok=True)
        for extension, data in downloads.items():
            (args.output_dir / f"warehouse-report.{extension}").write_bytes(data)
    print("Verified all six KPI fields, filters, download contents, and role restrictions.")
    print({metric["label"]: metric.get("value") for metric in report["metrics"]})
    print(f'{len(report["activity"])} days with warehouse activity.')


if __name__ == "__main__":
    main()
