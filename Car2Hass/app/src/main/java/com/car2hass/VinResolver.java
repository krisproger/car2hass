package com.car2hass;

/** Pure VIN validity/fallback/redaction helpers for local display vs server logs. */
public final class VinResolver {
    private VinResolver() {}

    public static boolean valid(String vin) {
        if (vin == null) return false;
        String s = vin.trim();
        if (s.equals("---") || s.length() != 17) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z'))) {
                return false;
            }
        }
        return true;
    }

    /** Native VVIN wins when valid; otherwise a valid OBD VIN is used. */
    public static String resolve(String nativeVin, String obdVin) {
        if (valid(nativeVin)) return nativeVin.trim();
        if (valid(obdVin)) return obdVin.trim();
        return "---";
    }

    /** Value safe for uploaded logs / server messages. */
    public static String forServer(String vin) {
        return valid(vin) ? "[redacted]" : "---";
    }
}
