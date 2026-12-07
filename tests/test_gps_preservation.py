import core


def test_batch_without_gps_keeps_last_point():
    previous = {"latitude": 1.25, "longitude": 2.5, "accuracy": 4.0,
                "fix_timestamp": 1000.0}
    aggregate = {"latitude": None, "longitude": None, "accuracy": 0,
                 "fix_timestamp": 0}
    out = core.preserve_last_gps(previous, aggregate)
    assert out["latitude"] == 1.25
    assert out["longitude"] == 2.5
    assert out["accuracy"] == 4.0
    assert out["fix_timestamp"] == 1000.0


def test_new_gps_replaces_previous_point():
    previous = {"latitude": 1.25, "longitude": 2.5, "accuracy": 4.0,
                "fix_timestamp": 1000.0}
    aggregate = {"latitude": 3.0, "longitude": 4.0, "accuracy": 5.0,
                 "fix_timestamp": 2000.0}
    out = core.preserve_last_gps(previous, aggregate)
    assert (out["latitude"], out["longitude"]) == (3.0, 4.0)


def test_zero_is_not_treated_as_missing():
    previous = {"latitude": 1.0, "longitude": 2.0, "accuracy": 3.0,
                "fix_timestamp": 1000.0}
    aggregate = {"latitude": 0.0, "longitude": 0.0, "accuracy": 0.0,
                 "fix_timestamp": 2000.0}
    out = core.preserve_last_gps(previous, aggregate)
    assert (out["latitude"], out["longitude"]) == (0.0, 0.0)
