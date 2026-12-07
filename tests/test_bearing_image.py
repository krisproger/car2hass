from pathlib import Path
from bearing_image import render_bearing_svg

SRC = (Path(__file__).parent.parent / "custom_components" / "cartelemetry" /
       "www" / "car-top-new.svg").read_text(encoding="utf-8")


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
