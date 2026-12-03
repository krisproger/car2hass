package com.car2hass.service;

/** Decides how the keep-alive job should react to a blocked foreground start. */
public final class KeepAliveGuard {
    private KeepAliveGuard() {}

    public static boolean isBlocked(Throwable t) {
        if (t == null) return false;
        String m = String.valueOf(t.getMessage());
        return m.contains("ForegroundServiceStartNotAllowedException")
                || m.contains("mAllowStartForeground false");
    }

    public static long retryDelayMs(boolean directStarted) {
        return 60_000L;
    }
}
