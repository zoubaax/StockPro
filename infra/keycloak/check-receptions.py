"""F-06 write tests. Requires an isolated deployment seeded with the demo accounts."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import date
from pathlib import Path
import runpy
from uuid import uuid4

from settings import Settings

Api = runpy.run_path(str(Path(__file__).with_name("check-catalog.py")))["Api"]
RECEIPTS = "api/v1/receptions"
WAREHOUSES = "api/v1/warehouses"
ARTICLES = "api/v1/articles"


def run(settings):
    admin, manager, operator, client = [
        Api(settings, role) for role in ("ADMIN", "CHEF_ENTREPOT", "PREPARATEUR", "CLIENT")
    ]
    ref = uuid4().hex[:10]
    alpha, beta = admin.call(ARTICLES + "/clients")[:2]
    site, other = admin.call(WAREHOUSES)[:2]
    warehouse = site["id"]
    worker, = admin.call(f"{RECEIPTS}/operators?warehouse={warehouse}")
    client.call(RECEIPTS, expected=403)
    zone = manager.call(f"{WAREHOUSES}/{warehouse}/zones", {"code": ref})
    aisle = manager.call(f"{WAREHOUSES}/zones/{zone}/aisles", {"code": ref})
    for suffix in ("1", "2"):
        manager.call(f"{WAREHOUSES}/aisles/{aisle}/locations", dict(
            code=ref + suffix, type="RESERVE", weightG=500, volumeMm3=5000))
    slots = manager.call(f"{WAREHOUSES}/{warehouse}/locations")["items"]
    assert {ref+"1", ref+"2"} <= {slot["code"] for slot in slots}
    article = admin.call(ARTICLES, dict(clientId=alpha["id"], reference=ref, designation="F06",
        lengthMm=10, widthMm=10, heightMm=10, weightG=100, lot=ref))
    search = ARTICLES + "?reference=" + ref
    lot = admin.call(search)["items"][0]["lotId"]
    notice = dict(reference=ref, warehouseId=warehouse, clientId=alpha["id"], operatorId=worker,
                  due=str(date.today()), lines=[dict(lotId=lot, quantity=10, storage="RESERVE")])
    operator.call(RECEIPTS, notice, 403)
    admin.call(RECEIPTS, dict(notice, clientId=beta["id"]), 400)
    admin.call(RECEIPTS, dict(notice, warehouseId=other["id"]), 403)
    remote = admin.call(RECEIPTS, dict(notice, warehouseId=other["id"], operatorId=None))
    hidden = admin.call(RECEIPTS, dict(notice, reference=ref+"-other", operatorId=None))
    receipt = admin.call(RECEIPTS, notice)
    admin.call(RECEIPTS, notice, 409)
    accessible = {r["id"]: r for r in operator.call(RECEIPTS)["items"]}
    assert hidden not in accessible and remote not in accessible
    line = accessible[receipt]["lines"][0]["id"]
    checks = dict(checks=[dict(lineId=line, received=9, rejected=2, reason="Damaged packaging")])
    manager.call(f"{RECEIPTS}/{remote}/suggestions", checks, 403)
    operator.call(f"{RECEIPTS}/{hidden}/suggestions", checks, 403)
    path = f"{RECEIPTS}/{receipt}"
    operator.call(path+"/suggestions", {"checks":[dict(lineId=line, received=9, rejected=10)]}, 400)
    operator.call(path+"/suggestions", {"checks":[dict(lineId=line, received=9, rejected=0)]}, 400)
    assert sum(r["quantity"] for r in client.call(search)["items"]) == 0
    plan = operator.call(path+"/suggestions", checks)
    assert sum(p["quantity"] for p in plan) == 7 and len(plan) == 2
    operator.call(path+"/confirm", dict(checks, placements=[]), 409)
    assert sum(r["quantity"] for r in client.call(search)["items"]) == 0
    stale = f"{RECEIPTS}/{hidden}"
    pending = next(r for r in manager.call(RECEIPTS)["items"] if r["id"] == hidden)
    earlier = dict(checks=[dict(lineId=pending["lines"][0]["id"], received=10, rejected=0)])
    earlier["placements"] = manager.call(stale+"/suggestions", earlier)
    print("Ownership, inspection and no-write preview OK")
    confirmation = dict(checks, placements=plan)

    def confirm(user):
        try:
            user.call(path+"/confirm", confirmation)
            return 200
        except RuntimeError as error:
            if "HTTP 409," not in str(error):
                raise
            return 409

    with ThreadPoolExecutor(2) as pool:
        assert sorted(pool.map(confirm, (operator, manager))) == [200, 409]
    operator.call(path+"/confirm", confirmation, 409)
    rows = client.call(search)["items"]
    assert sorted(row["quantity"] for row in rows) == [2, 5]
    history = client.call(f"{ARTICLES}/{article}/history")["items"]
    assert len(history) == 2 and all(e["kind"] == "ENTREE" for e in history)
    completed = operator.call(RECEIPTS+"?completed=true")["items"][0]
    assert completed["id"] == receipt and completed["lines"][0]["rejected"] == 2
    assert completed["placements"] == plan
    manager.call(stale+"/confirm", earlier, 409)
    print("Concurrent confirmation, stale plan, split stock and movement history OK")
    second = f"{RECEIPTS}/{hidden}"
    line = next(r for r in manager.call(RECEIPTS)["items"] if r["id"] == hidden)["lines"][0]["id"]
    check = dict(lineId=line, received=10, rejected=0)
    manager.call(second+"/suggestions", dict(checks=[check]), 409)
    check.update(rejected=8, reason="Damaged")
    plan = manager.call(second+"/suggestions", dict(checks=[check]))
    manager.call(second+"/confirm", dict(checks=[check], placements=plan))
    assert sorted(r["quantity"] for r in client.call(search)["items"]) == [4, 5]
    refused = admin.call(RECEIPTS, dict(notice, reference=ref+"-refused"))
    entry = next(r for r in operator.call(RECEIPTS)["items"] if r["id"] == refused)
    rejected = dict(checks=[dict(lineId=entry["lines"][0]["id"], received=10, rejected=10, reason="Damaged")])
    assert operator.call(f"{RECEIPTS}/{refused}/suggestions", rejected) == []
    operator.call(f"{RECEIPTS}/{refused}/confirm", dict(rejected, placements=[]))
    assert sum(r["quantity"] for r in client.call(search)["items"]) == 9
    print("Capacity limit, total rejection and stock increment OK")
    for user in (admin, manager, operator, client):
        user.login.sign_out()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--disposable-env", type=Path, required=True)
    args = parser.parse_args()
    if not __debug__ or not args.disposable_env.is_file() or args.disposable_env.resolve() == Path(".env").resolve():
        parser.error("Use a disposable test configuration with assertions enabled.")
    run(Settings.load(args.disposable_env))
