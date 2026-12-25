"""Small HTTP client for StockPro's two-origin, cookie-based sign-in flow."""
from dataclasses import dataclass
from html.parser import HTMLParser
from http.cookiejar import CookieJar, DefaultCookiePolicy
from urllib.error import HTTPError
from urllib.parse import urlencode, urljoin, urlsplit
from urllib.request import Request, build_opener, HTTPCookieProcessor, HTTPRedirectHandler, ProxyHandler


def origin(url: str) -> tuple[str, str, int | None]:
    parsed = urlsplit(url)
    if not parsed.hostname or parsed.username is not None or "\\" in url:
        raise ValueError("Invalid request origin")
    return parsed.scheme, parsed.hostname, parsed.port


class TrustedRedirects(HTTPRedirectHandler):
    def __init__(self, app: str, issuer: str):
        self.origins = {origin(app), origin(issuer)}

    def validate(self, url: str) -> None:
        if origin(url) not in self.origins:
            raise ValueError("Unexpected request origin")

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        self.validate(newurl)
        return super().redirect_request(req, fp, code, msg, headers, newurl)


class Form(HTMLParser):
    def __init__(self, body: str):
        super().__init__()
        self.action = None
        self.fields = {}
        self.active = False
        self.feed(body)
        self.close()
        if self.action is None:
            raise ValueError("Expected a form")

    def handle_starttag(self, tag, attrs):
        attributes = dict(attrs)
        if tag == "form" and self.action is None:
            self.active = True
            self.action = attributes.get("action", "")
        if self.active and tag == "input" and "name" in attributes:
            self.fields[attributes["name"]] = attributes.get("value", "")

    def handle_endtag(self, tag):
        if tag == "form":
            self.active = False


@dataclass(frozen=True)
class Page:
    url: str
    body: str

    def action(self, issuer: str, form: Form) -> str:
        target = urljoin(self.url, form.action)
        if origin(self.url) != origin(issuer) or origin(target) != origin(issuer):
            raise ValueError("Form must come from and submit to the configured issuer")
        prefix = urlsplit(issuer).path.rstrip("/") + "/"
        path = urlsplit(target).path
        if not path.startswith(prefix) or "%" in path or ".." in path.split("/"):
            raise ValueError("Form action outside the configured realm")
        return target


class Browser:
    def __init__(self, app: str, issuer: str):
        self.redirects = TrustedRedirects(app, issuer)
        # Settings allows plain HTTP only on loopback for this local test.
        policy = DefaultCookiePolicy(secure_protocols=("https", "http"))
        self.cookies = CookieJar(policy)
        self.client = build_opener(ProxyHandler({}), self.redirects, HTTPCookieProcessor(self.cookies))

    def drop_app_session(self) -> None:
        for cookie in self.cookies:
            if cookie.name == "JSESSIONID":
                self.cookies.clear(cookie.domain, cookie.path, cookie.name)
                return
        raise RuntimeError("Missing StockPro session cookie")

    def request(self, url: str, expected: int = 200, fields: dict | None = None,
                *, accept: str = "*/*") -> Page:
        self.redirects.validate(url)
        data = urlencode(fields).encode() if fields is not None else None
        try:
            request = Request(url, data, headers={"Accept": accept})
            response = self.client.open(request, timeout=12)
        except HTTPError as error:
            response = error
        with response:
            if response.status != expected:
                path = urlsplit(response.url).path
                raise RuntimeError(f"{path}: expected HTTP {expected}, got {response.status}")
            return Page(response.url, response.read().decode())
