import uuid

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import and_, select, update
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.deps import get_kyc_policy, get_or_create_current_user
from app.core.database import get_db_session
from app.models.ride import Notification
from app.models.user import DeviceToken, User, UserBike
from app.schemas.user import (
    BikeCreateRequest,
    BikeResponse,
    DeviceTokenRequest,
    NotificationResponse,
    UserProfileResponse,
    UserProfileUpsertRequest,
)
from app.services.kyc_service import KycGatePolicy

router = APIRouter(prefix="/users", tags=["users"])


def _serialize_profile(user: User, kyc_policy: KycGatePolicy) -> UserProfileResponse:
    return UserProfileResponse(
        id=user.id,
        firebase_uid=user.firebase_uid,
        phone_number=user.phone_number,
        email=user.email,
        full_name=user.full_name,
        age=user.age,
        gender=user.gender,
        kyc_status=user.kyc_status,
        kyc_required=kyc_policy.is_required,
        is_profile_complete=user.is_profile_complete,
        bikes=[BikeResponse.model_validate(b) for b in user.bikes],
    )


@router.get("/me", response_model=UserProfileResponse)
async def get_my_profile(
    user: User = Depends(get_or_create_current_user),
    kyc_policy: KycGatePolicy = Depends(get_kyc_policy),
) -> UserProfileResponse:
    return _serialize_profile(user, kyc_policy)


@router.put("/me/profile", response_model=UserProfileResponse)
async def update_my_profile(
    payload: UserProfileUpsertRequest,
    user: User = Depends(get_or_create_current_user),
    session: AsyncSession = Depends(get_db_session),
    kyc_policy: KycGatePolicy = Depends(get_kyc_policy),
) -> UserProfileResponse:
    normalized_phone = payload.phone_number.strip()
    normalized_email = (payload.email.strip() or None) if payload.email is not None else user.email

    existing_phone_user = await session.scalar(
        select(User.id).where(and_(User.phone_number == normalized_phone, User.id != user.id))
    )
    if existing_phone_user is not None:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="This phone number is already linked to another rider account.",
        )

    if normalized_email is not None:
        existing_email_user = await session.scalar(
            select(User.id).where(and_(User.email == normalized_email, User.id != user.id))
        )
        if existing_email_user is not None:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="This email address is already linked to another rider account.",
            )

    user.phone_number = normalized_phone
    if payload.email is not None:
        user.email = normalized_email
    user.full_name = payload.full_name.strip()
    user.age = payload.age
    user.gender = payload.gender

    try:
        await session.commit()
    except IntegrityError as exc:
        await session.rollback()
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="Phone number or email is already in use by another rider account.",
        ) from exc

    await session.refresh(user, attribute_names=["bikes"])
    return _serialize_profile(user, kyc_policy)


@router.post("/me/bikes", response_model=BikeResponse, status_code=status.HTTP_201_CREATED)
async def add_bike(
    payload: BikeCreateRequest,
    user: User = Depends(get_or_create_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> BikeResponse:
    is_first = len(user.bikes) == 0
    is_primary = payload.is_primary or is_first
    if is_primary and not is_first:
        await session.execute(update(UserBike).where(UserBike.user_id == user.id).values(is_primary=False))

    bike = UserBike(
        user_id=user.id,
        make=payload.make.strip(),
        model=payload.model.strip(),
        year=payload.year,
        engine_cc=payload.engine_cc,
        registration_plate=payload.registration_plate.strip() if payload.registration_plate else None,
        is_primary=is_primary,
    )
    session.add(bike)
    await session.commit()
    await session.refresh(bike)
    return BikeResponse.model_validate(bike)


@router.delete("/me/bikes/{bike_id}", status_code=status.HTTP_204_NO_CONTENT)
async def delete_bike(
    bike_id: uuid.UUID,
    user: User = Depends(get_or_create_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> None:
    bike = await session.scalar(select(UserBike).where(and_(UserBike.id == bike_id, UserBike.user_id == user.id)))
    if not bike:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Bike not found.")
    await session.delete(bike)
    await session.commit()


@router.post("/me/device-token", status_code=status.HTTP_204_NO_CONTENT)
async def register_device_token(
    payload: DeviceTokenRequest,
    user: User = Depends(get_or_create_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> None:
    existing = await session.scalar(
        select(DeviceToken).where(and_(DeviceToken.user_id == user.id, DeviceToken.fcm_token == payload.fcm_token))
    )
    if existing:
        existing.platform = payload.platform
    else:
        session.add(
            DeviceToken(
                user_id=user.id,
                fcm_token=payload.fcm_token,
                platform=payload.platform,
            )
        )
    await session.commit()


@router.get("/me/notifications", response_model=list[NotificationResponse])
async def list_my_notifications(
    user: User = Depends(get_or_create_current_user),
    session: AsyncSession = Depends(get_db_session),
) -> list[NotificationResponse]:
    rows = await session.scalars(
        select(Notification)
        .where(Notification.recipient_user_id == user.id)
        .order_by(Notification.created_at.desc())
        .limit(50)
    )
    return [NotificationResponse.model_validate(n) for n in rows]
