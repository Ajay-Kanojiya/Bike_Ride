from fastapi import APIRouter, Depends, HTTPException, Query, status

from app.api.deps import get_maps_service, get_or_create_current_user
from app.models.user import User
from app.schemas.maps import PlacesAutocompleteResponse, RoutePreviewRequest, RoutePreviewResponse
from app.schemas.ride import PlaceInputSchema
from app.services.maps_service import MapsProxyService

router = APIRouter(prefix="/maps", tags=["maps"])


@router.get("/autocomplete", response_model=PlacesAutocompleteResponse)
async def autocomplete_places(
    query: str = Query(min_length=2, max_length=200),
    session_token: str | None = Query(default=None),
    lat: float | None = Query(default=None, ge=-90.0, le=90.0),
    lng: float | None = Query(default=None, ge=-180.0, le=180.0),
    user_state: str | None = Query(default=None, max_length=64),
    user_country: str | None = Query(default=None, max_length=64),
    _user: User = Depends(get_or_create_current_user),
    maps_service: MapsProxyService = Depends(get_maps_service),
) -> PlacesAutocompleteResponse:
    predictions = await maps_service.autocomplete(
        query=query,
        session_token=session_token,
        bias_lat=lat,
        bias_lng=lng,
        user_state=user_state,
        user_country=user_country,
    )
    return PlacesAutocompleteResponse(predictions=predictions)


@router.get("/place/{place_id}", response_model=PlaceInputSchema)
async def get_place_details(
    place_id: str,
    session_token: str | None = Query(default=None),
    _user: User = Depends(get_or_create_current_user),
    maps_service: MapsProxyService = Depends(get_maps_service),
) -> PlaceInputSchema:
    details = await maps_service.place_details(place_id=place_id, session_token=session_token)
    if details is None:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="Place details unavailable (check GOOGLE_MAPS_API_KEY configuration).",
        )
    return details


@router.get("/reverse", response_model=PlaceInputSchema)
async def reverse_geocode_point(
    lat: float = Query(ge=-90.0, le=90.0),
    lng: float = Query(ge=-180.0, le=180.0),
    _user: User = Depends(get_or_create_current_user),
    maps_service: MapsProxyService = Depends(get_maps_service),
) -> PlaceInputSchema:
    return await maps_service.reverse_geocode(lat=lat, lng=lng)


@router.post("/route-preview", response_model=RoutePreviewResponse)
async def preview_route(
    payload: RoutePreviewRequest,
    _user: User = Depends(get_or_create_current_user),
    maps_service: MapsProxyService = Depends(get_maps_service),
) -> RoutePreviewResponse:
    return await maps_service.compute_route_preview(
        start=payload.start,
        destination=payload.destination,
        boarding_points=payload.boarding_points,
    )
