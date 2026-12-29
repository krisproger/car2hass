package com.car2hass.vehicle.obd;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;

import com.car2hass.LogBuffer;

import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** ELM327 over classic Bluetooth SPP (RFCOMM). */
public final class BtSppTransport implements ObdTransport {

    public static final UUID SPP_UUID =
            UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    private final String address;

    public BtSppTransport(String address) {
        this.address = address;
    }

    /** Connects, warms up and returns the ELM version string, null on failure. */
    public static String connectAndAti(Context ctx, String address) {
        if (!bluetoothUsable(ctx)) return null;
        BtSppTransport t = new BtSppTransport(address);
        try (ObdSession s = t.openForced()) {
            return s.initWarmUp();
        } catch (Exception e) {
            LogBuffer.d("BtSppTransport", address + ": " + e.getMessage());
            return null;
        }
    }

    public static boolean bluetoothUsable(Context ctx) {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        return adapter != null && adapter.isEnabled();
    }

    /** First bonded device whose name looks like an OBD/ELM adapter, or null. */
    public static BluetoothDevice findBondedObdAdapter() {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || !adapter.isEnabled()) return null;
        java.util.Set<BluetoothDevice> bonded = adapter.getBondedDevices();
        if (bonded == null) return null;
        String[] hints = {"ELM", "OBD", "V-LINK", "V_LINK", "CAR SCANNER",
                "CARD", "OBDII", "OBD II", "KONNWEI", "VEEPEAK", "LELINK",
                "OBDFORCE", "OBDLINK", "B-TOOL"};
        for (BluetoothDevice d : bonded) {
            String n = d.getName();
            if (n == null) continue;
            String up = n.toUpperCase(Locale.ROOT);
            for (String h : hints) {
                if (up.contains(h)) return d;
            }
        }
        return null;
    }

    @Override
    public ObdSession open() throws Exception {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            throw new IllegalStateException("bluetooth off");
        }
        BluetoothDevice device;
        try {
            device = adapter.getRemoteDevice(address);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("bad address " + address, e);
        }
        // The adapter's RFCOMM link intermittently fails right after the previous
        // session closes ("read failed ... read ret: -1"); a single short retry
        // makes probe/read/auto-connect resilient without the heavier forced init.
        try {
            cancelDiscoveryQuietly(adapter);
            return session(connect(device));
        } catch (Exception e) {
            Thread.sleep(700);
            cancelDiscoveryQuietly(adapter);
            return session(connect(device));
        }
    }

    /**
     * Mandatory re-init used on first connect and manual re-bind: ELM327 clones
     * often refuse a new SPP link right after the previous one was closed, so we
     * cancel discovery and let the stack settle before retrying once.
     */
    @Override
    public ObdSession openForced() throws Exception {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            throw new IllegalStateException("bluetooth off");
        }
        BluetoothDevice device;
        try {
            device = adapter.getRemoteDevice(address);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("bad address " + address, e);
        }
        Exception last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            if (attempt > 0) Thread.sleep(1000);
            try {
                cancelDiscoveryQuietly(adapter);
                return session(connect(device));
            } catch (Exception e) {
                last = e;
            }
        }
        throw last != null ? last : new Exception("bt connect failed");
    }

    /** BLUETOOTH_SCAN may be denied on Android 12+; discovery cancel is best-effort. */
    private static void cancelDiscoveryQuietly(BluetoothAdapter adapter) {
        try {
            if (adapter.isDiscovering()) adapter.cancelDiscovery();
        } catch (SecurityException ignored) {
        }
    }

    private static ObdSession session(BluetoothSocket socket) throws java.io.IOException {
        return new Elm327Session(socket.getInputStream(), socket.getOutputStream()) {
            @Override
            public void close() {
                try { socket.close(); } catch (Exception ignored) {}
            }
        };
    }

    private static BluetoothSocket connect(BluetoothDevice device) throws Exception {
        // Cheap ELM327 clones often refuse the standard secure SPP link
        // ("read failed ... read ret: -1") or don't advertise the SPP UUID at
        // all. Try the standard socket first, then the insecure variant, then a
        // raw RFCOMM channel 1 (reflection) within one bounded budget.
        Exception last = null;
        long startedAt = System.currentTimeMillis();
        for (int strategy = 0; strategy < 3; strategy++) {
            int timeout = BtConnectPolicy.strategyTimeoutMs(startedAt, System.currentTimeMillis());
            if (timeout <= 0) break;
            try {
                return connectWithTimeout(device, strategy, timeout);
            } catch (Exception e) {
                last = e;
            }
        }
        if (last != null) throw last;
        throw new java.net.SocketTimeoutException("bt connect budget exhausted");
    }

    private static BluetoothSocket connectWithTimeout(BluetoothDevice device, int strategy, int timeoutMs) throws Exception {
        final java.util.concurrent.atomic.AtomicReference<BluetoothSocket> ref =
                new java.util.concurrent.atomic.AtomicReference<>();
        FutureTask<BluetoothSocket> task = new FutureTask<>(() -> {
            BluetoothSocket s = createSocket(device, strategy);
            ref.set(s);
            s.connect();
            return s;
        });
        Thread t = new Thread(task, "bt-connect");
        t.setDaemon(true);
        t.start();
        try {
            return task.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException te) {
            // Close the half-open socket so it cannot complete later and hold the
            // adapter's SPP channel (which would block the next connect). Do NOT
            // interrupt the worker: closing the socket aborts connect() itself.
            BluetoothSocket s = ref.get();
            if (s != null) {
                try { s.close(); } catch (Exception ignored) {}
            }
            throw new java.net.SocketTimeoutException("bt connect timeout (" + timeoutMs + "ms)");
        }
    }

    private static BluetoothSocket createSocket(BluetoothDevice device, int strategy) throws Exception {
        switch (strategy) {
            case 1:
                return device.createInsecureRfcommSocketToServiceRecord(SPP_UUID);
            case 2:
                java.lang.reflect.Method m = device.getClass().getMethod("createRfcommSocket", int.class);
                return (BluetoothSocket) m.invoke(device, 1);
            default:
                return device.createRfcommSocketToServiceRecord(SPP_UUID);
        }
    }

    @Override
    public String describe() {
        return address;
    }
}