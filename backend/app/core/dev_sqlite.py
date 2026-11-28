"""Local development on SQLite: create tables and add columns introduced after a dev DB was created.

Production uses PostgreSQL + Alembic migrations; this module is never used there.
"""

from sqlalchemy import text
from sqlalchemy.ext.asyncio import AsyncEngine

from app.core.database import Base

# Columns added after the first dev databases were created: table -> {column: SQLite DDL}.
_ADDED_COLUMNS: dict[str, dict[str, str]] = {
    "users": {
        "marker_icon": "VARCHAR(24) NOT NULL DEFAULT 'MOTORBIKE'",
        "marker_color": "VARCHAR(7) NOT NULL DEFAULT '#1A73E8'",
    },
    "rides": {
        "invite_code": "VARCHAR(16)",
        "visibility": "VARCHAR(16) NOT NULL DEFAULT 'PUBLIC'",
    },
    "ride_participants": {
        "invite_expires_at": "DATETIME",
    },
}


async def prepare_sqlite_dev_db(engine: AsyncEngine) -> None:
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.create_all)
        for table, columns in _ADDED_COLUMNS.items():
            existing = {row[1] for row in (await conn.execute(text(f"PRAGMA table_info({table})"))).all()}
            for name, ddl in columns.items():
                if name not in existing:
                    await conn.execute(text(f"ALTER TABLE {table} ADD COLUMN {name} {ddl}"))
        await conn.execute(
            text(
                "UPDATE rides SET invite_code = UPPER(SUBSTR(REPLACE(id, '-', ''), 1, 8)) "
                "WHERE invite_code IS NULL"
            )
        )
        # Live location moved to Firebase Realtime Database; drop the old table if a dev DB still has it.
        await conn.execute(text("DROP TABLE IF EXISTS ride_live_locations"))
