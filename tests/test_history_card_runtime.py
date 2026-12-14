"""Headless-Chrome checks for the history card shell."""

import base64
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
CARD = ASSETS / "history-card.js"
SVG = ASSETS / "cartelemetry-replay" / "byd-song-pro.svg"

pytestmark = pytest.mark.skipif(
    shutil.which("google-chrome") is None,
    reason="google-chrome not installed",
)

PAGE = """<!doctype html><meta charset="utf-8"><body><pre id="result"></pre>
<script>
window.addEventListener("error", (e) => {{
  document.getElementById("result").textContent = JSON.stringify({{
    error: String((e.error && e.error.stack) || e.message)
  }});
}});
window.addEventListener("unhandledrejection", (e) => {{
  document.getElementById("result").textContent = JSON.stringify({{
    error: String((e.reason && e.reason.stack) || e.reason)
  }});
}});
</script>
<script type="module">
import "{card}";

const start = Date.UTC(2026, 11, 12, 11, 0, 0);
const end = start + 3600000;
const tracker = "device_tracker.bydsongpro_location_2";
const sec = (ms) => ms / 1000;
const svgUrl = "data:image/svg+xml;base64,{svg_b64}";
let serviceCalls = 0;
const wsTypes = [];
const fetchUrls = [];
const originalFetch = window.fetch;
window.fetch = (input, init) => {{
  fetchUrls.push(String(input));
  return originalFetch(input, init);
}};

const hass = {{
  config: {{time_zone: "Asia/Krasnoyarsk"}},
  devices: {{"dev-car": {{id: "dev-car"}}}},
  entities: {{
    [tracker]: {{device_id: "dev-car", unique_id: "entry_tracker"}},
    "device_tracker.bydsongpro_invalid": {{
      device_id: "dev-car", unique_id: "entry_invalid_tracker"
    }},
    "binary_sensor.bydsongpro_driver_door": {{
      device_id: "dev-car", unique_id: "entry_driver_door"
    }},
    "sensor.bydsongpro_window_fl": {{
      device_id: "dev-car", unique_id: "entry_window_fl"
    }},
    "sensor.bydsongpro_speed": {{
      device_id: "dev-car", unique_id: "entry_speed"
    }},
    "sensor.bydsongpro_brake_pedal": {{
      device_id: "dev-car", unique_id: "entry_brake_pedal"
    }},
    "sensor.bydsongpro_engine_rpm": {{
      device_id: "dev-car", unique_id: "entry_engine_rpm"
    }}
  }},
  states: {{
    [tracker]: {{state: "home", attributes: {{latitude: 55, longitude: 92}}}},
    "device_tracker.bydsongpro_invalid": {{
      state: "home", attributes: {{latitude: null, longitude: null}}
    }},
    "binary_sensor.bydsongpro_driver_door": {{state: "closed", attributes: {{}}}},
    "sensor.bydsongpro_window_fl": {{state: "0", attributes: {{}}}},
    "sensor.bydsongpro_speed": {{state: "0", attributes: {{}}}},
    "sensor.bydsongpro_brake_pedal": {{state: "0", attributes: {{}}}},
    "sensor.bydsongpro_engine_rpm": {{state: "0", attributes: {{}}}}
  }},
  callService: () => {{ serviceCalls++; throw new Error("read-only"); }},
  callWS: async (message) => {{
    wsTypes.push(message.type);
    if (message.type === "map_tiles/access_token") return {{}};
    const from = Date.parse(message.start_time);
    if (from < start || from >= end) return {{}};
    if (message.entity_ids.includes("device_tracker.bydsongpro_invalid")) {{
      return {{"device_tracker.bydsongpro_invalid": [
        {{s: "home", lu: sec(start), a: {{latitude: null, longitude: null}}}},
        {{s: "home", lu: sec(start + 1000), a: {{latitude: true, longitude: 92}}}},
        {{s: "home", lu: sec(start + 2000), a: {{latitude: 91, longitude: 92}}}}
      ]}};
    }}
    if (message.entity_ids.includes(tracker)) {{
      return {{[tracker]: [
        {{s: "home", lu: sec(start),
          a: {{latitude: 55, longitude: 92, speed: 0, rotation: 0, fix_time: sec(start)}}}},
        {{s: "home", lu: sec(start + 600000),
          a: {{latitude: 55.001, longitude: 92.001, speed: 50, rotation: 359,
               fix_time: sec(start + 600000)}}}}
      ]}};
    }}
    return {{
      "binary_sensor.bydsongpro_driver_door": [
        {{s: "closed", lu: sec(start)}}, {{s: "open", lu: sec(start + 1000)}}
      ],
      "sensor.bydsongpro_window_fl": [
        {{s: "0", lu: sec(start)}}, {{s: "35", lu: sec(start + 1000)}}
      ],
      "sensor.bydsongpro_speed": [
        {{s: "0", lu: sec(start)}}, {{s: "50", lu: sec(start + 1000)}}
      ],
      "sensor.bydsongpro_brake_pedal": [
        {{s: "0", lu: sec(start)}}, {{s: "8", lu: sec(start + 1000)}},
        {{s: "3", lu: sec(start + 2000)}}, {{s: "0", lu: sec(start + 3000)}}
      ],
      "sensor.bydsongpro_engine_rpm": [
        {{s: "0", lu: sec(start)}}, {{s: "900", lu: sec(start + 1000)}}
      ]
    }};
  }}
}};

function makeCard(car, url, from, to, trackerId = tracker, extra = {{}}) {{
  const card = document.createElement("cartelemetry-history-card");
  card.setConfig({{
    car, tracker: trackerId, svg_url: url, start: from, end: to,
    entities: {{}}, title: "Тест", ...extra
  }});
  card.hass = hass;
  document.body.appendChild(card);
  return card;
}}
function ready(card) {{
  return new Promise((resolve) => card.addEventListener("ct-ready", resolve, {{once: true}}));
}}

const card1 = makeCard("bydsongpro", svgUrl, start, end);
const card2 = makeCard("bydsongpro2", svgUrl, start, end);
const empty = makeCard("bydsongpro3", svgUrl, end + 86400000, end + 90000000);
const noGps = makeCard("bydsongpro4", svgUrl, start, end,
  "device_tracker.bydsongpro_invalid");
const tileCard = makeCard("bydsongpro5", svgUrl, start, end, tracker,
  {{map_mode: "tiles", tile_url: svgUrl}});
await Promise.all([ready(card1), ready(card2), ready(empty), ready(noGps),
  ready(tileCard)]);

const ids = (card) => [...card.shadowRoot.querySelectorAll("[id]")].map((e) => e.id);
const ids1 = ids(card1);
const ids2 = ids(card2);
const unique = new Set([...ids1, ...ids2]).size === ids1.length + ids2.length;
const prefixes = ids1.every((id) => id.startsWith("cth-0-"))
  && ids2.every((id) => id.startsWith("cth-1-"));

card1.seek(start);
for (let frame = 0; frame <= 1000; frame += 100) card1.renderAt(start + frame);
const direct = card1.snapshot();
card1.seek(start + 1000);
const sought = card1.snapshot();
const deterministic = JSON.stringify(direct) === JSON.stringify(sought);
card1.seek(start + 750);
const dim750 = card1.shadowRoot.querySelector(".car-stage").hasAttribute("data-signal-dim");
card1.seek(start + 250);
const dim250 = card1.shadowRoot.querySelector(".car-stage").hasAttribute("data-signal-dim");
card1.seek(start + 5000);
card1.renderAt(start + 2000);
const rewound = card1.snapshot();
card1.seek(start + 2000);
const rewoundDirect = card1.snapshot();
const rewindDeterministic = JSON.stringify(rewound) === JSON.stringify(rewoundDirect);
card1.seek(start + 120000);
const staleNote = card1.shadowRoot.querySelector(".map-note").textContent;
card1.seek(start);
const playButton = card1.shadowRoot.querySelector(".play");
playButton.click();
const playLabel = playButton.textContent;
playButton.click();
const pauseLabel = playButton.textContent;
card1.seek(start + 1000);
const carAtStart = card1.snapshot().attrs;
card1.seek(start + 2500);
const brakeHeld = card1.snapshot().attrs["data-brake-lights"];
card1.seek(start + 3500);
const brakeReleased = card1.snapshot().attrs["data-brake-lights"];
card1.seek(start + 600000);
const movingAttr = card1.snapshot().attrs["data-moving"];
const motionPath = card1.shadowRoot.querySelector(".motion-lines path");
const motionDisplay = getComputedStyle(motionPath.parentElement).display;
const motionName = getComputedStyle(motionPath).animationName;
const movingPlay = card1.shadowRoot.querySelector(".play");
movingPlay.click();
const motionRunning = getComputedStyle(motionPath).animationPlayState;
movingPlay.click();
const motionPaused = getComputedStyle(motionPath).animationPlayState;
card1.seek(start + 1000);
const filterButtons = [...card1.shadowRoot.querySelectorAll(".filters button")];
const firstGroup = card1.shadowRoot.querySelector(".events button")?.textContent || "";
for (const button of filterButtons) {{
  if (button.textContent !== "Двери" && button.classList.contains("active")) {{
    button.click();
  }}
}}
const filteredLog = card1.shadowRoot.querySelector(".events").textContent;
const doorEvent = [...card1.shadowRoot.querySelectorAll(".events button")]
  .filter((button) => button.textContent.includes("Дверь ПЛ")).pop();
doorEvent.click();
const jumped = card1.currentTime();

card1.style.width = "360px";
const layout = card1.shadowRoot.querySelector(".layout");
const columns = getComputedStyle(layout).gridTemplateColumns.split(" ").length;

document.getElementById("result").textContent = JSON.stringify({{
  has_map: !!card1.shadowRoot.querySelector(".map-stage svg"),
  has_car_svg: !!card1.shadowRoot.querySelector(".car-stage svg"),
  two_instance_ids_unique: unique && prefixes,
  mobile_columns: columns,
  no_service_calls: serviceCalls === 0,
  external_urls: fetchUrls.filter((u) => /^https?:/.test(u)),
  source_panel_has_missing: /Габариты[\\s\\S]*нет данных/.test(
    card1.shadowRoot.querySelector(".sources").textContent),
  empty_period_text: empty.shadowRoot.querySelector(".status").textContent,
  no_gps_marker: noGps.shadowRoot.querySelector(".marker").getAttribute("visibility"),
  no_gps_note: noGps.shadowRoot.querySelector(".map-note").textContent,
  no_gps_route: noGps.shadowRoot.querySelector(".route").getAttribute("d"),
  schematic_mode: card1.shadowRoot.querySelector(".map-stage").classList.contains("map-schematic"),
  tile_mode: tileCard.shadowRoot.querySelector(".map-stage").classList.contains("map-tiles"),
  tile_images: tileCard.shadowRoot.querySelectorAll(".tile-layer image").length,
  tile_srcs: [...tileCard.shadowRoot.querySelectorAll(".tile-layer image")]
    .map((img) => img.getAttribute("href")),
  tile_route: tileCard.shadowRoot.querySelector(".route").getAttribute("d"),
  tile_marker: tileCard.shadowRoot.querySelector(".marker").getAttribute("visibility"),
  rewind_deterministic: rewindDeterministic,
  stale_note: staleNote,
  play_label: playLabel,
  pause_label: pauseLabel,
  motion_display: motionDisplay,
  motion_name: motionName,
  motion_running: motionRunning,
  motion_paused: motionPaused,
  ws_types: [...new Set(wsTypes)].sort(),
  marker: card1.shadowRoot.querySelector(".marker").getAttribute("visibility"),
  state_text: card1.shadowRoot.querySelector(".state-grid").textContent,
  deterministic,
  dim750,
  dim250,
  filtered_no_windows: !filteredLog.includes("Окно"),
  first_group: firstGroup,
  scale: card1.shadowRoot.querySelector(".scale").getAttribute("visibility"),
  scale_label: card1.shadowRoot.querySelector(".scale-label").textContent,
  stops: card1.shadowRoot.querySelectorAll(".stops circle").length,
  reached_stops: card1.shadowRoot.querySelectorAll(".stops circle.reached").length,
  engine_on: carAtStart["data-engine-running"],
  brake_held: brakeHeld,
  brake_released: brakeReleased,
  moving_attr: movingAttr,
  jumped,
  event_time: start + 1000,
}});
</script></body></html>"""


def test_history_card_runtime():
    svg_b64 = base64.b64encode(SVG.read_bytes()).decode("ascii")
    page = PAGE.format(card=CARD.as_uri(), svg_b64=svg_b64)
    with tempfile.TemporaryDirectory(prefix="history-card-") as tmp:
        path = Path(tmp) / "card.html"
        path.write_text(page, encoding="utf-8")
        out = subprocess.run(
            [
                "google-chrome", "--headless=new", "--disable-gpu", "--no-sandbox",
                "--allow-file-access-from-files", "--virtual-time-budget=5000",
                "--window-size=900,900", "--dump-dom", path.as_uri(),
            ],
            capture_output=True, text=True, timeout=60,
        )
    assert out.returncode == 0, out.stderr
    match = re.search(r'<pre id="result">(.*?)</pre>', out.stdout, re.S)
    assert match is not None, out.stdout[-3000:]
    data = json.loads(html.unescape(match.group(1)))

    assert data["has_map"] is True
    assert data["has_car_svg"] is True
    assert data["two_instance_ids_unique"] is True
    assert data["mobile_columns"] == 1
    assert data["no_service_calls"] is True
    assert data["external_urls"] == []
    assert data["source_panel_has_missing"] is True
    assert "Нет данных за период" in data["empty_period_text"]
    assert data["no_gps_marker"] == "hidden"
    assert data["no_gps_note"] == "Нет данных GPS за период"
    assert data["no_gps_route"] in (None, "")
    assert data["schematic_mode"] is True
    assert data["tile_mode"] is True
    assert data["tile_images"] > 0
    assert all(src.startswith("data:") for src in data["tile_srcs"])
    assert data["tile_route"]
    assert data["tile_marker"] == "visible"
    assert data["rewind_deterministic"] is True
    assert data["stale_note"] == "Устаревшие данные GPS"
    assert data["play_label"] == "Пауза"
    assert data["pause_label"] == "Пуск"
    assert data["motion_display"] == "inline"
    assert data["motion_name"] != "none"
    assert data["motion_running"] == "running"
    assert data["motion_paused"] == "paused"
    assert data["ws_types"] == [
        "history/history_during_period", "map_tiles/access_token",
    ]
    assert data["marker"] == "visible"
    assert "Дверь ПЛ" in data["state_text"]
    assert data["engine_on"] == "on"
    assert data["brake_held"] == "on"
    assert data["brake_released"] == "off"
    assert data["moving_attr"] == "on"
    assert data["deterministic"] is True
    assert data["dim750"] is True
    assert data["dim250"] is False
    assert data["filtered_no_windows"] is True
    assert "Дверь ПЛ: открыто" in data["first_group"]
    assert "Окно ПЛ: открыто" in data["first_group"]
    assert "Стоп-сигналы: включены" in data["first_group"]
    assert "Двигатель запущен" in data["first_group"]
    assert "Начало движения" in data["first_group"]
    assert data["scale"] == "visible"
    assert data["scale_label"].endswith("м")
    assert data["stops"] == 2
    assert data["reached_stops"] >= 1
    assert data["jumped"] == data["event_time"]
