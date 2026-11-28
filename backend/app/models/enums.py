"""Domain enumerations and shared spatial helpers for BikeRide backend."""

import math
from enum import StrEnum

from geoalchemy2 import Geography
from sqlalchemy import Text, TypeDecorator


class Gender(StrEnum):
    MALE = "MALE"
    FEMALE = "FEMALE"
    NON_BINARY = "NON_BINARY"
    OTHER = "OTHER"


class GenderPreference(StrEnum):
    ANY = "ANY"
    MALE_ONLY = "MALE_ONLY"
    FEMALE_ONLY = "FEMALE_ONLY"
    NON_BINARY_ONLY = "NON_BINARY_ONLY"

    def allows(self, gender: Gender) -> bool:
        return match_gender_preference(self, gender)


def match_gender_preference(preference: GenderPreference, gender: Gender) -> bool:
    match preference:
        case GenderPreference.ANY:
            return True
        case GenderPreference.MALE_ONLY:
            return gender == Gender.MALE
        case GenderPreference.FEMALE_ONLY:
            return gender == Gender.FEMALE
        case GenderPreference.NON_BINARY_ONLY:
            return gender == Gender.NON_BINARY


class KycStatus(StrEnum):
    UNVERIFIED = "UNVERIFIED"
    PENDING = "PENDING"
    VERIFIED = "VERIFIED"


class JoinMode(StrEnum):
    INSTANT = "INSTANT"
    REQUEST_REQUIRED = "REQUEST_REQUIRED"


class RideStatus(StrEnum):
    SCHEDULED = "SCHEDULED"
    IN_PROGRESS = "IN_PROGRESS"  # Prepared for MVP Part 2 (Active Ride)
    COMPLETED = "COMPLETED"
    CANCELLED = "CANCELLED"


class ParticipantRole(StrEnum):
    HOST = "HOST"
    RIDER = "RIDER"


class ParticipantStatus(StrEnum):
    APPROVED = "APPROVED"
    PENDING = "PENDING"
    DECLINED = "DECLINED"
    CANCELLED = "CANCELLED"
    INVITED = "INVITED"  # Host invited this rider; the spot is reserved until accepted or expired


class ScheduleMode(StrEnum):
    FIXED = "FIXED"
    POLL = "POLL"  # Post-MVP multi-date voting discriminator


class RideScopeFilter(StrEnum):
    ALL = "ALL"
    IN_STATE = "IN_STATE"
    OUT_OF_STATE = "OUT_OF_STATE"


class GeoPointType(TypeDecorator):
    """Stores PostGIS Geography(POINT, 4326) on PostgreSQL and WKT TEXT on SQLite tests."""

    impl = Text
    cache_ok = True

    def load_dialect_impl(self, dialect):
        if dialect.name == "postgresql":
            return dialect.type_descriptor(Geography(geometry_type="POINT", srid=4326))
        return dialect.type_descriptor(Text())


def point_wkt(lat: float, lng: float) -> str:
    return f"SRID=4326;POINT({lng} {lat})"


def haversine_km(lat1: float, lng1: float, lat2: float, lng2: float) -> float:
    """Great-circle distance in kilometers (used for route progress fallback & SQLite test parity)."""
    earth_radius_km = 6371.0088
    phi1, phi2 = math.radians(lat1), math.radians(lat2)
    d_phi = math.radians(lat2 - lat1)
    d_lambda = math.radians(lng2 - lng1)
    a = math.sin(d_phi / 2) ** 2 + math.cos(phi1) * math.cos(phi2) * math.sin(d_lambda / 2) ** 2
    return 2 * earth_radius_km * math.atan2(math.sqrt(a), math.sqrt(1 - a))


class MarkerIcon(StrEnum):
    """Live-map marker style chosen by each rider (visible to the whole group)."""

    MOTORBIKE = "MOTORBIKE"
    SCOOTER = "SCOOTER"
    SPORTS_BIKE = "SPORTS_BIKE"
    HELMET = "HELMET"
    INITIALS = "INITIALS"


class RideVisibility(StrEnum):
    PUBLIC = "PUBLIC"  # Discoverable in nearby search; anyone eligible can join/request
    PRIVATE = "PRIVATE"  # Hidden from discovery; join only via the host's invite QR/code
