package com.car2hass.vehicle;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure mapping from the shared ValueStore to the Android vehicle-tab drawing.
 * No Android dependency: unit-tested by the plain main() harness.
 */
public final class VehicleTabState {

    public static final long STALE_MS = 180_000L;
    public static final double BRAKE_ON = 5.0;
    public static final double BRAKE_OFF = 2.0;

    public static final class PartState {
        public final String state;
        public final Double percent;
        public final long updatedAt;
        public final String source;
        public final boolean stale;

        PartState(String state, Double percent, long updatedAt, String source, boolean stale) {
            this.state = state;
            this.percent = percent;
            this.updatedAt = updatedAt;
            this.source = source;
            this.stale = stale;
        }
    }

    public static final class Snapshot {
        public final Map<String, PartState> parts;
        public final String json;
        public final boolean stale;
        public final String engineRunning;

        Snapshot(Map<String, PartState> parts, String json, boolean stale, String engineRunning) {
            this.parts = parts;
            this.json = json;
            this.stale = stale;
            this.engineRunning = engineRunning;
        }
    }

    private boolean brakeLatched;

    public Snapshot build(ValueStore store, long nowMs) {
        Map<String, PartState> parts = new LinkedHashMap<>();
        long newest = 0L;

        String[][] doors = {
                {"door-fl", "driver_door"}, {"door-fr", "passenger_door"},
                {"door-rl", "rear_left_door"}, {"door-rr", "rear_right_door"},
        };
        for (String[] d : doors) {
            PartState p = openClosed(store, d[1], nowMs);
            parts.put(d[0], p);
            newest = newest(newest, p);
        }

        String[][] windows = {
                {"window-fl", "window_fl", "window_fl_position"},
                {"window-fr", "window_fr", "window_fr_position"},
                {"window-rl", "window_rl", "window_rl_position"},
                {"window-rr", "window_rr", "window_rr_position"},
        };
        for (String[] w : windows) {
            PartState p = window(store, w[1], w[2], nowMs);
            parts.put(w[0], p);
            newest = newest(newest, p);
        }

        PartState head = headlights(store, nowMs);
        parts.put("headlights", head);
        newest = newest(newest, head);

        PartState side = light(store, "sidelights", nowMs);
        parts.put("sidelights", side);
        newest = newest(newest, side);

        PartState brake = brake(store, nowMs);
        parts.put("brake", brake);
        newest = newest(newest, brake);

        String[] turns = turns(store, nowMs);
        String hazardValue = lightValue(value(store, "hazard"));
        PartState left = turnPart(store, "left_turn", hazardValue, turns[0], nowMs);
        PartState right = turnPart(store, "right_turn", hazardValue, turns[1], nowMs);
        parts.put("turn-left", left);
        parts.put("turn-right", right);
        newest = newest(newest, left);
        newest = newest(newest, right);

        PartState engine = engine(store, nowMs);
        parts.put("engine", engine);
        newest = newest(newest, engine);

        boolean overallStale = newest == 0L || nowMs - newest > STALE_MS;
        String engineRunning = "on".equals(engine.state) ? "on" : "off";
        Double speed = speed(store, nowMs);
        String json = toJson(parts, overallStale, engineRunning, speed);
        return new Snapshot(parts, json, overallStale, engineRunning);
    }

    public static Snapshot demoSnapshot(Map<String, Boolean> demo, long nowMs) {
        Map<String, PartState> parts = new LinkedHashMap<>();
        parts.put("door-fl", demoPart(demo, "door-fl", "open", "closed", nowMs));
        parts.put("door-fr", demoPart(demo, "door-fr", "open", "closed", nowMs));
        parts.put("door-rl", demoPart(demo, "door-rl", "open", "closed", nowMs));
        parts.put("door-rr", demoPart(demo, "door-rr", "open", "closed", nowMs));
        parts.put("window-fl", demoPart(demo, "window-fl", "open", "closed", nowMs));
        parts.put("window-fr", demoPart(demo, "window-fr", "open", "closed", nowMs));
        parts.put("window-rl", demoPart(demo, "window-rl", "open", "closed", nowMs));
        parts.put("window-rr", demoPart(demo, "window-rr", "open", "closed", nowMs));
        parts.put("headlights", demoPart(demo, "headlights", "on", "off", nowMs));
        parts.put("sidelights", demoPart(demo, "sidelights", "on", "off", nowMs));
        parts.put("brake", demoPart(demo, "brake", "on", "off", nowMs));
        boolean hazard = Boolean.TRUE.equals(demo.get("hazard"));
        parts.put("turn-left", demoPart(demo, "turn-left", "on", "off", nowMs, hazard));
        parts.put("turn-right", demoPart(demo, "turn-right", "on", "off", nowMs, hazard));
        parts.put("engine", demoPart(demo, "engine", "on", "off", nowMs));
        String engineRunning = "on".equals(parts.get("engine").state) ? "on" : "off";
        return new Snapshot(parts, toJson(parts, false, engineRunning, null), false, engineRunning);
    }

    private static PartState demoPart(Map<String, Boolean> demo, String key,
                                      String onState, String offState, long nowMs) {
        return demoPart(demo, key, onState, offState, nowMs, false);
    }

    private static PartState demoPart(Map<String, Boolean> demo, String key,
                                      String onState, String offState, long nowMs,
                                      boolean forcedOn) {
        boolean on = forcedOn || Boolean.TRUE.equals(demo.get(key));
        return new PartState(on ? onState : offState, null, nowMs, "demo", false);
    }

    private static PartState openClosed(ValueStore store, String key, long now) {
        String raw = value(store, key);
        String state = openClosedValue(raw);
        return part(store, key, state, null, now);
    }

    private static PartState window(ValueStore store, String key, String fallback, long now) {
        String use = store.has(key) ? key : (store.has(fallback) ? fallback : key);
        String raw = value(store, use);
        Double pct = number(raw);
        String state;
        if (pct != null) {
            state = pct > 0 ? "open" : "closed";
        } else {
            state = openClosedValue(raw);
        }
        return part(store, use, state, pct, now);
    }

    private static PartState headlights(ValueStore store, long now) {
        String low = lightValue(value(store, "low_beam"));
        String high = lightValue(value(store, "high_beam"));
        String state;
        if ("on".equals(low) || "on".equals(high)) state = "on";
        else if ("off".equals(low) && "off".equals(high)) state = "off";
        else state = "unknown";
        String key = "on".equals(high) ? "high_beam"
                : (store.has("low_beam") ? "low_beam" : "high_beam");
        return part(store, key, state, null, now);
    }

    private static PartState light(ValueStore store, String key, long now) {
        return part(store, key, lightValue(value(store, key)), null, now);
    }

    private PartState brake(ValueStore store, long now) {
        String key = "brake_pedal";
        String raw = value(store, key);
        Double value = number(raw);
        boolean stale = stale(store, key, now);
        if (raw == null || stale) {
            brakeLatched = false;
            return part(store, key, "unknown", value, now);
        }
        if (value != null) {
            if (value >= BRAKE_ON) brakeLatched = true;
            else if (value <= BRAKE_OFF) brakeLatched = false;
            return part(store, key, brakeLatched ? "on" : "off", value, now);
        }
        String state = lightValue(raw);
        return part(store, key, state, null, now);
    }

    private static String[] turns(ValueStore store, long now) {
        String left = lightValue(value(store, "left_turn"));
        String right = lightValue(value(store, "right_turn"));
        String hazard = lightValue(value(store, "hazard"));
        if ("on".equals(hazard)) return new String[]{"on", "on"};
        if (!"unknown".equals(left) || !"unknown".equals(right)) {
            return new String[]{left, right};
        }
        String fallback = String.valueOf(value(store, "turn_signal")).toLowerCase();
        if (fallback.contains("hazard") || fallback.contains("emergency")) {
            return new String[]{"on", "on"};
        }
        if (fallback.startsWith("left")) return new String[]{"on", "off"};
        if (fallback.startsWith("right")) return new String[]{"off", "on"};
        if (fallback.equals("off") || fallback.equals("0")) return new String[]{"off", "off"};
        return new String[]{"unknown", "unknown"};
    }

    private static PartState turnPart(ValueStore store, String key, String hazard,
                                      String state, long now) {
        String use = "on".equals(hazard) ? "hazard"
                : (store.has(key) ? key : "turn_signal");
        return part(store, use, state, null, now);
    }

    private static Double speed(ValueStore store, long now) {
        if (store == null) return null;
        Double value = number(value(store, "speed"));
        if (value == null || stale(store, "speed", now)) return null;
        return value;
    }

    private static PartState engine(ValueStore store, long now) {
        String rpm = value(store, "engine_rpm");
        Double rpmValue = number(rpm);
        if (rpmValue != null && !stale(store, "engine_rpm", now)) {
            return part(store, "engine_rpm", rpmValue > 0 ? "on" : "off", rpmValue, now);
        }
        String status = lightValue(value(store, "engine_status"));
        String text = value(store, "engine_status");
        boolean on = text != null && !stale(store, "engine_status", now)
                && ("on".equals(status) || "running".equalsIgnoreCase(text)
                || "started".equalsIgnoreCase(text) || "run".equalsIgnoreCase(text)
                || "1".equals(text) || "true".equalsIgnoreCase(text)
                || "engine running".equalsIgnoreCase(text));
        return part(store, "engine_status", on ? "on" : "off", null, now);
    }

    private static PartState part(ValueStore store, String key, String state,
                                  Double percent, long now) {
        long at = store.isRestored(key) ? 0L : store.updatedAt(key);
        return new PartState(state, percent, at,
                store.sourceOf(key), stale(store, key, now));
    }

    private static boolean stale(ValueStore store, String key, long now) {
        long at = store.updatedAt(key);
        return store.isRestored(key) || at == 0L || now - at > STALE_MS;
    }

    private static long newest(long current, PartState part) {
        if (part.stale || part.updatedAt == 0L) return current;
        return Math.max(current, part.updatedAt);
    }

    private static String value(ValueStore store, String key) {
        return store == null ? null : store.get(key);
    }

    private static String openClosedValue(String raw) {
        String text = normalize(raw);
        if (text == null) return "unknown";
        if (text.equals("open") || text.equals("on") || text.equals("1") || text.equals("true")) {
            return "open";
        }
        if (text.equals("closed") || text.equals("off") || text.equals("0") || text.equals("false")) {
            return "closed";
        }
        Double n = number(text);
        if (n != null) return n > 0 ? "open" : "closed";
        return "unknown";
    }

    private static String lightValue(String raw) {
        String text = normalize(raw);
        if (text == null) return "unknown";
        if (text.equals("on") || text.equals("open") || text.equals("1") || text.equals("true")) {
            return "on";
        }
        if (text.equals("off") || text.equals("closed") || text.equals("0") || text.equals("false")) {
            return "off";
        }
        Double n = number(text);
        if (n != null) return n > 0 ? "on" : "off";
        return "unknown";
    }

    private static String normalize(String raw) {
        if (raw == null) return null;
        String text = raw.trim().toLowerCase();
        if (text.isEmpty() || text.equals("---") || text.equals("unknown")
                || text.equals("unavailable") || text.equals("none") || text.equals("—")) {
            return null;
        }
        return text;
    }

    private static Double number(String raw) {
        if (raw == null) return null;
        try {
            return Double.parseDouble(raw.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String toJson(Map<String, PartState> parts, boolean stale,
                                 String engineRunning, Double speed) {
        try {
            JSONObject root = new JSONObject();
            root.put("doors", group(parts, "door-"));
            root.put("windows", group(parts, "window-"));
            root.put("headlights", parts.get("headlights").state);
            root.put("sidelights", parts.get("sidelights").state);
            root.put("brake", parts.get("brake").state);
            root.put("turnLeft", parts.get("turn-left").state);
            root.put("turnRight", parts.get("turn-right").state);
            root.put("engineRunning", engineRunning);
            root.put("speed", speed == null ? JSONObject.NULL : speed);
            root.put("stale", stale);
            JSONArray unknown = new JSONArray();
            JSONArray staleParts = new JSONArray();
            for (Map.Entry<String, PartState> e : parts.entrySet()) {
                if ("unknown".equals(e.getValue().state)) unknown.put(e.getKey());
                if (e.getValue().stale) staleParts.put(e.getKey());
            }
            root.put("unknownParts", unknown);
            root.put("staleParts", staleParts);
            return root.toString();
        } catch (JSONException e) {
            return "{}";
        }
    }

    private static JSONObject group(Map<String, PartState> parts, String prefix) throws JSONException {
        JSONObject out = new JSONObject();
        for (Map.Entry<String, PartState> e : parts.entrySet()) {
            if (e.getKey().startsWith(prefix)) {
                out.put(e.getKey().substring(prefix.length()), e.getValue().state);
            }
        }
        return out;
    }
}
