"""Ride invite codes, public/private visibility, host invitations and rider map markers.

Revision ID: 0002_invites_visibility_markers
Revises: 0001_initial_postgis_schema
Create Date: 2026-11-28
"""

import sqlalchemy as sa

from alembic import op

revision = "0002_invites_visibility_markers"
down_revision = "0001_initial_postgis_schema"
branch_labels = None
depends_on = None


def upgrade() -> None:
    # Rider map marker shown to the group on the live map.
    op.add_column("users", sa.Column("marker_icon", sa.String(24), nullable=False, server_default="MOTORBIKE"))
    op.add_column("users", sa.Column("marker_color", sa.String(7), nullable=False, server_default="#1A73E8"))

    # Shareable QR / invite code per ride (backfilled for existing rides).
    op.add_column("rides", sa.Column("invite_code", sa.String(16), nullable=True))
    op.execute("UPDATE rides SET invite_code = UPPER(SUBSTRING(REPLACE(id::text, '-', '') FROM 1 FOR 8))")
    op.alter_column("rides", "invite_code", nullable=False)
    op.create_index("ix_rides_invite_code", "rides", ["invite_code"], unique=True)

    # PUBLIC rides are discoverable; PRIVATE rides are invite-only.
    op.add_column("rides", sa.Column("visibility", sa.String(16), nullable=False, server_default="PUBLIC"))

    # Host invitations reserve a seat until accepted, declined or expired.
    op.execute("ALTER TYPE participant_status_enum ADD VALUE IF NOT EXISTS 'INVITED'")
    op.add_column("ride_participants", sa.Column("invite_expires_at", sa.DateTime(timezone=True), nullable=True))


def downgrade() -> None:
    # PostgreSQL cannot drop enum values; 'INVITED' remains in participant_status_enum.
    op.drop_column("ride_participants", "invite_expires_at")
    op.drop_column("rides", "visibility")
    op.drop_index("ix_rides_invite_code", table_name="rides")
    op.drop_column("rides", "invite_code")
    op.drop_column("users", "marker_color")
    op.drop_column("users", "marker_icon")
