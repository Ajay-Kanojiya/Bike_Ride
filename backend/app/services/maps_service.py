import hashlib
import json
import logging
import math
import time
from dataclasses import dataclass

import httpx

from app.core.config import Settings
from app.models.enums import haversine_km
from app.schemas.maps import (
    BoardingPointProgressSchema,
    NavigationStepSchema,
    PlacePredictionSchema,
    RoutePreviewResponse,
)
from app.schemas.ride import PlaceInputSchema

logger = logging.getLogger(__name__)


@dataclass(slots=True)
class _CacheEntry:
    expires_at: float
    value: object


class MapsProxyService:
    """Proxies Google Places Autocomplete & Routes API with TTL caching and +20% ETA computation.

    When `google_maps_api_key` is omitted (local dev or automated tests), falls back to
    deterministic geodesic estimation so all route progress (<=60% cutoff) and ETA logic
    remains fully testable without live network calls.
    """

    _AVERAGE_GROUP_CRUISE_KMH = 48.0

    def __init__(self, settings: Settings) -> None:
        self._settings = settings
        self._cache: dict[str, _CacheEntry] = {}

    @property
    def _use_google(self) -> bool:
        return self._settings.maps_provider.lower() == "google" and bool(self._settings.google_maps_api_key)

    def _get_cached(self, key: str):
        entry = self._cache.get(key)
        if entry and entry.expires_at > time.monotonic():
            return entry.value
        self._cache.pop(key, None)
        return None

    def _set_cached(self, key: str, value: object) -> None:
        if len(self._cache) > 1000:
            self._cache.clear()
        self._cache[key] = _CacheEntry(
            expires_at=time.monotonic() + self._settings.maps_cache_ttl_seconds,
            value=value,
        )

    def compute_default_eta_sec(self, google_duration_sec: int) -> int:
        return int(math.ceil(google_duration_sec * self._settings.default_eta_multiplier))

    async def autocomplete(
        self,
        query: str,
        session_token: str | None = None,
        bias_lat: float | None = None,
        bias_lng: float | None = None,
        user_state: str | None = None,
        user_country: str | None = None,
    ) -> list[PlacePredictionSchema]:
        normalized = query.strip()
        if len(normalized) < 2:
            return []

        state_key = (user_state or "").strip().lower()
        country_key = (user_country or "").strip().lower()
        cache_key = (
            f"ac:{normalized.lower()}:{round(bias_lat or 0, 2)}:{round(bias_lng or 0, 2)}"
            f":{state_key}:{country_key}"
        )
        cached = self._get_cached(cache_key)
        if cached is not None:
            return cached

        if not self._use_google:
            predictions = await self._autocomplete_via_photon(
                normalized, bias_lat, bias_lng, state_key, country_key
            )
            if not predictions:
                predictions = await self._autocomplete_via_nominatim(
                    normalized, state_key, country_key
                )
            self._set_cached(cache_key, predictions)
            return predictions

        predictions: list[PlacePredictionSchema] = []
        try:
            predictions = await self._autocomplete_via_google_places_new(
                normalized, session_token, bias_lat, bias_lng
            )
        except Exception as exc:
            logger.warning("Google Places API (New) failed (%s); trying legacy Places API.", exc)
            try:
                predictions = await self._autocomplete_via_google_places_legacy(
                    normalized, session_token, bias_lat, bias_lng
                )
            except Exception as legacy_exc:
                logger.warning(
                    "Google Places Legacy API also failed (%s); falling back to Photon.",
                    legacy_exc,
                )
                predictions = await self._autocomplete_via_photon(
                    normalized, bias_lat, bias_lng, state_key, country_key
                )

        if state_key or country_key:
            predictions = self._rank_by_state_then_country(predictions, state_key, country_key)

        self._set_cached(cache_key, predictions)
        return predictions

    async def _autocomplete_via_google_places_new(
        self,
        normalized: str,
        session_token: str | None,
        bias_lat: float | None,
        bias_lng: float | None,
    ) -> list[PlacePredictionSchema]:
        payload: dict = {"input": normalized}
        if session_token:
            payload["sessionToken"] = session_token
        if bias_lat is not None and bias_lng is not None:
            payload["locationBias"] = {
                "circle": {
                    "center": {"latitude": bias_lat, "longitude": bias_lng},
                    "radius": min(50000.0, self._settings.default_search_radius_km * 1000.0),
                }
            }

        headers = {
            "X-Goog-Api-Key": self._settings.google_maps_api_key,
            "X-Goog-FieldMask": (
                "suggestions.placePrediction.placeId,"
                "suggestions.placePrediction.structuredFormat,"
                "suggestions.placePrediction.text"
            ),
        }

        async with httpx.AsyncClient(timeout=8.0) as client:
            resp = await client.post(
                "https://places.googleapis.com/v1/places:autocomplete",
                json=payload,
                headers=headers,
            )
            resp.raise_for_status()
            data = resp.json()

        predictions: list[PlacePredictionSchema] = []
        for item in data.get("suggestions", []):
            pred = item.get("placePrediction")
            if not pred:
                continue
            structured = pred.get("structuredFormat", {})
            main_text = structured.get("mainText", {}).get("text", "")
            secondary_text = structured.get("secondaryText", {}).get("text", "")
            full_text = (
                pred.get("text", {}).get("text")
                or f"{main_text}, {secondary_text}".strip(", ")
            )
            predictions.append(
                PlacePredictionSchema(
                    place_id=pred["placeId"],
                    primary_text=main_text or full_text,
                    secondary_text=secondary_text,
                    full_address=full_text,
                )
            )
        return predictions

    async def _autocomplete_via_google_places_legacy(
        self,
        normalized: str,
        session_token: str | None,
        bias_lat: float | None,
        bias_lng: float | None,
    ) -> list[PlacePredictionSchema]:
        params: dict[str, str | int | float] = {
            "input": normalized,
            "key": self._settings.google_maps_api_key,
        }
        if session_token:
            params["sessiontoken"] = session_token
        if bias_lat is not None and bias_lng is not None:
            params["location"] = f"{bias_lat},{bias_lng}"
            params["radius"] = int(min(50000, self._settings.default_search_radius_km * 1000))

        async with httpx.AsyncClient(timeout=8.0) as client:
            resp = await client.get(
                "https://maps.googleapis.com/maps/api/place/autocomplete/json",
                params=params,
            )
            resp.raise_for_status()
            data = resp.json()

        if data.get("status") not in ("OK", "ZERO_RESULTS"):
            raise RuntimeError(f"Legacy Places status={data.get('status')}: {data.get('error_message')}")

        predictions: list[PlacePredictionSchema] = []
        for pred in data.get("predictions", []):
            fmt = pred.get("structured_formatting", {})
            main_text = fmt.get("main_text") or pred.get("description", "")
            secondary_text = fmt.get("secondary_text", "")
            predictions.append(
                PlacePredictionSchema(
                    place_id=pred["place_id"],
                    primary_text=main_text,
                    secondary_text=secondary_text,
                    full_address=pred.get("description") or f"{main_text}, {secondary_text}".strip(", "),
                )
            )
        return predictions

    def _rank_by_state_then_country(
        self,
        predictions: list[PlacePredictionSchema],
        state_key: str,
        country_key: str,
    ) -> list[PlacePredictionSchema]:
        """Prioritize current state matches first, then current country matches, then global."""

        def priority(item: PlacePredictionSchema) -> int:
            haystack = f"{item.state_code or ''} {item.secondary_text} {item.full_address}".lower()
            if state_key and state_key in haystack:
                return 0
            if country_key and country_key in haystack:
                return 1
            return 2

        return sorted(predictions, key=priority)

    async def _autocomplete_via_photon(
        self,
        query: str,
        bias_lat: float | None,
        bias_lng: float | None,
        state_key: str = "",
        country_key: str = "",
    ) -> list[PlacePredictionSchema]:
        """Zero-key OpenStreetMap Photon autocomplete fallback when GOOGLE_MAPS_API_KEY is unset."""
        params: dict[str, str | int | float] = {"q": query, "limit": 15, "lang": "en"}
        if bias_lat is not None and bias_lng is not None:
            params["lat"] = bias_lat
            params["lon"] = bias_lng

        try:
            async with httpx.AsyncClient(
                timeout=8.0,
                headers={"User-Agent": "BikeRideApp/0.1 (com.bikeride.app)"},
            ) as client:
                resp = await client.get("https://photon.komoot.io/api/", params=params)
                resp.raise_for_status()
                data = resp.json()
        except Exception as exc:
            logger.warning("Photon autocomplete failed: %s", exc)
            return []

        predictions: list[PlacePredictionSchema] = []
        for idx, feature in enumerate(data.get("features", [])):
            props = feature.get("properties", {})
            coords = feature.get("geometry", {}).get("coordinates", [])
            if len(coords) < 2:
                continue
            lng, lat = float(coords[0]), float(coords[1])
            name = props.get("name") or props.get("street") or props.get("city") or query
            secondary_parts = [
                p
                for p in (props.get("city"), props.get("state"), props.get("country"))
                if p and p != name
            ]
            secondary = ", ".join(dict.fromkeys(secondary_parts))
            full_address = f"{name}, {secondary}".strip(", ")
            osm_id = props.get("osm_id") or idx
            predictions.append(
                PlacePredictionSchema(
                    place_id=f"osm_{props.get('osm_type', 'N')}_{osm_id}",
                    primary_text=str(name),
                    secondary_text=secondary,
                    full_address=full_address,
                    lat=lat,
                    lng=lng,
                    state_code=props.get("state"),
                )
            )
        if state_key or country_key:
            predictions = self._rank_by_state_then_country(predictions, state_key, country_key)
        return predictions[:6]

    async def _autocomplete_via_nominatim(
        self,
        query: str,
        state_key: str = "",
        country_key: str = "",
    ) -> list[PlacePredictionSchema]:
        """Secondary free OpenStreetMap Nominatim search fallback if Photon is unavailable."""
        try:
            async with httpx.AsyncClient(
                timeout=8.0,
                headers={"User-Agent": "BikeRideApp/0.1 (com.bikeride.app)"},
            ) as client:
                resp = await client.get(
                    "https://nominatim.openstreetmap.org/search",
                    params={
                        "q": query,
                        "format": "jsonv2",
                        "addressdetails": 1,
                        "limit": 8,
                        "accept-language": "en",
                    },
                )
                resp.raise_for_status()
                items = resp.json()
        except Exception as exc:
            logger.warning("Nominatim autocomplete failed: %s", exc)
            return []

        predictions: list[PlacePredictionSchema] = []
        for idx, item in enumerate(items):
            addr = item.get("address") or {}
            name = item.get("name") or addr.get("road") or addr.get("city") or query
            secondary_parts = [
                p
                for p in (
                    addr.get("city") or addr.get("town") or addr.get("village"),
                    addr.get("state"),
                    addr.get("country"),
                )
                if p and p != name
            ]
            secondary = ", ".join(dict.fromkeys(secondary_parts))
            full_address = item.get("display_name") or f"{name}, {secondary}".strip(", ")
            predictions.append(
                PlacePredictionSchema(
                    place_id=f"nom_{item.get('place_id', idx)}",
                    primary_text=str(name),
                    secondary_text=secondary,
                    full_address=str(full_address)[:500],
                    lat=float(item["lat"]),
                    lng=float(item["lon"]),
                    state_code=addr.get("state"),
                )
            )
        if state_key or country_key:
            predictions = self._rank_by_state_then_country(predictions, state_key, country_key)
        return predictions[:6]

    async def reverse_geocode(self, lat: float, lng: float) -> PlaceInputSchema:
        """Resolve a tapped map coordinate into a human-readable address & state code."""
        cache_key = f"rev:{round(lat, 4)}:{round(lng, 4)}"
        cached = self._get_cached(cache_key)
        if cached is not None:
            return cached

        if self._use_google:
            try:
                async with httpx.AsyncClient(timeout=8.0) as client:
                    resp = await client.get(
                        "https://maps.googleapis.com/maps/api/geocode/json",
                        params={"latlng": f"{lat},{lng}", "key": self._settings.google_maps_api_key},
                    )
                    resp.raise_for_status()
                    results = resp.json().get("results", [])
                if results:
                    top = results[0]
                    state_code = None
                    country = None
                    for comp in top.get("address_components", []):
                        types = comp.get("types", [])
                        if "administrative_area_level_1" in types:
                            state_code = comp.get("long_name") or comp.get("short_name")
                        if "country" in types:
                            country = comp.get("long_name") or comp.get("short_name")
                    resolved = PlaceInputSchema(
                        place_id=top.get("place_id", f"geo_{round(lat, 5)}_{round(lng, 5)}"),
                        address=top.get("formatted_address", f"{lat:.4f}, {lng:.4f}"),
                        lat=lat,
                        lng=lng,
                        state_code=state_code,
                        country=country,
                    )
                    self._set_cached(cache_key, resolved)
                    return resolved
            except Exception as exc:
                logger.warning("Google reverse geocode failed, falling back to Nominatim: %s", exc)

        try:
            async with httpx.AsyncClient(
                timeout=8.0,
                headers={"User-Agent": "BikeRideApp/0.1 (com.bikeride.app)"},
            ) as client:
                resp = await client.get(
                    "https://nominatim.openstreetmap.org/reverse",
                    params={"lat": lat, "lon": lng, "format": "jsonv2", "accept-language": "en"},
                )
                resp.raise_for_status()
                data = resp.json()
            addr = data.get("address", {})
            short_parts = [
                p
                for p in (
                    data.get("name"),
                    addr.get("road"),
                    addr.get("suburb") or addr.get("neighbourhood"),
                    addr.get("city") or addr.get("town") or addr.get("village"),
                    addr.get("state"),
                )
                if p
            ]
            label = ", ".join(dict.fromkeys(short_parts)) or data.get("display_name") or f"{lat:.4f}, {lng:.4f}"
            resolved = PlaceInputSchema(
                place_id=f"osm_rev_{data.get('place_id', f'{round(lat, 5)}_{round(lng, 5)}')}",
                address=label[:500],
                lat=lat,
                lng=lng,
                state_code=addr.get("state"),
                country=addr.get("country"),
            )
            self._set_cached(cache_key, resolved)
            return resolved
        except Exception as exc:
            logger.warning("Nominatim reverse geocode failed: %s", exc)
            return PlaceInputSchema(
                place_id=f"pin_{round(lat, 5)}_{round(lng, 5)}",
                address=f"Pinned ({lat:.4f}, {lng:.4f})",
                lat=lat,
                lng=lng,
            )

    async def place_details(self, place_id: str, session_token: str | None = None) -> PlaceInputSchema | None:
        cache_key = f"pd:{place_id}"
        cached = self._get_cached(cache_key)
        if cached is not None:
            return cached

        if not self._use_google:
            return None

        headers = {
            "X-Goog-Api-Key": self._settings.google_maps_api_key,
            "X-Goog-FieldMask": "id,formattedAddress,location,addressComponents",
        }
        params = {"sessionToken": session_token} if session_token else {}
        try:
            async with httpx.AsyncClient(timeout=8.0) as client:
                resp = await client.get(
                    f"https://places.googleapis.com/v1/places/{place_id}",
                    headers=headers,
                    params=params,
                )
                resp.raise_for_status()
                data = resp.json()

            location = data.get("location", {})
            state_code = None
            country = None
            for comp in data.get("addressComponents", []):
                types = comp.get("types", [])
                if "administrative_area_level_1" in types:
                    state_code = comp.get("longText") or comp.get("shortText")
                if "country" in types:
                    country = comp.get("longText") or comp.get("shortText")

            result = PlaceInputSchema(
                place_id=data.get("id", place_id),
                address=data.get("formattedAddress", ""),
                lat=float(location["latitude"]),
                lng=float(location["longitude"]),
                state_code=state_code,
                country=country,
            )
            self._set_cached(cache_key, result)
            return result
        except Exception as exc:
            logger.warning("Google Place Details (New) failed (%s); trying legacy Place Details.", exc)

        legacy_params: dict[str, str] = {
            "place_id": place_id,
            "fields": "place_id,formatted_address,geometry,address_component",
            "key": self._settings.google_maps_api_key,
        }
        if session_token:
            legacy_params["sessiontoken"] = session_token
        async with httpx.AsyncClient(timeout=8.0) as client:
            resp = await client.get(
                "https://maps.googleapis.com/maps/api/place/details/json",
                params=legacy_params,
            )
            resp.raise_for_status()
            payload = resp.json()

        res_data = payload.get("result")
        if not res_data:
            return None
        loc = res_data.get("geometry", {}).get("location", {})
        state_code = None
        country = None
        for comp in res_data.get("address_components", []):
            types = comp.get("types", [])
            if "administrative_area_level_1" in types:
                state_code = comp.get("long_name") or comp.get("short_name")
            if "country" in types:
                country = comp.get("long_name") or comp.get("short_name")

        result = PlaceInputSchema(
            place_id=res_data.get("place_id", place_id),
            address=res_data.get("formatted_address", ""),
            lat=float(loc["lat"]),
            lng=float(loc["lng"]),
            state_code=state_code,
            country=country,
        )
        self._set_cached(cache_key, result)
        return result

    async def compute_route_preview(
        self,
        start: PlaceInputSchema,
        destination: PlaceInputSchema,
        boarding_points: list[PlaceInputSchema],
    ) -> RoutePreviewResponse:
        cache_payload = json.dumps(
            {
                "s": [round(start.lat, 5), round(start.lng, 5)],
                "d": [round(destination.lat, 5), round(destination.lng, 5)],
                "b": [[round(bp.lat, 5), round(bp.lng, 5)] for bp in boarding_points],
            },
            sort_keys=True,
        )
        cache_key = f"rt:{hashlib.sha256(cache_payload.encode()).hexdigest()}"
        cached = self._get_cached(cache_key)
        if cached is not None:
            return cached

        if self._use_google:
            try:
                result = await self._compute_via_google_routes(start, destination, boarding_points)
                self._set_cached(cache_key, result)
                return result
            except Exception as exc:  # pragma: no cover - network fallback
                logger.warning("Google Routes API failed, trying OSRM road routing: %s", exc)

        try:
            result = await self._compute_via_osrm(start, destination, boarding_points)
            self._set_cached(cache_key, result)
            return result
        except Exception as exc:  # pragma: no cover - offline/test fallback
            logger.warning("OSRM routing failed, falling back to geodesic estimate: %s", exc)

        result = self._compute_geodesic_fallback(start, destination, boarding_points)
        self._set_cached(cache_key, result)
        return result

    async def _compute_via_google_routes(
        self,
        start: PlaceInputSchema,
        destination: PlaceInputSchema,
        boarding_points: list[PlaceInputSchema],
    ) -> RoutePreviewResponse:
        body: dict = {
            "origin": {"location": {"latLng": {"latitude": start.lat, "longitude": start.lng}}},
            "destination": {"location": {"latLng": {"latitude": destination.lat, "longitude": destination.lng}}},
            "travelMode": "TWO_WHEELER",
            "routingPreference": "TRAFFIC_AWARE",
        }
        if boarding_points:
            body["intermediates"] = [
                {"location": {"latLng": {"latitude": bp.lat, "longitude": bp.lng}}} for bp in boarding_points
            ]

        headers = {
            "X-Goog-Api-Key": self._settings.google_maps_api_key,
            "X-Goog-FieldMask": (
                "routes.duration,routes.distanceMeters,routes.polyline.encodedPolyline,"
                "routes.legs.distanceMeters,"
                "routes.legs.steps.distanceMeters,routes.legs.steps.staticDuration,"
                "routes.legs.steps.navigationInstruction,routes.legs.steps.startLocation"
            ),
        }
        async with httpx.AsyncClient(timeout=10.0) as client:
            resp = await client.post(
                "https://routes.googleapis.com/directions/v2:computeRoutes",
                json=body,
                headers=headers,
            )
            resp.raise_for_status()
            data = resp.json()

        routes = data.get("routes", [])
        if not routes:
            return self._compute_geodesic_fallback(start, destination, boarding_points)

        route = routes[0]
        total_distance_m = max(1, int(route.get("distanceMeters", 1)))
        raw_duration = str(route.get("duration", "1800s")).rstrip("s")
        google_duration_sec = max(60, int(float(raw_duration)))
        polyline = route.get("polyline", {}).get("encodedPolyline", "")
        legs = route.get("legs", [])

        steps: list[NavigationStepSchema] = []
        for leg in legs:
            for st in leg.get("steps", []):
                nav = st.get("navigationInstruction") or {}
                instruction = nav.get("instructions") or "Continue straight"
                maneuver = nav.get("maneuver") or "STRAIGHT"
                loc = (st.get("startLocation") or {}).get("latLng") or {}
                step_dur = str(st.get("staticDuration", "30s")).rstrip("s")
                steps.append(
                    NavigationStepSchema(
                        instruction=instruction,
                        maneuver=maneuver,
                        distance_meters=int(st.get("distanceMeters", 0)),
                        duration_sec=max(1, int(float(step_dur))),
                        start_lat=float(loc.get("latitude", start.lat)),
                        start_lng=float(loc.get("longitude", start.lng)),
                    )
                )

        progress_items: list[BoardingPointProgressSchema] = []
        cumulative_m = 0
        for idx, bp in enumerate(boarding_points):
            if idx < len(legs):
                cumulative_m += int(legs[idx].get("distanceMeters", 0))
            ratio = round(min(1.0, max(0.0, cumulative_m / total_distance_m)), 4)
            progress_items.append(
                BoardingPointProgressSchema(
                    place_id=bp.place_id,
                    address=bp.address,
                    lat=bp.lat,
                    lng=bp.lng,
                    route_progress_ratio=ratio,
                    is_eligible_for_boarding=ratio <= self._settings.max_boarding_route_progress_ratio,
                )
            )

        return RoutePreviewResponse(
            encoded_polyline=polyline,
            distance_meters=total_distance_m,
            google_duration_sec=google_duration_sec,
            default_estimated_duration_sec=self.compute_default_eta_sec(google_duration_sec),
            boarding_points=progress_items,
            max_allowed_progress_ratio=self._settings.max_boarding_route_progress_ratio,
            steps=steps,
        )

    async def _compute_via_osrm(
        self,
        start: PlaceInputSchema,
        destination: PlaceInputSchema,
        boarding_points: list[PlaceInputSchema],
    ) -> RoutePreviewResponse:
        """Road-snapped OSRM routing fallback returning real polylines & turn-by-turn steps."""
        waypoints = [start, *boarding_points, destination]
        coords = ";".join(f"{wp.lng},{wp.lat}" for wp in waypoints)
        async with httpx.AsyncClient(
            timeout=6.0,
            headers={"User-Agent": "BikeRideApp/0.1 (com.bikeride.app)"},
        ) as client:
            resp = await client.get(
                f"https://router.project-osrm.org/route/v1/driving/{coords}",
                params={"overview": "full", "geometries": "polyline", "steps": "true"},
            )
            resp.raise_for_status()
            data = resp.json()

        routes = data.get("routes") or []
        if not routes:
            raise ValueError("OSRM returned no routes")

        route = routes[0]
        total_distance_m = max(1, int(round(float(route.get("distance", 1)))))
        google_duration_sec = max(60, int(round(float(route.get("duration", 300)))))
        polyline = str(route.get("geometry", ""))
        legs = route.get("legs", [])

        steps: list[NavigationStepSchema] = []
        for leg in legs:
            for st in leg.get("steps", []):
                man = st.get("maneuver") or {}
                m_type = str(man.get("type", "continue")).lower()
                modifier = str(man.get("modifier", "")).lower()
                road_name = str(st.get("name") or "").strip()
                maneuver_code = self._map_osrm_maneuver(m_type, modifier)
                instruction = self._format_osrm_instruction(m_type, modifier, road_name)
                loc = man.get("location") or [start.lng, start.lat]
                steps.append(
                    NavigationStepSchema(
                        instruction=instruction,
                        maneuver=maneuver_code,
                        distance_meters=max(0, int(round(float(st.get("distance", 0))))),
                        duration_sec=max(1, int(round(float(st.get("duration", 1))))),
                        start_lat=float(loc[1]),
                        start_lng=float(loc[0]),
                    )
                )

        progress_items: list[BoardingPointProgressSchema] = []
        cumulative_m = 0.0
        for idx, bp in enumerate(boarding_points):
            if idx < len(legs):
                cumulative_m += float(legs[idx].get("distance", 0.0))
            ratio = round(min(1.0, max(0.0, cumulative_m / total_distance_m)), 4)
            progress_items.append(
                BoardingPointProgressSchema(
                    place_id=bp.place_id,
                    address=bp.address,
                    lat=bp.lat,
                    lng=bp.lng,
                    route_progress_ratio=ratio,
                    is_eligible_for_boarding=ratio <= self._settings.max_boarding_route_progress_ratio,
                )
            )

        return RoutePreviewResponse(
            encoded_polyline=polyline,
            distance_meters=total_distance_m,
            google_duration_sec=google_duration_sec,
            default_estimated_duration_sec=self.compute_default_eta_sec(google_duration_sec),
            boarding_points=progress_items,
            max_allowed_progress_ratio=self._settings.max_boarding_route_progress_ratio,
            steps=steps,
        )

    @staticmethod
    def _map_osrm_maneuver(m_type: str, modifier: str) -> str:
        if m_type == "arrive":
            return "ARRIVE"
        if m_type in ("roundabout", "rotary"):
            return "ROUNDABOUT"
        if m_type == "merge":
            return "MERGE"
        if "left" in modifier:
            return "TURN_LEFT"
        if "right" in modifier:
            return "TURN_RIGHT"
        return "STRAIGHT"

    @staticmethod
    def _format_osrm_instruction(m_type: str, modifier: str, road_name: str) -> str:
        suffix = f" onto {road_name}" if road_name else ""
        if m_type == "depart":
            return f"Head {modifier or 'forward'}{suffix}".strip()
        if m_type == "arrive":
            return "Arrive at destination"
        if m_type in ("roundabout", "rotary"):
            return f"Take roundabout{suffix}"
        if "left" in modifier:
            return f"Turn {modifier}{suffix}"
        if "right" in modifier:
            return f"Turn {modifier}{suffix}"
        return f"Continue straight{suffix}"

    def _compute_geodesic_fallback(
        self,
        start: PlaceInputSchema,
        destination: PlaceInputSchema,
        boarding_points: list[PlaceInputSchema],
    ) -> RoutePreviewResponse:
        waypoints = [start, *boarding_points, destination]
        leg_distances_km: list[float] = []
        for idx in range(len(waypoints) - 1):
            a, b = waypoints[idx], waypoints[idx + 1]
            # Road factor 1.25x over straight line
            leg_distances_km.append(max(0.1, haversine_km(a.lat, a.lng, b.lat, b.lng) * 1.25))

        total_km = max(0.2, sum(leg_distances_km))
        total_distance_m = int(round(total_km * 1000))
        google_duration_sec = max(300, int(round((total_km / self._AVERAGE_GROUP_CRUISE_KMH) * 3600)))

        progress_items: list[BoardingPointProgressSchema] = []
        cumulative_km = 0.0
        for idx, bp in enumerate(boarding_points):
            cumulative_km += leg_distances_km[idx]
            ratio = round(min(1.0, max(0.0, cumulative_km / total_km)), 4)
            progress_items.append(
                BoardingPointProgressSchema(
                    place_id=bp.place_id,
                    address=bp.address,
                    lat=bp.lat,
                    lng=bp.lng,
                    route_progress_ratio=ratio,
                    is_eligible_for_boarding=ratio <= self._settings.max_boarding_route_progress_ratio,
                )
            )

        return RoutePreviewResponse(
            encoded_polyline="",
            distance_meters=total_distance_m,
            google_duration_sec=google_duration_sec,
            default_estimated_duration_sec=self.compute_default_eta_sec(google_duration_sec),
            boarding_points=progress_items,
            max_allowed_progress_ratio=self._settings.max_boarding_route_progress_ratio,
        )
