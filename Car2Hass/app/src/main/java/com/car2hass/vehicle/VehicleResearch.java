package com.car2hass.vehicle;

import android.content.Context;
import com.car2hass.AppInfo;
import com.car2hass.LogBuffer;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Запускает зондирование каналов и формирует отчёт исследования. */
public final class VehicleResearch {

    private VehicleResearch() {}

    /** Колбэк прогресса зондирования: вызывается после каждого канала. */
    public interface ProgressListener {
        void onChannelDone(int done, int total, String displayName);
    }

    /** Called after each channel and every 25 sensors so a crash cannot lose a run. */
    public interface CheckpointListener {
        void onCheckpoint(JSONObject report, int done, int total);
    }

    public static List<ChannelResult> run(Context ctx, List<DataChannel> channels, VehicleProfile profile) {
        return run(ctx, channels, profile, null);
    }

    public static List<ChannelResult> run(Context ctx, List<DataChannel> channels,
                                          VehicleProfile profile, ProgressListener listener) {
        List<ChannelResult> results = new ArrayList<>();
        int total = channels.size();
        for (int i = 0; i < total; i++) {
            DataChannel ch = channels.get(i);
            ChannelResult r = probeWithTimeout(ch, ctx);
            results.add(r);
            LogBuffer.i("VehicleResearch", "Канал '" + ch.displayName() + "': " + r.summary());
            if (listener != null) listener.onChannelDone(i + 1, total, ch.displayName());
        }
        return results;
    }

    private static ChannelResult probeWithTimeout(DataChannel ch, Context ctx) {
        final ChannelResult[] holder = new ChannelResult[1];
        Thread t = new Thread(() -> holder[0] = ch.probe(ctx), "probe-" + ch.id());
        t.setDaemon(true);
        t.start();
        try {
            t.join(15000); // таймаут на канал
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (holder[0] == null) {
            t.interrupt();
            return ChannelResult.dead("таймаут зондирования канала");
        }
        return holder[0];
    }

    /** Краткая сводка для диалога. */
    public static String summary(List<ChannelResult> results) {
        StringBuilder sb = new StringBuilder();
        for (ChannelResult r : results) {
            sb.append(r.summary()).append('\n');
        }
        return sb.toString();
    }

    /** Полный отчёт с профилем авто в начале; возвращает имя файла. */
    public static String writeReport(Context ctx, VehicleProfile profile, List<ChannelResult> results) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== Исследование каналов Car2Hass v")
          .append(AppInfo.getVersionString(ctx)).append(" ===\n");
        sb.append("Производитель: ").append(profile.getProducer().name()).append('\n');
        sb.append("Марка/модель: ").append(profile.getMake()).append('\n');
        sb.append("Год выпуска: ").append(profile.getYear()).append('\n');
        sb.append("Время: ").append(new Date().toString()).append("\n\n");
        for (ChannelResult r : results) {
            sb.append(r.summary()).append('\n');
            for (String e : r.getErrors()) {
                sb.append("  ошибка: ").append(e).append('\n');
            }
        }
        String name = "research_" + safeName(profile.getMake()) + "_"
                + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()) + ".txt";
        File dir = ctx.getExternalFilesDir(null);
        if (dir != null) {
            File f = new File(dir, name);
            try (FileOutputStream fos = new FileOutputStream(f)) {
                fos.write(sb.toString().getBytes("UTF-8"));
                LogBuffer.i("VehicleResearch", "Отчёт исследования: " + f.getAbsolutePath());
                return f.getAbsolutePath();
            } catch (Exception e) {
                LogBuffer.e("VehicleResearch", "writeReport: " + e.getMessage());
            }
        }
        return null;
    }

    private static String safeName(String s) {
        if (s == null) return "auto";
        return s.replaceAll("[^a-zA-Z0-9_-]", "_");
    }

    /** Per-sensor probe strategy; production uses {@code SignalProber}, tests can stub it. */
    public interface SensorProbe {
        ProbeResult probe(android.content.Context ctx, RegistryStore reg, String sensorKey, String channel)
                throws org.json.JSONException;

        /**
         * Batch OBD PID probe: all PIDs in one session so the adapter keeps its
         * protocol lock. Returns key → result, or null when the strategy has no
         * batch support (fall back to per-sensor {@link #probe}).
         */
        default java.util.Map<String, ProbeResult> obdBatch(
                android.content.Context ctx, RegistryStore reg, java.util.List<String> keys) {
            return null;
        }
    }

    /** Persists the research outcome; production delegates to {@code AppConfig}. */
    public interface Persister {
        void save(android.content.Context ctx, String selectedProfile,
                  List<String> activeChannels, String reportPath);
    }

    /**
     * Optional environment diagnostics (production wires the Android
     * {@link ResearchEnvironment}); kept as an interface so the plain-Java test
     * harness can compile this class without the Android dependency chain.
     */
    public interface EnvDiag {
        void snapshot(android.content.Context ctx, String phase);
        String focus(android.content.Context ctx);
        org.json.JSONObject toJson(android.content.Context ctx);
    }

    /** Set by production (see {@link ResearchEnvironment}); null in tests. */
    public static volatile EnvDiag envDiag;

    /** True when the foreground focus belongs to another app (not Car2Hass). */
    private static boolean foregroundIsOther(String focus) {
        return focus != null && !focus.isEmpty() && !focus.contains("com.car2hass");
    }

    /** Result of a full registry-based research run. */
    public static final class ResearchOutcome {
        public final String selectedProfile;
        public final List<String> activeChannels;
        public final JSONObject report;
        public final String reportPath;

        public ResearchOutcome(String selectedProfile, List<String> activeChannels,
                               JSONObject report, String reportPath) {
            this.selectedProfile = selectedProfile;
            this.activeChannels = activeChannels;
            this.report = report;
            this.reportPath = reportPath;
        }
    }

    private static final List<String> CHANNEL_PRIORITY_FALLBACK = Arrays.asList(
            "diplus", "adb", "dumpsys", "system", "obd", "diplus_push", "byd_cloud");

    /** Hard cap on a full research run so a dead/slow channel cannot hang it. */
    private static final long RESEARCH_DEADLINE_MS = 120_000L;

    /** Channel priority from the registry, legacy constant as fallback. */
    private static String safeKeyChannel(RegistryStore reg, String profileId) {
        try {
            return reg.profileKeyChannel(profileId);
        } catch (org.json.JSONException e) {
            LogBuffer.e("VehicleResearch", "key_channel: " + e.getMessage());
            return null;
        }
    }

    /** Calls a static no-arg(Context) AppConfig getter via reflection (harness-safe). */
    private static String appConfigGet(Context ctx, String method) {
        try {
            java.lang.reflect.Method m = Class.forName("com.car2hass.AppConfig")
                    .getMethod(method, Context.class);
            Object v = m.invoke(null, ctx);
            return v == null ? "" : v.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static List<String> channelPriority(RegistryStore reg) {
        List<String> ids = null;
        try {
            ids = reg.channelIds();
        } catch (org.json.JSONException e) {
            LogBuffer.d("VehicleResearch", "channelIds: " + e.getMessage());
        }
        if (ids == null || ids.isEmpty()) ids = CHANNEL_PRIORITY_FALLBACK;
        // Registry-only ids without a DataChannel implementation (e.g. the phone
        // router) cannot be probed and must not add a no-op probe per sensor.
        List<String> out = new ArrayList<>();
        for (String id : ids) {
            if (ChannelIds.hasImplementation(id)) out.add(id);
        }
        return out;
    }

    /**
     * Full Phase-2 research: probes every sensor on every channel from the
     * registry, scores car profiles by signal responses, writes a structured
     * {@code probe_report.json}, and persists the selected profile + active channels.
     *
     * @param probe injected probe strategy (production passes {@code SignalProber})
     */
    public static ResearchOutcome runWithRegistry(Context ctx, RegistryStore reg,
            List<DataChannel> channels, VehicleProfile profile,
            ProgressListener listener, SensorProbe probe, Persister persister) {
        return runWithRegistry(ctx, reg, channels, profile, listener, probe, persister, null);
    }

    public static ResearchOutcome runWithRegistry(Context ctx, RegistryStore reg,
            List<DataChannel> channels, VehicleProfile profile,
            ProgressListener listener, SensorProbe probe, Persister persister,
            CheckpointListener checkpoint) {
        List<String> sensorKeys = new ArrayList<>();
        try {
            sensorKeys = reg.sensorKeys();
        } catch (org.json.JSONException e) {
            LogBuffer.e("VehicleResearch", "registry sensorKeys: " + e.getMessage());
        }
        // Privacy deny-list: VIN/serial/firmware sensors are never probed or reported.
        List<String> reportableKeys = new ArrayList<>();
        for (String k : sensorKeys) {
            if (!ReportPrivacyFilter.isDenied(k)) reportableKeys.add(k);
        }
        sensorKeys = reportableKeys;
        // Progress spans channels first, then sensors (Car Scanner-style two phases).
        int channelCount = channels.size();
        int total = channelCount + sensorKeys.size();
        Map<String, Boolean> channelAvailability = new java.util.LinkedHashMap<>();
        Map<String, String> channelReasons = new java.util.LinkedHashMap<>();
        Map<String, Map<String, ProbeResult>> sensorResults = new java.util.LinkedHashMap<>();
        Map<String, Integer> scores = new java.util.LinkedHashMap<>();
        String selected = null;
        List<ChannelResult> channelResults = new ArrayList<>();
        int chIdx = 0;
        String version = null;
        try {
            version = AppInfo.getVersionString(ctx);
        } catch (Exception e) {
            LogBuffer.d("VehicleResearch", "version: " + e.getMessage());
        }
        String deviceAnon = "anon";
        if (ctx != null) {
            try {
                deviceAnon = DeviceAnon.fromContext(ctx);
            } catch (Exception e) {
                LogBuffer.d("VehicleResearch", "device anon: " + e.getMessage());
            }
        }
        if (envDiag != null) envDiag.snapshot(ctx, "research start");
        for (DataChannel ch : channels) {
            String focusBefore = envDiag == null ? null : envDiag.focus(ctx);
            long tCh = System.currentTimeMillis();
            ChannelResult r = probeWithTimeout(ch, ctx);
            channelResults.add(r);
            channelAvailability.put(ch.id(), r.isAlive());
            channelReasons.put(ch.id(), r.isAlive() ? "" : r.summary());
            chIdx++;
            LogBuffer.i("VehicleResearch", "channel '" + ch.id() + "' probed in "
                    + (System.currentTimeMillis() - tCh) + " ms: " + r.summary());
            String focusAfter = envDiag == null ? null : envDiag.focus(ctx);
            if (foregroundIsOther(focusAfter)) {
                LogBuffer.w("VehicleResearch", "foreground switched during channel '"
                        + ch.id() + "': " + focusBefore + " -> " + focusAfter);
            }
            if (listener != null) listener.onChannelDone(chIdx, total, ch.id());
            if (checkpoint != null) {
                try {
                    checkpoint.onCheckpoint(ProbeReport.build(reg, channelAvailability,
                            channelReasons, sensorResults, null, scores, selected,
                            version, deviceAnon), chIdx, total);
                } catch (Exception e) {
                    LogBuffer.d("VehicleResearch", "checkpoint channel: " + e.getMessage());
                }
            }
        }
        List<String> brandProfiles = BrandSelector.detect(reg, channelAvailability);

        Map<String, Set<String>> okByChannel = new java.util.HashMap<>();
        List<String> priority = channelPriority(reg);
        // Only probe channels that answered at the channel level. A dead channel
        // (no ADB daemon, no DiPlus) would otherwise be re-probed once per sensor
        // — on a Voyah head unit that is minutes of wasted, blocking work.
        List<String> probePriority = new ArrayList<>();
        for (String ch : priority) {
            if (Boolean.TRUE.equals(channelAvailability.get(ch))) probePriority.add(ch);
        }
        if (probePriority.isEmpty()) probePriority = priority;
        final long deadlineMs = System.currentTimeMillis() + RESEARCH_DEADLINE_MS;
        int done = 0;
        Map<String, ProbeResult> obdResults = probe.obdBatch(ctx, reg, sensorKeys);
        for (String key : sensorKeys) {
            if (System.currentTimeMillis() > deadlineMs) {
                LogBuffer.w("VehicleResearch", "research deadline reached at " + done
                        + "/" + sensorKeys.size() + " sensors — stopping probe");
                break;
            }
            if (done % 25 == 0 && envDiag != null) {
                String f = envDiag.focus(ctx);
                if (foregroundIsOther(f)) {
                    LogBuffer.w("VehicleResearch", "foreground switched during research at sensor "
                            + done + ": " + f);
                }
            }
            Map<String, ProbeResult> perCh = new java.util.LinkedHashMap<>();
            for (String ch : probePriority) {
                ProbeResult r;
                if ("obd".equals(ch)) {
                    if (obdResults != null && obdResults.containsKey(key)) {
                        r = obdResults.get(key);
                    } else {
                        try {
                            r = probe.probe(ctx, reg, key, ch);
                        } catch (Exception e) {
                            r = ProbeResult.error(e.getMessage());
                        }
                    }
                } else {
                    try {
                        r = probe.probe(ctx, reg, key, ch);
                    } catch (Exception e) {
                        r = ProbeResult.error(e.getMessage());
                    }
                }
                perCh.put(ch, r);
                if (r != null && r.isOk()) {
                    okByChannel.computeIfAbsent(key, k -> new HashSet<>()).add(ch);
                }
            }
            sensorResults.put(key, perCh);
            done++;
            if (listener != null) listener.onChannelDone(channelCount + done, total, key);
            if (checkpoint != null && (done % 25 == 0 || done == sensorKeys.size())) {
                try {
                    checkpoint.onCheckpoint(ProbeReport.build(reg, channelAvailability,
                            channelReasons, sensorResults, null, scores, selected,
                            version, deviceAnon), channelCount + done, total);
                } catch (Exception e) {
                    LogBuffer.d("VehicleResearch", "checkpoint sensors: " + e.getMessage());
                }
            }
        }
        if (checkpoint != null && done > 0 && done % 25 != 0) {
            try {
                checkpoint.onCheckpoint(ProbeReport.build(reg, channelAvailability,
                        channelReasons, sensorResults, null, scores, selected,
                        version, deviceAnon), channelCount + done, total);
            } catch (Exception e) {
                LogBuffer.d("VehicleResearch", "checkpoint final: " + e.getMessage());
            }
        }

        ProfileScorer scorer = new ProfileScorer(reg, okByChannel);
        String brandChannel = brandProfiles.isEmpty() ? null
                : safeKeyChannel(reg, brandProfiles.get(0));
        try {
            if (brandChannel != null) {
                // Heavy pass: re-verify every expected non-generic sensor of the
                // detected brand; failures (ok²/(ok+fail)) lower the score.
                Set<String> heavyKeys = new java.util.LinkedHashSet<>();
                for (String pid : brandProfiles) {
                    heavyKeys.addAll(reg.profileNonGenericSensors(pid));
                }
                Map<String, Set<String>> heavyOk = new java.util.HashMap<>();
                int doneH = 0;
                List<String> heavyList = new ArrayList<>(heavyKeys);
                Map<String, ProbeResult> obdHeavy = probe.obdBatch(ctx, reg, heavyList);
                for (String key : heavyKeys) {
                    for (String ch : probePriority) {
                        ProbeResult r;
                        if ("obd".equals(ch)) {
                            if (obdHeavy != null && obdHeavy.containsKey(key)) {
                                r = obdHeavy.get(key);
                            } else {
                                try {
                                    r = probe.probe(ctx, reg, key, ch);
                                } catch (Exception e) {
                                    r = ProbeResult.error(e.getMessage());
                                }
                            }
                        } else {
                            try {
                                r = probe.probe(ctx, reg, key, ch);
                            } catch (Exception e) {
                                r = ProbeResult.error(e.getMessage());
                            }
                        }
                        if (r != null && r.isOk()) {
                            heavyOk.computeIfAbsent(key, k -> new HashSet<>()).add(ch);
                        }
                    }
                    doneH++;
                    // Heavy pass is an internal scoring refinement; it does not
                    // advance the visible progress bar.
                }
                ProfileScorer heavyScorer = new ProfileScorer(reg, heavyOk);
                for (String pid : brandProfiles) scores.put(pid, heavyScorer.score(pid));
                selected = heavyScorer.selectBestForBrand(brandProfiles);
            } else {
                for (String pid : reg.profileIds()) scores.put(pid, scorer.score(pid));
                selected = scorer.selectBest();
            }
        } catch (org.json.JSONException e) {
            LogBuffer.e("VehicleResearch", "scoring: " + e.getMessage());
        }

        List<String> active = new ArrayList<>();
        for (String id : priority) {
            Boolean a = channelAvailability.get(id);
            if (a != null && a) active.add(id);
        }
        for (Map.Entry<String, Boolean> e : channelAvailability.entrySet()) {
            if (e.getValue() && !active.contains(e.getKey())) active.add(e.getKey());
        }

        Map<String, List<String>> cmdCallable = new java.util.LinkedHashMap<>();
        try {
            for (String cid : reg.commandIds()) cmdCallable.put(cid, CommandProber.callableBy(reg, cid));
        } catch (org.json.JSONException e) {
            LogBuffer.e("VehicleResearch", "commands: " + e.getMessage());
        }

        JSONObject report = null;
        String reportPath = null;
        try {
            report = ProbeReport.build(reg, channelAvailability, channelReasons, sensorResults,
                    cmdCallable, scores, selected, version, deviceAnon);
            if (report != null && "true".equals(appConfigGet(ctx, "isProbeRawEnabled"))) {
                // Opt-in raw values per sensor/channel for decoding/sentinel checks.
                JSONObject raw = new JSONObject();
                for (Map.Entry<String, Map<String, ProbeResult>> e : sensorResults.entrySet()) {
                    JSONObject per = new JSONObject();
                    for (Map.Entry<String, ProbeResult> pe : e.getValue().entrySet()) {
                        ProbeResult pr = pe.getValue();
                        per.put(pe.getKey(), pr.rawValue == null ? "" : pr.rawValue);
                    }
                    raw.put(e.getKey(), per);
                }
                report.put("raw_probe", raw);
            }
            if (ctx != null && report != null) {
                // Per-report link diagnostics: why an OBD/Voyah channel may be down.
                // Read via reflection so the plain-java test harness does not need
                // the whole AppConfig dependency chain at compile time.
                JSONObject diag = new JSONObject();
                diag.put("obd_enabled", appConfigGet(ctx, "isObdEnabled"));
                diag.put("obd_mode", appConfigGet(ctx, "getObdMode"));
                diag.put("obd_status", appConfigGet(ctx, "getObdStatus"));
                diag.put("obd_protocol", appConfigGet(ctx, "getObdProtocol"));
                diag.put("obd_last_error", appConfigGet(ctx, "getObdLastError"));
                diag.put("obd_raw_sample", appConfigGet(ctx, "getObdRawSample"));
                diag.put("obd_bt_name", appConfigGet(ctx, "getObdBtName"));
                diag.put("obd_bt_addr", appConfigGet(ctx, "getObdBtAddress"));
                String pids = appConfigGet(ctx, "getObdSupportedPids");
                int pidCount = 0;
                if (!pids.isEmpty()) {
                    try {
                        pidCount = new org.json.JSONArray(pids).length();
                    } catch (Exception ignored) {
                    }
                }
                diag.put("obd_supported_pids", pidCount);
                diag.put("obd_phase", appConfigGet(ctx, "getObdPhase"));
                diag.put("obd_last_error_code", appConfigGet(ctx, "getObdLastError"));
                int obdErrors = 0;
                try { obdErrors = Integer.parseInt(appConfigGet(ctx, "getObdErrorCount")); } catch (Exception ignored) {}
                diag.put("obd_error_count", obdErrors);
                long obdBackoff = 0;
                try { obdBackoff = Long.parseLong(appConfigGet(ctx, "getObdBackoffMs")); } catch (Exception ignored) {}
                diag.put("obd_backoff_ms", obdBackoff);
                // Location baseline diagnostics: the live telemetry depends on the
                // same getLastKnownLocation to carry a position without GPS fixes.
                try {
                    android.location.LocationManager lm = (android.location.LocationManager)
                            ctx.getSystemService(android.content.Context.LOCATION_SERVICE);
                    boolean perm = ctx.checkSelfPermission(
                            android.Manifest.permission.ACCESS_FINE_LOCATION)
                            == android.content.pm.PackageManager.PERMISSION_GRANTED
                            || ctx.checkSelfPermission(
                            android.Manifest.permission.ACCESS_COARSE_LOCATION)
                            == android.content.pm.PackageManager.PERMISSION_GRANTED;
                    diag.put("loc_permission", perm);
                    long best = -1;
                    String prov = "";
                    if (lm != null && perm) {
                        for (String p : new String[]{"gps", "network", "passive"}) {
                            try {
                                android.location.Location l = lm.getLastKnownLocation(p);
                                if (l != null) {
                                    long age = (System.currentTimeMillis() - l.getTime()) / 1000;
                                    if (best < 0 || age < best) {
                                        best = age;
                                        prov = l.getProvider();
                                    }
                                }
                            } catch (Exception ignored) {}
                        }
                    }
                    diag.put("loc_last_known_age_sec", best);
                    diag.put("loc_provider", prov);
                } catch (Exception ignored) {}
                report.put("diagnostics", diag);
                if (envDiag != null) report.put("environment", envDiag.toJson(ctx));
                report = ReportPrivacyFilter.sanitize(report);
            }
            if (ctx != null) reportPath = ProbeReport.writeFile(ctx, report);
        } catch (Exception e) {
            LogBuffer.e("VehicleResearch", "report: " + e.getMessage());
        }
        if (ctx != null && selected != null && persister != null) {
            persister.save(ctx, selected, active, reportPath);
        }
        return new ResearchOutcome(selected, active, report, reportPath);
    }
}