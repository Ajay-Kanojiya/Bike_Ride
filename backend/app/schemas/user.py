import uuid
from datetime import datetime

from pydantic import BaseModel, ConfigDict, Field

from app.models.enums import Gender, KycStatus, MarkerIcon


class BikeCreateRequest(BaseModel):
    make: str = Field(min_length=1, max_length=80)
    model: str = Field(min_length=1, max_length=80)
    year: int | None = Field(default=None, ge=1950, le=2035)
    engine_cc: int | None = Field(default=None, ge=50, le=3000)
    registration_plate: str | None = Field(default=None, max_length=32)
    is_primary: bool = False


class BikeResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: uuid.UUID
    make: str
    model: str
    year: int | None
    engine_cc: int | None
    registration_plate: str | None
    is_primary: bool


class UserProfileUpsertRequest(BaseModel):
    phone_number: str = Field(min_length=7, max_length=32)
    email: str | None = Field(default=None, max_length=255)
    full_name: str = Field(min_length=2, max_length=120)
    age: int = Field(ge=18, le=100)
    gender: Gender


class MapPreferencesRequest(BaseModel):
    marker_icon: MarkerIcon
    marker_color: str = Field(pattern="^#[0-9A-Fa-f]{6}$")


class DeviceTokenRequest(BaseModel):
    fcm_token: str = Field(min_length=10, max_length=512)
    platform: str = Field(pattern="^(ANDROID|IOS)$")


class UserProfileResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: uuid.UUID
    firebase_uid: str
    phone_number: str | None
    email: str | None
    full_name: str | None
    age: int | None
    gender: Gender | None
    kyc_status: KycStatus
    kyc_required: bool
    is_profile_complete: bool
    bikes: list[BikeResponse]
    marker_icon: MarkerIcon = MarkerIcon.MOTORBIKE
    marker_color: str = "#1A73E8"


class KycSubmissionRequest(BaseModel):
    document_type: str = Field(min_length=2, max_length=48)
    document_reference: str = Field(min_length=4, max_length=256)


class KycStatusResponse(BaseModel):
    kyc_status: KycStatus
    kyc_required: bool
    is_eligible_to_ride: bool


class NotificationResponse(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: uuid.UUID
    ride_id: uuid.UUID | None
    event_type: str
    title: str
    body: str
    is_read: bool
    created_at: datetime


class RiderContactResponse(BaseModel):
    """Minimal public info for inviting a rider (no phone/email exposed)."""

    id: uuid.UUID
    full_name: str
    marker_icon: MarkerIcon
    marker_color: str
