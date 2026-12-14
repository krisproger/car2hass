package com.car2hass.vehicle;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure builder for the versioned Voyah Free sensor-audit block and its
 * compatibility sensor status map. No Android dependencies.
 */
public final class VoyahAuditModel {

    public static final int VERSION = 1;
    public static final List<String> PRIORITY = Arrays.asList(
            "fuel_consumption_avg", "fuel_rate", "ambient_temp", "outside_temp",
            "brake_pedal", "battery_12v_voltage");
    public static final List<String> CONTROL = Arrays.asList("speed", "soc", "range");

    private static final Map<String, String> UNITS = new LinkedHashMap<>();
    static {
        UNITS.put("fuel_consumption_avg", "L/100km");
        UNITS.put("fuel_rate", "L/h");
        UNITS.put("ambient_temp", "°C");
        UNITS.put("outside_temp", "°C");
        UNITS.put("battery_12v_voltage", "V");
        UNITS.put("speed", "km/h");
        UNITS.put("soc", "%");
        UNITS.put("range", "km");
        // brake_pedal unit is intentionally unknown: percent vs discrete status
        // is exactly what this audit has to establish.
    }

    private VoyahAuditModel() {}

    /** Adds report_id, the versioned audit block and the compatibility sensors. */
    public static JSONObject build(JSONObject base, JSONObject meta,
            Map<String, Map<String, ProbeResult>> attempts,
            Map<String, JSONObject> live, JSONArray manual, String comment)
            throws JSONException {
        return build(base, meta, attempts, live, manual, comment,
                new LinkedHashMap<>());
    }

    public static JSONObject build(JSONObject base, JSONObject meta,
            Map<String, Map<String, ProbeResult>> attempts,
            Map<String, JSONObject> live, JSONArray manual, String comment,
            Map<String, Map<String, String>> attemptTimes)
            throws JSONException {
        JSONObject root = base == null ? new JSONObject() : base;
        String reportId = meta.optString("report_id", "");
        if (!reportId.isEmpty()) root.put("report_id", reportId);

        JSONObject audit = new JSONObject();
        audit.put("version", VERSION);
        audit.put("report_id", reportId);
        copy(meta, audit, "app_version");
        copy(meta, audit, "started_at_utc");
        copy(meta, audit, "ended_at_utc");
        audit.put("tz_offset_min", meta.optInt("tz_offset_min", 0));
        copy(meta, audit, "device_model");
        copy(meta, audit, "android_release");
        copy(meta, audit, "head_unit_version");
        copy(meta, audit, "voyah_tweaks_version");
        copy(meta, audit, "profile");
        copy(meta, audit, "powertrain");
        audit.put("completed", meta.optBoolean("completed", false));

        JSONObject priority = new JSONObject();
        JSONObject control = new JSONObject();
        for (String key : PRIORITY) {
            priority.put(key, buildKey(key, attempts, live, attemptTimes));
        }
        for (String key : CONTROL) control.put(key, buildKey(key, attempts, live, attemptTimes));
        audit.put("priority", priority);
        audit.put("control", control);
        audit.put("manual_observations", manual == null ? new JSONArray() : manual);
        audit.put("comment", comment == null ? "" : comment);
        root.put("voyah_audit", audit);

        // Existing MCP/admin readers use root.sensors; mirror the focused
        // attempts there so availability stats include this audit.
        JSONObject sensors = new JSONObject();
        for (String key : allKeys()) {
            JSONObject per = new JSONObject();
            Map<String, ProbeResult> byChannel = attempts == null ? null : attempts.get(key);
            if (byChannel != null) {
                for (Map.Entry<String, ProbeResult> e : byChannel.entrySet()) {
                    per.put(e.getKey(), e.getValue() == null
                            ? "not_checked" : e.getValue().status.name().toLowerCase());
                }
            }
            sensors.put(key, per);
        }
        root.put("sensors", sensors);
        return ReportPrivacyFilter.sanitize(root);
    }

    public static List<String> allKeys() {
        List<String> keys = new java.util.ArrayList<>(PRIORITY);
        keys.addAll(CONTROL);
        return keys;
    }

    private static JSONObject buildKey(String key,
            Map<String, Map<String, ProbeResult>> attempts,
            Map<String, JSONObject> live,
            Map<String, Map<String, String>> attemptTimes) throws JSONException {
        JSONObject out = new JSONObject();
        out.put("unit", UNITS.containsKey(key) ? UNITS.get(key) : JSONObject.NULL);
        JSONObject attemptJson = new JSONObject();
        JSONObject rejected = new JSONObject();
        String selected = null;
        Map<String, ProbeResult> byChannel = attempts == null ? null : attempts.get(key);
        if (byChannel != null) {
            for (Map.Entry<String, ProbeResult> e : byChannel.entrySet()) {
                ProbeResult r = e.getValue();
                String state = r == null ? "not_checked" : r.status.name().toLowerCase();
                JSONObject a = new JSONObject();
                a.put("status", state);
                a.put("raw", r == null || r.rawValue == null ? JSONObject.NULL : r.rawValue);
                a.put("raw_type", rawType(r == null ? null : r.rawValue));
                a.put("normalized", normalized(state, r == null ? null : r.rawValue));
                Map<String, String> times = attemptTimes == null ? null : attemptTimes.get(key);
                a.put("at_utc", times != null && times.get(e.getKey()) != null
                        ? times.get(e.getKey()) : JSONObject.NULL);
                attemptJson.put(e.getKey(), a);
                if (r == null) continue;
                if (!r.isOk()) rejected.put(e.getKey(), state);
            }
        }
        JSONObject liveValue = live == null ? null : live.get(key);
        if (liveValue != null) {
            out.put("live", liveValue);
            String source = liveValue.optString("source", "");
            if (!source.isEmpty() && liveValue.optBoolean("in_telemetry", false)) {
                selected = source;
            }
        }
        if (byChannel != null) {
            for (Map.Entry<String, ProbeResult> e : byChannel.entrySet()) {
                if (e.getValue() == null || !e.getValue().isOk()) continue;
                if (selected == null) {
                    rejected.put(e.getKey(), "no_collector_value");
                } else if (!e.getKey().equals(selected)) {
                    rejected.put(e.getKey(), "not_selected");
                }
            }
        }
        out.put("selected_source", selected == null ? JSONObject.NULL : selected);
        out.put("in_telemetry", liveValue != null && liveValue.optBoolean("in_telemetry", false));
        out.put("attempts", attemptJson);
        out.put("rejected", rejected);
        return out;
    }

    private static Object normalized(String state, String raw) {
        if (!"ok".equals(state) || raw == null) return JSONObject.NULL;
        String s = raw.trim().replace(',', '.');
        if (s.isEmpty() || "---".equals(s)) return JSONObject.NULL;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return JSONObject.NULL;
        }
    }

    public static String rawType(String raw) {
        if (raw == null) return "null";
        String s = raw.trim();
        if (s.isEmpty()) return "empty";
        if ("true".equalsIgnoreCase(s) || "false".equalsIgnoreCase(s)) return "bool";
        String n = s.replace(',', '.');
        if (n.matches("[-+]?\\d+")) return "int";
        if (n.matches("[-+]?(\\d+\\.\\d*|\\.\\d+)([eE][-+]?\\d+)?")) return "float";
        return "text";
    }

    private static void copy(JSONObject from, JSONObject to, String key) throws JSONException {
        to.put(key, from.has(key) ? from.opt(key) : "");
    }
}
