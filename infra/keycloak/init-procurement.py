"""Configure local Keycloak client credentials for the WildFly procurement adapter."""
import json
import os
from pathlib import Path
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, ProxyHandler, build_opener

ROOT = Path(__file__).resolve().parents[2]
env = dict(line.split("=", 1) for line in (ROOT / ".env").read_text().splitlines()
           if "=" in line and not line.startswith("#"))
env.update(os.environ)
issuer = urlsplit(env["STOCKPRO_OIDC_ISSUER"])
if (issuer.hostname not in ("localhost", "127.0.0.1") or issuer.scheme != "http"
        or issuer.path != "/realms/stockpro"):
    raise SystemExit("This bootstrap is for the local stockpro demo realm only.")
base = "http://" + issuer.hostname + ":" + str(issuer.port)
http = build_opener(ProxyHandler({}))


def token(realm, **fields):
    request = Request(base + "/realms/" + realm + "/protocol/openid-connect/token",
                      data=urlencode(fields).encode())
    with http.open(request, timeout=15) as response:
        return json.load(response)["access_token"]


def main():
    admin = token("master", client_id="admin-cli", grant_type="password", username="localadmin",
                  password=env["KC_ADMIN_PASSWORD"])

    def call(path, method="GET", body=None):
        request = Request(base + "/admin/realms/stockpro/" + path, method=method,
                          headers={"Authorization": "Bearer " + admin, "Content-Type": "application/json"},
                          data=None if body is None else json.dumps(body).encode())
        with http.open(request, timeout=15) as response:
            raw = response.read()
            return json.loads(raw) if raw else None

    def client(name):
        return next((c for c in call("clients?" + urlencode({"clientId": name})) if c["clientId"] == name), None)

    core = client(env["STOCKPRO_OIDC_CLIENT_ID"])
    if not core:
        raise SystemExit("Import the StockPro realm first.")
    if not core.get("serviceAccountsEnabled"):
        call("clients/" + core["id"], "PUT", {"serviceAccountsEnabled": True})
    service = "procurement-svc"
    if not client(service):
        call("clients", "POST", {"clientId": service, "protocol": "openid-connect", "enabled": True,
                                 "bearerOnly": True, "standardFlowEnabled": False,
                                 "directAccessGrantsEnabled": False})
    resource = client(service)["id"]
    roles = "clients/" + resource + "/roles"
    name = "catalog.manage"
    if name not in {r["name"] for r in call(roles)}:
        call(roles, "POST", {"name": name})
    account = call("clients/" + core["id"] + "/service-account-user")
    mapping = "users/" + account["id"] + "/role-mappings/clients/" + resource
    if name not in {r["name"] for r in call(mapping)}:
        call(mapping, "POST", [call(roles + "/" + name)])
    inventory = "inventory-svc"
    if not client(inventory):
        call("clients", "POST", {"clientId": inventory, "protocol": "openid-connect", "enabled": True,
                                   "bearerOnly": True, "standardFlowEnabled": False,
                                   "directAccessGrantsEnabled": False})
    inventory_resource = client(inventory)["id"]
    inventory_roles = "clients/" + inventory_resource + "/roles"
    inventory_role = "inventory.manage"
    if inventory_role not in {r["name"] for r in call(inventory_roles)}:
        call(inventory_roles, "POST", {"name": inventory_role})
    inventory_mapping = "users/" + account["id"] + "/role-mappings/clients/" + inventory_resource
    if inventory_role not in {r["name"] for r in call(inventory_mapping)}:
        call(inventory_mapping, "POST", [call(inventory_roles + "/" + inventory_role)])
    billing = "billing-service"
    if not client(billing):
        call("clients", "POST", {"clientId": billing, "protocol": "openid-connect", "enabled": True,
                                  "bearerOnly": True, "standardFlowEnabled": False,
                                  "directAccessGrantsEnabled": False})
    billing_resource = client(billing)["id"]
    billing_roles = "clients/" + billing_resource + "/roles"
    billing_role = "billing.manage"
    if billing_role not in {r["name"] for r in call(billing_roles)}:
        call(billing_roles, "POST", {"name": billing_role})
    billing_mapping = "users/" + account["id"] + "/role-mappings/clients/" + billing_resource
    if billing_role not in {r["name"] for r in call(billing_mapping)}:
        call(billing_mapping, "POST", [call(billing_roles + "/" + billing_role)])
    notification = "notification-svc"
    if not client(notification):
        call("clients", "POST", {"clientId": notification, "protocol": "openid-connect", "enabled": True,
                                  "bearerOnly": True, "standardFlowEnabled": False,
                                  "directAccessGrantsEnabled": False})
    notification_resource = client(notification)["id"]
    notification_roles = "clients/" + notification_resource + "/roles"
    notification_role = "notifications.publish"
    if notification_role not in {r["name"] for r in call(notification_roles)}:
        call(notification_roles, "POST", {"name": notification_role})
    notification_mapping = "users/" + account["id"] + "/role-mappings/clients/" + notification_resource
    if notification_role not in {r["name"] for r in call(notification_mapping)}:
        call(notification_mapping, "POST", [call(notification_roles + "/" + notification_role)])
    management = client("realm-management")
    if not management:
        raise SystemExit("Keycloak realm-management client not found.")
    management_roles = {r["name"]: r for r in call("clients/" + management["id"] + "/roles")}
    admin_mapping = "users/" + account["id"] + "/role-mappings/clients/" + management["id"]
    assigned = {r["name"] for r in call(admin_mapping)}
    for role_name in ("query-users", "view-users", "manage-users", "view-realm"):
        if role_name not in management_roles:
            raise SystemExit("Missing required Keycloak realm-management role: " + role_name)
        if role_name not in assigned:
            call(admin_mapping, "POST", [management_roles[role_name]])
    token("stockpro", grant_type="client_credentials", client_id=core["clientId"],
          client_secret=env["STOCKPRO_OIDC_SECRET"])
    print("StockPro server client has admin, procurement, inventory, billing and notification service roles configured.")


if __name__ == "__main__":
    main()
