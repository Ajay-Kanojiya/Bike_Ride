from fastapi import APIRouter, Depends, HTTPException, status
from pydantic import BaseModel, Field

from app.api.deps import get_auth_email_service
from app.core.security import AuthIdentity, get_identity_allow_unverified
from app.services.auth_email_service import AuthEmailService

router = APIRouter(prefix="/auth", tags=["auth"])


class PasswordResetRequest(BaseModel):
    email: str = Field(min_length=3, max_length=254, pattern=r"^[^@\s]+@[^@\s]+\.[^@\s]+$")


class EmailSentResponse(BaseModel):
    status: str


def _require_enabled(service: AuthEmailService) -> None:
    # The app falls back to Firebase's default emails on this status.
    if not service.enabled:
        raise HTTPException(status_code=status.HTTP_503_SERVICE_UNAVAILABLE, detail="CUSTOM_EMAIL_DISABLED")


@router.post("/verification-email", response_model=EmailSentResponse, status_code=status.HTTP_202_ACCEPTED)
async def send_verification_email(
    identity: AuthIdentity = Depends(get_identity_allow_unverified),
    service: AuthEmailService = Depends(get_auth_email_service),
) -> EmailSentResponse:
    """Branded verification email for the signed-in (not yet verified) email account."""
    _require_enabled(service)
    if not identity.email:
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="This account has no email address.")
    sent = await service.send_verification(identity.email)
    return EmailSentResponse(status="sent" if sent else "recently_sent")


@router.post("/password-reset", response_model=EmailSentResponse, status_code=status.HTTP_202_ACCEPTED)
async def send_password_reset(
    payload: PasswordResetRequest,
    service: AuthEmailService = Depends(get_auth_email_service),
) -> EmailSentResponse:
    """Public: always answers the same way so it can't be used to check which emails have accounts."""
    _require_enabled(service)
    await service.send_password_reset(str(payload.email))
    return EmailSentResponse(status="accepted")
