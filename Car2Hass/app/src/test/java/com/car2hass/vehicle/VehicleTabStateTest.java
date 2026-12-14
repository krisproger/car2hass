package com.car2hass.vehicle;

import java.util.HashMap;
import java.util.Map;

public final class VehicleTabStateTest {

    private static int failures;

    private static void check(String name, boolean ok) {
        if (!ok) {
            failures++;
            System.err.println("FAIL " + name);
        }
    }

    public static void main(String[] args) {
        doors();
        windows();
        lights();
        turns();
        brake();
        engine();
        speed();
        stale();
        demo();
        json();
        if (failures > 0) {
            System.err.println(failures + " failure(s)");
            System.exit(1);
        }
        System.out.println("VehicleTabStateTest OK");
    }

    private static void doors() {
        ValueStore s = new ValueStore();
        s.put("driver_door", "open", "adb");
        s.put("passenger_door", "closed", "adb");
        VehicleTabState.Snapshot a = new VehicleTabState().build(s, System.currentTimeMillis());
        check("door-fl", "open".equals(a.parts.get("door-fl").state));
        check("door-fr", "closed".equals(a.parts.get("door-fr").state));
        check("door-rl", "unknown".equals(a.parts.get("door-rl").state));
    }

    private static void windows() {
        ValueStore s = new ValueStore();
        s.put("window_fl", "0", "adb");
        s.put("window_fr", "35", "adb");
        s.put("window_rl_position", "40", "adb");
        VehicleTabState.Snapshot a = new VehicleTabState().build(s, System.currentTimeMillis());
        check("window-fl", "closed".equals(a.parts.get("window-fl").state));
        check("window-fr", "open".equals(a.parts.get("window-fr").state));
        check("window-fr-pct", Double.valueOf(35).equals(a.parts.get("window-fr").percent));
        check("window-rl-fallback", "open".equals(a.parts.get("window-rl").state));
    }

    private static void lights() {
        ValueStore s = new ValueStore();
        s.put("low_beam", "off", "adb");
        s.put("high_beam", "on", "adb");
        VehicleTabState.Snapshot a = new VehicleTabState().build(s, System.currentTimeMillis());
        check("headlights-either", "on".equals(a.parts.get("headlights").state));

        ValueStore off = new ValueStore();
        off.put("low_beam", "off", "adb");
        off.put("high_beam", "off", "adb");
        check("headlights-off", "off".equals(
                new VehicleTabState().build(off, System.currentTimeMillis())
                        .parts.get("headlights").state));

        ValueStore side = new ValueStore();
        side.put("sidelights", "on", "adb");
        check("sidelights", "on".equals(
                new VehicleTabState().build(side, System.currentTimeMillis())
                        .parts.get("sidelights").state));
    }

    private static void turns() {
        ValueStore s = new ValueStore();
        s.put("left_turn", "on", "adb");
        s.put("right_turn", "off", "adb");
        s.put("hazard", "on", "adb");
        VehicleTabState.Snapshot a = new VehicleTabState().build(s, System.currentTimeMillis());
        check("hazard-both", "on".equals(a.parts.get("turn-left").state)
                && "on".equals(a.parts.get("turn-right").state));

        ValueStore fallback = new ValueStore();
        fallback.put("turn_signal", "left", "adb");
        VehicleTabState.Snapshot b = new VehicleTabState().build(fallback, System.currentTimeMillis());
        check("turn-left-fallback", "on".equals(b.parts.get("turn-left").state));
        check("turn-right-fallback", "off".equals(b.parts.get("turn-right").state));

        ValueStore right = new ValueStore();
        right.put("turn_signal", "right", "adb");
        VehicleTabState.Snapshot c = new VehicleTabState().build(right, System.currentTimeMillis());
        check("turn-right-only", "off".equals(c.parts.get("turn-left").state)
                && "on".equals(c.parts.get("turn-right").state));
        check("turn-right-time", c.parts.get("turn-right").updatedAt > 0);
        check("turn-left-time", c.parts.get("turn-left").updatedAt > 0);
    }

    private static void brake() {
        ValueStore s = new ValueStore();
        VehicleTabState mapper = new VehicleTabState();
        s.put("brake_pedal", "0", "diplus");
        check("brake-0", "off".equals(mapper.build(s, System.currentTimeMillis())
                .parts.get("brake").state));
        s.put("brake_pedal", "4", "diplus");
        check("brake-4", "off".equals(mapper.build(s, System.currentTimeMillis())
                .parts.get("brake").state));
        s.put("brake_pedal", "5", "diplus");
        check("brake-5", "on".equals(mapper.build(s, System.currentTimeMillis())
                .parts.get("brake").state));
        s.put("brake_pedal", "3", "diplus");
        check("brake-3-hyst", "on".equals(mapper.build(s, System.currentTimeMillis())
                .parts.get("brake").state));
        s.put("brake_pedal", "2", "diplus");
        check("brake-2-off", "off".equals(mapper.build(s, System.currentTimeMillis())
                .parts.get("brake").state));

        ValueStore missing = new ValueStore();
        check("brake-missing", "unknown".equals(new VehicleTabState()
                .build(missing, System.currentTimeMillis()).parts.get("brake").state));
    }

    private static void engine() {
        ValueStore s = new ValueStore();
        s.put("engine_rpm", "800", "adb");
        check("engine-on", "on".equals(new VehicleTabState()
                .build(s, System.currentTimeMillis()).parts.get("engine").state));
        s.put("engine_rpm", "0", "adb");
        check("engine-off", "off".equals(new VehicleTabState()
                .build(s, System.currentTimeMillis()).parts.get("engine").state));

        ValueStore restored = new ValueStore();
        restored.put("engine_rpm", "800", ValueStore.SOURCE_RESTORED);
        check("engine-restored", "off".equals(new VehicleTabState()
                .build(restored, System.currentTimeMillis()).parts.get("engine").state));

        ValueStore status = new ValueStore();
        status.put("engine_status", "running", "voyah");
        check("engine-status", "on".equals(new VehicleTabState()
                .build(status, System.currentTimeMillis()).parts.get("engine").state));
    }

    private static void speed() {
        ValueStore s = new ValueStore();
        s.put("speed", "52", "adb");
        org.json.JSONObject moving = new org.json.JSONObject(
                new VehicleTabState().build(s, System.currentTimeMillis()).json);
        check("speed-json", moving.has("speed"));
        check("speed-value", moving.optDouble("speed", -1) == 52.0);

        ValueStore zero = new ValueStore();
        zero.put("speed", "0", "adb");
        check("speed-zero", new org.json.JSONObject(
                new VehicleTabState().build(zero, System.currentTimeMillis()).json)
                .optDouble("speed", -1) == 0.0);

        ValueStore missing = new ValueStore();
        check("speed-missing", new org.json.JSONObject(
                new VehicleTabState().build(missing, System.currentTimeMillis()).json)
                .isNull("speed"));

        ValueStore old = new ValueStore();
        old.put("speed", "52", "adb");
        long oldAt = old.updatedAt("speed") + VehicleTabState.STALE_MS + 1;
        check("speed-stale", new org.json.JSONObject(
                new VehicleTabState().build(old, oldAt).json).isNull("speed"));
    }

    private static void stale() {
        ValueStore restored = new ValueStore();
        restored.put("driver_door", "open", ValueStore.SOURCE_RESTORED);
        VehicleTabState.Snapshot r = new VehicleTabState().build(
                restored, System.currentTimeMillis());
        check("restored-stale", r.parts.get("door-fl").stale);
        check("restored-no-time", r.parts.get("door-fl").updatedAt == 0);
        check("restored-json", r.json.contains("staleParts"));

        ValueStore old = new ValueStore();
        old.put("driver_door", "open", "adb");
        VehicleTabState.Snapshot o = new VehicleTabState().build(
                old, old.updatedAt("driver_door") + VehicleTabState.STALE_MS + 1);
        check("old-stale", o.parts.get("door-fl").stale);
        check("overall-stale", o.stale);
    }

    private static void demo() {
        Map<String, Boolean> demo = new HashMap<>();
        demo.put("door-fl", true);
        demo.put("window-rl", true);
        demo.put("headlights", true);
        demo.put("brake", true);
        demo.put("engine", true);
        VehicleTabState.Snapshot d = VehicleTabState.demoSnapshot(
                demo, System.currentTimeMillis());
        check("demo-door", "open".equals(d.parts.get("door-fl").state));
        check("demo-door-off", "closed".equals(d.parts.get("door-fr").state));
        check("demo-window", "open".equals(d.parts.get("window-rl").state));
        check("demo-headlights", "on".equals(d.parts.get("headlights").state));
        check("demo-brake", "on".equals(d.parts.get("brake").state));
        check("demo-engine", "on".equals(d.parts.get("engine").state));
        check("demo-source", "demo".equals(d.parts.get("door-fl").source));
    }

    private static void json() {
        ValueStore s = new ValueStore();
        s.put("driver_door", "open", "adb");
        String json = new VehicleTabState().build(s, System.currentTimeMillis()).json;
        check("json-doors", json.contains("\"doors\""));
        check("json-engine", json.contains("\"engineRunning\""));
        check("json-unknown", json.contains("\"unknownParts\""));
    }
}
