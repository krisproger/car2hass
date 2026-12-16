"""Headless-Chrome regression checks for BYD brake entity resolution and hysteresis."""

import html
import json
import re
import shutil
import subprocess
import tempfile
from pathlib import Path

import pytest

ROOT = Path(__file__).parent.parent
ASSETS = ROOT / "custom_components" / "cartelemetry" / "www"
MODEL = ASSETS / "history-model.js"
CARD = ASSETS / "car-card.js"

pytestmark = pytest.mark.skipif(
    shutil.which("google-chrome") is None,
    reason="google-chrome not installed",
)

MODEL_PAGE = """<!doctype html><meta charset="utf-8"><body><pre id="result"></pre>
<script type="module">
import * as m from "{model}";
const sec = (ms) => ms / 1000;
const start = Date.UTC(2026, 11, 15, 12, 50, 0);
const tracker = "device_tracker.bydsongpro_location_2";

// Real HA frontend rarely exposes entity-registry unique_id in hass.entities.
// The actual integration entity id is sensor.bydsongpro_brake_pedal_depth,
// while a different OBD source may provide ..._brake_pedal.
const noRegistry = {{
  config: {{time_zone: "Asia/Krasnoyarsk"}},
  states: {{
    [tracker]: {{state: "home", attributes: {{latitude: 55, longitude: 92}}}},
    "sensor.bydsongpro_brake_pedal_depth": {{state: "0", attributes: {{unit_of_measurement: "%"}}}},
    "sensor.bydsongpro_brake_pedal": {{state: "12", attributes: {{unit_of_measurement: "%"}}}}
  }},
  callWS: async () => ({{}})
}};
const resolved = m.resolveSources(noRegistry, {{car: "bydsongpro", tracker}});
const explicit = m.resolveSources(noRegistry, {{
  car: "bydsongpro", tracker,
  entities: {{brake_pedal: "sensor.bydsongpro_brake_pedal"}}
}});

const registry = {{
  config: {{time_zone: "Asia/Krasnoyarsk"}},
  states: noRegistry.states,
  entities: {{
    [tracker]: {{device_id: "dev-car", unique_id: "entry_tracker", platform: "cartelemetry"}},
    "sensor.bydsongpro_brake_pedal_depth": {{
      device_id: "dev-car", unique_id: "entry_brake_pedal", platform: "cartelemetry"
    }},
    "sensor.bydsongpro_brake_pedal": {{
      device_id: "dev-obd", unique_id: "obd_brake_pedal", platform: "other_obd"
    }}
  }},
  devices: {{"dev-car": {{id: "dev-car", name: "BYDSongPro"}}}},
  callWS: async () => ({{}})
}};
const resolvedRegistry = m.resolveSources(registry, {{car: "bydsongpro", tracker}});

const sources = m.resolveSources(noRegistry, {{car: "bydsongpro", tracker}});
const raw = {{
  states: {{
    "sensor.bydsongpro_brake_pedal_depth": [
      {{s: "0", lu: sec(start)}},
      {{s: "4.9", lu: sec(start + 1000)}},
      {{s: "5", lu: sec(start + 2000)}},
      {{s: "3", lu: sec(start + 3000)}},
      {{s: "2", lu: sec(start + 4000)}},
      {{s: "unknown", lu: sec(start + 5000)}},
      {{s: "unavailable", lu: sec(start + 6000)}},
      {{s: "0", lu: sec(start + 7000)}}
    ]
  }}
}};
const timeline = m.normalizeHistory(raw, sources, start);
const series = timeline.events
  .filter((e) => e.key === "brake_pedal")
  .map((e) => [e.t - start, e.value]);

const boundaryStart = {{
  states: {{
    "sensor.bydsongpro_brake_pedal_depth": [{{s: "3", lu: sec(start)}}]
  }}
}};
const boundary = m.normalizeHistory(boundaryStart, sources, start);
const boundaryValue = m.stateAt(boundary, start + 1).values.brake_pedal;
const noHistory = m.normalizeHistory({{states: {{}}}}, sources, start);

document.getElementById("result").textContent = JSON.stringify({{
  resolved: resolved.entities.brake_pedal,
  explicit: explicit.entities.brake_pedal,
  resolved_registry: resolvedRegistry.entities.brake_pedal,
  series,
  start_state: timeline.startStates.brake_pedal,
  at_3000: m.stateAt(timeline, start + 3000).values.brake_pedal,
  boundary_start: boundary.startStates.brake_pedal,
  boundary_value: boundaryValue,
  no_history: m.stateAt(noHistory, start + 1).values.brake_pedal === undefined
    ? "missing" : m.stateAt(noHistory, start + 1).values.brake_pedal
}});
</script></body></html>"""

CARD_PAGE = """<!doctype html><meta charset="utf-8"><body><pre id="result"></pre>
<script>window.customCards = [];</script>
<script type="module">
import "{card}?v=test";
function hassFor(brake) {{
  return {{
    states: {{
      "sensor.bydsongpro_brake_pedal_depth": {{
        state: String(brake), attributes: {{unit_of_measurement: "%"}}
      }},
      "sensor.bydsongpro_brake_pedal": {{state: "0", attributes: {{}}}}
    }},
    callService() {{}}
  }};
}}
const card = document.createElement("cartelemetry-car-card");
card.setConfig({{car: "bydsongpro", view: "byd_top"}});
card.hass = hassFor(12);
document.body.appendChild(card);
function brakeChip() {{
  return [...card.querySelectorAll(".byd-chip")]
    .map((x) => x.textContent).find((t) => t.startsWith("Стопы")) || "";
}}
const on = brakeChip();
card.hass = hassFor(3);
const held = brakeChip();
card.hass = hassFor(2);
const off = brakeChip();
document.getElementById("result").textContent = JSON.stringify({{on, held, off}});
</script></body></html>"""


def _run_page(page: str):
    with tempfile.TemporaryDirectory(prefix="byd-brake-") as tmp:
        path = Path(tmp) / "page.html"
        path.write_text(page, encoding="utf-8")
        out = subprocess.run(
            [
                "google-chrome", "--headless=new", "--disable-gpu", "--no-sandbox",
                "--allow-file-access-from-files", "--virtual-time-budget=3000",
                "--dump-dom", path.as_uri(),
            ],
            capture_output=True, text=True, timeout=60,
        )
    assert out.returncode == 0, out.stderr
    match = re.search(r'<pre id="result">(.*?)</pre>', out.stdout, re.S)
    assert match is not None, out.stdout[-2000:]
    return json.loads(html.unescape(match.group(1)))


def test_brake_pedal_depth_resolution_and_hysteresis():
    data = _run_page(MODEL_PAGE.format(model=MODEL.as_uri()))
    assert data["resolved"] == "sensor.bydsongpro_brake_pedal_depth"
    assert data["explicit"] == "sensor.bydsongpro_brake_pedal"
    assert data["resolved_registry"] == "sensor.bydsongpro_brake_pedal_depth"
    assert data["start_state"] == "off"
    assert data["series"] == [
        [0, "off"], [1000, "off"], [2000, "on"], [3000, "on"],
        [4000, "off"], [5000, "unknown"], [6000, "unknown"], [7000, "off"],
    ]
    assert data["at_3000"] == "on"
    assert data["boundary_start"] == "unknown"
    assert data["boundary_value"] == "unknown"
    assert data["no_history"] == "missing"


def test_live_byd_card_uses_brake_pedal_depth_and_hysteresis():
    data = _run_page(CARD_PAGE.format(card=CARD.as_uri()))
    assert data["on"] == "Стопы: вкл"
    assert data["held"] == "Стопы: вкл"
    assert data["off"] == "Стопы: выкл"
