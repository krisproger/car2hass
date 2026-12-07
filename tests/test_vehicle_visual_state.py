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


def test_byd_song_image_selection():
    assert core.vehicle_image_name("bydsongpro") == "byd-song-pro-top.svg"
    assert core.vehicle_image_name("BYD Song Pro") == "byd-song-pro-top.svg"
    assert core.vehicle_image_name("ix55") == "car-top-new.svg"


def test_visual_version_changes_with_state():
    a = core.vehicle_visual_attributes(data(driver_door="0"))
    b = core.vehicle_visual_attributes(data(driver_door="1"))
    assert core.vehicle_visual_version(a) != core.vehicle_visual_version(b)
