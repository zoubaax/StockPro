"""F-10 API checks on a disposable deployment seeded with the demo data."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import date, timedelta
from pathlib import Path
import runpy
from uuid import uuid4

from settings import DEFAULT_ENV, Settings

Api = runpy.run_path(str(Path(__file__).with_name("check-catalog.py")))["Api"]
ROOT = "api/v1/receptions"


def run(settings):
    admin, manager, operator = [Api(settings, role) for role in ("ADMIN", "CHEF_ENTREPOT", "PREPARATEUR")]
    ref = uuid4().hex[:10]
    owner = admin.call("api/v1/articles/clients")[0]["id"]
    site, other = admin.call("api/v1/warehouses")[:2]
    worker, = admin.call(f"{ROOT}/operators?warehouse={site['id']}")
    admin.call("api/v1/articles", dict(clientId=owner, reference=ref, designation="F10",
               lengthMm=10, widthMm=10, heightMm=10, weightG=100, lot=ref))
    lot = admin.call("api/v1/articles?reference=" + ref)["items"][0]["lotId"]
    day = (date.today() + timedelta(days=2)).isoformat()
    notice = dict(reference=ref, warehouseId=site["id"], clientId=owner, operatorId=worker,
                  due=day, lines=[dict(lotId=lot, quantity=1, storage="RESERVE")])
    first = admin.call(ROOT, notice)
    second = admin.call(ROOT, dict(notice, reference=ref+"-2"))
    remote = admin.call(ROOT, dict(notice, warehouseId=other["id"], operatorId=None))
    body = {"dock": ref, "day": day, "from": "09:00", "to": "10:00", "carrier": "Demo",
            "email": "carrier@example.test", "version": 0}

    def book(user, receipt, data=body, expected=204):
        user.call(f"{ROOT}/{receipt}/dock", data, expected, method="PUT")

    book(manager, remote, expected=403)
    book(operator, first, expected=403)
    book(admin, remote)
    book(manager, first, dict(body, to="08:00"), 400)

    def compete(pair):
        user, receipt = pair
        try:
            book(user, receipt)
            return True
        except RuntimeError as exc:
            if "HTTP 409," not in str(exc):
                raise
            return False

    with ThreadPoolExecutor(2) as pool:
        results = list(pool.map(compete, [(admin, first), (manager, second)]))
    assert sum(results) == 1
    winner, loser = (first, second) if results[0] else (second, first)
    book(manager, winner, expected=409)
    book(admin, loser, dict(body, dock=ref.upper()), 409)
    book(admin, loser, dict(body, **{"from": "10:00", "to": "11:00"}))
    schedule = f"{ROOT}/schedule?day={day}"
    rows = [r for r in manager.call(schedule)["items"] if r["slot"]["dock"] == ref.upper()]
    assert [r["id"] for r in rows] == [winner, loser]
    assert rows[0]["slot"]["email"] == body["email"]
    assert all(not r["slot"].get("email") for r in operator.call(schedule)["items"])
    manager.call(f"{ROOT}/{loser}/dock?version={rows[1]['version']}", expected=204, method="DELETE")
    book(admin, winner, dict(body, version=rows[0]["version"], to="11:00"))
    assert next(r for r in manager.call(schedule)["items"] if r["id"] == winner)["slot"]["to"] == "11:00"
    print("Dock scope, collision, adjacency, stale edit, cancellation and rescheduling OK", winner)
    for user in (admin, manager, operator):
        user.login.sign_out()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disposable-env", type=Path, required=True)
    path = parser.parse_args().disposable_env
    if not __debug__ or not path.is_file() or path.resolve() == DEFAULT_ENV.resolve():
        parser.error("Use a disposable test configuration with assertions enabled.")
    run(Settings.load(path))
