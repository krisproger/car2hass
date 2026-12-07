import math
import core


def sample(value=90, timestamp=1000.0):
    return {
        "signals": {"location_bearing": value},
        "bearing_timestamp": timestamp,
        "signal_index": {"location_bearing": [(timestamp, value)]},
    }


def test_cardinal_values():
    for value, expected in ((0, 0), (90, 90), (180, 180), (270, 270), (360, 0)):
        assert core.bearing_rotation(sample(value), now=1001) == expected


def test_invalid_and_stale():
    assert core.bearing_rotation({}, now=1001) is None
    assert core.bearing_rotation(sample(-1), now=1001) is None
    assert core.bearing_rotation(sample(361), now=1001) is None
    assert core.bearing_rotation(sample(float("nan")), now=1001) is None
    assert core.bearing_rotation(sample("bad"), now=1001) is None
    assert core.bearing_rotation(sample(90, 1000), now=1180) == 90
    assert core.bearing_rotation(sample(90, 1000), now=1181) is None


def test_tracker_keeps_last_bearing_without_staleness_clock():
    assert core.bearing_rotation(sample(90, 1000)) == 90
