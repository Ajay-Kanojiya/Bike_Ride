import secrets
import string
import uuid
from datetime import UTC, datetime

from sqlalchemy import (
    Boolean,
    CheckConstraint,
    DateTime,
    Float,
    ForeignKey,
    Index,
    Integer,
    String,
    Text,
    UniqueConstraint,
)
from sqlalchemy import (
    Enum as SAEnum,
)
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.core.database import Base
from app.models.enums import (
    Gender,
    GenderPreference,
    GeoPointType,
    JoinMode,
    ParticipantRole,
    ParticipantStatus,
    RideStatus,
    ScheduleMode,
)


def _utcnow() -> datetime:
    return datetime.now(UTC)


_INVITE_ALPHABET = string.ascii_uppercase + string.digits


def generate_invite_code(length: int = 8) -> str:
    return "".join(secrets.choice(_INVITE_ALPHABET) for _ in range(length))


class Ride(Base):
    __tablename__ = "rides"
    __table_args__ = (
        CheckConstraint("max_riders >= 2", name="ck_rides_max_riders_min"),
        Index("ix_rides_status_scheduled_at", "status", "scheduled_at"),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    host_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False
    )
    invite_code: Mapped[str] = mapped_column(
        String(16), unique=True, index=True, default=generate_invite_code, nullable=False
    )
    title: Mapped[str] = mapped_column(String(160), nullable=False)

    start_place_id: Mapped[str] = mapped_column(String(255), nullable=False)
    start_address: Mapped[str] = mapped_column(String(512), nullable=False)
    start_state_code: Mapped[str | None] = mapped_column(String(64), index=True, nullable=True)
    start_lat: Mapped[float] = mapped_column(Float, nullable=False)
    start_lng: Mapped[float] = mapped_column(Float, nullable=False)
    start_location: Mapped[str] = mapped_column(GeoPointType(), nullable=False)

    dest_place_id: Mapped[str] = mapped_column(String(255), nullable=False)
    dest_address: Mapped[str] = mapped_column(String(512), nullable=False)
    dest_state_code: Mapped[str | None] = mapped_column(String(64), index=True, nullable=True)
    dest_lat: Mapped[float] = mapped_column(Float, nullable=False)
    dest_lng: Mapped[float] = mapped_column(Float, nullable=False)
    dest_location: Mapped[str] = mapped_column(GeoPointType(), nullable=False)

    encoded_polyline: Mapped[str] = mapped_column(Text, default="", nullable=False)
    distance_meters: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    google_duration_sec: Mapped[int] = mapped_column(Integer, nullable=False)
    estimated_duration_sec: Mapped[int] = mapped_column(Integer, nullable=False)
    is_custom_duration: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)

    schedule_mode: Mapped[ScheduleMode] = mapped_column(
        SAEnum(ScheduleMode, name="schedule_mode_enum"),
        default=ScheduleMode.FIXED,
        nullable=False,
    )
    scheduled_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True, nullable=False)
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True, nullable=False)

    max_riders: Mapped[int] = mapped_column(Integer, nullable=False)
    gender_preference: Mapped[GenderPreference] = mapped_column(
        SAEnum(GenderPreference, name="gender_preference_enum"),
        default=GenderPreference.ANY,
        nullable=False,
    )
    join_mode: Mapped[JoinMode] = mapped_column(
        SAEnum(JoinMode, name="join_mode_enum"),
        default=JoinMode.INSTANT,
        nullable=False,
    )
    status: Mapped[RideStatus] = mapped_column(
        SAEnum(RideStatus, name="ride_status_enum"),
        default=RideStatus.SCHEDULED,
        nullable=False,
    )

    # Intentional denormalization: updated inside SELECT...FOR UPDATE transactions
    # so feed discovery avoids GROUP BY joins across participants on every query.
    approved_male_count: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    approved_female_count: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    approved_non_binary_count: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    approved_other_count: Mapped[int] = mapped_column(Integer, default=0, nullable=False)

    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=_utcnow, nullable=False)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=_utcnow, onupdate=_utcnow, nullable=False
    )

    boarding_points: Mapped[list["RideBoardingPoint"]] = relationship(
        back_populates="ride",
        cascade="all, delete-orphan",
        order_by="RideBoardingPoint.sequence_order.asc()",
    )
    participants: Mapped[list["RideParticipant"]] = relationship(
        back_populates="ride", cascade="all, delete-orphan"
    )

    @property
    def approved_total_count(self) -> int:
        return (
            (self.approved_male_count or 0)
            + (self.approved_female_count or 0)
            + (self.approved_non_binary_count or 0)
            + (self.approved_other_count or 0)
        )

    def adjust_gender_count(self, gender: Gender, delta: int) -> None:
        match gender:
            case Gender.MALE:
                self.approved_male_count = max(0, (self.approved_male_count or 0) + delta)
            case Gender.FEMALE:
                self.approved_female_count = max(0, (self.approved_female_count or 0) + delta)
            case Gender.NON_BINARY:
                self.approved_non_binary_count = max(0, (self.approved_non_binary_count or 0) + delta)
            case Gender.OTHER:
                self.approved_other_count = max(0, (self.approved_other_count or 0) + delta)


class RideBoardingPoint(Base):
    __tablename__ = "ride_boarding_points"
    __table_args__ = (
        CheckConstraint(
            "route_progress_ratio >= 0.0 AND route_progress_ratio <= 0.60",
            name="ck_boarding_point_max_60_percent",
        ),
    )

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    ride_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("rides.id", ondelete="CASCADE"), index=True, nullable=False
    )
    sequence_order: Mapped[int] = mapped_column(Integer, nullable=False)
    place_id: Mapped[str] = mapped_column(String(255), nullable=False)
    address: Mapped[str] = mapped_column(String(512), nullable=False)
    lat: Mapped[float] = mapped_column(Float, nullable=False)
    lng: Mapped[float] = mapped_column(Float, nullable=False)
    location: Mapped[str] = mapped_column(GeoPointType(), nullable=False)
    route_progress_ratio: Mapped[float] = mapped_column(Float, nullable=False)

    ride: Mapped["Ride"] = relationship(back_populates="boarding_points")


class RideParticipant(Base):
    __tablename__ = "ride_participants"
    __table_args__ = (UniqueConstraint("ride_id", "user_id", name="uq_ride_participant_user"),)

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    ride_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("rides.id", ondelete="CASCADE"), index=True, nullable=False
    )
    user_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False
    )
    boarding_point_id: Mapped[uuid.UUID | None] = mapped_column(
        UUID(as_uuid=True), ForeignKey("ride_boarding_points.id", ondelete="SET NULL"), nullable=True
    )
    role: Mapped[ParticipantRole] = mapped_column(
        SAEnum(ParticipantRole, name="participant_role_enum"),
        default=ParticipantRole.RIDER,
        nullable=False,
    )
    status: Mapped[ParticipantStatus] = mapped_column(
        SAEnum(ParticipantStatus, name="participant_status_enum"),
        nullable=False,
    )
    gender_snapshot: Mapped[Gender] = mapped_column(SAEnum(Gender, name="gender_enum"), nullable=False)
    joined_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=_utcnow, nullable=False)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=_utcnow, onupdate=_utcnow, nullable=False
    )

    ride: Mapped["Ride"] = relationship(back_populates="participants")


class RideFavorite(Base):
    __tablename__ = "ride_favorites"
    __table_args__ = (UniqueConstraint("user_id", "ride_id", name="uq_user_favorite_ride"),)

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    user_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False
    )
    ride_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("rides.id", ondelete="CASCADE"), index=True, nullable=False
    )
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=_utcnow, nullable=False)


class Notification(Base):
    __tablename__ = "notifications"

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    recipient_user_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False
    )
    ride_id: Mapped[uuid.UUID | None] = mapped_column(
        UUID(as_uuid=True), ForeignKey("rides.id", ondelete="CASCADE"), nullable=True
    )
    event_type: Mapped[str] = mapped_column(String(48), nullable=False)
    title: Mapped[str] = mapped_column(String(160), nullable=False)
    body: Mapped[str] = mapped_column(Text, nullable=False)
    is_read: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=_utcnow, nullable=False)


class RideLiveLocation(Base):
    """Latest live GPS coordinate for each approved rider in a hosted ride."""

    __tablename__ = "ride_live_locations"
    __table_args__ = (UniqueConstraint("ride_id", "user_id", name="uq_ride_live_loc_user"),)

    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    ride_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("rides.id", ondelete="CASCADE"), index=True, nullable=False
    )
    user_id: Mapped[uuid.UUID] = mapped_column(
        UUID(as_uuid=True), ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False
    )
    lat: Mapped[float] = mapped_column(Float, nullable=False)
    lng: Mapped[float] = mapped_column(Float, nullable=False)
    heading: Mapped[float | None] = mapped_column(Float, nullable=True)
    speed_mps: Mapped[float | None] = mapped_column(Float, nullable=True)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=_utcnow, onupdate=_utcnow, nullable=False
    )
