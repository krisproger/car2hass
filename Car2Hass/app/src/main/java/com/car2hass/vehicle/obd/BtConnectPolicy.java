package com.car2hass.vehicle.obd;

/** Time budget for trying the RFCOMM socket strategies. */
public final class BtConnectPolicy {
    public static final int PER_STRATEGY_TIMEOUT_MS = 2500;
    public static final int TOTAL_CONNECT_BUDGET_MS = 6000;

    private BtConnectPolicy() {}

    public static int remainingBudgetMs(long startedAtMs, long nowMs) {
        long elapsed = Math.max(0L, nowMs - startedAtMs);
        return (int) Math.max(0L, TOTAL_CONNECT_BUDGET_MS - elapsed);
    }

    public static int strategyTimeoutMs(long startedAtMs, long nowMs) {
        return Math.min(PER_STRATEGY_TIMEOUT_MS, remainingBudgetMs(startedAtMs, nowMs));
    }
}
