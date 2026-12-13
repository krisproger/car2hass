/**
 * Pure helpers for the CARTelemetry history card.
 * No DOM, no Home Assistant imports: the card and headless tests share them.
 */

export const SIGNAL_KEYS = [
  "driver_door", "passenger_door", "rear_left_door", "rear_right_door",
  "window_fl", "window_fr", "window_rl", "window_rr",
  "low_beam", "high_beam", "sidelights",
  "left_turn", "right_turn", "hazard",
  "brake_pedal", "engine_rpm", "engine_status",
  "speed", "location_speed", "location_bearing",
];

const DOOR_KEYS = new Set([
  "driver_door", "passenger_door", "rear_left_door", "rear_right_door",
]);
const WINDOW_KEYS = new Set(["window_fl", "window_fr", "window_rl", "window_rr"]);
const LIGHT_KEYS = new Set(["low_beam", "high_beam", "sidelights"]);
const TURN_KEYS = new Set(["left_turn", "right_turn", "hazard"]);
const NUMERIC_KEYS = new Set([
  "window_fl", "window_fr", "window_rl", "window_rr",
  "brake_pedal", "engine_rpm", "speed", "location_speed", "location_bearing",
]);

const ON_WORDS = new Set(["on", "open", "true", "1", "вкл"]);
const OFF_WORDS = new Set(["off", "closed", "false", "0", "выкл"]);
const UNKNOWN_WORDS = new Set(["unknown", "unavailable", "none", "---", "—", "nan", "null"]);
const ENGINE_ON_WORDS = new Set([
  "on", "running", "started", "run", "1", "true", "engine running",
]);
const ENGINE_OFF_WORDS = new Set(["off", "stopped", "stop", "0", "false"]);

export function stateTime(state) {
  const seconds = state.lc != null ? state.lc : state.lu;
  return Number(seconds) * 1000;
}

export function stateValue(state) {
  return state && state.s != null ? String(state.s) : "unknown";
}

export function normalizeToken(raw) {
  if (raw == null) return "unknown";
  const text = String(raw).trim().toLowerCase();
  if (!text || UNKNOWN_WORDS.has(text)) return "unknown";
  if (ON_WORDS.has(text)) return "on";
  if (OFF_WORDS.has(text)) return "off";
  return text;
}

export function normalizeSignal(key, raw) {
  if (DOOR_KEYS.has(key)) {
    const token = normalizeToken(raw);
    if (token === "on") return "open";
    if (token === "off") return "closed";
    if (token === "unknown") return "unknown";
    const n = Number(String(raw).replace(",", "."));
    if (Number.isFinite(n)) return n > 0 ? "open" : "closed";
    return "unknown";
  }
  if (WINDOW_KEYS.has(key)) {
    const n = Number(String(raw).replace(",", "."));
    if (Number.isFinite(n)) return n > 0 ? "open" : "closed";
    const token = normalizeToken(raw);
    return token === "on" ? "open" : token === "off" ? "closed" : "unknown";
  }
  if (LIGHT_KEYS.has(key) || TURN_KEYS.has(key)) {
    return normalizeToken(raw);
  }
  if (NUMERIC_KEYS.has(key)) {
    const n = Number(String(raw).replace(",", "."));
    return Number.isFinite(n) ? n : "unknown";
  }
  return normalizeToken(raw);
}

export function eventKind(key) {
  if (DOOR_KEYS.has(key)) return "door";
  if (WINDOW_KEYS.has(key)) return "window";
  if (LIGHT_KEYS.has(key)) return "light";
  if (TURN_KEYS.has(key)) return "turn";
  if (key === "brake_pedal") return "brake";
  if (key === "engine_rpm" || key === "engine_status") return "engine";
  if (key === "speed" || key === "location_speed") return "movement";
  return "other";
}

export function resolveSources(hass, config) {
  const car = String((config && config.car) || "").toLowerCase();
  const tracker = findTracker(hass, config, car);
  const trackerEntry = tracker && hass.entities ? hass.entities[tracker] : null;
  const deviceIds = [];
  if (config && config.device_id) deviceIds.push(config.device_id);
  if (trackerEntry && trackerEntry.device_id) deviceIds.push(trackerEntry.device_id);
  const trackerDevice = trackerEntry && hass.devices
    ? hass.devices[trackerEntry.device_id] : null;
  if (trackerDevice && trackerDevice.via_device_id) {
    deviceIds.push(trackerDevice.via_device_id);
  }
  const entities = {};
  const missing = [];
  const disabled = [];
  for (const key of SIGNAL_KEYS) {
    let eid = config && config.entities ? config.entities[key] : null;
    if (!eid) eid = findEntity(hass, key, car, deviceIds);
    if (eid) {
      entities[key] = eid;
      const entry = hass.entities ? hass.entities[eid] : null;
      if (entry && (entry.disabled_by || entry.hidden_by)) disabled.push(key);
      if (!hass.states || !hass.states[eid]) missing.push(key);
    } else {
      missing.push(key);
    }
  }
  return {
    tracker: tracker || null,
    deviceId: deviceIds[0] || null,
    deviceIds,
    entities,
    missing,
    disabled,
  };
}

function findTracker(hass, config, car) {
  const explicit = config && config.tracker;
  if (explicit) return explicit;
  const candidates = [];
  if (car) {
    candidates.push(`device_tracker.${car}_location_2`);
    candidates.push(`device_tracker.${car}_location`);
    candidates.push(`device_tracker.${car}_tracker`);
    candidates.push(`device_tracker.${car}`);
  }
  const exists = (eid) => Boolean(
    (hass.states && hass.states[eid]) || (hass.entities && hass.entities[eid])
  );
  const live = candidates.find((eid) => {
    const state = hass.states ? hass.states[eid] : null;
    const attrs = (state && state.attributes) || {};
    return attrs.latitude != null && attrs.longitude != null;
  });
  if (live) return live;
  const known = candidates.find(exists);
  if (known) return known;

  // Entity ids can be renamed/localized; the integration tracker always has a
  // `_tracker` unique_id and lives on a device whose name carries the car.
  const trackers = [];
  for (const [eid, entry] of Object.entries(hass.entities || {})) {
    if (!eid.startsWith("device_tracker.")) continue;
    if (!entry || !entry.unique_id || !String(entry.unique_id).endsWith("_tracker")) continue;
    const device = hass.devices ? hass.devices[entry.device_id] : null;
    const name = device && device.name ? String(device.name).toLowerCase() : "";
    trackers.push({eid, matchesCar: Boolean(car) && (name.includes(car) || eid.includes(car))});
  }
  const matched = trackers.find((item) => item.matchesCar);
  if (matched) return matched.eid;

  let fallback = null;
  for (const [eid, state] of Object.entries(hass.states || {})) {
    if (!eid.startsWith("device_tracker.")) continue;
    const attrs = state.attributes || {};
    if (attrs.latitude == null || attrs.longitude == null) continue;
    if (car && eid.includes(car)) return eid;
    if (!fallback) fallback = eid;
  }
  return fallback;
}

function findEntity(hass, key, car, deviceIds) {
  const entries = hass.entities || {};
  const binaryFirst = DOOR_KEYS.has(key) || LIGHT_KEYS.has(key) || TURN_KEYS.has(key);
  const domains = binaryFirst ? ["binary_sensor", "sensor"] : ["sensor", "binary_sensor"];
  const matches = [];
  for (const [eid, entry] of Object.entries(entries)) {
    if (!entry || !entry.unique_id) continue;
    if (uniqueSuffixKey(entry.unique_id) !== key) continue;
    if (deviceIds.length && !deviceIds.includes(entry.device_id)) continue;
    matches.push({eid, entry, domain: eid.split(".")[0]});
  }
  matches.sort((a, b) => domains.indexOf(a.domain) - domains.indexOf(b.domain));
  if (matches.length) return matches[0].eid;
  for (const domain of domains) {
    const eid = car ? `${domain}.${car}_${key}` : null;
    if (eid && ((hass.states && hass.states[eid]) || (hass.entities && hass.entities[eid]))) {
      return eid;
    }
  }
  for (const [eid, entry] of Object.entries(entries)) {
    if (entry && entry.unique_id && uniqueSuffixKey(entry.unique_id) === key) {
      return eid;
    }
  }
  return null;
}

/** Longest signal key that a unique_id ends with, so `_speed` never matches
 * `_location_speed` and `_turn` never matches `_left_turn`. */
function uniqueSuffixKey(uniqueId) {
  let matched = null;
  for (const key of SIGNAL_KEYS) {
    if (!uniqueId.endsWith(`_${key}`)) continue;
    if (!matched || key.length > matched.length) matched = key;
  }
  return matched;
}

export function historyChunks(startMs, endMs, chunkMs = 6 * 3600 * 1000) {
  const start = Number(startMs);
  const end = Number(endMs);
  if (!Number.isFinite(start) || !Number.isFinite(end) || end <= start) return [];
  const chunk = Math.max(60 * 1000, Number(chunkMs) || 6 * 3600 * 1000);
  const out = [];
  for (let at = start; at < end; at += chunk) {
    out.push({startMs: at, endMs: Math.min(end, at + chunk)});
  }
  return out;
}

export async function fetchHistory(hass, sources, startMs, endMs, options = {}) {
  const chunkMs = options.chunkMs || 6 * 3600 * 1000;
  const isCurrent = options.isCurrent || (() => true);
  const chunks = historyChunks(startMs, endMs, chunkMs);
  const states = {};
  const seen = new Set();
  const tracker = sources.tracker;
  const signalIds = Object.values(sources.entities || {});
  for (const chunk of chunks) {
    if (!isCurrent()) return {states: {}, stale: true};
    const base = {
      type: "history/history_during_period",
      start_time: new Date(chunk.startMs).toISOString(),
      end_time: new Date(chunk.endMs).toISOString(),
      include_start_time_state: true,
      significant_changes_only: true,
    };
    const parts = [];
    if (tracker) {
      // minimal_response drops attributes after the first state, which would
      // leave a single GPS point for the whole chunk.
      parts.push(await hass.callWS({
        ...base,
        entity_ids: [tracker],
        minimal_response: false,
        no_attributes: false,
      }));
    }
    if (signalIds.length) {
      parts.push(await hass.callWS({
        ...base,
        entity_ids: signalIds,
        minimal_response: true,
        no_attributes: true,
      }));
    }
    for (const part of parts) {
      for (const [eid, list] of Object.entries(part || {})) {
        for (const state of list || []) {
          const id = `${eid}|${state.lu}|${state.s}`;
          if (seen.has(id)) continue;
          seen.add(id);
          (states[eid] ||= []).push(state);
        }
      }
    }
    if (!isCurrent()) return {states: {}, stale: true};
  }
  for (const list of Object.values(states)) {
    list.sort((a, b) => (a.lc != null ? a.lc : a.lu) - (b.lc != null ? b.lc : b.lu));
  }
  return {states, stale: false};
}

export function normalizeHistory(raw, sources, startMs, options = {}) {
  const states = raw && raw.states ? raw.states : (raw || {});
  const brakeOn = Number(options.brakeOn ?? 5);
  const brakeOff = Number(options.brakeOff ?? 2);
  const points = [];
  const events = [];
  const startStates = {};
  let truncated = false;

  const tracker = sources.tracker;
  if (tracker && states[tracker]) {
    let first = null;
    for (const state of states[tracker]) {
      const attrs = state.a || {};
      const lat = Number(attrs.latitude);
      const lon = Number(attrs.longitude);
      if (!Number.isFinite(lat) || !Number.isFinite(lon)) continue;
      const recorded = Number(state.lu != null ? state.lu : state.lc) * 1000;
      const fix = parseFixTime(attrs.fix_time, recorded);
      const point = {
        t: fix,
        recorded,
        lat,
        lon,
        speed: finiteOrNull(attrs.speed),
        rotation: finiteOrNull(attrs.rotation),
        accuracy: finiteOrNull(attrs.gps_accuracy),
      };
      points.push(point);
      if (first == null) first = point;
    }
    points.sort((a, b) => a.t - b.t);
    if (first && first.t > startMs + 60 * 1000) truncated = true;
  }

  for (const key of SIGNAL_KEYS) {
    const eid = sources.entities ? sources.entities[key] : null;
    if (!eid || !states[eid]) continue;
    const list = states[eid];
    let firstEvent = null;
    for (const state of list) {
      const t = stateTime(state);
      const value = normalizeSignal(key, stateValue(state));
      const event = {t, key, entity_id: eid, value, kind: eventKind(key), raw: stateValue(state)};
      events.push(event);
      if (firstEvent == null) firstEvent = event;
    }
    if (firstEvent && firstEvent.t <= startMs) {
      firstEvent.start = true;
      startStates[key] = firstEvent.value;
    } else if (firstEvent) {
      startStates[key] = "unknown";
      if (firstEvent.t > startMs + 60 * 1000) truncated = true;
    }
  }

  events.sort((a, b) => a.t - b.t);
  normalizeBrake(events, startStates, brakeOn, brakeOff);

  const missing = new Set(sources.missing || []);
  for (const key of SIGNAL_KEYS) {
    if (!startStates[key] && !events.some((event) => event.key === key)) {
      missing.add(key);
    }
  }
  return {
    points,
    events,
    log: buildLog(events, startStates, options),
    startStates,
    truncated,
    missing: Array.from(missing),
  };
}

/**
 * Human-meaningful log: only real changes, plus derived movement/engine
 * start-stop transitions. State events stay untouched in `timeline.events`.
 */
export function buildLog(events, startStates = {}, options = {}) {
  const threshold = Number(options.movingSpeed ?? 3);
  const previous = { ...startStates };
  let engine = engineRunning(previous.engine_rpm, previous.engine_status);
  let moving = speedMoving(previous, threshold);
  const log = [];
  for (const event of events || []) {
    if (event.start) continue;
    if (event.key === "engine_rpm" || event.key === "engine_status") {
      previous[event.key] = event.value;
      const next = engineRunning(previous.engine_rpm, previous.engine_status);
      if (next !== engine) {
        engine = next;
        log.push({
          t: event.t, key: "engine", kind: "engine",
          value: next ? "on" : "off", source: event.key,
        });
      }
      continue;
    }
    if (event.key === "speed" || event.key === "location_speed") {
      previous[event.key] = event.value;
      const next = speedMoving(previous, threshold);
      if (next !== moving) {
        moving = next;
        log.push({
          t: event.t, key: "movement", kind: "movement",
          value: next ? "start" : "stop", source: event.key,
        });
      }
      continue;
    }
    const before = previous[event.key];
    previous[event.key] = event.value;
    if (before === event.value) continue;
    log.push(event);
  }
  return log;
}

function engineRunning(rpm, status) {
  const value = Number(rpm);
  if (Number.isFinite(value) && value > 0) return true;
  return ENGINE_ON_WORDS.has(String(status == null ? "" : status).trim().toLowerCase());
}

function speedMoving(values, threshold) {
  for (const key of ["speed", "location_speed"]) {
    const value = Number(values[key]);
    if (Number.isFinite(value)) return value > threshold;
  }
  return false;
}

function normalizeBrake(events, startStates, brakeOn, brakeOff) {
  let latched = false;
  const start = Number(startStates.brake_pedal);
  const knownStart = Number.isFinite(start);
  if (knownStart) latched = start >= brakeOn;
  const initial = latched;
  for (const event of events) {
    if (event.key !== "brake_pedal") continue;
    const raw = Number(event.value);
    if (!Number.isFinite(raw)) {
      event.value = "unknown";
      latched = false;
      continue;
    }
    if (raw >= brakeOn) latched = true;
    else if (raw <= brakeOff) latched = false;
    event.value = latched ? "on" : "off";
    event.percent = raw;
  }
  if (knownStart) startStates.brake_pedal = initial ? "on" : "off";
}

function parseFixTime(rawFix, recorded) {
  if (rawFix == null) return recorded;
  let fix = Number(rawFix);
  if (!Number.isFinite(fix) || fix <= 0) return recorded;
  if (fix > 1e12) {
    // Already milliseconds.
  } else {
    fix *= 1000;
  }
  if (Math.abs(fix - recorded) > 24 * 3600 * 1000) return recorded;
  return fix;
}

function finiteOrNull(value) {
  const n = Number(value);
  return Number.isFinite(n) ? n : null;
}

export function stateAt(timeline, t) {
  const values = {...(timeline.startStates || {})};
  const updatedAt = {};
  let index = 0;
  const events = timeline.events || [];
  while (index < events.length && events[index].t <= t) {
    const event = events[index];
    values[event.key] = event.value;
    updatedAt[event.key] = event.t;
    index++;
  }
  return {values, updatedAt, missing: timeline.missing || []};
}

export function groupEvents(events) {
  const groups = [];
  let current = null;
  for (const event of events || []) {
    if (!current || current.t !== event.t) {
      current = {t: event.t, changes: []};
      groups.push(current);
    }
    current.changes.push(event);
  }
  return groups;
}

export function phaseAt(t) {
  return {dim: Math.abs(Number(t) || 0) % 1000 >= 500};
}

export function toUtc(localValue, timeZone) {
  const text = String(localValue || "").trim();
  const match = text.match(
    /^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})(?::(\d{2}))?/
  );
  if (!match) return NaN;
  const [, y, mo, d, h, mi, s] = match;
  const guess = Date.UTC(
    Number(y), Number(mo) - 1, Number(d),
    Number(h), Number(mi), Number(s || 0)
  );
  let utc = guess - zoneOffset(guess, timeZone);
  const second = zoneOffset(utc, timeZone);
  if (second !== zoneOffset(guess, timeZone)) utc = guess - second;
  return utc;
}

function zoneOffset(ts, timeZone) {
  if (!timeZone) return 0;
  const parts = new Intl.DateTimeFormat("en-US", {
    timeZone,
    year: "numeric", month: "2-digit", day: "2-digit",
    hour: "2-digit", minute: "2-digit", second: "2-digit",
    hour12: false,
  }).formatToParts(new Date(ts));
  const map = {};
  for (const part of parts) map[part.type] = part.value;
  const asUtc = Date.UTC(
    Number(map.year), Number(map.month) - 1, Number(map.day),
    Number(map.hour) % 24, Number(map.minute), Number(map.second)
  );
  return asUtc - ts;
}

export function formatInZone(ts, timeZone, options = {}) {
  return new Intl.DateTimeFormat("ru-RU", {
    timeZone: timeZone || undefined,
    year: "numeric", month: "2-digit", day: "2-digit",
    hour: "2-digit", minute: "2-digit", second: "2-digit",
    hour12: false,
    ...options,
  }).format(new Date(ts));
}

export function buildRoute(points, options = {}) {
  const gapMs = Number(options.gapSeconds ?? 60) * 1000;
  const jumpMeters = Number(options.jumpMeters ?? 500);
  const width = Number(options.width ?? 360);
  const height = Number(options.height ?? 460);
  const padding = Number(options.padding ?? 24);
  const list = (points || []).slice().sort((a, b) => a.t - b.t);
  if (!list.length) {
    return {
      segments: [], points: [], bounds: null,
      project: () => null, markerAt: () => null, nearest: () => null,
    };
  }
  const origin = list[0];
  const cosLat = Math.cos((origin.lat * Math.PI) / 180);
  const projected = list.map((point) => {
    const east = (point.lon - origin.lon) * 111320 * cosLat;
    const north = (point.lat - origin.lat) * 110540;
    return {point, east, north};
  });
  const minEast = Math.min(...projected.map((p) => p.east));
  const maxEast = Math.max(...projected.map((p) => p.east));
  const minNorth = Math.min(...projected.map((p) => p.north));
  const maxNorth = Math.max(...projected.map((p) => p.north));
  const rawEast = maxEast - minEast;
  const rawNorth = maxNorth - minNorth;
  const spanEast = Math.max(1, rawEast);
  const spanNorth = Math.max(1, rawNorth);
  const still = Math.hypot(rawEast, rawNorth) < 2;
  const scale = still ? 1 : Math.min(
    (width - padding * 2) / spanEast,
    (height - padding * 2) / spanNorth
  );
  const projectXY = (east, north) => ({
    x: padding + (east - minEast) * scale
      + ((width - padding * 2) - spanEast * scale) / 2,
    y: height - padding - (north - minNorth) * scale
      - ((height - padding * 2) - spanNorth * scale) / 2,
  });
  const pixels = projected.map(({point, east, north}) => ({
    point, east, north, ...projectXY(east, north),
  }));

  const segments = [];
  let segment = [];
  for (let i = 0; i < pixels.length; i++) {
    const current = pixels[i];
    if (i > 0) {
      const previous = pixels[i - 1];
      const dx = current.east - previous.east;
      const dy = current.north - previous.north;
      const distance = Math.sqrt(dx * dx + dy * dy);
      if (current.point.t - previous.point.t > gapMs || distance > jumpMeters) {
        if (segment.length) segments.push(segment);
        segment = [];
      }
    }
    segment.push(current);
  }
  if (segment.length) segments.push(segment);

  return {
    segments,
    points: pixels,
    bounds: {minEast, maxEast, minNorth, maxNorth, origin, scale},
    project: (lat, lon) => projectXY(
      (lon - origin.lon) * 111320 * cosLat,
      (lat - origin.lat) * 110540
    ),
    markerAt: (t) => {
      let found = null;
      for (const pixel of pixels) {
        if (pixel.point.t <= t) found = pixel;
        else break;
      }
      if (!found) return null;
      return {
        ...found,
        stale: t - found.point.t > gapMs,
      };
    },
    nearest: (x, y) => {
      let best = null;
      let bestDistance = Infinity;
      for (const pixel of pixels) {
        const dx = pixel.x - x;
        const dy = pixel.y - y;
        const distance = dx * dx + dy * dy;
        if (distance < bestDistance) {
          best = pixel;
          bestDistance = distance;
        }
      }
      return best;
    },
  };
}
