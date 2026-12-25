"""Exercise the browser sign-in, authorization and logout flow for each demo role."""
import argparse
import json
from pathlib import Path

from browser import Browser, Form
from settings import Account, DEFAULT_ENV, Settings


class LoginCheck:
    def __init__(self, settings: Settings):
        self.browser = Browser(settings.app, settings.issuer)
        self.issuer = settings.issuer
        self.login = settings.app + "/login"
        self.logout = settings.app + "/logout"
        self.me = settings.app + "/api/v1/me"

    def check_expired_session(self, account: Account) -> None:
        login = self.browser.request(self.login)
        target = login.action(self.issuer, Form(login.body))
        # Model a redeploy or timeout between starting login and the provider redirect.
        self.browser.drop_app_session()
        result = self.browser.request(target, fields={
            "username": account.username,
            "password": account.password,
        })
        if result.url != self.login.removesuffix("/login") + "/?login=expired":
            raise RuntimeError("Expired login did not return to the safe retry page")
        self.browser.request(self.me, 401)
        # Keycloak still has SSO, but StockPro must complete a fresh authorization flow.
        self.browser.request(self.login)
        identity = json.loads(self.browser.request(self.me).body)
        if identity["roles"] != [account.role]:
            raise RuntimeError("Fresh login after expiration failed")
        self.sign_out()

    def sign_in(self, account: Account) -> dict:
        self.browser.request(self.me, 401)
        self.browser.request(self.me + "/dashboard", 401)
        page = self.browser.request(self.login)
        target = page.action(self.issuer, Form(page.body))
        result = self.browser.request(target, fields={
            "username": account.username,
            "password": account.password,
        })
        if result.url.rstrip("/") != self.login.removesuffix("/login") or 'id="root"' not in result.body:
            raise RuntimeError("Login did not return to React")
        identity = json.loads(self.browser.request(self.me).body)
        dashboard = json.loads(self.browser.request(self.me + "/dashboard").body)
        if dashboard["role"] != account.role or dashboard["userId"] != identity["id"]:
            raise RuntimeError(f"Unexpected dashboard for {account.username}")
        if identity["roles"] != [account.role]:
            raise RuntimeError(f"Unexpected roles for {account.username}")
        return identity

    def permissions(self, role: str, identity: dict) -> None:
        self.browser.request(self.me + "/admin", 204 if role == "ADMIN" else 403)
        if role == "CLIENT":
            self.ownership("clients", identity["clientId"])
        elif role == "CHEF_ENTREPOT":
            self.ownership("warehouses", identity["warehouseIds"][0])

    def ownership(self, resource: str, assigned: int) -> None:
        self.browser.request(f"{self.me}/{resource}/{assigned}", 204)
        self.browser.request(f"{self.me}/{resource}/{assigned + 1}", 403)

    def sign_out(self) -> None:
        logout = self.browser.request(self.logout, accept="application/json")
        csrf = json.loads(logout.body)["csrf"]
        self.browser.request(self.logout, 403, {"csrf": "invalid"})
        page = self.browser.request(self.logout, fields={"csrf": csrf})
        form = Form(page.body)
        self.browser.request(page.action(self.issuer, form), fields={
            "session_code": form.fields["session_code"],
            "confirmLogout": "Logout",
        })
        self.browser.request(self.me, 401)
        login = self.browser.request(self.login)
        login.action(self.issuer, Form(login.body))


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--env-file", type=Path, default=DEFAULT_ENV)
    settings = Settings.load(parser.parse_args().env_file)
    LoginCheck(settings).check_expired_session(settings.accounts[0])
    print("Expired session recovery OK")
    for account in settings.accounts:
        check = LoginCheck(settings)
        identity = check.sign_in(account)
        check.permissions(account.role, identity)
        check.sign_out()
        print(account.role, "OK")


if __name__ == "__main__":
    main()
