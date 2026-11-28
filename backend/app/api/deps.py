from fastapi import Depends
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.core.config import Settings, get_settings
from app.core.database import get_db_session
from app.core.security import AuthIdentity, get_current_identity
from app.models.user import User
from app.services.auth_email_service import AuthEmailService
from app.services.kyc_service import KycGatePolicy
from app.services.maps_service import MapsProxyService
from app.services.notification_service import NotificationService
from app.services.realtime_sync import RealtimeSync, create_realtime_sync
from app.services.ride_service import RideService

_maps_service_singleton: MapsProxyService | None = None


def get_maps_service(settings: Settings = Depends(get_settings)) -> MapsProxyService:
    global _maps_service_singleton
    if _maps_service_singleton is None:
        _maps_service_singleton = MapsProxyService(settings)
    return _maps_service_singleton


_realtime_sync_singleton: RealtimeSync | None = None


def get_realtime_sync(settings: Settings = Depends(get_settings)) -> RealtimeSync:
    global _realtime_sync_singleton
    if _realtime_sync_singleton is None:
        _realtime_sync_singleton = create_realtime_sync(settings)
    return _realtime_sync_singleton


_auth_email_singleton: AuthEmailService | None = None


def get_auth_email_service(settings: Settings = Depends(get_settings)) -> AuthEmailService:
    global _auth_email_singleton
    if _auth_email_singleton is None:
        _auth_email_singleton = AuthEmailService(settings)
    return _auth_email_singleton


def get_kyc_policy(settings: Settings = Depends(get_settings)) -> KycGatePolicy:
    return KycGatePolicy(settings)


def get_notification_service(settings: Settings = Depends(get_settings)) -> NotificationService:
    return NotificationService(settings)


async def get_or_create_current_user(
    identity: AuthIdentity = Depends(get_current_identity),
    session: AsyncSession = Depends(get_db_session),
) -> User:
    stmt = select(User).options(selectinload(User.bikes)).where(User.firebase_uid == identity.firebase_uid)
    user = (await session.scalars(stmt)).first()
    if user is None:
        user = User(
            firebase_uid=identity.firebase_uid,
            email=identity.email,
            phone_number=identity.phone_number,
        )
        session.add(user)
        await session.commit()
        user = (await session.scalars(stmt)).one()
    return user


def get_ride_service(
    session: AsyncSession = Depends(get_db_session),
    settings: Settings = Depends(get_settings),
    maps_service: MapsProxyService = Depends(get_maps_service),
    notification_service: NotificationService = Depends(get_notification_service),
    kyc_policy: KycGatePolicy = Depends(get_kyc_policy),
    realtime: RealtimeSync = Depends(get_realtime_sync),
) -> RideService:
    return RideService(
        session=session,
        settings=settings,
        maps_service=maps_service,
        notification_service=notification_service,
        kyc_policy=kyc_policy,
        realtime=realtime,
    )
