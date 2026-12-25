"""Offline regression tests for the smoke-test configuration and HTTP boundaries."""
import json
import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from browser import Form, Page, TrustedRedirects
from settings import HERE, Settings


class SettingsTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.path = Path(temporary.name) / ".env"
        realm = json.loads((HERE / "stockpro-realm.json").read_text())
        self.values = {
            user["credentials"][0]["value"][2:-1]: "test-only-" + user["username"]
            for user in realm["users"]
        }
        self.values["STOCKPRO_APP_URL"] = "https://app.example.test/stock/"
        self.values["STOCKPRO_OIDC_ISSUER"] = "https://id.example.test/realms/demo"
        environment = patch.dict(os.environ, {}, clear=True)
        environment.start()
        self.addCleanup(environment.stop)

    def load(self):
        self.path.write_text("".join(f"{key}={value}\n" for key, value in self.values.items()))
        return Settings.load(self.path)

    def test_settings_and_redaction(self):
        os.environ["STOCKPRO_APP_URL"] = "https://alternate.example.test/stock/"
        settings = self.load()
        self.assertEqual(settings.app, "https://alternate.example.test/stock")
        self.assertEqual(len(settings.accounts), 7)
        self.assertNotIn("test-only-", repr(settings))

    def test_missing_credential_fails_before_login(self):
        self.values.pop("DEMO_CLIENT")
        with self.assertRaisesRegex(ValueError, "DEMO_CLIENT"):
            self.load()

    def test_remote_plain_http_rejected(self):
        self.values["STOCKPRO_OIDC_ISSUER"] = "http://id.example.test/realms/demo"
        with self.assertRaises(ValueError):
            self.load()


class BrowserTest(unittest.TestCase):
    app = "https://app.example.test/stock"
    issuer = "https://id.example.test/realms/demo"

    def test_relative_action_resolved_against_document(self):
        page = Page(self.issuer + "/logout", '<form action="confirm?a=1&amp;b=2"></form>')
        self.assertEqual(page.action(self.issuer, Form(page.body)), self.issuer + "/confirm?a=1&b=2")

    def test_redirects_require_exact_origin(self):
        redirects = TrustedRedirects(self.app, self.issuer)
        for url in ("http://id.example.test", "https://id.example.test:444",
                    "https://id.example.test.other.test", "https://user@id.example.test"):
            with self.subTest(url=url), self.assertRaises(ValueError):
                redirects.validate(url)

    def test_credentials_bound_to_realm_and_provider(self):
        for action in (self.app, "//other.example.test/login", "/realms/demo-other/login",
                       "/realms/demo/%2e%2e/other", "/realms/demo/../other"):
            with self.subTest(action=action), self.assertRaises(ValueError):
                page = Page(self.issuer, f'<form action="{action}"></form>')
                page.action(self.issuer, Form(page.body))

    def test_form_from_application_cannot_request_password(self):
        page = Page(self.app, f'<form action="{self.issuer}/login"></form>')
        with self.assertRaises(ValueError):
            page.action(self.issuer, Form(page.body))
