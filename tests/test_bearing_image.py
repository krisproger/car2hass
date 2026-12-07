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
