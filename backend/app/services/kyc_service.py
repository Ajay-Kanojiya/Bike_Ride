from fastapi import HTTPException, status

from app.core.config import Settings
from app.models.enums import KycStatus
from app.models.user import User


class KycGatePolicy:
    """Centralized KYC verification gate checked before hosting or joining rides.

    When `settings.require_kyc_verification` is False (MVP default), the check cleanly
    allows access without removing call sites, so post-MVP activation is a single config toggle.
    """

    def __init__(self, settings: Settings) -> None:
        self._settings = settings

    @property
    def is_required(self) -> bool:
        return self._settings.require_kyc_verification

    def is_eligible(self, user: User) -> bool:
        if not self.is_required:
            return True
        return user.kyc_status == KycStatus.VERIFIED

    def ensure_eligible(self, user: User) -> None:
        if not self.is_eligible(user):
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail={
                    "code": "KYC_REQUIRED",
                    "message": "Government ID verification is required before joining or hosting rides.",
                    "kyc_status": user.kyc_status.value,
                },
            )
