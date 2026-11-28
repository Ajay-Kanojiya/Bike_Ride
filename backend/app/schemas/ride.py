import uuid
from datetime import datetime

from pydantic import BaseModel, ConfigDict, Field

from app.models.enums import (
    Gender,
    GenderPreference,
    JoinMode,
    ParticipantRole,
    ParticipantStatus,
    RideStatus,
    RideVisibility,
    ScheduleMode,
)


class GeoPointSchema(BaseModel):
    lat: float = Field(ge=-90.0, le=90.0)
    lng: float = Field(ge=-180.0, le=180.0)


class PlaceInputSchema(BaseModel):
    place_id: str = Field(min_length=1, max_length=255)
    address: str = Field(min_length=1, max_length=512)
    lat: float = Field(ge=-90.0, le=90.0)
    lng: float = Field(ge=-180.0, le=180.0)
    state_code: str | None = Field(default=None, max_length=64)
    country: str | None = Field(default=None, max_length=64)


class BoardingPointResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: uuid.UUID
    sequence_order: int
    place_id: str
    address: str
    lat: float
    lng: float
    route_progress_ratio: float


class GenderBreakdownSchema(BaseModel):
    male: int
    female: int
    non_binary: int
    other: int

    @property
    def total(self) -> int:
        return self.male + self.female + self.non_binary + self.other


class CreateRideRequest(BaseModel):
    title: str = Field(min_length=3, max_length=160)
    start: PlaceInputSchema
    destination: PlaceInputSchema
    boarding_points: list[PlaceInputSchema] = Field(default_factory=list, max_length=8)
    scheduled_at: datetime
    schedule_mode: ScheduleMode = ScheduleMode.FIXED
    max_riders: int = Field(ge=2, le=100)
    gender_preference: GenderPreference
    join_mode: JoinMode = JoinMode.INSTANT
    visibility: RideVisibility = RideVisibility.PUBLIC
    invite_user_ids: list[uuid.UUID] = Field(default_factory=list, max_length=50)
    custom_estimated_duration_sec: int | None = Field(default=None, ge=300, le=604800)


class RideNowRequest(BaseModel):
    """On-the-spot trip: starts immediately from the host's location; riders join by QR/code only."""

    start: PlaceInputSchema
    destination: PlaceInputSchema
    title: str | None = Field(default=None, min_length=3, max_length=160)
    max_riders: int = Field(default=10, ge=2, le=100)


class InviteRidersRequest(BaseModel):
    user_ids: list[uuid.UUID] = Field(min_length=1, max_length=50)


class JoinRideRequest(BaseModel):
    boarding_point_id: uuid.UUID | None = None


class JoinByInviteRequest(BaseModel):
    invite_code: str = Field(min_length=4, max_length=64)
    boarding_point_id: uuid.UUID | None = None


class LiveSessionResponse(BaseModel):
    """Where the app reads/writes live location in Firebase Realtime Database for this ride."""

    database_url: str
    ride_key: str
    members_path: str
    riders_path: str
    my_uid: str
    my_rider_key: str


class RideParticipantResponse(BaseModel):
    user_id: uuid.UUID
    full_name: str
    gender: Gender
    role: ParticipantRole
    status: ParticipantStatus
    boarding_point_id: uuid.UUID | None


class RideSummaryResponse(BaseModel):
    id: uuid.UUID
    host_id: uuid.UUID
    host_name: str
    # Empty unless the viewer is the host or an approved member (prevents bypassing approval/privacy).
    invite_code: str
    visibility: RideVisibility = RideVisibility.PUBLIC
    title: str
    start_address: str
    start_lat: float
    start_lng: float
    dest_address: str
    dest_lat: float
    dest_lng: float
    start_state_code: str | None
    dest_state_code: str | None
    encoded_polyline: str
    distance_meters: int
    google_duration_sec: int
    estimated_duration_sec: int
    is_custom_duration: bool
    scheduled_at: datetime
    expires_at: datetime
    max_riders: int
    current_riders_count: int
    gender_breakdown: GenderBreakdownSchema
    gender_preference: GenderPreference
    join_mode: JoinMode
    status: RideStatus
    boarding_points: list[BoardingPointResponse]
    viewer_participation_status: ParticipantStatus | None = None
    is_viewer_host: bool = False
    is_favorited: bool = False


class RideDetailResponse(RideSummaryResponse):
    participants: list[RideParticipantResponse]


class FavoriteToggleResponse(BaseModel):
    ride_id: uuid.UUID
    is_favorited: bool
