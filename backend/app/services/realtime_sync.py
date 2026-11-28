"""Keeps Firebase Realtime Database access in step with ride membership.

Live location itself never touches this backend: each phone writes its own node under
`liveRides/{rideKey}/riders/{riderKey}` and subscribes to the others. The database rules
(see /database.rules.json) only allow that for users listed in `rideMembers/{rideKey}`, which
this service maintains from Postgres (the source of truth for who is in a ride).

Keys are human-readable for anyone browsing the Firebase console while staying unique:
  rideKey  = "<ride-title-slug>--<ride uuid>"      e.g. "sus-to-lonavala-sunset-ride--839c811d-…"
  riderKey = "<rider-name-slug>--<firebase uid>"   e.g. "ajay--4febOQ8atANApewQLWMfaM3WS172"
"""

import asyncio
import logging
import re
import uuid
from dataclasses import dataclass
from typing import Protocol

from firebase_admin import db

from app.core.config import Settings
from app.core.firebase import get_firebase_app

logger = logging.getLogger(__name__)

# Characters Realtime Database forbids in keys are removed; everything else non-alphanumeric becomes "-".
_NON_SLUG = re.compile(r"[^a-z0-9]+")


def slugify(text: str, max_length: int) -> str:
    slug = _NON_SLUG.sub("-", text.lower()).strip("-")
    return slug[:max_length].rstrip("-")


def readable_key(label: str, unique_id: str, max_label_length: int) -> str:
    slug = slugify(label, max_label_length)
    return f"{slug}--{unique_id}" if slug else unique_id


@dataclass(frozen=True, slots=True)
class LiveRideRef:
    ride_id: uuid.UUID
    title: str
    host_name: str

    @property
    def key(self) -> str:
        return readable_key(self.title, str(self.ride_id), max_label_length=40)

    @property
    def members_path(self) -> str:
        return f"rideMembers/{self.key}"

    @property
    def riders_path(self) -> str:
        return f"liveRides/{self.key}/riders"


@dataclass(frozen=True, slots=True)
class LiveMember:
    firebase_uid: str
    name: str
    role: str
    marker_icon: str
    marker_color: str

    @property
    def rider_key(self) -> str:
        return readable_key(self.name, self.firebase_uid, max_label_length=24)


class RealtimeSync(Protocol):
    async def set_members(self, ride: LiveRideRef, members: list[LiveMember]) -> None: ...

    async def remove_member(self, ride: LiveRideRef, firebase_uid: str) -> None: ...

    async def clear_ride(self, ride: LiveRideRef) -> None: ...


class FirebaseRealtimeSync:
    """Writes membership with the Admin SDK (bypasses client rules)."""

    def __init__(self, settings: Settings) -> None:
        self._settings = settings

    def _ref(self, path: str) -> db.Reference:
        app = get_firebase_app(self._settings)
        if app is None:
            raise RuntimeError("Firebase Admin credentials are not configured.")
        return db.reference(path, app=app)

    async def set_members(self, ride: LiveRideRef, members: list[LiveMember]) -> None:
        roster = {
            m.firebase_uid: {
                "name": m.name,
                "role": m.role,
                "icon": m.marker_icon,
                "color": m.marker_color,
                "key": m.rider_key,
            }
            for m in members
        }
        await asyncio.to_thread(self._ref(ride.members_path).set, roster)
        # Readable labels for the console: ride details and each rider's name on their live node.
        labels: dict[str, object] = {
            f"liveRides/{ride.key}/ride": {"id": str(ride.ride_id), "title": ride.title, "host": ride.host_name},
        }
        labels.update({f"{ride.riders_path}/{m.rider_key}/name": m.name for m in members})
        await asyncio.to_thread(self._ref("/").update, labels)

    async def remove_member(self, ride: LiveRideRef, firebase_uid: str) -> None:
        rider_key = await asyncio.to_thread(self._ref(f"{ride.members_path}/{firebase_uid}/key").get)
        updates: dict[str, None] = {f"{ride.members_path}/{firebase_uid}": None}
        if isinstance(rider_key, str):
            updates[f"{ride.riders_path}/{rider_key}"] = None
        await asyncio.to_thread(self._ref("/").update, updates)

    async def clear_ride(self, ride: LiveRideRef) -> None:
        await asyncio.to_thread(self._ref("/").update, {ride.members_path: None, f"liveRides/{ride.key}": None})


class DisabledRealtimeSync:
    """Used when no Firebase credentials are configured (e.g. tests); live sessions are unavailable."""

    async def set_members(self, ride: LiveRideRef, members: list[LiveMember]) -> None:
        raise RuntimeError("Live location is not configured on this server.")

    async def remove_member(self, ride: LiveRideRef, firebase_uid: str) -> None:
        logger.debug("Realtime sync disabled; skip remove_member(%s)", ride.ride_id)

    async def clear_ride(self, ride: LiveRideRef) -> None:
        logger.debug("Realtime sync disabled; skip clear_ride(%s)", ride.ride_id)


def create_realtime_sync(settings: Settings) -> RealtimeSync:
    if get_firebase_app(settings) is None:
        return DisabledRealtimeSync()
    return FirebaseRealtimeSync(settings)
