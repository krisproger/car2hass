from pathlib import Path
from bearing_image import render_bearing_svg

SRC = (Path(__file__).parent.parent / "custom_components" / "cartelemetry" /
       "www" / "car-top-new.svg").read_text(encoding="utf-8")
NATIVE = (Path(__file__).parent.parent / "custom_components" / "cartelemetry" /
          "www" / "byd-song-pro-native.svg").read_text(encoding="utf-8")


def test_rotates_around_the_svg_center():
    for angle in (0, 90, 180, 270):
        svg = render_bearing_svg(SRC, angle)
        assert f"rotate({angle} 64 64)" in svg
        assert "BYD Song Pro" in svg
        assert "href=" not in svg


def test_neutral_is_unrotated():
    assert render_bearing_svg(SRC, None) == SRC


def test_visual_state_attributes_are_set():
    svg = render_bearing_svg(SRC, 90, {
        "door-fl": "open",
        "window-rr": "open",
        "headlights": "on",
    })
    assert 'data-door-fl="open"' in svg
    assert 'data-window-rr="open"' in svg
    assert 'data-headlights="on"' in svg


def test_fixed_query_forces_nose_up():
    from bearing_image import bearing_rotation_for_request
    assert bearing_rotation_for_request(123, "1") == 0
    assert bearing_rotation_for_request(None, "true") == 0
    assert bearing_rotation_for_request(123, None) == 123
    assert bearing_rotation_for_request(None, "0") is None


def test_azimuth_group_rotates_once():
    from xml.etree import ElementTree as ET
    svg = render_bearing_svg(NATIVE, 90, None, (195, 255))
    root = ET.fromstring(svg)
    group = root.find(".//{http://www.w3.org/2000/svg}g[@id='byd-azimuth']")
    assert group is not None
    assert group.get("transform") == "rotate(90 195 255)"
    assert svg.count("rotate(90 195 255)") == 1


def test_native_svg_uses_square_canvas_centered_on_body():
    from xml.etree import ElementTree as ET
    root = ET.fromstring(NATIVE)
    x, y, w, h = (float(v) for v in root.get("viewBox").split())
    assert (x, y, w, h) == (-135, -75, 660, 660)
    assert w == h
    assert (x + w / 2, y + h / 2) == (195, 255)


def test_site_asset_matches_integration_svg():
    from pathlib import Path
    site = (Path(__file__).parent.parent / "docs" / "cartelemetry" /
            "assets" / "byd-song-pro-native.svg")
    assert site.read_text(encoding="utf-8") == NATIVE


def test_native_svg_rotates_around_its_center_and_keeps_animation():
    svg = render_bearing_svg(NATIVE, 90, {
        "door-fl": "open", "window-fr": "open", "headlights": "on",
        "tail-lights": "on", "brake-lights": "off",
        "turn-left": "on", "turn-right": "on",
    }, (195, 255))
    assert "rotate(90 195 255)" in svg
    assert "signal-cycle" in svg
    assert "byd-native-blink" in svg
    assert 'data-turn-left="on"' in svg
    assert 'data-tail-lights="on"' in svg
