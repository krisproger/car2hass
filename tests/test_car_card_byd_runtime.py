"""Runtime checks for the large BYD view in car-card.js (headless Chrome)."""

import html
import json
import re
import shutil
import subprocess
import tempfile
from pathlib import Path

import pytest

ROOT = Path(__file__).parent.parent
CARD = ROOT / "custom_components" / "cartelemetry" / "www" / "car-card.js"

pytestmark = pytest.mark.skipif(
    shutil.which("google-chrome") is None,
    reason="google-chrome not installed",
)

HTML = """<!doctype html>
<meta charset="utf-8">
<body>
<pre id="result"></pre>
<script>window.customCards = [];</script>
<script type="module">
import "{card}?v=test";
const states = {{
  "binary_sensor.byd_song_pro_driver_door": {{state: "on", attributes: {{}}}},
  "binary_sensor.byd_song_pro_passenger_door": {{state: "off", attributes: {{}}}},
  "binary_sensor.byd_song_pro_rear_left_door": {{state: "off", attributes: {{}}}},
  "binary_sensor.byd_song_pro_rear_right_door": {{state: "off", attributes: {{}}}},
  "sensor.byd_song_pro_window_fl": {{state: "35", attributes: {{}}}},
  "sensor.byd_song_pro_window_fr": {{state: "0", attributes: {{}}}},
  "sensor.byd_song_pro_window_rl": {{state: "0", attributes: {{}}}},
  "sensor.byd_song_pro_window_rr": {{state: "0", attributes: {{}}}},
  "binary_sensor.byd_song_pro_low_beam": {{state: "on", attributes: {{}}}},
  "binary_sensor.byd_song_pro_sidelights": {{state: "off", attributes: {{}}}},
  "sensor.byd_song_pro_brake_pedal": {{state: "12", attributes: {{}}}},
  "binary_sensor.byd_song_pro_left_turn": {{state: "on", attributes: {{}}}},
  "binary_sensor.byd_song_pro_right_turn": {{state: "on", attributes: {{}}}},
  "sensor.byd_song_pro_speed": {{state: "0", attributes: {{}}}},
  "sensor.byd_song_pro_soc": {{state: "50", attributes: {{}}}},
  "sensor.byd_song_pro_range": {{state: "300", attributes: {{}}}},
  "switch.byd_song_pro_ac_state": {{state: "on", attributes: {{}}}},
  "lock.byd_song_pro_remote_lock_state": {{state: "locked", attributes: {{}}}},
  "device_tracker.byd_song_pro_tracker": {{state: "home", attributes: {{
    entity_picture: "/api/cartelemetry/bearing/abc.svg?v=90-abc123"
  }}}}
}};

function makeHass(extra = {{}}) {{
  return {{
    states: Object.assign({{}}, states, extra),
    callService() {{}}
  }};
}}

function chips(card) {{
  return [...card.querySelectorAll(".byd-chip")].map((x) => x.textContent);
}}

const card = document.createElement("cartelemetry-car-card");
card.setConfig({{car: "byd_song_pro", view: "byd_top", title: "Test"}});
card.hass = makeHass();
document.body.appendChild(card);

const firstImg = card.querySelector(".byd-image");
const firstSrc = firstImg ? firstImg.src : "";
const firstChips = chips(card);

card.hass = makeHass({{"sensor.byd_song_pro_speed": {{state: "50", attributes: {{}}}}}});
const secondImg = card.querySelector(".byd-image");
const statusText = card.querySelector(".status") ? card.querySelector(".status").textContent : "";
const speedSurvived = firstImg === secondImg && firstImg.src === firstSrc;

card.hass = makeHass({{
  "device_tracker.byd_song_pro_tracker": {{state: "home", attributes: {{
    entity_picture: "/api/cartelemetry/bearing/abc.svg?v=135-abc123"
  }}}}
}});
const thirdImg = card.querySelector(".byd-image");
const bearingSurvived = firstImg === thirdImg && firstImg.src === firstSrc;

const errorImg = card.querySelector(".byd-image");
errorImg.dispatchEvent(new Event("error"));
const fallbackLocal = errorImg.src;
errorImg.dispatchEvent(new Event("error"));
const fallbackStatic = errorImg.src;

const beforeTiles = card.querySelectorAll(".tile").length;
card.hass = makeHass({{
  "sensor.byd_song_pro_speed": {{state: "50", attributes: {{}}}},
  "switch.byd_song_pro_mirror_heater": {{state: "off", attributes: {{}}}}
}});
const afterTiles = card.querySelectorAll(".tile").length;

const narrow = document.createElement("cartelemetry-car-card");
narrow.style.width = "320px";
narrow.setConfig({{car: "byd_song_pro", view: "byd_top"}});
narrow.hass = makeHass();
document.body.appendChild(narrow);

const fallbackCard = document.createElement("cartelemetry-car-card");
fallbackCard.setConfig({{car: "byd_song_pro", view: "byd_top"}});
fallbackCard.hass = {{states: {{}}, callService() {{}}}};
document.body.appendChild(fallbackCard);

const brakeCard = document.createElement("cartelemetry-car-card");
brakeCard.setConfig({{car: "byd_song_pro", view: "byd_top"}});
brakeCard.hass = makeHass({{"sensor.byd_song_pro_brake_pedal": {{state: "0", attributes: {{}}}}}});
document.body.appendChild(brakeCard);

document.getElementById("result").textContent = JSON.stringify({{
  src: firstSrc,
  chips: firstChips,
  status: statusText,
  speed_survived: speedSurvived,
  bearing_survived: bearingSurvived,
  fallback_local: fallbackLocal,
  fallback_static: fallbackStatic,
  tiles_before: beforeTiles,
  tiles_after: afterTiles,
  narrow_ok: narrow.scrollWidth <= narrow.clientWidth + 2,
  fallback_src: fallbackCard.querySelector(".byd-image").src,
  fallback_chips: chips(fallbackCard),
  brake_zero_chips: chips(brakeCard)
}});
</script>
</body>
"""


def _run_chrome(html_path: Path) -> str:
    out = subprocess.run(
        [
            "google-chrome", "--headless=new", "--disable-gpu", "--no-sandbox",
            "--allow-file-access-from-files", "--virtual-time-budget=3000",
            "--dump-dom", html_path.as_uri(),
        ],
        capture_output=True, text=True, timeout=60,
    )
    assert out.returncode == 0, out.stderr
    return out.stdout


def test_byd_top_runtime():
    with tempfile.TemporaryDirectory(prefix="byd-card-") as tmp:
        page = Path(tmp) / "card.html"
        page.write_text(
            HTML.format(card=CARD.as_uri()),
            encoding="utf-8",
        )
        dom = _run_chrome(page)

    match = re.search(r'<pre id="result">(.*?)</pre>', dom, re.S)
    assert match is not None, dom[-2000:]
    data = json.loads(html.unescape(match.group(1)))

    assert "/api/cartelemetry/bearing/abc.svg" in data["src"]
    assert "v=0-abc123" in data["src"]
    assert "fixed=1" in data["src"]
    assert "Двери: открыты" in data["chips"]
    assert "Окна: открыты" in data["chips"]
    assert "Фары: вкл" in data["chips"]
    assert "Габариты: выкл" in data["chips"]
    assert "Стопы: вкл" in data["chips"]
    assert "Поворотники: аварийка" in data["chips"]
    assert data["speed_survived"] is True
    assert data["bearing_survived"] is True
    assert "Едет" in data["status"]

    assert "/local/community/cartelemetry-card/byd-song-pro-native.svg?v=test" in data["fallback_local"]
    assert "/cartelemetry/byd-song-pro-native.svg?v=test" in data["fallback_static"]
    assert data["tiles_before"] == 2
    assert data["tiles_after"] == 3
    assert data["narrow_ok"] is True

    assert "byd-song-pro-native.svg?v=test" in data["fallback_src"]
    assert "Двери: нет данных" in data["fallback_chips"]
    assert "Стопы: нет данных" in data["fallback_chips"]
    assert "Стопы: выкл" in data["brake_zero_chips"]
