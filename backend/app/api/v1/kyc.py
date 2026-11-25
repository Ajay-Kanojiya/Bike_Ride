from fastapi import APIRouter, Depends, status
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.deps import get_kyc_policy, get_or_create_current_user
from app.core.database import get_db_session
from app.models.enums import KycStatus
from app.models.user import KycSubmission, User
from app.schemas.user import KycStatusResponse, KycSubmissionRequest
from app.services.kyc_service import KycGatePolicy

router = APIRouter(prefix="/kyc", tags=["kyc"])


@router.get("/status", response_model=KycStatusResponse)
async def get_kyc_status(
    user: User = Depends(get_or_create_current_user),
    kyc_policy: KycGatePolicy = Depends(get_kyc_policy),
) -> KycStatusResponse:
    return KycStatusResponse(
        kyc_status=user.kyc_status,
        kyc_required=kyc_policy.is_required,
        is_eligible_to_ride=kyc_policy.is_eligible(user),
    )


@router.post("/submit", response_model=KycStatusResponse, status_code=status.HTTP_202_ACCEPTED)
async def submit_kyc_document(
    payload: KycSubmissionRequest,
    user: User = Depends(get_or_create_current_user),
    session: AsyncSession = Depends(get_db_session),
    kyc_policy: KycGatePolicy = Depends(get_kyc_policy),
) -> KycStatusResponse:
    submission = KycSubmission(
        user_id=user.id,
        document_type=payload.document_type.strip().upper(),
        document_reference=payload.document_reference.strip(),
        status=KycStatus.PENDING,
    )
    user.kyc_status = KycStatus.PENDING
    session.add(submission)
    await session.commit()
    return KycStatusResponse(
        kyc_status=user.kyc_status,
        kyc_required=kyc_policy.is_required,
        is_eligible_to_ride=kyc_policy.is_eligible(user),
    )
