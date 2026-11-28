import pytest

from app.schemas.maps import PlacePredictionSchema
from app.services.maps_service import _dedupe_places, _nearby_first


def _place(name: str, lat: float, lng: float) -> PlacePredictionSchema:
    return PlacePredictionSchema(
        place_id=name, primary_text=name, secondary_text="", full_address=name, lat=lat, lng=lng
    )


def test_nearby_places_rank_before_far_ones_without_dropping_them():
    far_uk = _place("Workhouse Green", 52.0, 0.9)
    near_baner = _place("Baner Hill", 18.56, 73.78)
    lonavala = _place("Lonavala", 18.75, 73.41)  # ~40 km: around town
    mumbai = _place("Mumbai", 19.07, 72.88)  # ~110 km: a day ride
    goa = _place("Panaji", 15.49, 73.83)  # ~340 km: still offered, after nearer results
    delhi = _place("New Delhi", 28.61, 77.21)  # ~1,200 km: a long trip, kept
    ranked = _nearby_first([far_uk, goa, delhi, mumbai, near_baner, lonavala], lat=18.554, lng=73.753)
    # Other-continent namesakes are dropped once something nearby matched.
    assert [p.place_id for p in ranked] == ["Baner Hill", "Lonavala", "Mumbai", "Panaji", "New Delhi"]


def test_far_results_stay_when_nothing_nearby_matches():
    ireland = _place("Workhub", 53.33, -6.26)
    greece = _place("Work Hub", 35.51, 24.03)
    ranked = _nearby_first([ireland, greece], lat=18.554, lng=73.753)
    assert [p.place_id for p in ranked] == ["Workhub", "Work Hub"]


def test_without_a_location_order_is_unchanged():
    items = [_place("A", 52.0, 0.9), _place("B", 18.56, 73.78)]
    assert _nearby_first(items, None, None) == items


def test_same_place_mapped_twice_is_shown_once():
    node = _place("Petrol Pump (Karve Road)", 18.5011, 73.8251)
    building = PlacePredictionSchema(
        place_id="other-id",
        primary_text="Petrol Pump (Karve Road)",
        secondary_text="",
        full_address="",
        lat=18.5013,
        lng=73.8249,
    )
    other = _place("Petrol Pump", 18.52, 73.86)
    assert [p.place_id for p in _dedupe_places([node, building, other])] == [node.place_id, other.place_id]


@pytest.mark.asyncio
async def test_routes_are_motorcycle_only_and_failures_are_not_cached(monkeypatch):
    from app.core.config import Settings
    from app.schemas.ride import PlaceInputSchema
    from app.services import maps_service

    service = maps_service.MapsProxyService(Settings(maps_provider="osm", database_url="sqlite+aiosqlite://"))
    monkeypatch.setattr(maps_service.asyncio, "sleep", _no_sleep)
    calls: list[str] = []

    async def valhalla_down(*_args):
        calls.append("valhalla")
        raise RuntimeError("valhalla unavailable")

    monkeypatch.setattr(service, "_compute_via_valhalla", valhalla_down)
    start = PlaceInputSchema(place_id="a", address="Sus", lat=18.5542, lng=73.7528)
    dest = PlaceInputSchema(place_id="b", address="Balewadi", lat=18.5766, lng=73.7663)

    placeholder = await service.compute_route_preview(start, dest, [])
    assert calls == ["valhalla", "valhalla"]  # retried, and no car router was tried
    assert not hasattr(service, "_compute_via_osrm")
    assert placeholder.steps == []

    real = placeholder.model_copy(update={"encoded_polyline": "abc", "steps": []})

    async def valhalla_up(*_args):
        calls.append("valhalla-ok")
        return real

    monkeypatch.setattr(service, "_compute_via_valhalla", valhalla_up)
    assert (await service.compute_route_preview(start, dest, [])).encoded_polyline == "abc"


async def _no_sleep(_seconds: float) -> None:
    return None


@pytest.mark.asyncio
async def test_google_rejection_falls_back_to_osm_and_pauses_google(monkeypatch):
    import httpx

    from app.core.config import Settings
    from app.services import maps_service

    service = maps_service.MapsProxyService(
        Settings(maps_provider="google", google_maps_api_key="test-key", database_url="sqlite+aiosqlite://")
    )
    google_calls: list[str] = []

    async def google_rejects(*_args):
        google_calls.append("google")
        request = httpx.Request("POST", "https://places.googleapis.com")
        raise httpx.HTTPStatusError("denied", request=request, response=httpx.Response(403, request=request))

    async def osm_results(*_args):
        return [_place("Baner Hill", 18.56, 73.78)]

    monkeypatch.setattr(service, "_autocomplete_via_google_places_new", google_rejects)
    monkeypatch.setattr(service, "_autocomplete_via_google_places_legacy", google_rejects)
    monkeypatch.setattr(service, "_autocomplete_via_photon", osm_results)

    first = await service.autocomplete("baner", bias_lat=18.55, bias_lng=73.75)
    second = await service.autocomplete("baner hill", bias_lat=18.55, bias_lng=73.75)
    assert [p.primary_text for p in first] == ["Baner Hill"]  # rider still gets results
    assert [p.primary_text for p in second] == ["Baner Hill"]
    assert google_calls == ["google", "google"]  # new + legacy once; then Google is paused
    assert not service._google_available("places")
    assert service._google_available("routes")  # other Google APIs unaffected
