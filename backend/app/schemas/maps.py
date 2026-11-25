from pydantic import BaseModel, Field

from app.schemas.ride import PlaceInputSchema


class PlacePredictionSchema(BaseModel):
    place_id: str
    primary_text: str
    secondary_text: str
    full_address: str
    lat: float | None = None
    lng: float | None = None
    state_code: str | None = None


class PlacesAutocompleteResponse(BaseModel):
    predictions: list[PlacePredictionSchema]


class RoutePreviewRequest(BaseModel):
    start: PlaceInputSchema
    destination: PlaceInputSchema
    boarding_points: list[PlaceInputSchema] = Field(default_factory=list, max_length=8)


class BoardingPointProgressSchema(BaseModel):
    place_id: str
    address: str
    lat: float
    lng: float
    route_progress_ratio: float
    is_eligible_for_boarding: bool


class NavigationStepSchema(BaseModel):
    instruction: str
    maneuver: str = "STRAIGHT"  # TURN_LEFT | TURN_RIGHT | STRAIGHT | ROUNDABOUT | MERGE | ARRIVE
    distance_meters: int
    duration_sec: int
    start_lat: float
    start_lng: float


class RoutePreviewResponse(BaseModel):
    encoded_polyline: str
    distance_meters: int
    google_duration_sec: int
    default_estimated_duration_sec: int
    boarding_points: list[BoardingPointProgressSchema]
    max_allowed_progress_ratio: float
    steps: list[NavigationStepSchema] = Field(default_factory=list)
