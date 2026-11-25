import uuid
from datetime import UTC, datetime

from sqlalchemy import and_, delete, exists, func, or_, select
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy.orm import selectinload

from app.models.enums import RideStatus, haversine_km
from app.models.ride import Ride, RideBoardingPoint, RideFavorite


class RideRepository:
    """Data-access layer for geospatial PostGIS ride queries and auto-expiring favorites."""

    def __init__(self, session: AsyncSession) -> None:
        self._session = session

    @property
    def _is_postgres(self) -> bool:
        bind = self._session.get_bind()
        return bind is not None and bind.dialect.name == "postgresql"

    async def find_nearby_rides(
        self,
        lat: float,
        lng: float,
        radius_km: float,
        start_time_utc: datetime,
        end_time_utc: datetime,
        max_boarding_progress_ratio: float,
        limit: int = 50,
    ) -> list[Ride]:
        """Find scheduled rides within `radius_km` of either start OR an eligible boarding point (<=60%)."""
        now_utc = datetime.now(UTC)
        base_filters = [
            Ride.status == RideStatus.SCHEDULED,
            Ride.expires_at > now_utc,
            Ride.scheduled_at >= start_time_utc,
            Ride.scheduled_at <= end_time_utc,
        ]

        if self._is_postgres:
            radius_meters = radius_km * 1000.0
            search_geog = func.ST_SetSRID(func.ST_MakePoint(lng, lat), 4326)
            eligible_bp_within_radius = exists(
                select(RideBoardingPoint.id).where(
                    and_(
                        RideBoardingPoint.ride_id == Ride.id,
                        RideBoardingPoint.route_progress_ratio <= max_boarding_progress_ratio,
                        func.ST_DWithin(RideBoardingPoint.location, search_geog, radius_meters),
                    )
                )
            )
            stmt = (
                select(Ride)
                .options(selectinload(Ride.boarding_points), selectinload(Ride.participants))
                .where(
                    *base_filters,
                    or_(
                        func.ST_DWithin(Ride.start_location, search_geog, radius_meters),
                        eligible_bp_within_radius,
                    ),
                )
                .order_by(Ride.scheduled_at.asc())
                .limit(limit)
            )
            result = await self._session.scalars(stmt)
            return list(result.unique())

        # SQLite fallback for isolated unit/integration tests without a PostGIS container
        stmt = (
            select(Ride)
            .options(selectinload(Ride.boarding_points), selectinload(Ride.participants))
            .where(*base_filters)
            .order_by(Ride.scheduled_at.asc())
        )
        candidates = list((await self._session.scalars(stmt)).unique())
        matched: list[Ride] = []
        for ride in candidates:
            start_dist = haversine_km(lat, lng, ride.start_lat, ride.start_lng)
            if start_dist <= radius_km:
                matched.append(ride)
                continue
            bp_match = any(
                bp.route_progress_ratio <= max_boarding_progress_ratio
                and haversine_km(lat, lng, bp.lat, bp.lng) <= radius_km
                for bp in ride.boarding_points
            )
            if bp_match:
                matched.append(ride)
        return matched[:limit]

    async def get_ride_for_update(self, ride_id: uuid.UUID) -> Ride | None:
        stmt = (
            select(Ride)
            .options(selectinload(Ride.boarding_points), selectinload(Ride.participants))
            .where(Ride.id == ride_id)
        )
        if self._is_postgres:
            stmt = stmt.with_for_update()
        result = await self._session.scalars(stmt)
        return result.unique().first()

    async def get_ride_detail(self, ride_id: uuid.UUID) -> Ride | None:
        stmt = (
            select(Ride)
            .options(selectinload(Ride.boarding_points), selectinload(Ride.participants))
            .where(Ride.id == ride_id)
        )
        result = await self._session.scalars(stmt)
        return result.unique().first()

    async def prune_expired_favorites(self, user_id: uuid.UUID) -> int:
        """Delete favorite rows whose rides have expired or are no longer scheduled."""
        now_utc = datetime.now(UTC)
        expired_ride_ids = select(Ride.id).where(
            or_(Ride.expires_at <= now_utc, Ride.status != RideStatus.SCHEDULED)
        )
        stmt = delete(RideFavorite).where(
            and_(
                RideFavorite.user_id == user_id,
                RideFavorite.ride_id.in_(expired_ride_ids),
            )
        )
        result = await self._session.execute(stmt)
        return result.rowcount or 0

    async def get_active_favorite_rides(self, user_id: uuid.UUID) -> list[Ride]:
        await self.prune_expired_favorites(user_id)
        now_utc = datetime.now(UTC)
        stmt = (
            select(Ride)
            .join(RideFavorite, RideFavorite.ride_id == Ride.id)
            .options(selectinload(Ride.boarding_points), selectinload(Ride.participants))
            .where(
                RideFavorite.user_id == user_id,
                Ride.expires_at > now_utc,
                Ride.status == RideStatus.SCHEDULED,
            )
            .order_by(Ride.scheduled_at.asc())
        )
        result = await self._session.scalars(stmt)
        return list(result.unique())

    async def get_user_favorite_ride_ids(self, user_id: uuid.UUID) -> set[uuid.UUID]:
        now_utc = datetime.now(UTC)
        stmt = (
            select(RideFavorite.ride_id)
            .join(Ride, Ride.id == RideFavorite.ride_id)
            .where(
                RideFavorite.user_id == user_id,
                Ride.expires_at > now_utc,
                Ride.status == RideStatus.SCHEDULED,
            )
        )
        return set(await self._session.scalars(stmt))
