"""Initial PostGIS schema for BikeRide MVP Part 1.

Revision ID: 0001_initial_postgis_schema
Revises:
Create Date: 2026-11-25
"""

import geoalchemy2
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

from alembic import op

revision = "0001_initial_postgis_schema"
down_revision = None
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.execute("CREATE EXTENSION IF NOT EXISTS postgis")

    gender_enum = postgresql.ENUM(
        "MALE", "FEMALE", "NON_BINARY", "OTHER", name="gender_enum", create_type=True
    )
    gender_pref_enum = postgresql.ENUM(
        "ANY",
        "MALE_ONLY",
        "FEMALE_ONLY",
        "NON_BINARY_ONLY",
        name="gender_preference_enum",
        create_type=True,
    )
    kyc_status_enum = postgresql.ENUM(
        "UNVERIFIED", "PENDING", "VERIFIED", name="kyc_status_enum", create_type=True
    )
    join_mode_enum = postgresql.ENUM(
        "INSTANT", "REQUEST_REQUIRED", name="join_mode_enum", create_type=True
    )
    ride_status_enum = postgresql.ENUM(
        "SCHEDULED", "IN_PROGRESS", "COMPLETED", "CANCELLED", name="ride_status_enum", create_type=True
    )
    participant_role_enum = postgresql.ENUM(
        "HOST", "RIDER", name="participant_role_enum", create_type=True
    )
    participant_status_enum = postgresql.ENUM(
        "APPROVED", "PENDING", "DECLINED", "CANCELLED", name="participant_status_enum", create_type=True
    )
    schedule_mode_enum = postgresql.ENUM(
        "FIXED", "POLL", name="schedule_mode_enum", create_type=True
    )

    op.create_table(
        "users",
        sa.Column("id", postgresql.UUID(as_uuid=True), primary_key=True),
        sa.Column("firebase_uid", sa.String(128), nullable=False, unique=True),
        sa.Column("phone_number", sa.String(32), nullable=True, unique=True),
        sa.Column("email", sa.String(255), nullable=True, unique=True),
        sa.Column("full_name", sa.String(120), nullable=True),
        sa.Column("age", sa.Integer(), nullable=True),
        sa.Column("gender", gender_enum, nullable=True),
        sa.Column("kyc_status", kyc_status_enum, nullable=False, server_default="UNVERIFIED"),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False),
    )
    op.create_index("ix_users_firebase_uid", "users", ["firebase_uid"])

    op.create_table(
        "user_bikes",
        sa.Column("id", postgresql.UUID(as_uuid=True), primary_key=True),
        sa.Column(
            "user_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("users.id", ondelete="CASCADE"),
            nullable=False,
        ),
        sa.Column("make", sa.String(80), nullable=False),
        sa.Column("model", sa.String(80), nullable=False),
        sa.Column("year", sa.Integer(), nullable=True),
        sa.Column("engine_cc", sa.Integer(), nullable=True),
        sa.Column("registration_plate", sa.String(32), nullable=True),
        sa.Column("is_primary", sa.Boolean(), nullable=False, server_default=sa.false()),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
    )
    op.create_index("ix_user_bikes_user_id", "user_bikes", ["user_id"])

    op.create_table(
        "device_tokens",
        sa.Column("id", postgresql.UUID(as_uuid=True), primary_key=True),
        sa.Column(
            "user_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("users.id", ondelete="CASCADE"),
            nullable=False,
        ),
        sa.Column("fcm_token", sa.String(512), nullable=False),
        sa.Column("platform", sa.String(16), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False),
        sa.UniqueConstraint("user_id", "fcm_token", name="uq_user_fcm_token"),
    )

    op.create_table(
        "kyc_submissions",
        sa.Column("id", postgresql.UUID(as_uuid=True), primary_key=True),
        sa.Column(
            "user_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("users.id", ondelete="CASCADE"),
            nullable=False,
        ),
        sa.Column("document_type", sa.String(48), nullable=False),
        sa.Column("document_reference", sa.String(256), nullable=False),
        sa.Column("status", kyc_status_enum, nullable=False, server_default="PENDING"),
        sa.Column("submitted_at", sa.DateTime(timezone=True), nullable=False),
    )

    op.create_table(
        "rides",
        sa.Column("id", postgresql.UUID(as_uuid=True), primary_key=True),
        sa.Column(
            "host_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("users.id", ondelete="CASCADE"),
            nullable=False,
        ),
        sa.Column("title", sa.String(160), nullable=False),
        sa.Column("start_place_id", sa.String(255), nullable=False),
        sa.Column("start_address", sa.String(512), nullable=False),
        sa.Column("start_state_code", sa.String(64), nullable=True),
        sa.Column("start_lat", sa.Float(), nullable=False),
        sa.Column("start_lng", sa.Float(), nullable=False),
        sa.Column(
            "start_location",
            geoalchemy2.Geography(geometry_type="POINT", srid=4326),
            nullable=False,
        ),
        sa.Column("dest_place_id", sa.String(255), nullable=False),
        sa.Column("dest_address", sa.String(512), nullable=False),
        sa.Column("dest_state_code", sa.String(64), nullable=True),
        sa.Column("dest_lat", sa.Float(), nullable=False),
        sa.Column("dest_lng", sa.Float(), nullable=False),
        sa.Column(
            "dest_location",
            geoalchemy2.Geography(geometry_type="POINT", srid=4326),
            nullable=False,
        ),
        sa.Column("encoded_polyline", sa.Text(), nullable=False, server_default=""),
        sa.Column("distance_meters", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("google_duration_sec", sa.Integer(), nullable=False),
        sa.Column("estimated_duration_sec", sa.Integer(), nullable=False),
        sa.Column("is_custom_duration", sa.Boolean(), nullable=False, server_default=sa.false()),
        sa.Column("schedule_mode", schedule_mode_enum, nullable=False, server_default="FIXED"),
        sa.Column("scheduled_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("expires_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("max_riders", sa.Integer(), nullable=False),
        sa.Column("gender_preference", gender_pref_enum, nullable=False, server_default="ANY"),
        sa.Column("join_mode", join_mode_enum, nullable=False, server_default="INSTANT"),
        sa.Column("status", ride_status_enum, nullable=False, server_default="SCHEDULED"),
        sa.Column("approved_male_count", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("approved_female_count", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("approved_non_binary_count", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("approved_other_count", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False),
        sa.CheckConstraint("max_riders >= 2", name="ck_rides_max_riders_min"),
    )
    op.create_index("ix_rides_status_scheduled_at", "rides", ["status", "scheduled_at"])
    op.create_index("ix_rides_expires_at", "rides", ["expires_at"])
    op.create_index(
        "ix_rides_start_location_gist", "rides", ["start_location"], postgresql_using="gist"
    )

    op.create_table(
        "ride_boarding_points",
        sa.Column("id", postgresql.UUID(as_uuid=True), primary_key=True),
        sa.Column(
            "ride_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("rides.id", ondelete="CASCADE"),
            nullable=False,
        ),
        sa.Column("sequence_order", sa.Integer(), nullable=False),
        sa.Column("place_id", sa.String(255), nullable=False),
        sa.Column("address", sa.String(512), nullable=False),
        sa.Column("lat", sa.Float(), nullable=False),
        sa.Column("lng", sa.Float(), nullable=False),
        sa.Column(
            "location",
            geoalchemy2.Geography(geometry_type="POINT", srid=4326),
            nullable=False,
        ),
        sa.Column("route_progress_ratio", sa.Float(), nullable=False),
        sa.CheckConstraint(
            "route_progress_ratio >= 0.0 AND route_progress_ratio <= 0.60",
            name="ck_boarding_point_max_60_percent",
        ),
    )
    op.create_index("ix_ride_boarding_points_ride_id", "ride_boarding_points", ["ride_id"])
    op.create_index(
        "ix_boarding_points_location_gist",
        "ride_boarding_points",
        ["location"],
        postgresql_using="gist",
    )

    op.create_table(
        "ride_participants",
        sa.Column("id", postgresql.UUID(as_uuid=True), primary_key=True),
        sa.Column(
            "ride_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("rides.id", ondelete="CASCADE"),
            nullable=False,
        ),
        sa.Column(
            "user_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("users.id", ondelete="CASCADE"),
            nullable=False,
        ),
        sa.Column(
            "boarding_point_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("ride_boarding_points.id", ondelete="SET NULL"),
            nullable=True,
        ),
        sa.Column("role", participant_role_enum, nullable=False, server_default="RIDER"),
        sa.Column("status", participant_status_enum, nullable=False),
        sa.Column("gender_snapshot", gender_enum, nullable=False),
        sa.Column("joined_at", sa.DateTime(timezone=True), nullable=False),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False),
        sa.UniqueConstraint("ride_id", "user_id", name="uq_ride_participant_user"),
    )

    op.create_table(
        "ride_favorites",
        sa.Column("id", postgresql.UUID(as_uuid=True), primary_key=True),
        sa.Column(
            "user_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("users.id", ondelete="CASCADE"),
            nullable=False,
        ),
        sa.Column(
            "ride_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("rides.id", ondelete="CASCADE"),
            nullable=False,
        ),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
        sa.UniqueConstraint("user_id", "ride_id", name="uq_user_favorite_ride"),
    )

    op.create_table(
        "notifications",
        sa.Column("id", postgresql.UUID(as_uuid=True), primary_key=True),
        sa.Column(
            "recipient_user_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("users.id", ondelete="CASCADE"),
            nullable=False,
        ),
        sa.Column(
            "ride_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("rides.id", ondelete="CASCADE"),
            nullable=True,
        ),
        sa.Column("event_type", sa.String(48), nullable=False),
        sa.Column("title", sa.String(160), nullable=False),
        sa.Column("body", sa.Text(), nullable=False),
        sa.Column("is_read", sa.Boolean(), nullable=False, server_default=sa.false()),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False),
    )
    op.create_index("ix_notifications_recipient", "notifications", ["recipient_user_id"])


def downgrade() -> None:
    op.drop_table("notifications")
    op.drop_table("ride_favorites")
    op.drop_table("ride_participants")
    op.drop_table("ride_boarding_points")
    op.drop_table("rides")
    op.drop_table("kyc_submissions")
    op.drop_table("device_tokens")
    op.drop_table("user_bikes")
    op.drop_table("users")
