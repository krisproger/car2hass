package com.car2hass.vehicle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

public final class VoyahAuditModelTest {
    private static int failures;
    private static void check(String n, boolean ok) {
        if (!ok) { failures++; System.err.println("FAIL " + n); }
    }

    public static void main(String[] args) throws Exception {
        Map<String, Map<String, ProbeResult>> attempts = new LinkedHashMap<>();
        Map<String, ProbeResult> fuel = new LinkedHashMap<>();
        fuel.put("voyah", new ProbeResult(ProbeResult.Status.SENTINEL, "-1"));
        attempts.put("fuel_consumption_avg", fuel);
        Map<String, ProbeResult> brake = new LinkedHashMap<>();
        brake.put("voyah", new ProbeResult(ProbeResult.Status.OK, "0"));
        attempts.put("brake_pedal", brake);
        Map<String, ProbeResult> volt = new LinkedHashMap<>();
        volt.put("adb", new ProbeResult(ProbeResult.Status.OK, "12.4"));
        volt.put("voyah", new ProbeResult(ProbeResult.Status.UNSUPPORTED, null));
        attempts.put("battery_12v_voltage", volt);

        Map<String, JSONObject> live = new LinkedHashMap<>();
        JSONObject brakeLive = new JSONObject();
        brakeLive.put("value", "0"); brakeLive.put("source", "voyah");
        brakeLive.put("updated_at_ms", 1700000000000L); brakeLive.put("in_telemetry", true);
        live.put("brake_pedal", brakeLive);
        JSONObject speedLive = new JSONObject();
        speedLive.put("value", "0"); speedLive.put("source", "voyah");
        speedLive.put("in_telemetry", true);
        live.put("speed", speedLive);

        JSONArray manual = new JSONArray();
        manual.put(new JSONObject().put("sensor", "Brake pedal").put("value", "released")
                .put("delta_s", 0));
        manual.put(new JSONObject().put("sensor", "Brake pedal").put("value", "pressed")
                .put("delta_s", 15));

        JSONObject meta = new JSONObject();
        meta.put("report_id", "audit-12345678");
        meta.put("app_version", "3.8.0-test");
        meta.put("profile", "voyah_generic");
        meta.put("powertrain", "EV");
        meta.put("completed", true);
        JSONObject root = VoyahAuditModel.build(new JSONObject(), meta, attempts,
                live, manual, "tester note");

        check("report-id", "audit-12345678".equals(root.optString("report_id")));
        JSONObject audit = root.getJSONObject("voyah_audit");
        check("version", audit.optInt("version") == 1);
        JSONObject priority = audit.getJSONObject("priority");
        JSONObject fuelJ = priority.getJSONObject("fuel_consumption_avg");
        check("fuel-unit", "L/100km".equals(fuelJ.optString("unit")));
        check("fuel-sentinel", "sentinel".equals(
                fuelJ.getJSONObject("attempts").getJSONObject("voyah").optString("status")));
        JSONObject brakeJ = priority.getJSONObject("brake_pedal");
        check("brake-unit-unknown", !brakeJ.has("unit") || brakeJ.isNull("unit"));
        check("brake-zero-normalized", brakeJ.getJSONObject("attempts")
                .getJSONObject("voyah").optDouble("normalized") == 0.0);
        check("brake-selected", "voyah".equals(brakeJ.optString("selected_source")));
        check("brake-in-telemetry", brakeJ.optBoolean("in_telemetry"));
        JSONObject voltJ = priority.getJSONObject("battery_12v_voltage");
        check("volt-normalized", voltJ.getJSONObject("attempts").getJSONObject("adb")
                .optDouble("normalized") == 12.4);
        check("volt-unsupported", "unsupported".equals(
                voltJ.getJSONObject("attempts").getJSONObject("voyah").optString("status")));
        check("not-checked-key", priority.getJSONObject("outside_temp")
                .getJSONObject("attempts").length() == 0);
        check("manual", audit.getJSONArray("manual_observations").length() == 2);
        check("comment", "tester note".equals(audit.optString("comment")));
        check("control-speed", audit.getJSONObject("control").has("speed"));
        check("no-vin", !root.toString().toLowerCase().contains("vin"));
        check("sensors-sentinel", "sentinel".equals(root.getJSONObject("sensors")
                .getJSONObject("fuel_consumption_avg").optString("voyah")));

        if (failures > 0) { System.err.println(failures + " failure(s)"); System.exit(1); }
        System.out.println("VoyahAuditModelTest OK");
    }
}
