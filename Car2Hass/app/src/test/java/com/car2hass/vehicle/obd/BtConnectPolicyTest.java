package com.car2hass.vehicle.obd;

public class BtConnectPolicyTest {
    public static void main(String[] args) {
        if (BtConnectPolicy.strategyTimeoutMs(0L, 0L) != 2500) {
            throw new AssertionError("first strategy gets per-strategy timeout");
        }
        if (BtConnectPolicy.strategyTimeoutMs(0L, 4000L) != 2000) {
            throw new AssertionError("later strategy gets remaining budget");
        }
        if (BtConnectPolicy.strategyTimeoutMs(0L, 6000L) != 0) {
            throw new AssertionError("budget exhausted");
        }
        if (BtConnectPolicy.remainingBudgetMs(1000L, 500L) != 6000) {
            throw new AssertionError("clock skew tolerated");
        }
        System.out.println("All BtConnectPolicy tests passed.");
    }
}
