import uuid
from datetime import UTC, datetime, timedelta

from fastapi import HTTPException, status
from sqlalchemy import and_, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import Settings
from app.models.enums import (
    JoinMode,
    ParticipantRole,
    ParticipantStatus,
    RideStatus,
    point_wkt,
)
from app.models.ride import Ride, RideBoardingPoint, RideFavorite, RideLiveLocation, RideParticipant
from app.models.user import User
from app.repositories.ride_repo import RideRepository
from app.schemas.ride import (
    BoardingPointResponse,
    CreateRideRequest,
    FavoriteToggleResponse,
    GenderBreakdownSchema,
    JoinByInviteRequest,
    JoinRideRequest,
    LiveLocationUpdateRequest,
    RideDetailResponse,
    RideParticipantResponse,
    RiderLiveLocationResponse,
    RideSummaryResponse,
)
from app.services.kyc_service import KycGatePolicy
from app.services.live_location_hub import live_location_hub
from app.services.maps_service import MapsProxyService
from app.services.notification_service import NotificationService


class RideService:
    """Orchestrates ride hosting, 30km discovery, transactional join/request/cancel, and favorites."""

    def __init__(
        self,
        session: AsyncSession,
        settings: Settings,
        maps_service: MapsProxyService,
        notification_service: NotificationService,
        kyc_policy: KycGatePolicy,
    ) -> None:
        self._session = session
        self._settings = settings
        self._repo = RideRepository(session)
        self._maps = maps_service
        self._notifications = notification_service
        self._kyc = kyc_policy

    def _ensure_profile_complete(self, user: User) -> None:
        if not user.is_profile_complete:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail={
                    "code": "PROFILE_INCOMPLETE",
                    "message": (
                        "Complete your profile (phone number, name, age, gender, and at least one bike) first."
                    ),
                },
            )

    async def create_ride(self, host: User, payload: CreateRideRequest) -> RideDetailResponse:
        self._ensure_profile_complete(host)
        self._kyc.ensure_eligible(host)

        assert host.gender is not None
        if not payload.gender_preference.allows(host.gender):
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Host gender must be compatible with the selected ride gender preference.",
            )

        now_utc = datetime.now(UTC)
        scheduled_at = payload.scheduled_at
        if scheduled_at.tzinfo is None:
            scheduled_at = scheduled_at.replace(tzinfo=UTC)
        if scheduled_at <= now_utc:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Scheduled ride time must be in the future.",
            )

        route_preview = await self._maps.compute_route_preview(
            start=payload.start,
            destination=payload.destination,
            boarding_points=payload.boarding_points,
        )

        # Enforce <= 60% route progress cutoff on all mid-route boarding points
        max_pct = int(self._settings.max_boarding_route_progress_ratio * 100)
        for idx, bp in enumerate(route_preview.boarding_points):
            if not bp.is_eligible_for_boarding:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail=(
                        f"Boarding point #{idx + 1} ('{bp.address}') is at "
                        f"{int(round(bp.route_progress_ratio * 100))}% of the route. "
                        f"Riders can only join up to {max_pct}% of the ride."
                    ),
                )

        estimated_duration = (
            payload.custom_estimated_duration_sec
            if payload.custom_estimated_duration_sec is not None
            else route_preview.default_estimated_duration_sec
        )
        expires_at = scheduled_at + timedelta(minutes=self._settings.ride_expiry_grace_minutes)

        ride = Ride(
            host_id=host.id,
            title=payload.title.strip(),
            start_place_id=payload.start.place_id,
            start_address=payload.start.address,
            start_state_code=payload.start.state_code,
            start_lat=payload.start.lat,
            start_lng=payload.start.lng,
            start_location=point_wkt(payload.start.lat, payload.start.lng),
            dest_place_id=payload.destination.place_id,
            dest_address=payload.destination.address,
            dest_state_code=payload.destination.state_code,
            dest_lat=payload.destination.lat,
            dest_lng=payload.destination.lng,
            dest_location=point_wkt(payload.destination.lat, payload.destination.lng),
            encoded_polyline=route_preview.encoded_polyline,
            distance_meters=route_preview.distance_meters,
            google_duration_sec=route_preview.google_duration_sec,
            estimated_duration_sec=estimated_duration,
            is_custom_duration=payload.custom_estimated_duration_sec is not None,
            schedule_mode=payload.schedule_mode,
            scheduled_at=scheduled_at,
            expires_at=expires_at,
            max_riders=payload.max_riders,
            gender_preference=payload.gender_preference,
            join_mode=payload.join_mode,
            status=RideStatus.SCHEDULED,
        )
        ride.adjust_gender_count(host.gender, +1)

        for seq, bp in enumerate(route_preview.boarding_points):
            ride.boarding_points.append(
                RideBoardingPoint(
                    sequence_order=seq,
                    place_id=bp.place_id,
                    address=bp.address,
                    lat=bp.lat,
                    lng=bp.lng,
                    location=point_wkt(bp.lat, bp.lng),
                    route_progress_ratio=bp.route_progress_ratio,
                )
            )

        ride.participants.append(
            RideParticipant(
                user_id=host.id,
                role=ParticipantRole.HOST,
                status=ParticipantStatus.APPROVED,
                gender_snapshot=host.gender,
            )
        )

        self._session.add(ride)
        await self._session.commit()
        refreshed = await self._repo.get_ride_detail(ride.id)
        assert refreshed is not None
        return await self._to_detail_response(refreshed, viewer=host, favorite_ids=set())

    async def discover_nearby_rides(
        self,
        viewer: User,
        lat: float,
        lng: float,
        start_time_utc: datetime,
        end_time_utc: datetime,
        radius_km: float | None = None,
    ) -> list[RideSummaryResponse]:
        effective_radius = radius_km or self._settings.default_search_radius_km
        rides = await self._repo.find_nearby_rides(
            lat=lat,
            lng=lng,
            radius_km=effective_radius,
            start_time_utc=start_time_utc,
            end_time_utc=end_time_utc,
            max_boarding_progress_ratio=self._settings.max_boarding_route_progress_ratio,
        )
        favorite_ids = await self._repo.get_user_favorite_ride_ids(viewer.id)
        host_names = await self._load_user_names({r.host_id for r in rides})
        return [
            self._to_summary_response(
                ride,
                viewer=viewer,
                host_name=host_names.get(ride.host_id, "Host"),
                favorite_ids=favorite_ids,
            )
            for ride in rides
        ]

    async def get_ride_detail(self, viewer: User, ride_id: uuid.UUID) -> RideDetailResponse:
        ride = await self._repo.get_ride_detail(ride_id)
        if not ride:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Ride not found.")
        favorite_ids = await self._repo.get_user_favorite_ride_ids(viewer.id)
        return await self._to_detail_response(ride, viewer=viewer, favorite_ids=favorite_ids)

    async def join_or_request_ride(
        self,
        rider: User,
        ride_id: uuid.UUID,
        payload: JoinRideRequest,
    ) -> RideDetailResponse:
        self._ensure_profile_complete(rider)
        self._kyc.ensure_eligible(rider)
        assert rider.gender is not None

        ride = await self._repo.get_ride_for_update(ride_id)
        if not ride:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Ride not found.")

        now_utc = datetime.now(UTC)
        expires_at = ride.expires_at if ride.expires_at.tzinfo else ride.expires_at.replace(tzinfo=UTC)
        if ride.status != RideStatus.SCHEDULED or expires_at <= now_utc:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="This ride is no longer open for joining.",
            )

        if not ride.gender_preference.allows(rider.gender):
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail=f"This ride is restricted to {ride.gender_preference.value}.",
            )

        if payload.boarding_point_id is not None:
            bp = next((b for b in ride.boarding_points if b.id == payload.boarding_point_id), None)
            if bp is None:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail="Selected boarding point does not belong to this ride.",
                )
            if bp.route_progress_ratio > self._settings.max_boarding_route_progress_ratio:
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail="Cannot join at a boarding point beyond 60% of the route.",
                )

        existing = next((p for p in ride.participants if p.user_id == rider.id), None)
        if existing and existing.status in (ParticipantStatus.APPROVED, ParticipantStatus.PENDING):
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail=f"You already have a {existing.status.value.lower()} spot on this ride.",
            )

        target_status = (
            ParticipantStatus.APPROVED if ride.join_mode == JoinMode.INSTANT else ParticipantStatus.PENDING
        )

        if target_status == ParticipantStatus.APPROVED and ride.approved_total_count >= ride.max_riders:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="This ride has reached maximum rider capacity.",
            )

        if existing:
            existing.status = target_status
            existing.boarding_point_id = payload.boarding_point_id
            existing.gender_snapshot = rider.gender
        else:
            ride.participants.append(
                RideParticipant(
                    user_id=rider.id,
                    boarding_point_id=payload.boarding_point_id,
                    role=ParticipantRole.RIDER,
                    status=target_status,
                    gender_snapshot=rider.gender,
                )
            )

        if target_status == ParticipantStatus.APPROVED:
            ride.adjust_gender_count(rider.gender, +1)
            await self._notifications.notify_user(
                session=self._session,
                recipient_user_id=ride.host_id,
                ride_id=ride.id,
                event_type="RIDER_JOINED",
                title="New rider joined your ride",
                body=f"{rider.full_name} joined '{ride.title}'.",
            )
        else:
            await self._notifications.notify_user(
                session=self._session,
                recipient_user_id=ride.host_id,
                ride_id=ride.id,
                event_type="JOIN_REQUESTED",
                title="New join request",
                body=f"{rider.full_name} requested to join '{ride.title}'.",
            )

        await self._session.commit()
        refreshed = await self._repo.get_ride_detail(ride.id)
        assert refreshed is not None
        favorite_ids = await self._repo.get_user_favorite_ride_ids(rider.id)
        return await self._to_detail_response(refreshed, viewer=rider, favorite_ids=favorite_ids)

    async def review_join_request(
        self,
        host: User,
        ride_id: uuid.UUID,
        rider_user_id: uuid.UUID,
        approve: bool,
    ) -> RideDetailResponse:
        ride = await self._repo.get_ride_for_update(ride_id)
        if not ride:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Ride not found.")
        if ride.host_id != host.id:
            raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="Only the host can review requests.")

        participant = next((p for p in ride.participants if p.user_id == rider_user_id), None)
        if not participant or participant.status != ParticipantStatus.PENDING:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Pending join request not found.")

        if approve:
            if ride.approved_total_count >= ride.max_riders:
                raise HTTPException(
                    status_code=status.HTTP_409_CONFLICT,
                    detail="Cannot approve request because the ride is already full.",
                )
            participant.status = ParticipantStatus.APPROVED
            ride.adjust_gender_count(participant.gender_snapshot, +1)
            await self._notifications.notify_user(
                session=self._session,
                recipient_user_id=rider_user_id,
                ride_id=ride.id,
                event_type="JOIN_APPROVED",
                title="Ride request approved",
                body=f"Your request to join '{ride.title}' was approved!",
            )
        else:
            participant.status = ParticipantStatus.DECLINED
            await self._notifications.notify_user(
                session=self._session,
                recipient_user_id=rider_user_id,
                ride_id=ride.id,
                event_type="JOIN_DECLINED",
                title="Ride request declined",
                body=f"Your request to join '{ride.title}' was declined by the host.",
            )

        await self._session.commit()
        refreshed = await self._repo.get_ride_detail(ride.id)
        assert refreshed is not None
        favorite_ids = await self._repo.get_user_favorite_ride_ids(host.id)
        return await self._to_detail_response(refreshed, viewer=host, favorite_ids=favorite_ids)

    async def cancel_participation(self, rider: User, ride_id: uuid.UUID) -> RideDetailResponse:
        ride = await self._repo.get_ride_for_update(ride_id)
        if not ride:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Ride not found.")

        participant = next((p for p in ride.participants if p.user_id == rider.id), None)
        if not participant or participant.status not in (
            ParticipantStatus.APPROVED,
            ParticipantStatus.PENDING,
        ):
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="No active participation found to cancel.",
            )
        if participant.role == ParticipantRole.HOST:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Host cannot leave as a rider; cancel the hosted ride instead.",
            )

        was_approved = participant.status == ParticipantStatus.APPROVED
        participant.status = ParticipantStatus.CANCELLED
        if was_approved:
            ride.adjust_gender_count(participant.gender_snapshot, -1)

        await self._notifications.notify_user(
            session=self._session,
            recipient_user_id=ride.host_id,
            ride_id=ride.id,
            event_type="RIDER_CANCELLED",
            title="Rider cancelled",
            body=f"{rider.full_name or 'A rider'} cancelled their spot on '{ride.title}'.",
        )

        await self._session.commit()
        refreshed = await self._repo.get_ride_detail(ride.id)
        assert refreshed is not None
        favorite_ids = await self._repo.get_user_favorite_ride_ids(rider.id)
        return await self._to_detail_response(refreshed, viewer=rider, favorite_ids=favorite_ids)

    async def join_by_invite_code(
        self,
        rider: User,
        payload: JoinByInviteRequest,
    ) -> RideDetailResponse:
        """Join a ride directly via its QR/invite code (auto-approves if capacity & gender match)."""
        self._ensure_profile_complete(rider)
        self._kyc.ensure_eligible(rider)
        assert rider.gender is not None

        raw_code = payload.invite_code.strip()
        if "join/" in raw_code:
            raw_code = raw_code.rsplit("join/", 1)[-1]
        code = raw_code.strip().upper()

        ride_id = await self._session.scalar(select(Ride.id).where(Ride.invite_code == code))
        if not ride_id:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="Invalid or expired ride invite code.",
            )

        ride = await self._repo.get_ride_for_update(ride_id)
        if not ride:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Ride not found.")

        if ride.status not in (RideStatus.SCHEDULED, RideStatus.IN_PROGRESS):
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="This ride is no longer active.",
            )

        existing = next((p for p in ride.participants if p.user_id == rider.id), None)
        if existing and existing.status == ParticipantStatus.APPROVED:
            favorite_ids = await self._repo.get_user_favorite_ride_ids(rider.id)
            return await self._to_detail_response(ride, viewer=rider, favorite_ids=favorite_ids)

        if not ride.gender_preference.allows(rider.gender):
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail=f"This ride is restricted to {ride.gender_preference.value}.",
            )

        if ride.approved_total_count >= ride.max_riders:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="This ride has reached maximum rider capacity.",
            )

        if existing:
            existing.status = ParticipantStatus.APPROVED
            existing.boarding_point_id = payload.boarding_point_id
            existing.gender_snapshot = rider.gender
        else:
            ride.participants.append(
                RideParticipant(
                    user_id=rider.id,
                    boarding_point_id=payload.boarding_point_id,
                    role=ParticipantRole.RIDER,
                    status=ParticipantStatus.APPROVED,
                    gender_snapshot=rider.gender,
                )
            )
        ride.adjust_gender_count(rider.gender, +1)

        await self._notifications.notify_user(
            session=self._session,
            recipient_user_id=ride.host_id,
            ride_id=ride.id,
            event_type="RIDER_JOINED_INVITE",
            title="Rider joined via invite/QR",
            body=f"{rider.full_name} joined '{ride.title}' using your invite code.",
        )

        await self._session.commit()
        refreshed = await self._repo.get_ride_detail(ride.id)
        assert refreshed is not None
        favorite_ids = await self._repo.get_user_favorite_ride_ids(rider.id)
        return await self._to_detail_response(refreshed, viewer=rider, favorite_ids=favorite_ids)

    async def update_ride_status(
        self,
        host: User,
        ride_id: uuid.UUID,
        new_status: RideStatus,
    ) -> RideDetailResponse:
        ride = await self._repo.get_ride_for_update(ride_id)
        if not ride:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Ride not found.")
        if ride.host_id != host.id:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Only the host can start or end this ride.",
            )
        ride.status = new_status
        if new_status == RideStatus.IN_PROGRESS:
            for p in ride.participants:
                if p.user_id != host.id and p.status == ParticipantStatus.APPROVED:
                    await self._notifications.notify_user(
                        session=self._session,
                        recipient_user_id=p.user_id,
                        ride_id=ride.id,
                        event_type="RIDE_STARTED",
                        title="Ride is live!",
                        body=f"'{ride.title}' has started. Open the live map to see your group.",
                    )
        await self._session.commit()
        refreshed = await self._repo.get_ride_detail(ride.id)
        assert refreshed is not None
        favorite_ids = await self._repo.get_user_favorite_ride_ids(host.id)
        return await self._to_detail_response(refreshed, viewer=host, favorite_ids=favorite_ids)

    def _ensure_approved_member(self, ride: Ride, user_id: uuid.UUID) -> RideParticipant:
        participant = next(
            (p for p in ride.participants if p.user_id == user_id and p.status == ParticipantStatus.APPROVED),
            None,
        )
        if participant is None:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="Only approved riders in this ride can share or view live locations.",
            )
        return participant

    async def publish_live_location(
        self,
        rider: User,
        ride_id: uuid.UUID,
        payload: LiveLocationUpdateRequest,
    ) -> RiderLiveLocationResponse:
        ride = await self._repo.get_ride_detail(ride_id)
        if not ride:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Ride not found.")
        participant = self._ensure_approved_member(ride, rider.id)

        existing = await self._session.scalar(
            select(RideLiveLocation).where(
                and_(RideLiveLocation.ride_id == ride_id, RideLiveLocation.user_id == rider.id)
            )
        )
        now = datetime.now(UTC)
        if existing:
            existing.lat = payload.lat
            existing.lng = payload.lng
            existing.heading = payload.heading
            existing.speed_mps = payload.speed_mps
            existing.updated_at = now
        else:
            existing = RideLiveLocation(
                ride_id=ride_id,
                user_id=rider.id,
                lat=payload.lat,
                lng=payload.lng,
                heading=payload.heading,
                speed_mps=payload.speed_mps,
                updated_at=now,
            )
            self._session.add(existing)

        await self._session.commit()
        response = RiderLiveLocationResponse(
            user_id=rider.id,
            full_name=rider.full_name or "Rider",
            role=participant.role,
            lat=existing.lat,
            lng=existing.lng,
            heading=existing.heading,
            speed_mps=existing.speed_mps,
            updated_at=now,
        )
        await live_location_hub.broadcast(ride_id, response.model_dump(mode="json"))
        return response

    async def list_live_locations(
        self,
        viewer: User,
        ride_id: uuid.UUID,
    ) -> list[RiderLiveLocationResponse]:
        ride = await self._repo.get_ride_detail(ride_id)
        if not ride:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Ride not found.")
        self._ensure_approved_member(ride, viewer.id)

        approved_participants = [
            p for p in ride.participants if p.status == ParticipantStatus.APPROVED
        ]
        if not approved_participants:
            return []

        approved_ids = [p.user_id for p in approved_participants]
        rows = list(
            await self._session.scalars(
                select(RideLiveLocation).where(
                    and_(
                        RideLiveLocation.ride_id == ride_id,
                        RideLiveLocation.user_id.in_(approved_ids),
                    )
                )
            )
        )
        live_by_user = {row.user_id: row for row in rows}
        boarding_by_id = {bp.id: bp for bp in ride.boarding_points}
        names = await self._load_user_names(set(approved_ids))

        results: list[RiderLiveLocationResponse] = []
        for idx, participant in enumerate(approved_participants):
            live_row = live_by_user.get(participant.user_id)
            if live_row is not None:
                results.append(
                    RiderLiveLocationResponse(
                        user_id=participant.user_id,
                        full_name=names.get(participant.user_id, "Rider"),
                        role=participant.role,
                        lat=live_row.lat,
                        lng=live_row.lng,
                        heading=live_row.heading,
                        speed_mps=live_row.speed_mps,
                        updated_at=live_row.updated_at,
                    )
                )
            else:
                # Fallback to rider's boarding point (or ride start with tiny offset so pins don't overlap)
                bp = boarding_by_id.get(participant.boarding_point_id) if participant.boarding_point_id else None
                base_lat = bp.lat if bp else ride.start_lat
                base_lng = bp.lng if bp else ride.start_lng
                offset = idx * 0.00025
                results.append(
                    RiderLiveLocationResponse(
                        user_id=participant.user_id,
                        full_name=names.get(participant.user_id, "Rider"),
                        role=participant.role,
                        lat=base_lat + offset,
                        lng=base_lng + offset,
                        heading=None,
                        speed_mps=0.0,
                        updated_at=participant.updated_at,
                    )
                )
        return results

    async def toggle_favorite(self, user: User, ride_id: uuid.UUID) -> FavoriteToggleResponse:
        ride = await self._repo.get_ride_detail(ride_id)
        if not ride:
            raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Ride not found.")

        existing = await self._session.scalar(
            select(RideFavorite).where(and_(RideFavorite.user_id == user.id, RideFavorite.ride_id == ride_id))
        )
        if existing:
            await self._session.delete(existing)
            await self._session.commit()
            return FavoriteToggleResponse(ride_id=ride_id, is_favorited=False)

        now_utc = datetime.now(UTC)
        expires_at = ride.expires_at if ride.expires_at.tzinfo else ride.expires_at.replace(tzinfo=UTC)
        if ride.status != RideStatus.SCHEDULED or expires_at <= now_utc:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Expired rides cannot be added to favorites.",
            )

        self._session.add(RideFavorite(user_id=user.id, ride_id=ride_id))
        await self._session.commit()
        return FavoriteToggleResponse(ride_id=ride_id, is_favorited=True)

    async def list_favorites(self, viewer: User) -> list[RideSummaryResponse]:
        rides = await self._repo.get_active_favorite_rides(viewer.id)
        await self._session.commit()  # persist any pruned stale favorites
        host_names = await self._load_user_names({r.host_id for r in rides})
        fav_ids = {r.id for r in rides}
        return [
            self._to_summary_response(
                ride,
                viewer=viewer,
                host_name=host_names.get(ride.host_id, "Host"),
                favorite_ids=fav_ids,
            )
            for ride in rides
        ]

    async def _load_user_names(self, user_ids: set[uuid.UUID]) -> dict[uuid.UUID, str]:
        if not user_ids:
            return {}
        rows = await self._session.execute(select(User.id, User.full_name).where(User.id.in_(user_ids)))
        return {uid: (name or "Rider") for uid, name in rows.all()}

    def _to_summary_response(
        self,
        ride: Ride,
        viewer: User,
        host_name: str,
        favorite_ids: set[uuid.UUID],
    ) -> RideSummaryResponse:
        viewer_part = next((p for p in ride.participants if p.user_id == viewer.id), None)
        return RideSummaryResponse(
            id=ride.id,
            host_id=ride.host_id,
            host_name=host_name,
            invite_code=ride.invite_code,
            title=ride.title,
            start_address=ride.start_address,
            start_lat=ride.start_lat,
            start_lng=ride.start_lng,
            dest_address=ride.dest_address,
            dest_lat=ride.dest_lat,
            dest_lng=ride.dest_lng,
            start_state_code=ride.start_state_code,
            dest_state_code=ride.dest_state_code,
            encoded_polyline=ride.encoded_polyline,
            distance_meters=ride.distance_meters,
            google_duration_sec=ride.google_duration_sec,
            estimated_duration_sec=ride.estimated_duration_sec,
            is_custom_duration=ride.is_custom_duration,
            scheduled_at=ride.scheduled_at,
            expires_at=ride.expires_at,
            max_riders=ride.max_riders,
            current_riders_count=ride.approved_total_count,
            gender_breakdown=GenderBreakdownSchema(
                male=ride.approved_male_count,
                female=ride.approved_female_count,
                non_binary=ride.approved_non_binary_count,
                other=ride.approved_other_count,
            ),
            gender_preference=ride.gender_preference,
            join_mode=ride.join_mode,
            status=ride.status,
            boarding_points=[BoardingPointResponse.model_validate(bp) for bp in ride.boarding_points],
            viewer_participation_status=viewer_part.status if viewer_part else None,
            is_viewer_host=ride.host_id == viewer.id,
            is_favorited=ride.id in favorite_ids,
        )

    async def _to_detail_response(
        self,
        ride: Ride,
        viewer: User,
        favorite_ids: set[uuid.UUID],
    ) -> RideDetailResponse:
        user_ids = {ride.host_id, *(p.user_id for p in ride.participants)}
        names = await self._load_user_names(user_ids)
        summary = self._to_summary_response(
            ride, viewer=viewer, host_name=names.get(ride.host_id, "Host"), favorite_ids=favorite_ids
        )
        participants = [
            RideParticipantResponse(
                user_id=p.user_id,
                full_name=names.get(p.user_id, "Rider"),
                gender=p.gender_snapshot,
                role=p.role,
                status=p.status,
                boarding_point_id=p.boarding_point_id,
            )
            for p in ride.participants
            if p.status in (ParticipantStatus.APPROVED, ParticipantStatus.PENDING)
        ]
        return RideDetailResponse(**summary.model_dump(), participants=participants)
