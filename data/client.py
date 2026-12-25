"""Signs in to a locally running Draftwell and drives it through its own forms.

Going through the endpoints, not SQL, means the app applies its own validation, slugs, rendering
and sanitizing, so seeded posts are the same as posts a writer made.
"""

import re
from http.cookiejar import Cookie, CookieJar

import httpx
from bs4 import BeautifulSoup

# Fixed on purpose: the Keycloak realm only accepts this address, and seeding is for local use.
APP = "http://localhost:8080"

# The throwaway accounts in keycloak/draftwell-realm.json. The password is the username.
USERS = ("writer1", "writer2")


class DraftwellError(Exception):
    """The app did not answer as expected."""


class LocalCookieJar(CookieJar):
    """Keycloak marks its cookies Secure. Browsers still send those to http://localhost, Python does not.

    The flag is cleared here, because httpx copies the cookies to a new jar for each request and a
    cookie policy would be lost.
    """

    def set_cookie(self, cookie: Cookie) -> None:
        cookie.secure = False
        super().set_cookie(cookie)


class Draftwell:
    def __init__(self, user: str):
        self.user = user
        self._http = httpx.Client(base_url=APP, timeout=30, cookies=LocalCookieJar())
        self._csrf = ""

    def __enter__(self) -> "Draftwell":
        try:
            self._sign_in()
        except httpx.ConnectError as e:
            self._http.close()
            raise DraftwellError(
                f"Cannot reach {e.request.url.host}:{e.request.url.port}. Start the app first:\n"
                "  ./mvnw spring-boot:run -Dspring-boot.run.profiles=local"
            ) from e
        except BaseException:
            self._http.close()
            raise
        return self

    def __exit__(self, *_: object) -> None:
        self._http.close()

    def create(self) -> str:
        """Creates an empty draft and returns its id."""
        response = self._post("/posts", {})
        return response.headers["location"].rstrip("/").rsplit("/", 1)[-1]

    def save(self, post_id: str, *, title: str, markdown: str, tags: list[str], excerpt: str) -> None:
        self._post(
            f"/posts/{post_id}",
            {
                "title": title,
                "markdown": markdown,
                "tags": ", ".join(tags),
                "excerpt": excerpt,
                "version": self._version(f"/posts/{post_id}"),
            },
        )

    def publish(self, post_id: str) -> None:
        """Publishes with the slug the preview suggests."""
        page = self._page(f"/posts/{post_id}/preview")
        slug = page.select_one("#publish-form input[name=slug]")
        # A title without Latin letters has no suggestion, and the writer must type a slug.
        suggested = slug.get("value") if slug else None
        self._post(
            f"/posts/{post_id}/publish",
            {
                "version": _value(page, "#publish-form input[name=version]"),
                "slug": suggested or f"post-{post_id[:8]}",
            },
        )

    def unpublish(self, post_id: str) -> None:
        self._post(f"/posts/{post_id}/unpublish", {})

    def delete(self, post_id: str) -> bool:
        """Deletes the post. False if it was already gone."""
        return self._post(f"/posts/{post_id}/delete", {}, allow_missing=True).status_code != 404

    def _sign_in(self) -> None:
        login = self._http.get("/oauth2/authorization/keycloak", follow_redirects=True)
        form = BeautifulSoup(login.text, "html.parser").select_one("form#kc-form-login")
        if form is None:
            raise DraftwellError(
                f"No Keycloak sign-in form at {login.url.copy_with(query=None)} (HTTP {login.status_code}). "
                "Is the app running with the local profile?"
            )
        done = self._http.post(
            form["action"],
            data={"username": self.user, "password": self.user},
            follow_redirects=True,
        )
        if not str(done.url).startswith(APP) or done.url.path == "/login" or done.is_error:
            raise DraftwellError(f"Sign-in as {self.user} failed at {done.url.copy_with(query=None)} (HTTP {done.status_code}).")
        self._csrf = _value(self._page("/posts"), "input[name=_csrf]")

    def _version(self, path: str) -> str:
        return _value(self._page(path), "#post-form input[name=version]")

    def _page(self, path: str) -> BeautifulSoup:
        response = self._http.get(path)
        if response.status_code != 200:
            raise DraftwellError(f"GET {path} answered HTTP {response.status_code}.")
        return BeautifulSoup(response.text, "html.parser")

    def _post(self, path: str, data: dict[str, str], *, allow_missing: bool = False) -> httpx.Response:
        response = self._http.post(path, data={**data, "_csrf": self._csrf})
        if response.status_code == 404 and allow_missing:
            return response
        to_login = re.search(r"/login$", response.headers.get("location", ""))
        if response.is_error or to_login:
            alerts = BeautifulSoup(response.text, "html.parser").select("[role=alert], .field-error")
            reason = " ".join(alert.get_text(" ", strip=True) for alert in alerts)
            raise DraftwellError(f"POST {path} answered HTTP {response.status_code}. {reason}".strip())
        return response


def _value(page: BeautifulSoup, selector: str) -> str:
    field = page.select_one(selector)
    if field is None:
        raise DraftwellError(f"The page has no {selector}. Did a template change?")
    return field["value"]
