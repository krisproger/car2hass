from pathlib import Path
from xml.etree import ElementTree as ET

ROOT = Path(__file__).parent.parent
INTEGRATION = (ROOT / "custom_components" / "cartelemetry" / "www" /
               "byd-song-pro-native.svg")
SITE = ROOT / "docs" / "cartelemetry" / "assets" / "byd-song-pro-native.svg"
APP = (ROOT / "Car2Hass" / "app" / "src" / "main" / "assets" / "vehicle" /
       "byd-song-pro-native.svg")

PARTS = {
    "door-fl", "door-fr", "door-rl", "door-rr",
    "window-fl", "window-fr", "window-rl", "window-rr",
    "headlights", "sidelights", "brake", "turn-left", "turn-right", "engine",
}


def test_canonical_is_v2():
    root = ET.fromstring(INTEGRATION.read_text(encoding="utf-8"))
    assert root.get("viewBox") == "-135 -75 660 660"
    assert root.find(
        ".//{http://www.w3.org/2000/svg}g[@id='byd-azimuth']"
    ) is not None


def test_app_and_site_match_canonical():
    canonical = INTEGRATION.read_text(encoding="utf-8")
    assert APP.read_text(encoding="utf-8") == canonical
    assert SITE.read_text(encoding="utf-8") == canonical


def test_hit_layer_has_every_part():
    root = ET.fromstring(INTEGRATION.read_text(encoding="utf-8"))
    layer = root.find(
        ".//{http://www.w3.org/2000/svg}g[@id='byd-hit-layer']"
    )
    assert layer is not None
    found = {el.get("data-part") for el in layer.iter() if el.get("data-part")}
    assert found == PARTS
    rects = {el.get("data-part"): el for el in layer.iter() if el.get("data-part")}
    assert int(rects["brake"].get("y")) > int(rects["sidelights"].get("y"))
