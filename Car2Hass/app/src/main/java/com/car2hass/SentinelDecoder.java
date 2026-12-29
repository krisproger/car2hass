package com.car2hass;

/**
 * Translates raw autoservice Binder return values to typed Java nullables.
 *
 * <p>Sentinels observed on Leopard 3 (see feedback_autoservice_validated.md):
 * <ul>
 *   <li>0x0000FFFF (65535) = DEVICE_THE_FEATURE_LINK_ERROR (fid↔CAN link not established)</li>
 *   <li>0x000FFFFF (1048575) = 20-bit "not initialized"</li>
 *   <li>0xFFFFD8E3 (-10013) = wrong transact code</li>
 *   <li>0xFFFFD8E5 (-10011) = fid not writable / wrong direction</li>
 *   <li>0xBF800000 = -1.0f = float "not initialized"</li>
 * </ul>
 *
 * <p>Transact 7 returns a 4-byte IEEE 754 float (not double): parse via
 * {@link Float#intBitsToFloat(int)} — see {@link #parseFloatFromShellInt(int)}.
 */
public final class SentinelDecoder {

    /** Public: callers that must tell "fid absent on this generation" from other
     * sentinels (window generation fallback / probe) compare against this value. */
    public static final int FEATURE_LINK_ERROR = 0x0000FFFF;
    private static final int NOT_INITIALIZED_20BIT = 0x000FFFFF;
    private static final int WRONG_TRANSACT = -10013;
    private static final int WRONG_DIRECTION = -10011;

    private SentinelDecoder() {}

    public static Integer decodeInt(int raw) {
        switch (raw) {
            case FEATURE_LINK_ERROR:
            case NOT_INITIALIZED_20BIT:
            case WRONG_TRANSACT:
            case WRONG_DIRECTION:
                return null;
            default:
                return raw;
        }
    }

    public static Float decodeFloat(float raw) {
        if (Float.isNaN(raw) || Float.isInfinite(raw) || raw == -1.0f) {
            return null;
        }
        return raw;
    }

    /**
     * True when a numeric value read via reflection is a device "unknown" sentinel.
     * Covers NaN/Inf, {@code -9999}, and {@link Integer#MIN_VALUE} — which some
     * vendors return scaled by 0.1 as {@code -2.147483648E8}.
     */
    public static boolean isSentinelNumber(Number v) {
        if (v == null) return false;
        double d = v.doubleValue();
        if (Double.isNaN(d) || Double.isInfinite(d)) return true;
        if (v instanceof Integer && ((Integer) v).intValue() == -9999) return true;
        return Math.abs(d) >= 2.0e8;
    }

    /**
     * True when a value can safely be persisted/restored as a last-known value.
     * Rejects placeholders and numeric sentinels (scaled Integer.MIN_VALUE etc.).
     */
    public static boolean isPersistableValue(String value) {
        if (value == null) return false;
        String s = value.trim();
        if (s.isEmpty() || "---".equals(s)) return false;
        try {
            double d = Double.parseDouble(s);
            if (Double.isNaN(d) || Double.isInfinite(d)) return false;
            if (Math.abs(d) >= 2.0e8) return false;
            if (d == -9999.0) return false;
        } catch (NumberFormatException ignored) {
        }
        return true;
    }

    /** BatteryManager.BATTERY_PROPERTY_CAPACITY can return MIN_VALUE when unknown. */
    public static Integer sanitizePercent(int raw) {
        return raw < 0 || raw > 100 ? null : raw;
    }

    /**
     * {@code service call autoservice 7 i32 <dev> i32 <fid>} returns a 32-bit
     * value encoded as a hex int by the shell wrapper. The bytes are the IEEE
     * 754 representation of a float.
     */
    public static Float parseFloatFromShellInt(int rawBits) {
        return decodeFloat(Float.intBitsToFloat(rawBits));
    }
}
