package com.car2hass;

public final class VinResolverTest {
    public static void main(String[] args) {
        String good = "L1N2M3P4R5S6T7U8V";
        String bydVvin = "byd85B3D2FAA3A27309";
        if (!VinResolver.valid(good)) throw new AssertionError("valid");
        if (!VinResolver.valid(bydVvin)) throw new AssertionError("byd virtual vvin valid");
        if (VinResolver.valid("---") || VinResolver.valid("SHORT") || VinResolver.valid(null)
                || VinResolver.valid("L1N2M3P4R5S6T7U8-")
                || VinResolver.valid("byd85B3D2FAA3A2730")
                || VinResolver.valid("byd85B3D2FAA3A2730Z")) throw new AssertionError("invalid");
        if (!good.equals(VinResolver.resolve("---", good))) throw new AssertionError("obd fallback");
        if (!good.equals(VinResolver.resolve(good, "OTHER"))) throw new AssertionError("native wins");
        if (!bydVvin.equals(VinResolver.resolve(bydVvin, good))) throw new AssertionError("byd native vvin wins");
        if (!"---".equals(VinResolver.resolve("---", "---"))) throw new AssertionError("none");
        if (!"[redacted]".equals(VinResolver.forServer(good))) throw new AssertionError("redact");
        if (!"[redacted]".equals(VinResolver.forServer(bydVvin))) throw new AssertionError("redact byd vvin");
        if (!"---".equals(VinResolver.forServer("---"))) throw new AssertionError("no vin");
        System.out.println("VinResolverTest OK");
    }
}
