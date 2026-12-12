import core


def data(**signals):
    return {"signals": signals}


def test_doors_are_independent_and_unknown_is_not_closed():
    attrs = core.vehicle_visual_attributes(data(
        driver_door="1", passenger_door="0", rear_left_door="open"))
    assert attrs["door-fl"] == "open"
    assert attrs["door-fr"] == "closed"
    assert attrs["door-rl"] == "open"
    assert attrs["door-rr"] == "unknown"


def test_windows_are_open_by_percent_or_label():
    attrs = core.vehicle_visual_attributes(data(
        window_fl=0, window_fr="35", window_rl="open"))
    assert attrs["window-fl"] == "closed"
    assert attrs["window-fr"] == "open"
    assert attrs["window-rl"] == "open"
    assert attrs["window-rr"] == "unknown"


def test_headlights_use_confirmed_light_signals():
    assert core.vehicle_visual_attributes(data(low_beam="1"))["headlights"] == "on"
    assert core.vehicle_visual_attributes(data(high_beam="open"))["headlights"] == "on"
    assert core.vehicle_visual_attributes(data(low_beam="0"))["headlights"] == "off"
    assert core.vehicle_visual_attributes(data())["headlights"] == "unknown"


def test_tail_turn_hazard_and_brake_mapping():
    attrs = core.vehicle_visual_attributes(data(
        sidelights="on", left_turn="on", right_turn="off"))
    assert attrs["tail-lights"] == "on"
    assert attrs["turn-left"] == "on"
    assert attrs["turn-right"] == "off"
    assert attrs["brake-lights"] == "unknown"
    released = core.vehicle_visual_attributes(data(brake_pedal="0"))
    assert released["brake-lights"] == "off"
    hazard = core.vehicle_visual_attributes(data(hazard="on"))
    assert hazard["turn-left"] == "on"
    assert hazard["turn-right"] == "on"


def test_brake_lights_follow_brake_pedal_depth():
    assert core.vehicle_visual_attributes(data(brake_pedal="0"))["brake-lights"] == "off"
    assert core.vehicle_visual_attributes(data(brake_pedal="0.0"))["brake-lights"] == "off"
    assert core.vehicle_visual_attributes(data(brake_pedal="12"))["brake-lights"] == "on"
    assert core.vehicle_visual_attributes(data(brake_pedal="on"))["brake-lights"] == "on"
    assert core.vehicle_visual_attributes(data())["brake-lights"] == "unknown"


def test_byd_song_image_selection():
    assert core.vehicle_image_name("bydsongpro") == "byd-song-pro-native.svg"
    assert core.vehicle_image_name("BYD Song Pro") == "byd-song-pro-native.svg"
    assert core.vehicle_image_name("ix55") == "car-top-new.svg"


def test_engine_running_uses_fresh_rpm_and_status_fallback():
    now = 1_000_000
    fresh = {"signals": {"engine_rpm": "800"}}
    seen = {"engine_rpm": now - 5}
    assert core.vehicle_visual_attributes(fresh, now, seen)["engine-running"] == "on"
    zero = {"signals": {"engine_rpm": "0"}}
    assert core.vehicle_visual_attributes(zero, now, seen)["engine-running"] == "off"
    stale = {"signals": {"engine_rpm": "800"}}
    old = {"engine_rpm": now - 601}
    assert core.vehicle_visual_attributes(stale, now, old)["engine-running"] == "off"
    assert core.vehicle_visual_attributes({"signals": {}}, now, {})["engine-running"] == "off"
    status = {"signals": {"engine_status": "running"}}
    seen_status = {"engine_status": now - 5}
    assert core.vehicle_visual_attributes(status, now, seen_status)["engine-running"] == "on"
    status_off = {"signals": {"engine_status": "stopped"}}
    assert core.vehicle_visual_attributes(status_off, now, seen_status)["engine-running"] == "off"


def test_visual_version_changes_with_state():
    a = core.vehicle_visual_attributes(data(driver_door="0"))
    b = core.vehicle_visual_attributes(data(driver_door="1"))
    assert core.vehicle_visual_version(a) != core.vehicle_visual_version(b)


def test_visual_version_ignores_unrelated_telemetry():
    first = core.vehicle_visual_attributes(data(driver_door="0", speed="10"))
    second = core.vehicle_visual_attributes(data(driver_door="0", speed="90"))
    assert core.vehicle_visual_version(first) == core.vehicle_visual_version(second)
