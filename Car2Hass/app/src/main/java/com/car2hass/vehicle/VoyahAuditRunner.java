package com.car2hass.vehicle;

import android.content.Context;
import android.os.Build;

import com.car2hass.AppConfig;
import com.car2hass.AppInfo;
import com.car2hass.LogBuffer;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/**
 * Short, read-only Voyah Free audit: probes only known priority/control reads
 * on the channels already allowed for the selected profile. No write probes,
 * no command execution, bounded time and request count.
 */
public final class VoyahAuditRunner {

    public static final int MAX_READS = 36;
    public static final long DEADLINE_MS = 60_000L;
    public static final long READ_TIMEOUT_MS = 6_000L;
    public static final long READ_SPACING_MS = 250L;
    private static final long STALE_MS = 180_000L;

    public interface Listener {
        void onProgress(int done, int total, String key);
    }

    /** Cancellation flag shared with the activity; checked between reads. */
    public static final class Cancel {
        public volatile boolean requested;
    }

    public static final class Result {
        public final JSONObject report;
        public final boolean completed;
        public Result(JSONObject report, boolean completed) {
            this.report = report;
            this.completed = completed;
        }
    }

    private VoyahAuditRunner() {}

    public static Result run(Context ctx, String reportId, String startedUtc,
            String voyahTweaksVersion, Cancel cancel, Listener listener) {
        List<String> keys = new ArrayList<>(VoyahAuditModel.PRIORITY);
        keys.addAll(VoyahAuditModel.CONTROL);
        Set<String> channelIds = allowedChannels(ctx);
        List<String> channels = new ArrayList<>(channelIds);
        int total = keys.size() * channels.size();
        Map<String, Map<String, ProbeResult>> attempts = new LinkedHashMap<>();
        Map<String, Map<String, String>> attemptTimes = new LinkedHashMap<>();
        Map<String, Boolean> available = new LinkedHashMap<>();
        Map<String, String> reasons = new LinkedHashMap<>();
        for (String ch : channels) {
            available.put(ch, false);
            reasons.put(ch, "not_checked");
        }
        SignalProber prober = new SignalProber();
        RegistryStore registry = safeRegistry(ctx);
        long deadline = System.currentTimeMillis() + DEADLINE_MS;
        int done = 0;
        boolean completed = true;
        for (String key : keys) {
            Map<String, ProbeResult> per = new LinkedHashMap<>();
            for (String ch : channels) {
                if (cancel != null && cancel.requested) { completed = false; break; }
                if (done >= MAX_READS || System.currentTimeMillis() > deadline) {
                    completed = false;
                    break;
                }
                ProbeResult result;
                try {
                    result = probeWithTimeout(ctx, prober, registry, key, ch, cancel);
                } catch (Exception e) {
                    result = ProbeResult.error(e.getMessage());
                }
                per.put(ch, result);
                attemptTimes.computeIfAbsent(key, k -> new LinkedHashMap<>())
                        .put(ch, utcNow());
                done++;
                if (result != null && result.isOk()) {
                    available.put(ch, true);
                    reasons.put(ch, "");
                } else if (result != null && !"unsupported".equalsIgnoreCase(
                        result.status.name())) {
                    reasons.put(ch, result.status.name().toLowerCase());
                }
                if (listener != null) listener.onProgress(done, total, key);
                if (READ_SPACING_MS > 0) {
                    try { Thread.sleep(READ_SPACING_MS); } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        completed = false;
                        break;
                    }
                }
            }
            attempts.put(key, per);
            if (!completed) break;
        }
        Map<String, JSONObject> live = live(ctx, keys);
        String ended = utcNow();
        JSONObject base = null;
        try {
            RegistryStore reg = RegistryStore.load(ctx);
            VehicleProfile profile = AppConfig.getVehicleProfile(ctx);
            String selected = AppConfig.getSelectedProfile(ctx);
            base = ProbeReport.build(reg, available, reasons, attempts, null,
                    new LinkedHashMap<>(), selected,
                    AppInfo.getVersionString(ctx), DeviceAnon.fromContext(ctx));
            JSONObject meta = meta(ctx, reportId, startedUtc, ended, voyahTweaksVersion,
                    selected, live, completed);
            base = VoyahAuditModel.build(base, meta, attempts, live,
                    new org.json.JSONArray(), "", attemptTimes);
        } catch (Exception e) {
            LogBuffer.e("VoyahAudit", "build: " + e.getMessage());
            try {
                JSONObject meta = meta(ctx, reportId, startedUtc, ended,
                        voyahTweaksVersion, AppConfig.getSelectedProfile(ctx), live, completed);
                base = VoyahAuditModel.build(new JSONObject(), meta, attempts, live,
                        new org.json.JSONArray(), "", attemptTimes);
            } catch (Exception ignored) {}
        }
        return new Result(base, completed);
    }

    private static ProbeResult probeWithTimeout(Context ctx, SignalProber prober,
            RegistryStore registry, String key, String channel, Cancel cancel) {
        final ProbeResult[] holder = new ProbeResult[1];
        Thread t = new Thread(() -> {
            try {
                holder[0] = prober.probe(ctx, registry, key, channel);
            } catch (Exception e) {
                holder[0] = ProbeResult.error(e.getMessage());
            }
        }, "voyah-audit-" + key + "-" + channel);
        t.setDaemon(true);
        t.start();
        try {
            t.join(READ_TIMEOUT_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (holder[0] == null) {
            t.interrupt();
            return ProbeResult.timeout();
        }
        return holder[0];
    }

    private static RegistryStore safeRegistry(Context ctx) {
        try {
            return RegistryStore.load(ctx);
        } catch (Exception e) {
            return null;
        }
    }

    private static Set<String> allowedChannels(Context ctx) {
        Set<String> out = new LinkedHashSet<>();
        List<String> active = AppConfig.getActiveChannels(ctx);
        Set<String> readOnly = new LinkedHashSet<>();
        readOnly.add("voyah");
        readOnly.add("adb");
        readOnly.add("system");
        readOnly.add("obd");
        for (String ch : active) {
            if (readOnly.contains(ch)) out.add(ch);
        }
        if (out.isEmpty()) {
            out.add("voyah");
            out.add("adb");
            out.add("system");
        }
        return out;
    }

    private static Map<String, JSONObject> live(Context ctx, List<String> keys) {
        Map<String, JSONObject> out = new LinkedHashMap<>();
        ValueStore store = ValueStore.main();
        if (store == null) return out;
        for (String key : keys) {
            String value = store.get(key);
            if (value == null) continue;
            JSONObject o = new JSONObject();
            long at = store.updatedAt(key);
            long age = store.ageMs(key);
            boolean restored = store.isRestored(key);
            try {
                o.put("value", value);
                o.put("source", store.sourceOf(key) == null ? "" : store.sourceOf(key));
                o.put("updated_at_ms", at);
                o.put("age_s", age < 0 ? -1 : age / 1000);
                boolean valid = validLive(value);
                o.put("fresh", valid && !restored && age >= 0 && age <= STALE_MS);
                o.put("in_telemetry", valid && !restored && age >= 0 && age <= STALE_MS);
            } catch (Exception ignored) {}
            out.put(key, o);
        }
        return out;
    }

    private static boolean validLive(String value) {
        if (value == null) return false;
        String s = value.trim();
        if (s.isEmpty() || "---".equals(s)) return false;
        String lower = s.toLowerCase(Locale.ROOT);
        return !lower.equals("sentinel") && !lower.equals("unsupported")
                && !lower.equals("unknown") && !lower.equals("unavailable")
                && !lower.equals("error") && !lower.equals("timeout");
    }

    private static JSONObject meta(Context ctx, String reportId, String started,
            String ended, String voyahTweaksVersion, String profile,
            Map<String, JSONObject> live, boolean completed) throws Exception {
        JSONObject meta = new JSONObject();
        meta.put("report_id", reportId);
        meta.put("app_version", AppInfo.getVersionString(ctx));
        meta.put("started_at_utc", started);
        meta.put("ended_at_utc", ended);
        TimeZone tz = TimeZone.getDefault();
        meta.put("tz_offset_min", tz.getOffset(System.currentTimeMillis()) / 60000);
        meta.put("device_model", Build.MODEL == null ? "" : Build.MODEL);
        meta.put("android_release", Build.VERSION.RELEASE == null ? "" : Build.VERSION.RELEASE);
        meta.put("head_unit_version", Build.DISPLAY == null ? "" : Build.DISPLAY);
        meta.put("voyah_tweaks_version", voyahTweaksVersion == null ? "" : voyahTweaksVersion);
        meta.put("profile", profile == null ? "" : profile);
        ValueStore store = ValueStore.main();
        meta.put("powertrain", store == null || store.get("powertrain_mode") == null
                ? "" : store.get("powertrain_mode"));
        meta.put("completed", completed);
        return meta;
    }

    public static String utcNow() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new java.util.Date());
    }
}
