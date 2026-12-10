import core


def test_bad_point_does_not_block_following_valid_point():
    batch = [
        {"t": 100, "g": {"lat": "bad", "lon": "bad", "a": "bad", "t": 100}},
        {"t": 101, "g": {"lat": 55.0, "lon": 37.0, "a": 3, "t": 101}},
    ]
    track = core.build_gps_track(batch)
    assert track == [(101.0, 55.0, 37.0, 3.0)]


def test_same_or_older_valid_point_is_still_deduplicated():
    batch = [
        {"t": 100, "g": {"lat": 55.0, "lon": 37.0, "a": 3, "t": 100}},
        {"t": 99, "g": {"lat": 56.0, "lon": 38.0, "a": 3, "t": 99}},
    ]
    assert core.build_gps_track(batch) == [(100.0, 55.0, 37.0, 3.0)]
