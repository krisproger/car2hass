package com.car2hass;

import com.car2hass.service.KeepAliveGuard;

public class KeepAliveGuardTest {
    public static void main(String[] args) {
        RuntimeException blocked = new RuntimeException(
                "android.app.ForegroundServiceStartNotAllowedException: mAllowStartForeground false");
        if (!KeepAliveGuard.isBlocked(blocked)) throw new AssertionError("blocked");
        if (KeepAliveGuard.isBlocked(new RuntimeException("other"))) throw new AssertionError("other");
        if (KeepAliveGuard.retryDelayMs(false) < 60000L) throw new AssertionError("short retry");
        System.out.println("All KeepAliveGuard tests passed.");
    }
}
