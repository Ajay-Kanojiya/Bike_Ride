from app.services.maps_service import decode_polyline, encode_polyline


def test_google_reference_polyline_round_trips():
    # Example from Google's polyline algorithm documentation.
    encoded = "_p~iF~ps|U_ulLnnqC_mqNvxq`@"
    points = decode_polyline(encoded)
    assert points == [(38.5, -120.2), (40.7, -120.95), (43.252, -126.453)]
    assert encode_polyline(points) == encoded


def test_precision6_shape_is_reencoded_for_the_app():
    points = [(18.554254, 73.752838), (18.559012, 73.786811)]
    six = encode_polyline(points, precision=6)
    assert decode_polyline(encode_polyline(decode_polyline(six, precision=6)))[1] == (18.55901, 73.78681)
