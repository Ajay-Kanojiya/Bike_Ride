from collections.abc import AsyncGenerator

import pytest
from httpx import ASGITransport, AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession

from app.api.deps import get_realtime_sync
from app.core.config import Settings, get_settings
from app.core.database import Base, create_engine_and_sessionmaker, get_db_session
from app.main import create_app
from app.services.realtime_sync import LiveMember, LiveRideRef


class FakeRealtimeSync:
    """In-memory stand-in for Firebase Realtime Database membership sync (keyed by ride uuid)."""

    def __init__(self) -> None:
        self.members: dict[str, dict[str, LiveMember]] = {}
        self.refs: dict[str, LiveRideRef] = {}
        self.cleared: list[str] = []

    async def set_members(self, ride: LiveRideRef, members: list[LiveMember]) -> None:
        self.refs[str(ride.ride_id)] = ride
        self.members[str(ride.ride_id)] = {m.firebase_uid: m for m in members}

    async def remove_member(self, ride: LiveRideRef, firebase_uid: str) -> None:
        self.members.get(str(ride.ride_id), {}).pop(firebase_uid, None)

    async def clear_ride(self, ride: LiveRideRef) -> None:
        self.members.pop(str(ride.ride_id), None)
        self.cleared.append(str(ride.ride_id))


@pytest.fixture
async def test_session_factory():
    engine, factory = create_engine_and_sessionmaker("sqlite+aiosqlite:///:memory:")
    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.create_all)
    yield factory
    await engine.dispose()


@pytest.fixture
def test_settings() -> Settings:
    return Settings(
        app_env="development",
        database_url="sqlite+aiosqlite:///:memory:",
        dev_auth_bypass=True,
        require_kyc_verification=False,
        google_maps_api_key="",
        firebase_credentials_path="",
    )


@pytest.fixture
def realtime() -> FakeRealtimeSync:
    return FakeRealtimeSync()


@pytest.fixture
async def client(
    test_session_factory, test_settings: Settings, realtime: FakeRealtimeSync
) -> AsyncGenerator[AsyncClient, None]:
    app = create_app()

    async def override_db() -> AsyncGenerator[AsyncSession, None]:
        async with test_session_factory() as session:
            yield session

    app.dependency_overrides[get_db_session] = override_db
    app.dependency_overrides[get_settings] = lambda: test_settings
    app.dependency_overrides[get_realtime_sync] = lambda: realtime

    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        yield ac
