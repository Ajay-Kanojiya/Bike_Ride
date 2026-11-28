import pytest
from httpx import ASGITransport, AsyncClient

from app.core import security
from app.core.config import Settings, get_settings
from app.main import create_app


def _client_for(settings: Settings) -> AsyncClient:
    app = create_app()
    app.dependency_overrides[get_settings] = lambda: settings
    return AsyncClient(transport=ASGITransport(app=app), base_url="http://test")


@pytest.mark.asyncio
async def test_dev_auth_header_is_ignored_outside_development(client: AsyncClient):
    prod = Settings(app_env="production", dev_auth_bypass=True, database_url="sqlite+aiosqlite:///:memory:")
    async with _client_for(prod) as ac:
        resp = await ac.get("/api/v1/users/me", headers={"X-Dev-Firebase-Uid": "attacker"})
    assert resp.status_code == 401


@pytest.mark.asyncio
async def test_requests_without_credentials_are_rejected(client: AsyncClient):
    resp = await client.get("/api/v1/users/me")
    assert resp.status_code == 401
    assert resp.headers.get("www-authenticate") == "Bearer"


@pytest.mark.asyncio
async def test_invalid_token_error_does_not_leak_verification_details(client: AsyncClient, monkeypatch):
    def reject(_token, _settings):
        raise ValueError("Token signature mismatch for key abc123")

    monkeypatch.setattr(security, "_verify_firebase_token", reject)
    resp = await client.get("/api/v1/users/me", headers={"Authorization": "Bearer forged.token.value"})
    assert resp.status_code == 401
    assert "abc123" not in resp.text
    assert "signature" not in resp.text.lower()


@pytest.mark.asyncio
async def test_api_docs_are_hidden_in_production(monkeypatch):
    monkeypatch.setenv("APP_ENV", "production")
    get_settings.cache_clear()
    try:
        async with AsyncClient(transport=ASGITransport(app=create_app()), base_url="http://test") as ac:
            assert (await ac.get("/docs")).status_code == 404
            assert (await ac.get("/openapi.json")).status_code == 404
    finally:
        get_settings.cache_clear()


def _token_claims(provider: str, email_verified: bool | None) -> dict:
    claims: dict = {"uid": f"uid_{provider}_{email_verified}", "firebase": {"sign_in_provider": provider}}
    if provider == "password":
        claims["email"] = "rider@example.com"
        claims["email_verified"] = email_verified
    else:
        claims["phone_number"] = "+919900000000"
    return claims


@pytest.mark.asyncio
@pytest.mark.parametrize(
    ("provider", "email_verified", "expected"),
    [("password", False, 403), ("password", None, 403), ("password", True, 200), ("phone", None, 200)],
)
async def test_unverified_email_accounts_are_rejected(
    client: AsyncClient, monkeypatch, provider, email_verified, expected
):
    monkeypatch.setattr(security, "_verify_firebase_token", lambda _t, _s: _token_claims(provider, email_verified))
    resp = await client.get("/api/v1/users/me", headers={"Authorization": "Bearer token"})
    assert resp.status_code == expected
    if expected == 403:
        assert "EMAIL_NOT_VERIFIED" in resp.text


@pytest.mark.asyncio
async def test_dev_bypass_and_docs_only_work_from_this_machine(test_settings: Settings):
    dev = test_settings.model_copy(update={"app_env": "development", "dev_auth_bypass": True})
    app = create_app()
    app.dependency_overrides[get_settings] = lambda: dev
    lan = ASGITransport(app=app, client=("192.168.1.50", 50000))
    async with AsyncClient(transport=lan, base_url="http://test") as phone_on_wifi:
        spoof = await phone_on_wifi.get("/api/v1/users/me", headers={"X-Dev-Firebase-Uid": "someone_else"})
        assert spoof.status_code == 401
        assert (await phone_on_wifi.get("/docs")).status_code == 404
        assert (await phone_on_wifi.get("/openapi.json")).status_code == 404
    local = ASGITransport(app=app, client=("127.0.0.1", 50001))
    async with AsyncClient(transport=local, base_url="http://test") as this_mac:
        assert (await this_mac.get("/openapi.json")).status_code == 200
