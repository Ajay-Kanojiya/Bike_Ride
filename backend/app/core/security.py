import asyncio
import logging
from dataclasses import dataclass

from fastapi import Depends, Header, HTTPException, Request, status
from firebase_admin import auth as firebase_auth
from google.auth.transport import requests as google_requests
from google.oauth2 import id_token as google_id_token

from app.core.config import Settings, get_settings
from app.core.firebase import get_firebase_app

logger = logging.getLogger(__name__)

_google_request = google_requests.Request()


@dataclass(frozen=True, slots=True)
class AuthIdentity:
    firebase_uid: str
    email: str | None = None
    phone_number: str | None = None


def _verify_firebase_token(token: str, settings: Settings) -> dict:
    """Verifies a Firebase ID token (signature, expiry, audience/project)."""
    app = get_firebase_app(settings)
    if app is not None:
        return firebase_auth.verify_id_token(token, app=app)
    # Without service-account credentials, verify against Google's public keys for this project.
    return google_id_token.verify_firebase_token(token, _google_request, audience=settings.firebase_project_id)


def _is_unverified_email_account(decoded: dict) -> bool:
    """Email/password sign-ins must confirm their inbox; phone OTP (and Google, etc.) are already verified."""
    provider = (decoded.get("firebase") or {}).get("sign_in_provider")
    return provider == "password" and decoded.get("email_verified") is not True


_LOOPBACK_HOSTS = {"127.0.0.1", "::1", "localhost"}


def is_loopback(host: str | None) -> bool:
    return host in _LOOPBACK_HOSTS


def _unauthorized(detail: str) -> HTTPException:
    return HTTPException(
        status_code=status.HTTP_401_UNAUTHORIZED,
        detail=detail,
        headers={"WWW-Authenticate": "Bearer"},
    )


async def _authenticate(
    authorization: str | None,
    dev_uid: str | None,
    dev_email: str | None,
    dev_phone: str | None,
    settings: Settings,
    *,
    require_verified_email: bool,
    client_host: str | None,
) -> AuthIdentity:
    if authorization and authorization.startswith("Bearer "):
        token = authorization.removeprefix("Bearer ").strip()
        if not token:
            raise _unauthorized("Missing sign-in token.")
        try:
            decoded = await asyncio.to_thread(_verify_firebase_token, token, settings)
        except Exception as exc:
            # Log the reason server-side only; never echo verification internals to clients.
            logger.info("Rejected Firebase ID token: %s", exc)
            raise _unauthorized("Your session has expired. Please sign in again.") from exc
        uid = decoded.get("uid") or decoded.get("user_id") or decoded.get("sub")
        if not uid:
            raise _unauthorized("Invalid sign-in token.")
        if require_verified_email and _is_unverified_email_account(decoded):
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="EMAIL_NOT_VERIFIED: Verify your email address to continue.",
            )
        return AuthIdentity(firebase_uid=uid, email=decoded.get("email"), phone_number=decoded.get("phone_number"))

    # Dev bypass only for requests from this machine: the dev server listens on the LAN for phones,
    # and anyone on the same Wi-Fi must not be able to impersonate users with a header.
    if settings.allow_dev_auth and dev_uid and is_loopback(client_host):
        return AuthIdentity(firebase_uid=dev_uid.strip(), email=dev_email, phone_number=dev_phone)

    raise _unauthorized("Sign in required.")


async def get_current_identity(
    request: Request,
    authorization: str | None = Header(default=None),
    x_dev_firebase_uid: str | None = Header(default=None, alias="X-Dev-Firebase-Uid"),
    x_dev_email: str | None = Header(default=None, alias="X-Dev-Email"),
    x_dev_phone: str | None = Header(default=None, alias="X-Dev-Phone"),
    settings: Settings = Depends(get_settings),
) -> AuthIdentity:
    """Authenticates the caller from their Firebase ID token; email accounts must be verified."""
    return await _authenticate(
        authorization,
        x_dev_firebase_uid,
        x_dev_email,
        x_dev_phone,
        settings,
        require_verified_email=True,
        client_host=request.client.host if request.client else None,
    )


async def get_identity_allow_unverified(
    request: Request,
    authorization: str | None = Header(default=None),
    x_dev_firebase_uid: str | None = Header(default=None, alias="X-Dev-Firebase-Uid"),
    x_dev_email: str | None = Header(default=None, alias="X-Dev-Email"),
    x_dev_phone: str | None = Header(default=None, alias="X-Dev-Phone"),
    settings: Settings = Depends(get_settings),
) -> AuthIdentity:
    """Same as get_current_identity but lets unverified email accounts through (only for requesting the link)."""
    return await _authenticate(
        authorization,
        x_dev_firebase_uid,
        x_dev_email,
        x_dev_phone,
        settings,
        require_verified_email=False,
        client_host=request.client.host if request.client else None,
    )
