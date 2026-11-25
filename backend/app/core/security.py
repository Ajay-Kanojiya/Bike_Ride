import asyncio
import logging
from dataclasses import dataclass

from fastapi import Depends, Header, HTTPException, status
from google.auth.transport import requests as google_requests
from google.oauth2 import id_token as google_id_token

from app.core.config import Settings, get_settings

logger = logging.getLogger(__name__)

_firebase_initialized = False
_google_request = google_requests.Request()


def _ensure_firebase_app(settings: Settings) -> bool:
    global _firebase_initialized
    if _firebase_initialized:
        return True
    if not settings.firebase_credentials_path:
        return False
    try:
        import firebase_admin
        from firebase_admin import credentials

        if not firebase_admin._apps:
            options = (
                {"projectId": settings.firebase_project_id}
                if settings.firebase_project_id
                else None
            )
            cred = credentials.Certificate(settings.firebase_credentials_path)
            firebase_admin.initialize_app(cred, options=options)
        _firebase_initialized = True
        return True
    except Exception as exc:  # pragma: no cover - depends on external GCP credentials
        logger.warning("Firebase Admin SDK not initialized: %s", exc)
        return False


def _verify_token_sync(token: str, settings: Settings) -> dict:
    if _ensure_firebase_app(settings):
        from firebase_admin import auth as firebase_auth

        return firebase_auth.verify_id_token(token)

    if not settings.firebase_project_id:
        raise ValueError("FIREBASE_PROJECT_ID is not configured.")

    return google_id_token.verify_firebase_token(
        token,
        _google_request,
        audience=settings.firebase_project_id,
    )


@dataclass(frozen=True, slots=True)
class AuthIdentity:
    firebase_uid: str
    email: str | None = None
    phone_number: str | None = None


async def get_current_identity(
    authorization: str | None = Header(default=None),
    x_dev_firebase_uid: str | None = Header(default=None, alias="X-Dev-Firebase-Uid"),
    x_dev_email: str | None = Header(default=None, alias="X-Dev-Email"),
    x_dev_phone: str | None = Header(default=None, alias="X-Dev-Phone"),
    settings: Settings = Depends(get_settings),
) -> AuthIdentity:
    """Verify Firebase ID token (Bearer JWT) or allow dev header bypass in local/test mode."""
    if authorization and authorization.startswith("Bearer "):
        token = authorization.removeprefix("Bearer ").strip()
        if not token:
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="Empty bearer token.",
            )
        try:
            decoded = await asyncio.to_thread(_verify_token_sync, token, settings)
            uid = decoded.get("uid") or decoded.get("user_id") or decoded["sub"]
            return AuthIdentity(
                firebase_uid=uid,
                email=decoded.get("email"),
                phone_number=decoded.get("phone_number"),
            )
        except Exception as exc:
            logger.warning("Firebase ID token verification failed: %s", exc)
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail=f"Invalid or expired Firebase ID token: {exc}",
            ) from exc

    if settings.dev_auth_bypass and x_dev_firebase_uid:
        return AuthIdentity(
            firebase_uid=x_dev_firebase_uid.strip(),
            email=x_dev_email,
            phone_number=x_dev_phone,
        )

    raise HTTPException(
        status_code=status.HTTP_401_UNAUTHORIZED,
        detail="Missing Authorization Bearer token.",
    )
