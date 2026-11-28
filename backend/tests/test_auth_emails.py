import pytest
from httpx import AsyncClient

from app.api.deps import get_auth_email_service
from app.core import security
from app.core.config import Settings
from app.services import auth_email_service as module
from app.services.auth_email_service import AuthEmailService, render_template


class FakeEmailService:
    enabled = True

    def __init__(self) -> None:
        self.verifications: list[str] = []
        self.resets: list[str] = []

    async def send_verification(self, email: str) -> bool:
        self.verifications.append(email)
        return True

    async def send_password_reset(self, email: str) -> bool:
        self.resets.append(email)
        return email == "known@example.com"


@pytest.fixture
def fake_emails(client: AsyncClient):
    fake = FakeEmailService()
    client._transport.app.dependency_overrides[get_auth_email_service] = lambda: fake  # type: ignore[attr-defined]
    yield fake
    client._transport.app.dependency_overrides.pop(get_auth_email_service, None)  # type: ignore[attr-defined]


@pytest.mark.asyncio
async def test_endpoints_report_disabled_so_the_app_falls_back_to_firebase(client: AsyncClient):
    reset = await client.post("/api/v1/auth/password-reset", json={"email": "a@example.com"})
    assert reset.status_code == 503
    assert "CUSTOM_EMAIL_DISABLED" in reset.text


@pytest.mark.asyncio
async def test_unverified_email_account_can_request_its_verification_link(
    client: AsyncClient, fake_emails, monkeypatch
):
    claims = {
        "uid": "u1",
        "email": "new@example.com",
        "email_verified": False,
        "firebase": {"sign_in_provider": "password"},
    }
    monkeypatch.setattr(security, "_verify_firebase_token", lambda _t, _s: claims)
    resp = await client.post("/api/v1/auth/verification-email", headers={"Authorization": "Bearer t"})
    assert resp.status_code == 202
    assert fake_emails.verifications == ["new@example.com"]
    # ...but the rest of the API still refuses the unverified account.
    assert (await client.get("/api/v1/users/me", headers={"Authorization": "Bearer t"})).status_code == 403


@pytest.mark.asyncio
async def test_password_reset_answers_identically_for_unknown_emails(client: AsyncClient, fake_emails):
    known = await client.post("/api/v1/auth/password-reset", json={"email": "known@example.com"})
    unknown = await client.post("/api/v1/auth/password-reset", json={"email": "nobody@example.com"})
    assert known.status_code == unknown.status_code == 202
    assert known.json() == unknown.json()
    assert (await client.post("/api/v1/auth/password-reset", json={"email": "not-an-email"})).status_code == 422


def test_template_values_are_html_escaped():
    out = render_template("verify-email.html", email="<b>x</b>@example.com", link="https://a.test/?a=1&b=<2>")
    assert "%LINK%" not in out and "%EMAIL%" not in out
    assert "&lt;b&gt;x&lt;/b&gt;@example.com" in out
    assert 'href="https://a.test/?a=1&amp;b=&lt;2&gt;"' in out


@pytest.mark.asyncio
async def test_same_email_is_throttled_for_a_minute(monkeypatch):
    settings = Settings(
        smtp_host="smtp.test", smtp_username="u", smtp_password="p", database_url="sqlite+aiosqlite://"
    )
    service = AuthEmailService(settings)
    delivered: list[str] = []
    monkeypatch.setattr(module, "get_firebase_app", lambda _s: object())
    monkeypatch.setattr(AuthEmailService, "_deliver", lambda self, to, *_: delivered.append(to))
    monkeypatch.setattr(module.firebase_auth, "generate_email_verification_link", lambda *_: "https://link.test/x")
    assert await service.send_verification("rider@example.com") is True
    assert await service.send_verification("rider@example.com") is False
    assert delivered == ["rider@example.com"]
