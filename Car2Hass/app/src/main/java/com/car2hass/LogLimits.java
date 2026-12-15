package com.car2hass;

/** Size caps that keep a single SQLite/CursorWindow/log line bounded. */
public final class LogLimits {
    public static final int MAX_MESSAGE_CHARS = 4096;
    public static final int MAX_CRASH_CHARS = 16384;

    private LogLimits() {}

    public static String truncate(String value, int maxChars) {
        if (value == null || maxChars <= 0 || value.length() <= maxChars) return value;
        String suffix = "…[truncated]";
        int keep = Math.max(0, maxChars - suffix.length());
        return value.substring(0, keep) + suffix;
    }
}
