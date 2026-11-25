from contextlib import asynccontextmanager

from fastapi import FastAPI

from app.api.v1 import kyc, maps, rides, users
from app.core.config import get_settings
from app.core.database import Base, engine
import app.models  # noqa: F401


@asynccontextmanager
async def _lifespan(_app: FastAPI):
    settings = get_settings()
    if settings.database_url.startswith("sqlite"):
        from sqlalchemy import text

        async with engine.begin() as conn:
            await conn.run_sync(Base.metadata.create_all)
            # Lightweight local dev migration for existing SQLite dev DBs
            cols = [row[1] for row in (await conn.execute(text("PRAGMA table_info(rides)"))).all()]
            if cols and "invite_code" not in cols:
                await conn.execute(text("ALTER TABLE rides ADD COLUMN invite_code VARCHAR(16)"))
                await conn.execute(
                    text("UPDATE rides SET invite_code = UPPER(SUBSTR(REPLACE(id, '-', ''), 1, 8)) WHERE invite_code IS NULL")
                )
    yield


def create_app() -> FastAPI:
    settings = get_settings()
    app = FastAPI(
        title=settings.app_name,
        version="0.1.0",
        docs_url="/docs",
        redoc_url="/redoc",
        lifespan=_lifespan,
    )

    prefix = settings.api_v1_prefix
    app.include_router(users.router, prefix=prefix)
    app.include_router(kyc.router, prefix=prefix)
    app.include_router(maps.router, prefix=prefix)
    app.include_router(rides.router, prefix=prefix)

    @app.get("/health", tags=["health"])
    async def healthcheck() -> dict[str, str | bool]:
        return {
            "status": "ok",
            "kyc_required": settings.require_kyc_verification,
        }

    return app


app = create_app()
