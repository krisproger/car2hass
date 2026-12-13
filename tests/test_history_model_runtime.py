"""Headless-Chrome checks for the pure history model."""

import html
import json
import re
import shutil
import subprocess
import tempfile
from pathlib import Path

import pytest

ROOT = Path(__file__).parent.parent
MODEL = (ROOT / "custom_components" / "cartelemetry" / "www" /
         "history-model.js")

pytestmark = pytest.mark.skipif(
    shutil.which("google-chrome") is None,
    reason="google-chrome not installed",
)

PAGE = """<!doctype html><meta charset="utf-8"><body><pre id="result"></pre>
<script type="module">
import * as m from "{model}";

const start = Date.UTC(2026, 11, 12, 11, 0, 0);
const sec = (ms) => ms / 1000;
const tracker = "device_tracker.bydsongpro_location_2";
const hass = {{
  config: {{time_zone: "Asia/Krasnoyarsk"}},
  devices: {{"dev-car": {{id: "dev-car"}}}},
  entities: {{
    [tracker]: {{device_id: "dev-car", unique_id: "entry_tracker"}},
    "binary_sensor.bydsongpro_driver_door": {{
      device_id: "dev-car", unique_id: "entry_driver_door"
    }},
    "sensor.bydsongpro_window_fl": {{
      device_id: "dev-car", unique_id: "entry_window_fl"
    }},
    "sensor.bydsongpro_speed": {{
      device_id: "dev-car", unique_id: "entry_speed"
    }},
    "sensor.bydsongpro_location_speed": {{
      device_id: "dev-car", unique_id: "entry_location_speed"
    }}
  }},
  states: {{
    [tracker]: {{state: "home", attributes: {{latitude: 55, longitude: 92}}}},
    "binary_sensor.bydsongpro_driver_door": {{state: "closed", attributes: {{}}}},
    "sensor.bydsongpro_window_fl": {{state: "0", attributes: {{}}}},
    "sensor.bydsongpro_speed": {{state: "0", attributes: {{}}}},
    "sensor.bydsongpro_location_speed": {{state: "0", attributes: {{}}}}
  }},
  callWS: async (message) => {{
    calls.push(message);
    if (message.entity_ids.includes(tracker)) {{
      return {{[tracker]: [
        {{s: "home", lu: sec(start),
          a: {{latitude: 55, longitude: 92, speed: 0, rotation: 0, fix_time: sec(start)}}}},
        {{s: "home", lu: sec(start + 10000), lc: sec(start),
          a: {{latitude: 55.0001, longitude: 92.0001, speed: 10, rotation: 359,
               fix_time: sec(start + 10000)}}}}
      ]}};
    }}
    return {{
      "binary_sensor.bydsongpro_driver_door": [
        {{s: "closed", lu: sec(start)}},
        {{s: "open", lu: sec(start + 1000)}},
        {{s: "unknown", lu: sec(start + 2000)}}
      ],
      "sensor.bydsongpro_window_fl": [
        {{s: "0", lu: sec(start)}},
        {{s: "35", lu: sec(start + 1000)}}
      ],
      "sensor.bydsongpro_speed": [
        {{s: "0", lu: sec(start)}},
        {{s: "50", lu: sec(start + 1000)}}
      ]
    }};
  }}
}};
const calls = [];

const sources = m.resolveSources(hass, {{
  car: "bydsongpro", tracker
}});
const renamedHass = {{
  states: {{"device_tracker.renamed_gps": {{
    state: "home", attributes: {{latitude: 1, longitude: 2}}
  }}}},
  entities: {{"device_tracker.renamed_gps": {{
    device_id: "dev-car", unique_id: "entry_tracker"
  }}}},
  devices: {{"dev-car": {{id: "dev-car", name: "bydsongpro"}}}}
}};
const renamed = m.resolveSources(renamedHass, {{car: "bydsongpro"}});

const raw = {{
  states: {{
    [tracker]: [
      {{s: "home", lu: sec(start),
        a: {{latitude: 55, longitude: 92, speed: 0, rotation: 0, fix_time: sec(start)}}}},
      {{s: "home", lu: sec(start + 10000), lc: sec(start),
        a: {{latitude: 55.0001, longitude: 92.0001, speed: 10, rotation: 359,
             fix_time: sec(start + 10000)}}}},
      {{s: "home", lu: sec(start + 120000),
        a: {{latitude: 55.001, longitude: 92.001, speed: 20, rotation: 5,
             fix_time: sec(start + 120000)}}}}
    ],
    "binary_sensor.bydsongpro_driver_door": [
      {{s: "closed", lu: sec(start)}},
      {{s: "open", lu: sec(start + 1000)}},
      {{s: "unknown", lu: sec(start + 2000)}}
    ],
    "sensor.bydsongpro_window_fl": [
      {{s: "0", lu: sec(start)}},
      {{s: "35", lu: sec(start + 1000)}}
    ],
    "sensor.bydsongpro_speed": [
      {{s: "0", lu: sec(start)}},
      {{s: "50", lu: sec(start + 1000)}}
    ]
  }}
}};
const timeline = m.normalizeHistory(raw, sources, start);
const exact = m.stateAt(timeline, start + 1000);
const before = m.stateAt(timeline, start + 999);
const unknown = m.stateAt(timeline, start + 2000);
const groups = m.groupEvents(timeline.events)
  .map((g) => [g.t - start, g.changes.length]);
const route = m.buildRoute(timeline.points, {{gapSeconds: 60, jumpMeters: 500}});
const jumpRoute = m.buildRoute([
  {{t: start, lat: 55, lon: 92}},
  {{t: start + 10000, lat: 55.0001, lon: 92.0001}},
  {{t: start + 20000, lat: 60, lon: 100}}
], {{gapSeconds: 60, jumpMeters: 500}});
const singleRoute = m.buildRoute([{{t: start, lat: 55, lon: 92}}],
  {{width: 360, height: 460, padding: 24}});
const zeroTimeline = m.normalizeHistory({{
  states: {{[tracker]: [
    {{s: "home", lu: sec(start),
      a: {{latitude: 0, longitude: 0, speed: 0, rotation: 0, fix_time: sec(start)}}}}
  ]}}
}}, sources, start);
const truncatedTimeline = m.normalizeHistory({{
  states: {{[tracker]: [
    {{s: "home", lu: sec(start + 120000),
      a: {{latitude: 55, longitude: 92, speed: 0, rotation: 0,
           fix_time: sec(start + 120000)}}}}
  ]}}
}}, sources, start);
const fetched = await m.fetchHistory(
  hass, sources, start, start + 3600000,
  {{chunkMs: 3600000, isCurrent: () => true}}
);
const krasnoyarsk = m.toUtc("2026-12-12T18:25", "Asia/Krasnoyarsk");
const formatted = m.formatInZone(
  krasnoyarsk, "Asia/Krasnoyarsk", {{hour: "2-digit", minute: "2-digit"}}
);
const berlinBefore = m.toUtc("2026-03-29T01:30", "Europe/Berlin");
const berlinAfter = m.toUtc("2026-03-29T03:30", "Europe/Berlin");
const logSources = {{
  tracker: null,
  missing: [],
  entities: {{
    speed: "sensor.log_speed",
    engine_rpm: "sensor.log_rpm",
    brake_pedal: "sensor.log_brake",
    left_turn: "binary_sensor.log_turn"
  }}
}};
const logTimeline = m.normalizeHistory({{
  states: {{
    "sensor.log_speed": [
      {{s: "0", lu: sec(start)}}, {{s: "40", lu: sec(start + 5000)}},
      {{s: "0", lu: sec(start + 9000)}}
    ],
    "sensor.log_rpm": [
      {{s: "0", lu: sec(start)}}, {{s: "900", lu: sec(start + 2000)}},
      {{s: "0", lu: sec(start + 10000)}}
    ],
    "sensor.log_brake": [
      {{s: "0", lu: sec(start)}}, {{s: "8", lu: sec(start + 3000)}},
      {{s: "3", lu: sec(start + 4000)}}, {{s: "0", lu: sec(start + 6000)}}
    ],
    "binary_sensor.log_turn": [
      {{s: "off", lu: sec(start)}}, {{s: "on", lu: sec(start + 7000)}}
    ]
  }}
}}, logSources, start);
const callsAfterSingle = calls.length;
const fetchedMulti = await m.fetchHistory(
  hass, sources, start, start + 3600000,
  {{chunkMs: 1800000, isCurrent: () => true}}
);
const staleFetch = await m.fetchHistory(
  hass, sources, start, start + 3600000,
  {{chunkMs: 1800000, isCurrent: () => false}}
);
const brakeStart = m.normalizeHistory({{
  states: {{"sensor.start_brake": [{{s: "8", lu: sec(start)}}]}}
}}, {{tracker: null, missing: [], entities: {{brake_pedal: "sensor.start_brake"}}}}, start);
document.getElementById("result").textContent = JSON.stringify({{
  resolver: {{
    tracker: sources.tracker,
    driver_door: sources.entities.driver_door,
    speed: sources.entities.speed,
    location_speed: sources.entities.location_speed,
    renamed_tracker: renamed.tracker,
    missing: sources.missing,
  }},
  state_at_exact: {{values: exact.values}},
  state_at_before: {{values: before.values}},
  unknown_is_not_closed: unknown.values.driver_door === "unknown",
  grouped: groups,
  route: {{
    point_times: timeline.points.map((point) => point.t - start),
    segments: route.segments.length,
    jump: jumpRoute.segments.length,
    jump_shape: jumpRoute.segments.map((segment) => segment.length),
    single: singleRoute.points[0],
    zero_point_kept: zeroTimeline.points.length === 1,
  }},
  phase: {{
    dim_at_750: m.phaseAt(750).dim,
    dim_at_250: m.phaseAt(250).dim,
  }},
  utc: {{
    krasnoyarsk,
    expected: Date.UTC(2026, 11, 12, 11, 25),
    formatted,
  }},
  dst: {{
    before: berlinBefore,
    after: berlinAfter,
    before_expected: Date.UTC(2026, 2, 29, 0, 30),
    after_expected: Date.UTC(2026, 2, 29, 1, 30),
  }},
  log: logTimeline.log.map((event) => [event.t - start, event.key, event.value]),
  brake_start: brakeStart.startStates.brake_pedal,
  brake_start_value: m.stateAt(brakeStart, start + 1).values.brake_pedal,
  logged_speed_values: logTimeline.log.filter((event) =>
    event.key === "speed" || event.key === "location_speed").length,
  truncated: truncatedTimeline.truncated,
  fetch: {{
    calls: calls.length,
    tracker_attributes: calls.some((c) => c.no_attributes === false
      && c.minimal_response === false),
    signals_minimal: calls.some((c) => c.no_attributes === true),
    points: fetched.states[tracker] ? fetched.states[tracker].length : 0,
    single_calls: callsAfterSingle,
    multi_points: fetchedMulti.states[tracker] ? fetchedMulti.states[tracker].length : 0,
    multi_calls: calls.length,
    stale: staleFetch.stale,
    stale_states: Object.keys(staleFetch.states).length,
  }}
}});
</script></body></html>"""


def test_history_model_runtime():
    page = PAGE.format(model=MODEL.as_uri())
    with tempfile.TemporaryDirectory(prefix="history-model-") as tmp:
        path = Path(tmp) / "model.html"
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
    data = json.loads(html.unescape(match.group(1)))

    assert data["resolver"]["tracker"] == "device_tracker.bydsongpro_location_2"
    assert data["resolver"]["driver_door"] == "binary_sensor.bydsongpro_driver_door"
    assert data["resolver"]["speed"] == "sensor.bydsongpro_speed"
    assert data["resolver"]["location_speed"] == "sensor.bydsongpro_location_speed"
    assert data["resolver"]["renamed_tracker"] == "device_tracker.renamed_gps"
    assert "brake_pedal" in data["resolver"]["missing"]
    assert data["state_at_exact"]["values"]["driver_door"] == "open"
    assert data["state_at_before"]["values"]["driver_door"] == "closed"
    assert data["unknown_is_not_closed"] is True
    assert data["grouped"] == [[0, 3], [1000, 3], [2000, 1]]
    assert data["route"]["point_times"] == [0, 10000, 120000]
    assert data["route"]["segments"] == 2
    assert data["route"]["jump"] == 2
    assert data["route"]["jump_shape"] == [2, 1]
    assert 170 < data["route"]["single"]["x"] < 190
    assert 220 < data["route"]["single"]["y"] < 240
    assert data["route"]["zero_point_kept"] is True
    assert data["phase"]["dim_at_750"] is True
    assert data["phase"]["dim_at_250"] is False
    assert data["utc"]["krasnoyarsk"] == data["utc"]["expected"]
    assert "18:25" in data["utc"]["formatted"]
    assert data["dst"]["before"] == data["dst"]["before_expected"]
    assert data["dst"]["after"] == data["dst"]["after_expected"]
    assert data["log"] == [
        [2000, "engine", "on"],
        [3000, "brake_pedal", "on"],
        [5000, "movement", "start"],
        [6000, "brake_pedal", "off"],
        [7000, "left_turn", "on"],
        [9000, "movement", "stop"],
        [10000, "engine", "off"],
    ]
    assert data["brake_start"] == "on"
    assert data["brake_start_value"] == "on"
    assert data["logged_speed_values"] == 0
    assert data["truncated"] is True
    assert data["fetch"]["calls"] == 6
    assert data["fetch"]["single_calls"] == 2
    assert data["fetch"]["tracker_attributes"] is True
    assert data["fetch"]["signals_minimal"] is True
    assert data["fetch"]["points"] >= 1
    assert data["fetch"]["multi_points"] == 2
    assert data["fetch"]["multi_calls"] == 6
    assert data["fetch"]["stale"] is True
    assert data["fetch"]["stale_states"] == 0
