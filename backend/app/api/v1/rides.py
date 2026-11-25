import uuid
from datetime import UTC, datetime, timedelta

from fastapi import APIRouter, Depends, Query, WebSocket, WebSocketDisconnect, status

from app.api.deps import get_or_create_current_user, get_ride_service
from app.models.enums import RideStatus
from app.models.user import User
from app.schemas.ride import (
    CreateRideRequest,
    FavoriteToggleResponse,
    JoinByInviteRequest,
    JoinRideRequest,
    LiveLocationUpdateRequest,
    RideDetailResponse,
    RiderLiveLocationResponse,
    RideSummaryResponse,
)
from app.services.live_location_hub import live_location_hub
from app.services.ride_service import RideService

router = APIRouter(prefix="/rides", tags=["rides"])


@router.post("", response_model=RideDetailResponse, status_code=status.HTTP_201_CREATED)
async def host_ride(
    payload: CreateRideRequest,
    user: User = Depends(get_or_create_current_user),
    ride_service: RideService = Depends(get_ride_service),
) -> RideDetailResponse:
    return await ride_service.create_ride(host=user, payload=payload)


@router.get("/nearby", response_model=list[RideSummaryResponse])
async def discover_nearby_rides(
    lat: float = Query(ge=-90.0, le=90.0),
    lng: float = Query(ge=-180.0, le=180.0),
    radius_km: float = Query(default=30.0, ge=1.0, le=200.0),
    start_date: datetime | None = Query(default=None),
    end_date: datetime | None = Query(default=None),
    user: User = Depends(get_or_create_current_user),
    ride_service: RideService = Depends(get_ride_service),
) -> list[RideSummaryResponse]:
    now = datetime.now(UTC)
    start_utc = start_date or now.replace(hour=0, minute=0, second=0, microsecond=0)
    end_utc = end_date or (start_utc + timedelta(days=1) - timedelta(seconds=1))
    return await ride_service.discover_nearby_rides(
        viewer=user,
        lat=lat,
        lng=lng,
        radius_km=radius_km,
        start_time_utc=start_utc,
        end_time_utc=end_utc,
    )


@router.get("/favorites", response_model=list[RideSummaryResponse])
async def list_favorite_rides(
    user: User = Depends(get_or_create_current_user),
    ride_service: RideService = Depends(get_ride_service),
) -> list[RideSummaryResponse]:
    return await ride_service.list_favorites(viewer=user)


@router.post("/join-by-invite", response_model=RideDetailResponse)
async def join_ride_by_invite(
    payload: JoinByInviteRequest,
    user: User = Depends(get_or_create_current_user),
    ride_service: RideService = Depends(get_ride_service),
) -> RideDetailResponse:
    return await ride_service.join_by_invite_code(rider=user, payload=payload)


@router.get("/{ride_id}", response_model=RideDetailResponse)
async def get_ride_detail(
    ride_id: uuid.UUID,
    user: User = Depends(get_or_create_current_user),
    ride_service: RideService = Depends(get_ride_service),
) -> RideDetailResponse:
    return await ride_service.get_ride_detail(viewer=user, ride_id=ride_id)


@router.post("/{ride_id}/join", response_model=RideDetailResponse)
async def join_or_request_ride(
    ride_id: uuid.UUID,
    payload: JoinRideRequest = JoinRideRequest(),
    user: User = Depends(get_or_create_current_user),
    ride_service: RideService = Depends(get_ride_service),
) -> RideDetailResponse:
    return await ride_service.join_or_request_ride(rider=user, ride_id=ride_id, payload=payload)


@router.post("/{ride_id}/requests/{rider_user_id}/approve", response_model=RideDetailResponse)
async def approve_join_request(
    ride_id: uuid.UUID,
    rider_user_id: uuid.UUID,
    user: User = Depends(get_or_create_current_user),
    ride_service: RideService = Depends(get_ride_service),
) -> RideDetailResponse:
    return await ride_service.review_join_request(
        host=user, ride_id=ride_id, rider_user_id=rider_user_id, approve=True
    )


@router.post("/{ride_id}/requests/{rider_user_id}/decline", response_model=RideDetailResponse)
async def decline_join_request(
    ride_id: uuid.UUID,
    rider_user_id: uuid.UUID,
    user: User = Depends(get_or_create_current_user),
    ride_service: RideService = Depends(get_ride_service),
) -> RideDetailResponse:
    return await ride_service.review_join_request(
        host=user, ride_id=ride_id, rider_user_id=rider_user_id, approve=False
    )


@router.post("/{ride_id}/cancel", response_model=RideDetailResponse)
async def cancel_participation(
    ride_id: uuid.UUID,
    user: User = Depends(get_or_create_current_user),
    ride_service: RideService = Depends(get_ride_service),
) -> RideDetailResponse:
    return await ride_service.cancel_participation(rider=user, ride_id=ride_id)


@router.post("/{ride_id}/favorite", response_model=FavoriteToggleResponse)
async def toggle_favorite(
    ride_id: uuid.UUID,
    user: User = Depends(get_or_create_current_user),
    ride_service: RideService = Depends(get_ride_service),
) -> FavoriteToggleResponse:
    return await ride_service.toggle_favorite(user=user, ride_id=ride_id)


@router.post("/{ride_id}/start", response_model=RideDetailResponse)
async def start_ride(
    ride_id: uuid.UUID,
    user: User = Depends(get_or_create_current_user),
    ride_service: RideService = Depends(get_ride_service),
) -> RideDetailResponse:
    return await ride_service.update_ride_status(host=user, ride_id=ride_id, new_status=RideStatus.IN_PROGRESS)


@router.post("/{ride_id}/complete", response_model=RideDetailResponse)
async def complete_ride(
    ride_id: uuid.UUID,
    user: User = Depends(get_or_create_current_user),
    ride_service: RideService = Depends(get_ride_service),
) -> RideDetailResponse:
    return await ride_service.update_ride_status(host=user, ride_id=ride_id, new_status=RideStatus.COMPLETED)


@router.post("/{ride_id}/live-location", response_model=RiderLiveLocationResponse)
async def publish_live_location(
    ride_id: uuid.UUID,
    payload: LiveLocationUpdateRequest,
    user: User = Depends(get_or_create_current_user),
    ride_service: RideService = Depends(get_ride_service),
) -> RiderLiveLocationResponse:
    return await ride_service.publish_live_location(rider=user, ride_id=ride_id, payload=payload)


@router.get("/{ride_id}/live-locations", response_model=list[RiderLiveLocationResponse])
async def get_live_locations(
    ride_id: uuid.UUID,
    user: User = Depends(get_or_create_current_user),
    ride_service: RideService = Depends(get_ride_service),
) -> list[RiderLiveLocationResponse]:
    return await ride_service.list_live_locations(viewer=user, ride_id=ride_id)


@router.websocket("/{ride_id}/ws/live")
async def ride_live_location_ws(websocket: WebSocket, ride_id: uuid.UUID) -> None:
    await live_location_hub.connect(ride_id, websocket)
    try:
        while True:
            await websocket.receive_text()
    except WebSocketDisconnect:
        live_location_hub.disconnect(ride_id, websocket)
