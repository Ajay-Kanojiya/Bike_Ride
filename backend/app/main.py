from contextlib import asynccontextmanager

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse

import app.models  # noqa: F401  (register ORM models)
from app.api.v1 import auth, kyc, maps, rides, users
from app.core.config import get_settings
from app.core.database import engine
from app.core.dev_sqlite import prepare_sqlite_dev_db
from app.core.log_redaction import install_secret_redaction
from app.core.security import is_loopback


@asynccontextmanager
async def _lifespan(_app: FastAPI):
    if get_settings().database_url.startswith("sqlite"):
        await prepare_sqlite_dev_db(engine)
    yield


_DOCS_PATHS = {"/docs", "/redoc", "/openapi.json", "/docs/oauth2-redirect"}


def create_app() -> FastAPI:
    install_secret_redaction()
    settings = get_settings()
    # Interactive API docs are only exposed in development.
    docs_enabled = settings.is_development
    app = FastAPI(
        title=settings.app_name,
        version="0.1.0",
        docs_url="/docs" if docs_enabled else None,
        redoc_url="/redoc" if docs_enabled else None,
        openapi_url="/openapi.json" if docs_enabled else None,
        lifespan=_lifespan,
    )

    prefix = settings.api_v1_prefix
    app.include_router(auth.router, prefix=prefix)
    app.include_router(users.router, prefix=prefix)
    app.include_router(kyc.router, prefix=prefix)
    app.include_router(maps.router, prefix=prefix)
    app.include_router(rides.router, prefix=prefix)

    if docs_enabled:
        # Development docs are for this machine only, not everyone on the same Wi-Fi.
        @app.middleware("http")
        async def local_only_docs(request: Request, call_next):
            if request.url.path in _DOCS_PATHS and not is_loopback(
                request.client.host if request.client else None
            ):
                return JSONResponse(status_code=404, content={"detail": "Not Found"})
            return await call_next(request)

    @app.get("/health", tags=["health"])
    async def healthcheck() -> dict[str, str | bool]:
        return {"status": "ok", "kyc_required": settings.require_kyc_verification}

    return app


app = create_app()
