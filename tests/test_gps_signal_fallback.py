import core


def test_aggregate_uses_signal_gps_when_g_is_absent():
    batch = [{"t": 100, "g": {}, "s": {"location_lat": "1.5", "location_lon": "2.5",
                                          "location_accuracy": "4"}}]
    agg = core.aggregate_batch(batch)
    assert agg["latitude"] == 1.5
    assert agg["longitude"] == 2.5
    assert agg["accuracy"] == 4
    track = core.build_gps_track(batch)
    assert track == [(100.0, 1.5, 2.5, 4.0)]


def test_aggregate_prefers_g_over_signals():
    batch = [{"t": 100, "g": {"lat": 3, "lon": 4, "a": 5}, "s": {"location_lat": "1", "location_lon": "2"}}]
    agg = core.aggregate_batch(batch)
    assert (agg["latitude"], agg["longitude"], agg["accuracy"]) == (3.0, 4.0, 5.0)
