import uuid

from app.services.realtime_sync import LiveMember, LiveRideRef, slugify


def test_ride_and_rider_keys_are_readable_unique_and_firebase_safe():
    ride = LiveRideRef(
        ride_id=uuid.UUID("839c811d-05ae-404a-a99e-761d577b75ad"),
        title="[DEMO] Sus → Lonavala: Sunset Ride #1",
        host_name="Rohan",
    )
    assert ride.key == "demo-sus-lonavala-sunset-ride-1--839c811d-05ae-404a-a99e-761d577b75ad"
    assert ride.members_path == f"rideMembers/{ride.key}"
    assert ride.riders_path == f"liveRides/{ride.key}/riders"
    for forbidden in ".$#[]/":
        assert forbidden not in ride.key

    member = LiveMember("4febOQ8atANApewQLWMfaM3WS172", "Ajay Kumar", "RIDER", "MOTORBIKE", "#1A73E8")
    assert member.rider_key == "ajay-kumar--4febOQ8atANApewQLWMfaM3WS172"


def test_keys_fall_back_to_ids_when_labels_have_no_usable_characters():
    assert LiveRideRef(uuid.UUID(int=1), "🏍️🏍️", "Host").key == str(uuid.UUID(int=1))
    assert LiveMember("uid123", "राहुल", "RIDER", "MOTORBIKE", "#1A73E8").rider_key == "uid123"


def test_slugify_truncates_without_trailing_dash():
    assert slugify("A very long ride title that keeps going and going", 20) == "a-very-long-ride-tit"
    assert not slugify("ab cd ef", 3).endswith("-")
