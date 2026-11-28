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


async def _create_ride(client: AsyncClient, host_uid: str, **overrides) -> dict:
    body = {
        "title": "Invite Run",
        "start": {"place_id": "s1", "address": "Baner, Pune", "lat": 18.559, "lng": 73.786},
        "destination": {"place_id": "d1", "address": "Lavasa", "lat": 18.405, "lng": 73.506},
        "scheduled_at": (datetime.now(UTC) + timedelta(hours=3)).isoformat(),
        "max_riders": 4,
        "gender_preference": "ANY",
        "join_mode": "REQUEST_REQUIRED",
    }
    body.update(overrides)
    resp = await client.post("/api/v1/rides", headers=_auth_headers(host_uid), json=body)
    assert resp.status_code == 201, resp.text
    return resp.json()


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
async def test_join_by_qr_invite_and_open_live_session(client: AsyncClient, realtime):
    await _complete_profile(client, "host_live", "Vikram", "+919900550001", "MALE")
    await _complete_profile(client, "rider_qr", "Ananya", "+919900550002", "FEMALE")
    await _complete_profile(client, "outsider", "Stranger", "+919900550003", "MALE")

    ride = await _create_ride(client, "host_live", title="Lavasa Live Pack Run", max_riders=6)
    ride_id = ride["id"]
    assert len(ride["invite_code"]) == 8

    denied = await client.post(f"/api/v1/rides/{ride_id}/live-session", headers=_auth_headers("outsider"))
    assert denied.status_code == 403

    # Scanning the QR payload (bikeride://join/<CODE>) approves immediately, even on a request-only ride
    joined = await client.post(
        "/api/v1/rides/join-by-invite",
        headers=_auth_headers("rider_qr"),
        json={"invite_code": f"bikeride://join/{ride['invite_code']}"},
    )
    assert joined.status_code == 200
    assert joined.json()["viewer_participation_status"] == "APPROVED"

    session = await client.post(f"/api/v1/rides/{ride_id}/live-session", headers=_auth_headers("rider_qr"))
    assert session.status_code == 200
    body = session.json()
    ride_key = f"lavasa-live-pack-run--{ride_id}"
    assert body["ride_key"] == ride_key
    assert body["members_path"] == f"rideMembers/{ride_key}"
    assert body["riders_path"] == f"liveRides/{ride_key}/riders"
    assert body["my_uid"] == "rider_qr"
    assert body["my_rider_key"] == "ananya--rider_qr"
    synced = realtime.members[ride_id]
    assert set(synced) == {"host_live", "rider_qr"}
    assert synced["host_live"].role == "HOST"
    assert synced["rider_qr"].name == "Ananya"


@pytest.mark.asyncio
async def test_live_access_is_revoked_on_cancel_and_cleared_when_ride_ends(client: AsyncClient, realtime):
    await _complete_profile(client, "host_rt", "Kabir", "+919900660001", "MALE")
    await _complete_profile(client, "rider_rt", "Meera", "+919900660002", "FEMALE")

    prefs = await client.put(
        "/api/v1/users/me/map-preferences",
        headers=_auth_headers("rider_rt"),
        json={"marker_icon": "SCOOTER", "marker_color": "#e91e63"},
    )
    assert prefs.status_code == 200
    assert prefs.json()["marker_color"] == "#E91E63"
    bad = await client.put(
        "/api/v1/users/me/map-preferences",
        headers=_auth_headers("rider_rt"),
        json={"marker_icon": "SCOOTER", "marker_color": "pink"},
    )
    assert bad.status_code == 422

    ride_id = (await _create_ride(client, "host_rt", join_mode="INSTANT"))["id"]
    await client.post(f"/api/v1/rides/{ride_id}/join", headers=_auth_headers("rider_rt"), json={})
    await client.post(f"/api/v1/rides/{ride_id}/live-session", headers=_auth_headers("host_rt"))
    assert realtime.members[ride_id]["rider_rt"].marker_icon == "SCOOTER"

    await client.post(f"/api/v1/rides/{ride_id}/cancel", headers=_auth_headers("rider_rt"))
    assert "rider_rt" not in realtime.members[ride_id]

    started = await client.post(f"/api/v1/rides/{ride_id}/start", headers=_auth_headers("host_rt"))
    assert started.status_code == 200
    completed = await client.post(f"/api/v1/rides/{ride_id}/complete", headers=_auth_headers("host_rt"))
    assert completed.status_code == 200
    assert ride_id in realtime.cleared
    ended = await client.post(f"/api/v1/rides/{ride_id}/live-session", headers=_auth_headers("host_rt"))
    assert ended.status_code == 409


@pytest.mark.asyncio
async def test_active_rides_lists_in_progress_rides_for_approved_members_only(client: AsyncClient):
    await _complete_profile(client, "host_act", "Arjun", "+919900770001", "MALE")
    await _complete_profile(client, "rider_act", "Isha", "+919900770002", "FEMALE")
    await _complete_profile(client, "other_act", "Dev", "+919900770003", "MALE")

    scheduled = (datetime.now(UTC) + timedelta(hours=1)).isoformat()
    created = await client.post(
        "/api/v1/rides",
        headers=_auth_headers("host_act"),
        json={
            "title": "Resume Run",
            "start": {"place_id": "s1", "address": "Baner, Pune", "lat": 18.559, "lng": 73.786},
            "destination": {"place_id": "d1", "address": "Lavasa", "lat": 18.405, "lng": 73.506},
            "scheduled_at": scheduled,
            "max_riders": 4,
            "gender_preference": "ANY",
            "join_mode": "INSTANT",
        },
    )
    ride_id = created.json()["id"]
    joined = await client.post(f"/api/v1/rides/{ride_id}/join", headers=_auth_headers("rider_act"), json={})
    assert joined.status_code == 200

    before = await client.get("/api/v1/rides/active", headers=_auth_headers("rider_act"))
    assert before.status_code == 200
    assert before.json() == []

    started = await client.post(f"/api/v1/rides/{ride_id}/start", headers=_auth_headers("host_act"))
    assert started.status_code == 200

    for uid in ("host_act", "rider_act"):
        active = await client.get("/api/v1/rides/active", headers=_auth_headers(uid))
        assert active.status_code == 200
        assert [r["id"] for r in active.json()] == [ride_id]
        assert active.json()[0]["status"] == "IN_PROGRESS"

    outsider = await client.get("/api/v1/rides/active", headers=_auth_headers("other_act"))
    assert outsider.json() == []


@pytest.mark.asyncio
async def test_host_can_delete_scheduled_ride_and_riders_are_alerted(client: AsyncClient):
    await _complete_profile(client, "host_del", "Neel", "+919900880001", "MALE")
    await _complete_profile(client, "rider_del", "Tara", "+919900880002", "FEMALE")

    scheduled = (datetime.now(UTC) + timedelta(hours=2)).isoformat()
    created = await client.post(
        "/api/v1/rides",
        headers=_auth_headers("host_del"),
        json={
            "title": "Doomed Run",
            "start": {"place_id": "s1", "address": "Baner, Pune", "lat": 18.559, "lng": 73.786},
            "destination": {"place_id": "d1", "address": "Lavasa", "lat": 18.405, "lng": 73.506},
            "scheduled_at": scheduled,
            "max_riders": 4,
            "gender_preference": "ANY",
            "join_mode": "INSTANT",
        },
    )
    ride = created.json()
    ride_id = ride["id"]
    joined = await client.post(f"/api/v1/rides/{ride_id}/join", headers=_auth_headers("rider_del"), json={})
    assert joined.status_code == 200

    not_host = await client.delete(f"/api/v1/rides/{ride_id}", headers=_auth_headers("rider_del"))
    assert not_host.status_code == 403

    deleted = await client.delete(f"/api/v1/rides/{ride_id}", headers=_auth_headers("host_del"))
    assert deleted.status_code == 204

    nearby = await client.get(
        "/api/v1/rides/nearby",
        headers=_auth_headers("rider_del"),
        params={
            "lat": 18.559,
            "lng": 73.786,
            "radius_km": 30,
            "end_date": (datetime.now(UTC) + timedelta(days=2)).isoformat(),
        },
    )
    assert ride_id not in [r["id"] for r in nearby.json()]

    rejoin = await client.post(
        "/api/v1/rides/join-by-invite",
        headers=_auth_headers("rider_del"),
        json={"invite_code": ride["invite_code"]},
    )
    assert rejoin.status_code >= 400

    alerts = await client.get("/api/v1/users/me/notifications", headers=_auth_headers("rider_del"))
    assert "RIDE_CANCELLED" in [a["event_type"] for a in alerts.json()]

    again = await client.delete(f"/api/v1/rides/{ride_id}", headers=_auth_headers("host_del"))
    assert again.status_code == 409


@pytest.mark.asyncio
async def test_host_can_delete_in_progress_ride_and_live_data_is_cleared(client: AsyncClient, realtime):
    await _complete_profile(client, "host_live_del", "Omkar", "+919900880011", "MALE")
    await _complete_profile(client, "rider_live_del", "Isha", "+919900880012", "FEMALE")
    created = await client.post(
        "/api/v1/rides",
        headers=_auth_headers("host_live_del"),
        json={
            "title": "Started Then Scrapped",
            "start": {"place_id": "s1", "address": "Baner, Pune", "lat": 18.559, "lng": 73.786},
            "destination": {"place_id": "d1", "address": "Lavasa", "lat": 18.405, "lng": 73.506},
            "scheduled_at": (datetime.now(UTC) + timedelta(minutes=30)).isoformat(),
            "max_riders": 4,
            "gender_preference": "ANY",
            "join_mode": "INSTANT",
        },
    )
    ride_id = created.json()["id"]
    await client.post(f"/api/v1/rides/{ride_id}/join", headers=_auth_headers("rider_live_del"), json={})
    assert (
        await client.post(f"/api/v1/rides/{ride_id}/start", headers=_auth_headers("host_live_del"))
    ).status_code == 200
    session = await client.post(f"/api/v1/rides/{ride_id}/live-session", headers=_auth_headers("rider_live_del"))
    assert session.status_code == 200

    deleted = await client.delete(f"/api/v1/rides/{ride_id}", headers=_auth_headers("host_live_del"))
    assert deleted.status_code == 204
    assert ride_id in realtime.cleared
    active = await client.get("/api/v1/rides/active", headers=_auth_headers("rider_live_del"))
    assert active.json() == []
    alerts = await client.get("/api/v1/users/me/notifications", headers=_auth_headers("rider_live_del"))
    assert "RIDE_CANCELLED" in [a["event_type"] for a in alerts.json()]


async def _create_instant_ride(client: AsyncClient, host_uid: str, title: str, visibility: str = "PUBLIC") -> dict:
    created = await client.post(
        "/api/v1/rides",
        headers=_auth_headers(host_uid),
        json={
            "title": title,
            "start": {"place_id": "s1", "address": "Baner, Pune", "lat": 18.559, "lng": 73.786},
            "destination": {"place_id": "d1", "address": "Lavasa", "lat": 18.405, "lng": 73.506},
            "scheduled_at": (datetime.now(UTC) + timedelta(minutes=30)).isoformat(),
            "max_riders": 4,
            "gender_preference": "ANY",
            "join_mode": "INSTANT",
            "visibility": visibility,
        },
    )
    assert created.status_code == 201, created.text
    return created.json()


@pytest.mark.asyncio
async def test_one_live_ride_at_a_time_and_exit_removes_it(client: AsyncClient):
    await _complete_profile(client, "host_one_a", "Arun", "+919900770001", "MALE")
    await _complete_profile(client, "host_one_b", "Bela", "+919900770002", "FEMALE")
    await _complete_profile(client, "host_one_c", "Chet", "+919900770003", "MALE")
    await _complete_profile(client, "rider_one", "Dev", "+919900770004", "MALE")
    ride_a = await _create_instant_ride(client, "host_one_a", "Ride A")
    ride_b = await _create_instant_ride(client, "host_one_b", "Ride B")
    ride_c = await _create_instant_ride(client, "host_one_c", "Ride C")
    for ride in (ride_a, ride_b):
        joined = await client.post(f"/api/v1/rides/{ride['id']}/join", headers=_auth_headers("rider_one"), json={})
        assert joined.status_code == 200
    await client.post(f"/api/v1/rides/{ride_a['id']}/start", headers=_auth_headers("host_one_a"))
    await client.post(f"/api/v1/rides/{ride_b['id']}/start", headers=_auth_headers("host_one_b"))
    await client.post(f"/api/v1/rides/{ride_c['id']}/start", headers=_auth_headers("host_one_c"))

    # Both hosts started, but Home only gets one live ride (the latest started).
    active = await client.get("/api/v1/rides/active", headers=_auth_headers("rider_one"))
    assert [r["id"] for r in active.json()] == [ride_b["id"]]

    # Can't hop into a third live ride while still in one.
    hop = await client.post(
        "/api/v1/rides/join-by-invite",
        headers=_auth_headers("rider_one"),
        json={"invite_code": ride_c["invite_code"]},
    )
    assert hop.status_code == 409

    # Host A can't start another ride while theirs is live.
    ride_a2 = await _create_instant_ride(client, "host_one_a", "Ride A2")
    second = await client.post(f"/api/v1/rides/{ride_a2['id']}/start", headers=_auth_headers("host_one_a"))
    assert second.status_code == 409

    # Exiting both rides clears the "ride in progress" card.
    for ride in (ride_b, ride_a):
        exited = await client.post(f"/api/v1/rides/{ride['id']}/cancel", headers=_auth_headers("rider_one"))
        assert exited.status_code == 200
    active = await client.get("/api/v1/rides/active", headers=_auth_headers("rider_one"))
    assert active.json() == []
    alerts = await client.get("/api/v1/users/me/notifications", headers=_auth_headers("host_one_b"))
    assert "RIDER_CANCELLED" in [a["event_type"] for a in alerts.json()]


@pytest.mark.asyncio
async def test_riders_can_still_be_invited_after_the_ride_starts(client: AsyncClient):
    await _complete_profile(client, "host_live_inv", "Mira", "+919900660001", "FEMALE")
    early = await _complete_profile(client, "early_inv", "Nikhil", "+919900660002", "MALE")
    late = await _complete_profile(client, "late_inv", "Ojas", "+919900660003", "MALE")
    await _complete_profile(client, "link_inv", "Pia", "+919900660004", "FEMALE")
    ride = await _create_instant_ride(client, "host_live_inv", "Already Rolling")
    ride_id = ride["id"]
    invited = await client.post(
        f"/api/v1/rides/{ride_id}/invites",
        headers=_auth_headers("host_live_inv"),
        json={"user_ids": [early["id"]]},
    )
    assert invited.status_code == 200
    assert (
        await client.post(f"/api/v1/rides/{ride_id}/start", headers=_auth_headers("host_live_inv"))
    ).status_code == 200

    # Invite sent before the start can still be accepted once the ride is live.
    pending = await client.get("/api/v1/rides/invitations", headers=_auth_headers("early_inv"))
    assert [r["id"] for r in pending.json()] == [ride_id]
    accepted = await client.post(f"/api/v1/rides/{ride_id}/invitation/accept", headers=_auth_headers("early_inv"))
    assert accepted.status_code == 200

    # Host can invite more riders mid-ride.
    late_invite = await client.post(
        f"/api/v1/rides/{ride_id}/invites", headers=_auth_headers("host_live_inv"), json={"user_ids": [late["id"]]}
    )
    assert late_invite.status_code == 200
    late_accept = await client.post(
        f"/api/v1/rides/{ride_id}/invitation/accept", headers=_auth_headers("late_inv")
    )
    assert late_accept.status_code == 200

    # Shared invite link / QR code works while the ride is live.
    via_link = await client.post(
        "/api/v1/rides/join-by-invite",
        headers=_auth_headers("link_inv"),
        json={"invite_code": ride["invite_code"]},
    )
    assert via_link.status_code == 200
    active = await client.get("/api/v1/rides/active", headers=_auth_headers("link_inv"))
    assert [r["id"] for r in active.json()] == [ride_id]


@pytest.mark.asyncio
async def test_live_tab_shows_public_rides_in_progress_nearby(client: AsyncClient):
    await _complete_profile(client, "host_live_pub", "Rhea", "+919900550001", "FEMALE")
    await _complete_profile(client, "host_live_priv", "Sam", "+919900550002", "MALE")
    await _complete_profile(client, "viewer_live", "Tej", "+919900550003", "MALE")
    public_live = await _create_instant_ride(client, "host_live_pub", "Rolling Now")
    upcoming = await _create_instant_ride(client, "host_live_pub", "Later Today")
    private_live = await _create_instant_ride(client, "host_live_priv", "Friends Only", visibility="PRIVATE")
    for host, ride in (("host_live_pub", public_live), ("host_live_priv", private_live)):
        assert (
            await client.post(f"/api/v1/rides/{ride['id']}/start", headers=_auth_headers(host))
        ).status_code == 200

    params = {"lat": 18.559, "lng": 73.786, "radius_km": 30}
    live = await client.get("/api/v1/rides/live-nearby", headers=_auth_headers("viewer_live"), params=params)
    assert live.status_code == 200
    ids = [r["id"] for r in live.json()]
    assert public_live["id"] in ids
    assert upcoming["id"] not in ids
    assert private_live["id"] not in ids
    assert all(r["status"] == "IN_PROGRESS" for r in live.json())

    far = await client.get(
        "/api/v1/rides/live-nearby", headers=_auth_headers("viewer_live"), params={"lat": 28.61, "lng": 77.21}
    )
    assert public_live["id"] not in [r["id"] for r in far.json()]

    upcoming_feed = await client.get(
        "/api/v1/rides/nearby",
        headers=_auth_headers("viewer_live"),
        params={**params, "end_date": (datetime.now(UTC) + timedelta(days=2)).isoformat()},
    )
    assert public_live["id"] not in [r["id"] for r in upcoming_feed.json()]


@pytest.mark.asyncio
async def test_ride_now_starts_private_live_ride_that_riders_join_by_code(client: AsyncClient, realtime):
    await _complete_profile(client, "host_now", "Uday", "+919900440001", "MALE")
    await _complete_profile(client, "rider_now", "Vani", "+919900440002", "FEMALE")
    await _complete_profile(client, "stranger_now", "Wasim", "+919900440003", "MALE")
    started = await client.post(
        "/api/v1/rides/now",
        headers=_auth_headers("host_now"),
        json={
            "start": {"place_id": "here", "address": "Current location", "lat": 18.559, "lng": 73.786},
            "destination": {"place_id": "d1", "address": "Lavasa City, Maharashtra", "lat": 18.405, "lng": 73.506},
        },
    )
    assert started.status_code == 201, started.text
    ride = started.json()
    assert ride["title"] == "Ride to Lavasa City"
    assert ride["status"] == "IN_PROGRESS"
    assert ride["visibility"] == "PRIVATE"
    assert ride["join_mode"] == "INSTANT"
    assert ride["encoded_polyline"]
    assert ride["estimated_duration_sec"] >= ride["google_duration_sec"]

    # Only one live ride at a time for the host.
    again = await client.post(
        "/api/v1/rides/now",
        headers=_auth_headers("host_now"),
        json={
            "start": {"place_id": "here", "address": "Current location", "lat": 18.559, "lng": 73.786},
            "destination": {"place_id": "d2", "address": "Lonavala", "lat": 18.75, "lng": 73.40},
        },
    )
    assert again.status_code == 409

    # Hidden from strangers' Live tab; joinable with the QR / code.
    live = await client.get(
        "/api/v1/rides/live-nearby", headers=_auth_headers("stranger_now"), params={"lat": 18.559, "lng": 73.786}
    )
    assert ride["id"] not in [r["id"] for r in live.json()]
    joined = await client.post(
        "/api/v1/rides/join-by-invite",
        headers=_auth_headers("rider_now"),
        json={"invite_code": ride["invite_code"]},
    )
    assert joined.status_code == 200
    session = await client.post(f"/api/v1/rides/{ride['id']}/live-session", headers=_auth_headers("rider_now"))
    assert session.status_code == 200
    assert set(realtime.members[ride["id"]]) == {"host_now", "rider_now"}


@pytest.mark.asyncio
async def test_private_rides_are_invite_only_and_hidden_from_discovery(client: AsyncClient):
    await _complete_profile(client, "host_priv", "Kiran", "+919900990001", "MALE")
    await _complete_profile(client, "friend_priv", "Riya", "+919900990002", "FEMALE")
    await _complete_profile(client, "stranger_priv", "Om", "+919900990003", "MALE")

    scheduled = (datetime.now(UTC) + timedelta(hours=2)).isoformat()
    created = await client.post(
        "/api/v1/rides",
        headers=_auth_headers("host_priv"),
        json={
            "title": "Friends Only Run",
            "start": {"place_id": "s1", "address": "Baner, Pune", "lat": 18.559, "lng": 73.786},
            "destination": {"place_id": "d1", "address": "Lavasa", "lat": 18.405, "lng": 73.506},
            "scheduled_at": scheduled,
            "max_riders": 4,
            "gender_preference": "ANY",
            "join_mode": "INSTANT",
            "visibility": "PRIVATE",
        },
    )
    assert created.status_code == 201
    ride = created.json()
    assert ride["visibility"] == "PRIVATE"
    ride_id = ride["id"]
    window = {
        "lat": 18.559,
        "lng": 73.786,
        "radius_km": 30,
        "end_date": (datetime.now(UTC) + timedelta(days=2)).isoformat(),
    }

    async def nearby_ids(uid: str) -> list[str]:
        resp = await client.get("/api/v1/rides/nearby", headers=_auth_headers(uid), params=window)
        return [r["id"] for r in resp.json()]

    assert ride_id in await nearby_ids("host_priv")
    assert ride_id not in await nearby_ids("stranger_priv")
    hidden = await client.get(f"/api/v1/rides/{ride_id}", headers=_auth_headers("stranger_priv"))
    assert hidden.status_code == 404
    direct_join = await client.post(
        f"/api/v1/rides/{ride_id}/join", headers=_auth_headers("stranger_priv"), json={}
    )
    assert direct_join.status_code == 403

    invited = await client.post(
        "/api/v1/rides/join-by-invite",
        headers=_auth_headers("friend_priv"),
        json={"invite_code": f"bikeride://join/{ride['invite_code']}"},
    )
    assert invited.status_code == 200
    assert ride_id in await nearby_ids("friend_priv")


@pytest.mark.asyncio
async def test_invite_code_is_only_revealed_to_host_and_approved_members(client: AsyncClient):
    await _complete_profile(client, "host_code", "Varun", "+919900990011", "MALE")
    await _complete_profile(client, "browser_code", "Sana", "+919900990012", "FEMALE")

    scheduled = (datetime.now(UTC) + timedelta(hours=2)).isoformat()
    created = await client.post(
        "/api/v1/rides",
        headers=_auth_headers("host_code"),
        json={
            "title": "Approval Run",
            "start": {"place_id": "s1", "address": "Baner, Pune", "lat": 18.559, "lng": 73.786},
            "destination": {"place_id": "d1", "address": "Lavasa", "lat": 18.405, "lng": 73.506},
            "scheduled_at": scheduled,
            "max_riders": 4,
            "gender_preference": "ANY",
            "join_mode": "REQUEST_REQUIRED",
        },
    )
    ride_id = created.json()["id"]
    assert created.json()["invite_code"]
    assert created.json()["visibility"] == "PUBLIC"

    as_browser = await client.get(f"/api/v1/rides/{ride_id}", headers=_auth_headers("browser_code"))
    assert as_browser.status_code == 200
    assert as_browser.json()["invite_code"] == ""

    requested = await client.post(f"/api/v1/rides/{ride_id}/join", headers=_auth_headers("browser_code"), json={})
    assert requested.json()["viewer_participation_status"] == "PENDING"
    assert requested.json()["invite_code"] == ""


@pytest.mark.asyncio
async def test_host_invites_riders_who_can_accept_or_decline(client: AsyncClient):
    host = await _complete_profile(client, "host_inv", "Aditya", "+919911000001", "MALE")
    friend = await _complete_profile(client, "friend_inv", "Bhavna", "+919911000002", "FEMALE")
    other = await _complete_profile(client, "other_inv", "Chetan", "+919911000003", "MALE")
    assert host["id"]

    ride = await _create_ride(client, "host_inv", invite_user_ids=[friend["id"]], visibility="PRIVATE")
    ride_id = ride["id"]
    statuses = {p["full_name"]: p["status"] for p in ride["participants"]}
    assert statuses["Bhavna"] == "INVITED"

    invitations = await client.get("/api/v1/rides/invitations", headers=_auth_headers("friend_inv"))
    assert [r["id"] for r in invitations.json()] == [ride_id]
    # Invited rider can see the private ride, others cannot
    assert (await client.get(f"/api/v1/rides/{ride_id}", headers=_auth_headers("friend_inv"))).status_code == 200
    assert (await client.get(f"/api/v1/rides/{ride_id}", headers=_auth_headers("other_inv"))).status_code == 404

    accepted = await client.post(f"/api/v1/rides/{ride_id}/invitation/accept", headers=_auth_headers("friend_inv"))
    assert accepted.status_code == 200
    assert accepted.json()["viewer_participation_status"] == "APPROVED"
    assert accepted.json()["current_riders_count"] == 2
    assert (await client.get("/api/v1/rides/invitations", headers=_auth_headers("friend_inv"))).json() == []

    # Host invites another rider after creation, who declines
    invited = await client.post(
        f"/api/v1/rides/{ride_id}/invites", headers=_auth_headers("host_inv"), json={"user_ids": [other["id"]]}
    )
    assert invited.status_code == 200
    declined = await client.post(f"/api/v1/rides/{ride_id}/invitation/decline", headers=_auth_headers("other_inv"))
    assert declined.status_code == 200
    assert declined.json()["viewer_participation_status"] == "DECLINED"

    alerts = await client.get("/api/v1/users/me/notifications", headers=_auth_headers("host_inv"))
    events = [a["event_type"] for a in alerts.json()]
    assert "INVITE_ACCEPTED" in events and "INVITE_DECLINED" in events

    not_host = await client.post(
        f"/api/v1/rides/{ride_id}/invites", headers=_auth_headers("friend_inv"), json={"user_ids": [other["id"]]}
    )
    assert not_host.status_code == 403


@pytest.mark.asyncio
async def test_invites_reserve_seats_and_respect_gender_preference(client: AsyncClient):
    await _complete_profile(client, "host_cap", "Deepa", "+919911000011", "FEMALE")
    f1 = await _complete_profile(client, "f1_cap", "Esha", "+919911000012", "FEMALE")
    f2 = await _complete_profile(client, "f2_cap", "Farah", "+919911000013", "FEMALE")
    await _complete_profile(client, "f3_cap", "Gita", "+919911000014", "FEMALE")
    m1 = await _complete_profile(client, "m1_cap", "Harsh", "+919911000015", "MALE")

    ride = await _create_ride(
        client,
        "host_cap",
        max_riders=3,
        gender_preference="FEMALE_ONLY",
        join_mode="INSTANT",
        invite_user_ids=[f1["id"], f2["id"]],
    )
    ride_id = ride["id"]

    # Host + 2 reserved invites = full; a walk-in rider is turned away
    walk_in = await client.post(f"/api/v1/rides/{ride_id}/join", headers=_auth_headers("f3_cap"), json={})
    assert walk_in.status_code == 409

    wrong_gender = await client.post(
        f"/api/v1/rides/{ride_id}/invites", headers=_auth_headers("host_cap"), json={"user_ids": [m1["id"]]}
    )
    assert wrong_gender.status_code == 400

    # Declining frees the reserved seat
    await client.post(f"/api/v1/rides/{ride_id}/invitation/decline", headers=_auth_headers("f2_cap"))
    walk_in_again = await client.post(f"/api/v1/rides/{ride_id}/join", headers=_auth_headers("f3_cap"), json={})
    assert walk_in_again.status_code == 200


@pytest.mark.asyncio
async def test_recent_riders_and_exact_phone_search(client: AsyncClient):
    await _complete_profile(client, "host_rr", "Ishan", "+919911000021", "MALE")
    await _complete_profile(client, "buddy_rr", "Jaya", "+919911000022", "FEMALE")
    await _complete_profile(client, "stranger_rr", "Kunal", "+919911000023", "MALE")

    ride = await _create_ride(client, "host_rr", join_mode="INSTANT")
    joined = await client.post(f"/api/v1/rides/{ride['id']}/join", headers=_auth_headers("buddy_rr"), json={})
    assert joined.status_code == 200

    recent = await client.get("/api/v1/users/me/recent-riders", headers=_auth_headers("host_rr"))
    assert [r["full_name"] for r in recent.json()] == ["Jaya"]
    assert "phone_number" not in recent.json()[0]

    search = "/api/v1/users/search"
    by_local = await client.get(search, headers=_auth_headers("host_rr"), params={"phone": "99110 00023"})
    assert [r["full_name"] for r in by_local.json()] == ["Kunal"]
    partial = await client.get(search, headers=_auth_headers("host_rr"), params={"phone": "9911000"})
    assert partial.json() == []
    self_search = await client.get(search, headers=_auth_headers("host_rr"), params={"phone": "+919911000021"})
    assert self_search.json() == []
