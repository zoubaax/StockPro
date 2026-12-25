"""Configuration boundary for the local Keycloak integration checks."""
import json
import os
from dataclasses import dataclass, field
from pathlib import Path
from urllib.parse import urlsplit

HERE = Path(__file__).resolve().parent
DEFAULT_ENV = HERE.parents[1] / ".env"


@dataclass(frozen=True)
class Account:
    username: str
    role: str
    password: str = field(repr=False)


@dataclass(frozen=True)
class Settings:
    app: str
    issuer: str
    accounts: tuple[Account, ...]

    @classmethod
    def load(cls, path: Path) -> "Settings":
        # init-env.sh generates plain KEY=value lines. Never execute the file.
        values = {}
        if path.is_file():
            for line in path.read_text().splitlines():
                if line and not line.startswith("#") and "=" in line:
                    key, value = line.split("=", 1)
                    values[key] = value

        def required(key: str) -> str:
            value = os.environ.get(key, values.get(key))
            if not value or not value.strip():
                raise ValueError(f"Missing configuration: {key}")
            return value

        def endpoint(key: str) -> str:
            value = required(key).rstrip("/")
            url = urlsplit(value)
            if (not url.hostname or url.username is not None or url.query or url.fragment
                    or url.scheme not in {"http", "https"}):
                raise ValueError(f"Invalid base URL: {key}")
            if url.scheme == "http" and url.hostname not in {"localhost", "127.0.0.1", "::1"}:
                raise ValueError(f"HTTP is limited to loopback: {key}")
            return value

        realm = json.loads((HERE / "stockpro-realm.json").read_text())
        accounts = []
        for user in realm["users"]:
            role, = user["realmRoles"]
            credential, = user["credentials"]
            reference = credential["value"]
            if not (reference.startswith("${") and reference.endswith("}")):
                raise ValueError("Demo credentials must reference environment variables")
            accounts.append(Account(user["username"], role, required(reference[2:-1])))
        if {a.role for a in accounts} != {r["name"] for r in realm["roles"]["realm"]}:
            raise ValueError("Missing demo account for a realm role")
        return cls(endpoint("STOCKPRO_APP_URL"), endpoint("STOCKPRO_OIDC_ISSUER"), tuple(accounts))
