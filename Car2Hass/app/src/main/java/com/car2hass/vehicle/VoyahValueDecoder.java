package com.car2hass.vehicle;

/**
 * Brand-specific decoding of raw Voyah VehicleState values.
 *
 * <p>The shared {@code SignalTranslator} enum labels are also used by the BYD
 * paths, so values whose Voyah semantics differ from the BYD convention are
 * decoded here before leaving the Voyah channel.
 */
public final class VoyahValueDecoder {

    private VoyahValueDecoder() {}

    /** Decodes a raw Voyah value for a registry key; returns the raw value when no rule applies. */
    public static String decode(String key, String raw) {
        if (key == null || raw == null) return raw;
        switch (key) {
            case "drive_mode":
                return driveMode(raw);
            case "rear_left_door":
            case "rear_right_door":
                return doorPosition(raw);
            case "fuel_charge_flap":
                return fuelPortCap(raw);
            case "charge_port_flap":
                return chargePortCap(raw);
            case "charging_state":
                return chargingState(raw);
            case "left_turn":
            case "right_turn":
                return turnSignal(raw);
            case "outside_temp":
            case "cabin_temp":
            case "ambient_temp":
                return temperature(raw);
            default:
                return raw;
        }
    }

    /**
     * BCM_DRIVEMODE_CHANGE (DFVehicleState {@code dirve_mode_*}).
     * 1 eco, 2 comfort, 3 sport, 4 offroad, 5 snow, 6 custom.
     */
    static String driveMode(String raw) {
        Integer v = parseInt(raw);
        if (v == null) return raw;
        switch (v) {
            case 0: return "normal";
            case 1: return "eco";
            case 2: return "comfort";
            case 3: return "sport";
            case 4: return "offroad";
            case 5: return "individual";
            case 6: return "snow";
            default: return raw;
        }
    }

    /**
     * DOOR_POSITION_STATUS_RL/RR (DFVehicleState {@code DOOR_POSITION_*}):
     * 0 full latch (closed), 1 half latch, 2 latch open, 3 full open.
     *
     * <p>Only the four values defined by DFVehicleState are mapped. Anything
     * else (a percent/position or a bitfield from a different firmware build)
     * is passed through untouched instead of being reported as "open" — the
     * field report was that closed doors showed as open, so a raw value outside
     * the enum must not be guessed.
     */
    static String doorPosition(String raw) {
        Integer v = parseInt(raw);
        if (v == null) return raw;
        switch (v) {
            case 0: return "closed";
            case 1:
            case 2:
            case 3: return "open";
            default: return raw;
        }
    }

    /**
     * FUEL_PORT_CAP_STS. Field feedback from a Voyah owner: the flap is reported
     * as 1 while physically closed, i.e. 0 = open and 1 = closed (inverse of the
     * shared fuel_charge_flap label). DFVehicleState carries no FUEL_PORT_CAP_*
     * enum, so the owner report is the only evidence.
     */
    static String fuelPortCap(String raw) {
        return portCap(raw, true);
    }

    /**
     * CHRG_PORT_CAP_STS. A raw dump (2026-10-07) with the charge port physically
     * closed reported 1, i.e. the same inverted convention as the fuel flap.
     */
    static String chargePortCap(String raw) {
        return portCap(raw, true);
    }

    /** CHARGE_STATE (DFVehicleState CHARGE_STATE_*). */
    static String chargingState(String raw) {
        Integer v = parseInt(raw);
        if (v == null) return raw;
        switch (v) {
            case 0: return "off";
            case 1: return "charging end";
            case 3: return "battery preheating";
            case 4: return "timer charging";
            case 5: return "immediately charging";
            case 6: return "discharging";
            case 7: return "timer charging waiting";
            case 8: return "discharging waiting";
            case 9: return "fault no AC";
            case 10: return "fault plug lock";
            case 11: return "fault charging system";
            case 30: return "init";
            case 31: return "fault";
            default: return raw;
        }
    }

    /**
     * Fallback charging state when CHARGE_STATE is a sentinel: derive a
     * CHARGE_STATE-equivalent raw value from the BMS AC/DC charge states
     * (0 off, 1 init, 2 standby, 3 charging, 4 end, 5 recovery fault, 6 fault).
     * Returns null when neither value is available.
     */
    public static String chargingStateFromBms(String acRaw, String dcRaw) {
        Integer ac = parseBmsState(acRaw);
        Integer dc = parseBmsState(dcRaw);
        if (ac == null && dc == null) return null;
        if (isOneOf(ac, 3) || isOneOf(dc, 3)) return "5";
        if (isOneOf(ac, 4) || isOneOf(dc, 4)) return "1";
        if (isFault(ac) || isFault(dc)) return "31";
        if (isOneOf(ac, 1) || isOneOf(dc, 1)) return "30";
        if (isOneOf(ac, 2) || isOneOf(dc, 2)) return "7";
        return "0";
    }

    /** Probe-side charging state: use a valid raw CHARGE_STATE, else derive from BMS. */
    public static String chargingStateFromProbe(String raw, String acRaw, String dcRaw) {
        if (raw != null && !isUnavailable("charging_state", raw)) return raw;
        return chargingStateFromBms(acRaw, dcRaw);
    }

    /** Derives PLUG_CONNECT_STS when the firmware returns its -1 sentinel. */
    public static String plugConnectStateFromBms(String acConnectedRaw, String dcConnectedRaw) {
        Integer ac = parseConnected(acConnectedRaw);
        Integer dc = parseConnected(dcConnectedRaw);
        if (ac == null && dc == null) return null;
        if (isOneOf(ac, 1) && isOneOf(dc, 1)) return "6";
        if (isOneOf(dc, 1)) return "4";
        if (isOneOf(ac, 1)) return "2";
        return "1";
    }

    /** Derives 0 kW when CHARGE_RATE is -1 and neither AC nor DC is charging. */
    public static String chargeRateFromBms(String chargeRateRaw, String acStateRaw, String dcStateRaw) {
        if (chargeRateRaw != null && !isUnavailable("charge_rate", chargeRateRaw)) return chargeRateRaw;
        Integer ac = parseBmsState(acStateRaw);
        Integer dc = parseBmsState(dcStateRaw);
        if (ac == null && dc == null) return null;
        if (!isOneOf(ac, 3) && !isOneOf(dc, 3)) return "0";
        return null;
    }

    private static Integer parseBmsState(String raw) {
        if (raw == null) return null;
        Integer v = parseInt(raw);
        if (v == null || v < 0 || v > 6) return null;
        return v;
    }

    private static Integer parseConnected(String raw) {
        if (raw == null) return null;
        Integer v = parseInt(raw);
        if (v == null || v < 0 || v > 1) return null;
        return v;
    }

    private static boolean isOneOf(Integer v, int expected) {
        return v != null && v == expected;
    }

    private static boolean isFault(Integer v) {
        return isOneOf(v, 5) || isOneOf(v, 6);
    }

    /**
     * LEFT_DIRECTION_LIGHT / RIGHT_DIRECTION_LIGHT. Owner feedback + raw dump
     * (2026-10-08, blink test): idle = 1, active = 2 — inverse of the BYD enum
     * (0 = off, 1 = on). Emit the shared labels so the display and HA stay right.
     */
    static String turnSignal(String raw) {
        Integer v = parseInt(raw);
        if (v == null) return raw;
        if (v == 1) return "off";
        if (v == 2) return "on";
        return raw;
    }

    /** Temperature keys where a negative value is physically meaningful. */
    private static boolean isTemperatureKey(String key) {
        return "outside_temp".equals(key) || "cabin_temp".equals(key) || "ambient_temp".equals(key);
    }

    /**
     * Whether a raw Voyah reading is the platform's "unknown" sentinel rather
     * than a real value, so the key is skipped (or the next read source is
     * tried) instead of being published as -1.
     *
     * <p>From the demo/firmware sources the sentinels are {@code Integer.MIN_VALUE}
     * and {@code -9999} (ints), {@code NaN}/{@code Float.MIN_VALUE} (floats); a
     * raw dump additionally showed {@code -1} for every unavailable state and
     * {@code 2550} (= 255 × 10) for "no charge-time estimate". {@code -1} is a
     * valid temperature, so temperature keys keep negatives.
     */
    public static boolean isUnavailable(String key, String raw) {
        if (raw == null) return true;
        String s = raw.trim();
        if (s.isEmpty()) return true;
        Double v = parseDouble(s);
        if (v == null) return false;
        if (v.isNaN() || v.isInfinite()) return true;
        if (Math.abs(v) >= 2.0e8) return true;
        if (v == -9999.0) return true;
        if ("battery_remaining_charge_time".equals(key) && v == 2550.0) return true;
        if (isTemperatureKey(key)) return false;
        return v == -1.0;
    }

    private static String portCap(String raw, boolean inverted) {
        Integer v = parseInt(raw);
        if (v == null) return raw;
        if (v == 0) return inverted ? "open" : "closed";
        if (v == 1) return inverted ? "closed" : "open";
        return raw;
    }

    /**
     * getAmbientTemperature()/AirCondition temperature values. The demo against
     * firmware f0506h displays the int getter directly as °C, but the firmware
     * report warns about ×10 scales. Values outside a physically possible °C
     * range (-80..80) are therefore treated as tenths of a degree.
     */
    static String temperature(String raw) {
        Double v = parseDouble(raw);
        if (v == null) return raw;
        if (Math.abs(v) > 80.0) v = v / 10.0;
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return String.valueOf(v.longValue());
        return trimZeros(String.valueOf(Math.round(v * 10.0) / 10.0));
    }

    private static String trimZeros(String s) {
        if (s.indexOf('.') < 0) return s;
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == '0') end--;
        if (end > 0 && s.charAt(end - 1) == '.') end--;
        return s.substring(0, end);
    }

    private static Integer parseInt(String raw) {
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Double parseDouble(String raw) {
        try {
            return Double.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
