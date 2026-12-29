package com.car2hass.vehicle;

public class VoyahValueDecoderTest {
    private static void check(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    private static void eq(String actual, String expected, String msg) {
        check(expected.equals(actual), msg + ": expected '" + expected + "' got '" + actual + "'");
    }

    public static void main(String[] args) {
        // BCM_DRIVEMODE_CHANGE (dirve_mode_*).
        eq(VoyahValueDecoder.decode("drive_mode", "1"), "eco", "drive 1");
        eq(VoyahValueDecoder.decode("drive_mode", "2"), "comfort", "drive 2");
        eq(VoyahValueDecoder.decode("drive_mode", "3"), "sport", "drive 3");
        eq(VoyahValueDecoder.decode("drive_mode", "4"), "offroad", "drive 4");
        eq(VoyahValueDecoder.decode("drive_mode", "5"), "individual", "drive 5");
        eq(VoyahValueDecoder.decode("drive_mode", "6"), "snow", "drive 6");
        eq(VoyahValueDecoder.decode("drive_mode", "0"), "normal", "drive 0");
        eq(VoyahValueDecoder.decode("drive_mode", "-"), "-", "drive non-numeric passthrough");

        // DOOR_POSITION_*: only the four enum values are mapped; out-of-range
        // raw values (percent/bitfield from other firmware) pass through so a
        // closed door is never reported as open.
        eq(VoyahValueDecoder.decode("rear_left_door", "0"), "closed", "door RL closed");
        eq(VoyahValueDecoder.decode("rear_left_door", "1"), "open", "door RL half latch");
        eq(VoyahValueDecoder.decode("rear_left_door", "2"), "open", "door RL latch open");
        eq(VoyahValueDecoder.decode("rear_left_door", "3"), "open", "door RL full open");
        eq(VoyahValueDecoder.decode("rear_right_door", "3"), "open", "door RR full open");
        eq(VoyahValueDecoder.decode("rear_left_door", "4"), "4", "door RL unknown enum passthrough");
        eq(VoyahValueDecoder.decode("rear_right_door", "100"), "100", "door RR percent passthrough");
        eq(VoyahValueDecoder.decode("rear_right_door", "255"), "255", "door RR bitfield passthrough");

        // Temperature getters: °C passthrough, tenths normalised above 80.
        eq(VoyahValueDecoder.decode("outside_temp", "22"), "22", "outside temp whole degrees");
        eq(VoyahValueDecoder.decode("outside_temp", "-5"), "-5", "outside temp negative");
        eq(VoyahValueDecoder.decode("outside_temp", "225"), "22.5", "outside temp tenths");
        eq(VoyahValueDecoder.decode("cabin_temp", "-105"), "-10.5", "cabin temp tenths negative");
        eq(VoyahValueDecoder.decode("cabin_temp", "80"), "80", "cabin temp boundary stays");
        eq(VoyahValueDecoder.decode("ambient_temp", "221"), "22.1", "ambient temp tenths");
        eq(VoyahValueDecoder.decode("outside_temp", "---"), "---", "temp non-numeric passthrough");

        // Fuel flap: Voyah reports 1 while (physically) closed -> inverted.
        eq(VoyahValueDecoder.decode("fuel_charge_flap", "0"), "open", "fuel flap open");
        eq(VoyahValueDecoder.decode("fuel_charge_flap", "1"), "closed", "fuel flap closed");
        // Charge port: same inverted convention as the fuel flap (raw 1 while closed).
        eq(VoyahValueDecoder.decode("charge_port_flap", "0"), "open", "charge flap open");
        eq(VoyahValueDecoder.decode("charge_port_flap", "1"), "closed", "charge flap closed");

        // CHARGE_STATE (DFVehicleState CHARGE_STATE_*): the shared BYD labels
        // mark raw 0 as "invalid" (HA unavailable), so Voyah decodes its own enum.
        eq(VoyahValueDecoder.decode("charging_state", "0"), "off", "charge state off");
        eq(VoyahValueDecoder.decode("charging_state", "1"), "charging end", "charge state end");
        eq(VoyahValueDecoder.decode("charging_state", "3"), "battery preheating", "charge state preheat");
        eq(VoyahValueDecoder.decode("charging_state", "4"), "timer charging", "charge state timer");
        eq(VoyahValueDecoder.decode("charging_state", "5"), "immediately charging", "charge state immediate");
        eq(VoyahValueDecoder.decode("charging_state", "6"), "discharging", "charge state discharge");
        eq(VoyahValueDecoder.decode("charging_state", "7"), "timer charging waiting", "charge state timer wait");
        eq(VoyahValueDecoder.decode("charging_state", "8"), "discharging waiting", "charge state discharge wait");
        eq(VoyahValueDecoder.decode("charging_state", "9"), "fault no AC", "charge state no AC");
        eq(VoyahValueDecoder.decode("charging_state", "10"), "fault plug lock", "charge state plug lock");
        eq(VoyahValueDecoder.decode("charging_state", "11"), "fault charging system", "charge state system fault");
        eq(VoyahValueDecoder.decode("charging_state", "30"), "init", "charge state init");
        eq(VoyahValueDecoder.decode("charging_state", "31"), "fault", "charge state fault");
        eq(VoyahValueDecoder.decode("charging_state", "99"), "99", "charge state unknown passthrough");

        // Fallback from BMS_AC/DC_CHARGE_STAT when CHARGE_STATE is unavailable.
        eq(VoyahValueDecoder.chargingStateFromBms("0", "3"), "5", "BMS DC charging fallback");
        eq(VoyahValueDecoder.chargingStateFromBms("3", "0"), "5", "BMS AC charging fallback");
        eq(VoyahValueDecoder.chargingStateFromBms("0", "0"), "0", "BMS both off fallback");
        eq(VoyahValueDecoder.chargingStateFromBms("4", "0"), "1", "BMS end fallback");
        eq(VoyahValueDecoder.chargingStateFromBms("2", "0"), "7", "BMS standby fallback");
        eq(VoyahValueDecoder.chargingStateFromBms("1", "0"), "30", "BMS init fallback");
        eq(VoyahValueDecoder.chargingStateFromBms("0", "5"), "31", "BMS fault fallback");
        eq(VoyahValueDecoder.chargingStateFromBms("-1", "3"), "5", "BMS ignores sentinel peer");
        check(VoyahValueDecoder.chargingStateFromBms("-1", null) == null, "BMS no values -> null");
        eq(VoyahValueDecoder.chargingStateFromProbe("-1", "0", "3"), "5", "probe charging fallback BMS");
        eq(VoyahValueDecoder.chargingStateFromProbe("6", "0", "0"), "6", "probe charging uses valid raw");
        check(VoyahValueDecoder.chargingStateFromProbe("-1", "-1", null) == null, "probe charging unavailable");

        eq(VoyahValueDecoder.plugConnectStateFromBms("0", "0"), "1", "plug derived disconnected");
        eq(VoyahValueDecoder.plugConnectStateFromBms("1", "0"), "2", "plug derived AC");
        eq(VoyahValueDecoder.plugConnectStateFromBms("0", "1"), "4", "plug derived DC");
        eq(VoyahValueDecoder.plugConnectStateFromBms("1", "1"), "6", "plug derived AC+DC");
        check(VoyahValueDecoder.plugConnectStateFromBms("-1", "-1") == null, "plug derived unavailable");

        eq(VoyahValueDecoder.chargeRateFromBms("-1", "0", "0"), "0", "charge rate off derived 0");
        check(VoyahValueDecoder.chargeRateFromBms("-1", "0", "3") == null, "charge rate charging unknown");
        eq(VoyahValueDecoder.chargeRateFromBms("7", "0", "3"), "7", "charge rate valid passthrough");

        // Turn signals: Voyah idle=1 (off), active=2 (on) — inverse of the BYD enum.
        eq(VoyahValueDecoder.decode("left_turn", "1"), "off", "left turn idle");
        eq(VoyahValueDecoder.decode("left_turn", "2"), "on", "left turn active");
        eq(VoyahValueDecoder.decode("right_turn", "1"), "off", "right turn idle");
        eq(VoyahValueDecoder.decode("right_turn", "2"), "on", "right turn active");
        eq(VoyahValueDecoder.decode("left_turn", "0"), "0", "left turn unknown passthrough");

        // Unavailable/sentinel detection (raw dump 2026-10-07).
        check(VoyahValueDecoder.isUnavailable("gear", "-1"), "gear -1 unavailable");
        check(VoyahValueDecoder.isUnavailable("high_beam", "-1"), "high beam -1 unavailable");
        check(!VoyahValueDecoder.isUnavailable("outside_temp", "-1"), "temp -1 is valid");
        check(VoyahValueDecoder.isUnavailable("engine_coolant_temp", "-9999"), "coolant -9999");
        check(VoyahValueDecoder.isUnavailable("speed", "-2147483648"), "MIN_VALUE");
        check(VoyahValueDecoder.isUnavailable("outside_temp", "-214748364.8"), "huge temp sentinel");
        check(VoyahValueDecoder.isUnavailable("battery_remaining_charge_time", "2550"), "charge time 2550");
        check(!VoyahValueDecoder.isUnavailable("battery_remaining_charge_time", "60"), "charge time 60");
        check(!VoyahValueDecoder.isUnavailable("soc", "47"), "soc valid");
        check(!VoyahValueDecoder.isUnavailable("left_turn", "1"), "turn enum valid");
        check(!VoyahValueDecoder.isUnavailable("left_turn", "on"), "non-numeric valid");
        check(VoyahValueDecoder.isUnavailable("soc", "NaN"), "NaN unavailable");
        check(VoyahValueDecoder.isUnavailable("soc", null), "null unavailable");
        check(VoyahValueDecoder.isUnavailable("soc", ""), "empty unavailable");

        // Unknown keys and null/blank inputs are untouched.
        eq(VoyahValueDecoder.decode("speed", "42"), "42", "unrelated key passthrough");
        eq(VoyahValueDecoder.decode("drive_mode", " 2 "), "comfort", "whitespace tolerated");
        eq(VoyahValueDecoder.decode("drive_mode", ""), "", "empty passthrough");
        check(VoyahValueDecoder.decode("drive_mode", null) == null, "null value passthrough");
        eq(VoyahValueDecoder.decode(null, "1"), "1", "null key passthrough");

        System.out.println("All VoyahValueDecoder tests passed.");
    }
}
