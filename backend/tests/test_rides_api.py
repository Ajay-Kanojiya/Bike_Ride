import math
from datetime import UTC, datetime, timedelta

import pytest
from httpx import AsyncClient
from sqlalchemy import update

from app.core.config import Settings, get_settings
from app.models.ride import Ride


def _auth_headers(uid: str, email: str | None = None) -> dict[str, str]:
    headers = {"X-Dev-Firebase-Uid": uid}
    if email:
        headers["X-Dev-Email"] = email
    return headers


async def _complete_profile(
    client: AsyncClient,
    uid: str,
    name: str,
    phone: str,
    gender: str,
    age: int = 26,
) -> dict:
    resp = await client.put(
        "/api/v1/users/me/profile",
        headers=_auth_headers(uid),
        json={
            "phone_number": phone,
            "email": f"{uid}@example.com",
            "full_name": name,
            "age": age,
            "gender": gender,
        },
    )
    assert resp.status_code == 200
    bike_resp = await client.post(
        "/api/v1/users/me/bikes",
        headers=_auth_headers(uid),
        json={"make": "Royal Enfield", "model": "Interceptor 650", "year": 2024, "engine_cc": 648},
    )
    assert bike_resp.status_code == 201
    me = await client.get("/api/v1/users/me", headers=_auth_headers(uid))
    assert me.status_code == 200
    data = me.json()
    assert data["is_profile_complete"] is True
    return data


@pytest.mark.asyncio
async def test_route_preview_eta_plus_20_and_boarding_60_percent_cutoff(client: AsyncClient):
    # Start (0,0) -> Dest (0, 1.0) (~111km east).
    # Boarding point A at (0, 0.30) -> ~30% progress (eligible <= 60%)
    # Boarding point B at (0, 0.75) -> ~75% progress (ineligible > 60%)
    resp = await client.post(
        "/api/v1/maps/route-preview",
        headers=_auth_headers("host_1"),
        json={
            "start": {"place_id": "p_start", "address": "Start City", "lat": 12.9716, "lng": 77.5946},
            "destination": {"place_id": "p_dest", "address": "Dest Hills", "lat": 12.9716, "lng": 78.5946},
            "boarding_points": [
                {"place_id": "p_bp1", "address": "Midpoint 30%", "lat": 12.9716, "lng": 77.8946},
                {"place_id": "p_bp2", "address": "Latepoint 75%", "lat": 12.9716, "lng": 78.3446},
            ],
        },
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["default_estimated_duration_sec"] == math.ceil(data["google_duration_sec"] * 1.2)
    assert data["boarding_points"][0]["is_eligible_for_boarding"] is True
    assert data["boarding_points"][1]["is_eligible_for_boarding"] is False


@pytest.mark.asyncio
async def test_host_rejects_boarding_point_past_60_percent(client: AsyncClient):
    await _complete_profile(client, "host_bp", "Aarav", "+919900112233", "MALE")
    scheduled = (datetime.now(UTC) + timedelta(hours=3)).isoformat()

    resp = await client.post(
        "/api/v1/rides",
        headers=_auth_headers("host_bp"),
        json={
            "title": "Nandi Sunrise Loop",
            "start": {"place_id": "s1", "address": "Hebbal", "lat": 12.9716, "lng": 77.5946},
            "destination": {"place_id": "d1", "address": "Kolar", "lat": 12.9716, "lng": 78.5946},
            "boarding_points": [
                {"place_id": "late", "address": "Too Late Stop", "lat": 12.9716, "lng": 78.35},
            ],
            "scheduled_at": scheduled,
            "max_riders": 6,
            "gender_preference": "ANY",
            "join_mode": "INSTANT",
        },
    )
    assert resp.status_code == 400
    assert "60%" in resp.json()["detail"]


@pytest.mark.asyncio
async def test_nearby_30km_discovery_matches_start_and_eligible_boarding_point(client: AsyncClient):
    await _complete_profile(client, "host_geo", "Riya", "+919900110001", "FEMALE")
    scheduled = (datetime.now(UTC) + timedelta(hours=2)).isoformat()

    # Ride 1: Starts 40km west of user, has boarding point at 40% (~5km from user!)
    # User location: (12.9716, 77.95)
    # Ride 1 start: (12.9716, 77.55) (~43km away), bp at (12.9716, 77.95) (~40% along route to 78.55)
    r1 = await client.post(
        "/api/v1/rides",
        headers=_auth_headers("host_geo"),
        json={
            "title": "Highway Breakfast Run",
            "start": {"place_id": "s1", "address": "West Start", "lat": 12.9716, "lng": 77.55},
            "destination": {"place_id": "d1", "address": "East Peak", "lat": 12.9716, "lng": 78.55},
            "boarding_points": [
                {"place_id": "bp1", "address": "Midway Plaza", "lat": 12.9716, "lng": 77.95},
            ],
            "scheduled_at": scheduled,
            "max_riders": 8,
            "gender_preference": "ANY",
            "join_mode": "INSTANT",
        },
    )
    assert r1.status_code == 201

    # Ride 2: Far away (> 100km away)
    r2 = await client.post(
        "/api/v1/rides",
        headers=_auth_headers("host_geo"),
        json={
            "title": "Distant Coastal Run",
            "start": {"place_id": "s2", "address": "Far Start", "lat": 15.0, "lng": 74.0},
            "destination": {"place_id": "d2", "address": "Far End", "lat": 15.5, "lng": 74.0},
            "scheduled_at": scheduled,
            "max_riders": 8,
            "gender_preference": "ANY",
            "join_mode": "INSTANT",
        },
    )
    assert r2.status_code == 201

    start_window = (datetime.now(UTC) - timedelta(hours=1)).isoformat()
    end_window = (datetime.now(UTC) + timedelta(hours=12)).isoformat()
    nearby = await client.get(
        "/api/v1/rides/nearby",
        headers=_auth_headers("host_geo"),
        params={
            "lat": 12.9716,
            "lng": 77.96,
            "radius_km": 30,
            "start_date": start_window,
            "end_date": end_window,
        },
    )
    assert nearby.status_code == 200
    rides = nearby.json()
    assert len(rides) == 1
    assert rides[0]["title"] == "Highway Breakfast Run"


@pytest.mark.asyncio
async def test_join_request_gender_counts_and_cancel_alerts_host(client: AsyncClient):
    await _complete_profile(client, "host_nb", "Sam", "+919900220001", "NON_BINARY")
    rider_nb = await _complete_profile(client, "rider_nb", "Alex", "+919900220002", "NON_BINARY")
    await _complete_profile(client, "rider_f", "Maya", "+919900220003", "FEMALE")

    scheduled = (datetime.now(UTC) + timedelta(hours=4)).isoformat()
    created = await client.post(
        "/api/v1/rides",
        headers=_auth_headers("host_nb"),
        json={
            "title": "Twilight Ridge Ride",
            "start": {"place_id": "s1", "address": "Central", "lat": 12.97, "lng": 77.59},
            "destination": {"place_id": "d1", "address": "Ridge", "lat": 13.30, "lng": 77.68},
            "scheduled_at": scheduled,
            "max_riders": 3,
            "gender_preference": "ANY",
            "join_mode": "REQUEST_REQUIRED",
        },
    )
    assert created.status_code == 201
    ride_id = created.json()["id"]
    assert created.json()["gender_breakdown"]["non_binary"] == 1

    # Rider requests to join
    req = await client.post(
        f"/api/v1/rides/{ride_id}/join",
        headers=_auth_headers("rider_nb"),
        json={},
    )
    assert req.status_code == 200
    assert req.json()["viewer_participation_status"] == "PENDING"
    assert req.json()["current_riders_count"] == 1

    # Host approves request
    approved = await client.post(
        f"/api/v1/rides/{ride_id}/requests/{rider_nb['id']}/approve",
        headers=_auth_headers("host_nb"),
    )
    assert approved.status_code == 200
    assert approved.json()["current_riders_count"] == 2
    assert approved.json()["gender_breakdown"]["non_binary"] == 2

    # Rider cancels -> decrements count and alerts host
    cancelled = await client.post(
        f"/api/v1/rides/{ride_id}/cancel",
        headers=_auth_headers("rider_nb"),
    )
    assert cancelled.status_code == 200
    assert cancelled.json()["current_riders_count"] == 1
    assert cancelled.json()["gender_breakdown"]["non_binary"] == 1

    notifs = await client.get("/api/v1/users/me/notifications", headers=_auth_headers("host_nb"))
    assert notifs.status_code == 200
    event_types = [n["event_type"] for n in notifs.json()]
    assert "RIDER_CANCELLED" in event_types
    assert "JOIN_REQUESTED" in event_types


@pytest.mark.asyncio
async def test_expired_favorites_are_hidden_and_pruned(client: AsyncClient, test_session_factory):
    await _complete_profile(client, "host_fav", "Kabir", "+919900330001", "MALE")
    await _complete_profile(client, "rider_fav", "Zoya", "+919900330002", "FEMALE")

    scheduled = (datetime.now(UTC) + timedelta(hours=2)).isoformat()
    created = await client.post(
        "/api/v1/rides",
        headers=_auth_headers("host_fav"),
        json={
            "title": "Coffee Trail",
            "start": {"place_id": "s1", "address": "City", "lat": 12.97, "lng": 77.59},
            "destination": {"place_id": "d1", "address": "Cafe", "lat": 13.10, "lng": 77.60},
            "scheduled_at": scheduled,
            "max_riders": 5,
            "gender_preference": "ANY",
            "join_mode": "INSTANT",
        },
    )
    ride_id = created.json()["id"]

    # Favorite the ride
    fav = await client.post(f"/api/v1/rides/{ride_id}/favorite", headers=_auth_headers("rider_fav"))
    assert fav.status_code == 200
    assert fav.json()["is_favorited"] is True

    active_favs = await client.get("/api/v1/rides/favorites", headers=_auth_headers("rider_fav"))
    assert len(active_favs.json()) == 1

    # Expire the ride in DB
    async with test_session_factory() as session:
        await session.execute(update(Ride).values(expires_at=datetime.now(UTC) - timedelta(minutes=5)))
        await session.commit()

    after_expiry = await client.get("/api/v1/rides/favorites", headers=_auth_headers("rider_fav"))
    assert after_expiry.status_code == 200
    assert after_expiry.json() == []


@pytest.mark.asyncio
async def test_kyc_gate_enforces_when_enabled(test_session_factory):
    from httpx import ASGITransport
    from httpx import AsyncClient as HttpxClient

    from app.core.database import get_db_session
    from app.main import create_app

    app = create_app()
    enforced_settings = Settings(
        database_url="sqlite+aiosqlite:///:memory:",
        dev_auth_bypass=True,
        require_kyc_verification=True,
    )

    async def override_db():
        async with test_session_factory() as session:
            yield session

    app.dependency_overrides[get_db_session] = override_db
    app.dependency_overrides[get_settings] = lambda: enforced_settings

    async with HttpxClient(transport=ASGITransport(app=app), base_url="http://test") as ac:
        await _complete_profile(ac, "unverified_host", "Dev", "+919900440001", "MALE")
        scheduled = (datetime.now(UTC) + timedelta(hours=3)).isoformat()
        resp = await ac.post(
            "/api/v1/rides",
            headers=_auth_headers("unverified_host"),
            json={
                "title": "Blocked Until KYC",
                "start": {"place_id": "s1", "address": "A", "lat": 12.97, "lng": 77.59},
                "destination": {"place_id": "d1", "address": "B", "lat": 13.10, "lng": 77.60},
                "scheduled_at": scheduled,
                "max_riders": 5,
                "gender_preference": "ANY",
                "join_mode": "INSTANT",
            },
        )
        assert resp.status_code == 403
        assert resp.json()["detail"]["code"] == "KYC_REQUIRED"


@pytest.mark.asyncio
async def test_join_by_qr_invite_and_share_live_locations(client: AsyncClient):
    await _complete_profile(client, "host_live", "Vikram", "+919900550001", "MALE")
    await _complete_profile(client, "rider_qr", "Ananya", "+919900550002", "FEMALE")
    await _complete_profile(client, "outsider", "Stranger", "+919900550003", "MALE")

    scheduled = (datetime.now(UTC) + timedelta(hours=1)).isoformat()
    created = await client.post(
        "/api/v1/rides",
        headers=_auth_headers("host_live"),
        json={
            "title": "Lavasa Live Pack Run",
            "start": {"place_id": "s1", "address": "Baner, Pune", "lat": 18.559, "lng": 73.786},
            "destination": {"place_id": "d1", "address": "Lavasa", "lat": 18.405, "lng": 73.506},
            "scheduled_at": scheduled,
            "max_riders": 6,
            "gender_preference": "ANY",
            "join_mode": "REQUEST_REQUIRED",
        },
    )
    assert created.status_code == 201
    ride_data = created.json()
    ride_id = ride_data["id"]
    invite_code = ride_data["invite_code"]
    assert len(invite_code) == 8

    # Outsider cannot view live locations before joining
    denied = await client.get(
        f"/api/v1/rides/{ride_id}/live-locations",
        headers=_auth_headers("outsider"),
    )
    assert denied.status_code == 403

    # Rider scans QR payload (bikeride://join/<CODE>) -> joins and is approved immediately
    joined = await client.post(
        "/api/v1/rides/join-by-invite",
        headers=_auth_headers("rider_qr"),
        json={"invite_code": f"bikeride://join/{invite_code}"},
    )
    assert joined.status_code == 200
    assert joined.json()["viewer_participation_status"] == "APPROVED"
    assert joined.json()["current_riders_count"] == 2

    # Both host and joined rider publish live GPS positions
    p1 = await client.post(
        f"/api/v1/rides/{ride_id}/live-location",
        headers=_auth_headers("host_live"),
        json={"lat": 18.5595, "lng": 73.7865, "heading": 240.0, "speed_mps": 14.5},
    )
    p2 = await client.post(
        f"/api/v1/rides/{ride_id}/live-location",
        headers=_auth_headers("rider_qr"),
        json={"lat": 18.5601, "lng": 73.7871, "heading": 242.0, "speed_mps": 13.8},
    )
    assert p1.status_code == 200
    assert p2.status_code == 200

    # Both riders can see each other's live coordinates on the map
    live_list = await client.get(
        f"/api/v1/rides/{ride_id}/live-locations",
        headers=_auth_headers("rider_qr"),
    )
    assert live_list.status_code == 200
    riders = live_list.json()
    assert len(riders) == 2
    assert {r["full_name"] for r in riders} == {"Vikram", "Ananya"}
