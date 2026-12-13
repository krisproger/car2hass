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
const invalidTimeline = m.normalizeHistory({{
  states: {{[tracker]: [
    {{s: "home", lu: sec(start), a: {{latitude: null, longitude: 92, speed: 5, rotation: 10}}}},
    {{s: "home", lu: sec(start + 1000), a: {{longitude: 92}}}},
    {{s: "home", lu: sec(start + 2000), a: {{latitude: "", longitude: 92}}}},
    {{s: "home", lu: sec(start + 3000), a: {{latitude: "   ", longitude: 92}}}},
    {{s: "home", lu: sec(start + 4000), a: {{latitude: true, longitude: 92}}}},
    {{s: "home", lu: sec(start + 5000),
      a: {{latitude: "55.1", longitude: "92.2", speed: "10", rotation: "0",
           fix_time: sec(start + 5000)}}}},
    {{s: "home", lu: sec(start + 6000),
      a: {{latitude: 90, longitude: 180, speed: null, rotation: null}}}},
    {{s: "home", lu: sec(start + 7000),
      a: {{latitude: -90, longitude: -180, speed: "", rotation: " "}}}},
    {{s: "home", lu: sec(start + 8000), a: {{latitude: 90.0001, longitude: 92}}}},
    {{s: "home", lu: sec(start + 9000), a: {{latitude: 55, longitude: 180.1}}}},
    {{s: "home", lu: sec(start + 10000), a: {{latitude: [55], longitude: 92}}}},
    {{s: "home", lu: sec(start + 11000), a: {{latitude: 55, longitude: {{}}}}}},
    {{s: "home", lu: sec(start + 12000),
      a: {{latitude: "55,5", longitude: "92,5", speed: false, rotation: true}}}}
  ]}}
}}, sources, start);
const allInvalid = m.normalizeHistory({{
  states: {{[tracker]: [
    {{s: "home", lu: sec(start), a: {{latitude: null, longitude: null}}}},
    {{s: "home", lu: sec(start + 1000), a: {{latitude: true, longitude: false}}}},
    {{s: "home", lu: sec(start + 2000), a: {{latitude: 91, longitude: 181}}}}
  ]}}
}}, sources, start);
const staleGap = m.normalizeHistory({{
  states: {{[tracker]: [
    {{s: "home", lu: sec(start),
      a: {{latitude: 55, longitude: 92, speed: 5, rotation: 10}}}},
    {{s: "home", lu: sec(start + 70000), a: {{latitude: null, longitude: null}}}},
    {{s: "home", lu: sec(start + 120000),
      a: {{latitude: 55.001, longitude: 92.001, speed: 10, rotation: 20}}}}
  ]}}
}}, sources, start);
const staleRoute = m.buildRoute(staleGap.points, {{gapSeconds: 60}});
const staleMarker = staleRoute.markerAt(start + 70000);
const mapView = m.buildMapView(staleGap.points,
  {{width: 360, height: 460, padding: 24, gapSeconds: 60}});
const mapPoint = mapView.project(55, 92);
const mapMarker = mapView.markerAt(start + 10000);
const singleMap = m.buildMapView([{{t: start, lat: 55, lon: 92}}],
  {{width: 360, height: 460}});
const emptyMap = m.buildMapView([], {{width: 360, height: 460}});
const dirtyPoints = [
  {{t: start, lat: null, lon: 92}},
  {{t: start + 1000, lat: 91, lon: 92}},
  {{t: start + 2000, lat: 55, lon: 92}}
];
const dirtyRoute = m.buildRoute(dirtyPoints, {{width: 360, height: 460}});
const dirtyMap = m.buildMapView(dirtyPoints, {{width: 360, height: 460}});
const tileSample = m.tileUrl(
  "/api/map_tiles/raster/{{z}}/{{x}}/{{y}}.png?token={{token}}",
  {{z: 10, x: 5, y: 7}}, "abc"
);
const coord = (value, min, max) => m.parseCoordinate(value, min, max);
const coordChecks = [
  coord(null, -90, 90), coord(undefined, -90, 90),
  coord("", -90, 90), coord("  ", -90, 90),
  coord(true, -90, 90), coord(false, -90, 90),
  coord([], -90, 90), coord({{}}, -90, 90),
  coord("55.5", -90, 90), coord("55,5", -90, 90),
  coord(0, -90, 90), coord(-0, -90, 90),
  coord(90, -90, 90), coord(-90, -90, 90),
  coord(90.0001, -90, 90), coord(-90.0001, -90, 90),
  coord(180, -180, 180), coord(-180, -180, 180),
  coord(180.0001, -180, 180), coord(-180.0001, -180, 180)
];
const tripStart = Date.UTC(2026, 11, 12, 11, 25, 0);
const tripStates = [];
for (let i = 0; i < 59; i++) {{
  const at = tripStart + i * 15000 + (i >= 30 ? 300000 : 0);
  tripStates.push({{s: "home", lu: at / 1000,
    a: {{latitude: 55 + i * 0.0001, longitude: 92 + i * 0.0001,
         speed: i % 7 === 0 ? 0 : 30 + i, rotation: (i * 7) % 360,
         fix_time: at / 1000}}}});
}}
const tripTimeline = m.normalizeHistory(
  {{states: {{[tracker]: tripStates}}}}, sources, tripStart);
const tripRoute = m.buildRoute(tripTimeline.points, {{gapSeconds: 60}});
const tripMap = m.buildMapView(tripTimeline.points, {{gapSeconds: 60}});
const tripMarker = tripRoute.markerAt(tripStart + 435000);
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
const brakeSources = {{
  tracker: null, missing: [], entities: {{brake_pedal: "sensor.log_brake"}}
}};
const brakeSeries = m.normalizeHistory({{
  states: {{"sensor.log_brake": [
    {{s: "0", lu: sec(start)}},
    {{s: "4.9", lu: sec(start + 1000)}},
    {{s: "5", lu: sec(start + 2000)}},
    {{s: "2.1", lu: sec(start + 3000)}},
    {{s: "2", lu: sec(start + 4000)}},
    {{s: "0", lu: sec(start + 5000)}},
    {{s: "unknown", lu: sec(start + 6000)}}
  ]}}
}}, brakeSources, start);
const brakeFraction = m.normalizeHistory({{
  states: {{"sensor.log_brake": [
    {{s: "0.08", lu: sec(start)}},
    {{s: "0.03", lu: sec(start + 1000)}},
    {{s: "0.02", lu: sec(start + 2000)}},
    {{s: "0", lu: sec(start + 3000)}}
  ]}}
}}, brakeSources, start, {{brakeScale: 100}});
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
  coords: {{
    checks: coordChecks,
    count: invalidTimeline.points.length,
    list: invalidTimeline.points.map((point) =>
      [point.t - start, point.lat, point.lon, point.speed, point.rotation]),
    all_invalid: allInvalid.points.length,
    all_invalid_segments: m.buildRoute(allInvalid.points).segments.length,
    all_invalid_marker: m.buildRoute(allInvalid.points).markerAt(start + 5000),
    stale_time: staleMarker ? staleMarker.point.t - start : null,
    stale_flag: staleMarker ? staleMarker.stale : null,
    gap_segments: staleRoute.segments.length,
  }},
  map_view: {{
    z: mapView.bounds ? mapView.bounds.z : null,
    tiles: mapView.tiles.length,
    tile_z_ok: mapView.tiles.every((tile) => tile.z === mapView.bounds.z),
    tile_in_view: mapView.tiles.every((tile) =>
      tile.left > -256 && tile.top > -256
      && tile.left < 360 && tile.top < 460),
    segments: mapView.segments.length,
    projected: [mapPoint.x, mapPoint.y],
    first: [mapView.points[0].x, mapView.points[0].y],
    marker: [mapMarker.x, mapMarker.y],
    single_z: singleMap.bounds ? singleMap.bounds.z : null,
    empty_tiles: emptyMap.tiles.length,
    empty_marker: emptyMap.markerAt(start),
    tile_url: tileSample,
    dirty_route_points: dirtyRoute.points.length,
    dirty_map_points: dirtyMap.points.length,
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
  brake_series: brakeSeries.events
    .filter((event) => event.key === "brake_pedal")
    .map((event) => [event.t - start, event.value]),
  brake_start_series: brakeSeries.startStates.brake_pedal,
  brake_fraction: brakeFraction.events
    .filter((event) => event.key === "brake_pedal")
    .map((event) => [event.t - start, event.value]),
  logged_speed_values: logTimeline.log.filter((event) =>
    event.key === "speed" || event.key === "location_speed").length,
  trip: {{
    count: tripTimeline.points.length,
    segments: tripRoute.segments.length,
    map_tiles: tripMap.tiles.length,
    first: tripTimeline.points[0].t - tripStart,
    last: tripTimeline.points[58].t - tripStart,
    marker_time: tripMarker ? tripMarker.point.t - tripStart : null,
    marker_speed: tripMarker ? tripMarker.point.speed : null,
    marker_rotation: tripMarker ? tripMarker.point.rotation : null,
  }},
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
    assert data["coords"]["checks"] == [
        None, None, None, None, None, None, None, None,
        55.5, 55.5, 0, 0,
        90, -90, None, None,
        180, -180, None, None,
    ]
    assert data["coords"]["count"] == 4
    assert data["coords"]["list"] == [
        [5000, 55.1, 92.2, 10, 0],
        [6000, 90, 180, None, None],
        [7000, -90, -180, None, None],
        [12000, 55.5, 92.5, None, None],
    ]
    assert data["coords"]["all_invalid"] == 0
    assert data["coords"]["all_invalid_segments"] == 0
    assert data["coords"]["all_invalid_marker"] is None
    assert data["coords"]["stale_time"] == 0
    assert data["coords"]["stale_flag"] is True
    assert data["coords"]["gap_segments"] == 2
    assert data["map_view"]["tiles"] > 0
    assert data["map_view"]["tile_z_ok"] is True
    assert data["map_view"]["tile_in_view"] is True
    assert data["map_view"]["segments"] == 2
    assert abs(data["map_view"]["projected"][0] - data["map_view"]["first"][0]) < 0.01
    assert abs(data["map_view"]["projected"][1] - data["map_view"]["first"][1]) < 0.01
    assert data["map_view"]["marker"] == data["map_view"]["first"]
    assert data["map_view"]["single_z"] == 16
    assert data["map_view"]["empty_tiles"] == 0
    assert data["map_view"]["empty_marker"] is None
    assert data["map_view"]["tile_url"] == (
        "/api/map_tiles/raster/10/5/7.png?token=abc"
    )
    assert data["map_view"]["dirty_route_points"] == 1
    assert data["map_view"]["dirty_map_points"] == 1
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
    assert data["brake_start_series"] == "off"
    assert data["brake_series"] == [
        [0, "off"],
        [1000, "off"],
        [2000, "on"],
        [3000, "on"],
        [4000, "off"],
        [5000, "off"],
        [6000, "unknown"],
    ]
    assert data["brake_fraction"] == [
        [0, "on"],
        [1000, "on"],
        [2000, "off"],
        [3000, "off"],
    ]
    assert data["logged_speed_values"] == 0
    assert data["trip"]["count"] == 59
    assert data["trip"]["segments"] == 2
    assert data["trip"]["map_tiles"] > 0
    assert data["trip"]["first"] == 0
    assert data["trip"]["last"] == 58 * 15000 + 300000
    assert data["trip"]["marker_time"] == 29 * 15000
    assert data["trip"]["marker_speed"] == 59
    assert data["trip"]["marker_rotation"] == (29 * 7) % 360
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
