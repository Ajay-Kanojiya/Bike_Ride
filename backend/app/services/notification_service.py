import logging
import uuid

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import Settings
from app.core.security import _ensure_firebase_app
from app.models.ride import Notification
from app.models.user import DeviceToken

logger = logging.getLogger(__name__)


class NotificationService:
    """Persists in-app notifications and dispatches FCM/APNs push alerts to registered devices."""

    def __init__(self, settings: Settings) -> None:
        self._settings = settings

    async def notify_user(
        self,
        session: AsyncSession,
        recipient_user_id: uuid.UUID,
        event_type: str,
        title: str,
        body: str,
        ride_id: uuid.UUID | None = None,
    ) -> Notification:
        record = Notification(
            recipient_user_id=recipient_user_id,
            ride_id=ride_id,
            event_type=event_type,
            title=title,
            body=body,
        )
        session.add(record)

        token_rows = await session.scalars(
            select(DeviceToken.fcm_token).where(DeviceToken.user_id == recipient_user_id)
        )
        tokens = list(token_rows)
        if tokens:
            await self._dispatch_push(
                tokens=tokens,
                title=title,
                body=body,
                data={
                    "event_type": event_type,
                    "ride_id": str(ride_id) if ride_id else "",
                },
            )
        return record

    async def _dispatch_push(
        self,
        tokens: list[str],
        title: str,
        body: str,
        data: dict[str, str],
    ) -> None:
        if not self._settings.firebase_credentials_path:
            logger.info("Push skipped (no Firebase credentials): [%s] %s -> %d devices", title, body, len(tokens))
            return

        if not _ensure_firebase_app(self._settings):
            return

        try:  # pragma: no cover - requires live Firebase project credentials
            from firebase_admin import messaging

            message = messaging.MulticastMessage(
                tokens=tokens,
                notification=messaging.Notification(title=title, body=body),
                data=data,
            )
            messaging.send_each_for_multicast(message)
        except Exception as exc:
            logger.warning("Failed to dispatch FCM push: %s", exc)
