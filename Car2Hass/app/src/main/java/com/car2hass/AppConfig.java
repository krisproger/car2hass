package com.car2hass;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import com.car2hass.vehicle.VehicleProducer;
import com.car2hass.vehicle.VehicleProfile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

public class AppConfig {
    static final String PREF_NAME = "hass_config";
    private static final String KEY_HOST = "hass_host";
    private static final String KEY_PORT = "hass_port";
    private static final String KEY_ADB_HOST = "adb_host";
    private static final String KEY_ADB_PORT = "adb_port";
    private static final String KEY_TELEMETRY_SOURCE = "telemetry_source";
    private static final String KEY_AUTO_FALLBACK = "auto_fallback_sources";
    private static final String KEY_UPDATE_LAST_CHECK = "update_last_check_ms";
    private static final String KEY_UPDATE_CHANNEL = "update_channel";
    private static final String KEY_DEBUG_COMPARE = "debug_compare";
    private static final String KEY_PROBE_UPLOAD = "probe_upload_enabled";
    private static final String KEY_OBD_ENABLED = "obd_enabled";
    private static final String KEY_OBD_HOST = "obd_host";
    private static final String KEY_OBD_PORT = "obd_port";
    private static final String KEY_OBD_MODE = "obd_mode";
    private static final String KEY_OBD_BT_ADDR = "obd_bt_addr";
    private static final String KEY_OBD_BT_NAME = "obd_bt_name";
    private static final String KEY_DIPLUS_AUTH = "diplus_auth";

    // Cloud sync (mytechnic.ru unified account)
    private static final String KEY_CLOUD_ENABLED = "cloud_sync_enabled";
    private static final String KEY_CLOUD_CAR_NAME = "cloud_car_name";
    private static final String KEY_CLOUD_BASE_URL = "cloud_base_url";
    private static final String KEY_CLOUD_EMAIL = "cloud_email";
    private static final String KEY_CLOUD_TOKEN_EXPIRY = "cloud_token_expiry_ms";
    private static final String KEY_CLOUD_LAST_SYNC = "cloud_last_sync_ms";
    private static final String KEY_CLOUD_LAST_STATUS = "cloud_last_status";
    private static final String KEY_CLOUD_BOUND_CARS = "cloud_bound_cars";
    public static final String CLOUD_DEFAULT_BASE_URL = "https://mytechnic.ru";

    // Probe engine state (Phase 2): selected profile, active channels, report.
    private static final String KEY_PROBE_SELECTED_PROFILE = "probe_selected_profile";
    private static final String KEY_PROBE_ACTIVE_CHANNELS = "probe_active_channels";
    private static final String KEY_PROBE_USER_OVERRIDDEN = "probe_user_overridden";
    private static final String KEY_PROBE_RUNS_COUNT = "probe_runs_count";
    private static final String KEY_PROBE_LAST_FULL_SCAN = "probe_last_full_scan_ms";
    private static final String KEY_PROBE_REPORT_PATH = "probe_report_path";
    private static final String KEY_PROBE_LAST_UPLOAD_MS = "probe_last_upload_ms";
    private static final String KEY_SOURCES_ADDED = "sources_added";
    private static final String KEY_RESEARCH_DONE = "research_done";
    private static final String KEY_PRESET_FLAGS = "preset_flags";
    // Token is stored encrypted via SecureStorage; legacy key kept for migration.
    static final String KEY_TOKEN = "hass_token";
    private static final String KEY_CAR_NAME = "car_name";
    private static final String KEY_ENABLED = "hass_enabled";
    private static final String KEY_HTTPS = "hass_https";
    private static final String KEY_BOOT_AUTO_START = "boot_auto_start";
    private static final String KEY_ENABLED_SIGNALS = "enabled_signals";
    private static final String KEY_USE_ENABLED_FILTER = "use_enabled_filter";
    private static final String KEY_DISABLED_SIGNALS = "disabled_signals";
    private static final String KEY_CAR_CONTROL_ENABLED = "car_control_enabled";
    private static final String KEY_DETAILED_LOG_ENABLED = "detailed_log_enabled";

    // Phone sensor source (second device inside the same integration entry)
    private static final String KEY_PHONE_SENSORS_ENABLED = "phone_sensors_enabled";
    private static final String KEY_PHONE_ENABLED_KEYS = "phone_enabled_keys";
    private static final String KEY_PHONE_NAME = "phone_name";
    private static final String KEY_DEVICE_CLASS = "device_class";
    private static final String KEY_QUEUE_ENABLED = "queue_enabled";
    private static final String KEY_QUEUE_MAX_MB = "queue_max_mb";
    private static final String KEY_QUEUE_MAX_DAYS = "queue_max_days";
    private static final String KEY_DASHBOARD_TILES = "dashboard_tiles";
    private static final String KEY_RULES_JSON = "rules_json";
    private static final String KEY_SENSOR_VALUE_HISTORY_JSON = "sensor_value_history_json";
    private static final String KEY_LAST_VALUES_JSON = "last_values_json";
    private static final String KEY_REGISTRY_VERSION = "registry_version";
    private static final String KEY_REGISTRY_LAST_CHECK = "registry_last_check";
    private static final String KEY_GEOFENCES = "geofences";
    private static final String KEY_PRESET_PARAM_VALUES = "preset_param_values";
    private static final String KEY_VEHICLE_PRODUCER = "vehicle_producer";
    private static final String KEY_VEHICLE_MAKE = "vehicle_make";
    private static final String KEY_VEHICLE_YEAR = "vehicle_year";
    private static final String CACHED_REGISTRY_FILE = "sensor_command_map.json";
    private static final String CACHED_REGISTRY_META = "sensor_command_map.meta.json";

    private static String cachedCarName = null;
    private static String cachedAutoCarName = null;
    private static SecureStorage secureStorage = null;

    private static synchronized SecureStorage getSecureStorage(Context ctx) {
        if (secureStorage == null) {
            secureStorage = new SecureStorage(ctx.getApplicationContext());
        }
        return secureStorage;
    }

    public static String getHassHost(Context ctx) {
        return prefs(ctx).getString(KEY_HOST, "");
    }

    /** True when host, token and car name are all set (a flush can be attempted). */
    public static boolean isHassConfigured(Context ctx) {
        return !getHassHost(ctx).isEmpty()
                && !getHassToken(ctx).isEmpty()
                && !getCarName(ctx).isEmpty();
    }

    public static int getHassPort(Context ctx) {
        try {
            return Integer.parseInt(prefs(ctx).getString(KEY_PORT, "8123"));
        } catch (Exception e) {
            return 8123;
        }
    }

    public static String getAdbHost(Context ctx) {
        String host = prefs(ctx).getString(KEY_ADB_HOST, "127.0.0.1");
        return host != null && !host.isEmpty() ? host : "127.0.0.1";
    }

    public static int getAdbPort(Context ctx) {
        try {
            return Integer.parseInt(prefs(ctx).getString(KEY_ADB_PORT, "5555"));
        } catch (Exception e) {
            return 5555;
        }
    }

    public static String getDiplusAuth(Context ctx) {
        return prefs(ctx).getString(KEY_DIPLUS_AUTH, "");
    }

    public static void setDiplusAuth(Context ctx, String auth) {
        prefs(ctx).edit().putString(KEY_DIPLUS_AUTH, auth == null ? "" : auth.trim()).apply();
    }

    public static String getHassToken(Context ctx) {
        return getSecureStorage(ctx).getToken();
    }

    public static String getCarName(Context ctx) {
        String name = prefs(ctx).getString(KEY_CAR_NAME, "");
        if (name.isEmpty() && cachedCarName != null) {
            return cachedCarName;
        }
        return name;
    }

    public static boolean isHassEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_ENABLED, false);
    }

    public static boolean isHassHttps(Context ctx) {
        return prefs(ctx).getBoolean(KEY_HTTPS, false);
    }

    public static boolean isBootAutoStartEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_BOOT_AUTO_START, true);
    }

    /**
     * Returns true when the user has allowed Home Assistant to send control
     * commands to the vehicle via DiPlus.
     */
    public static boolean isCarControlEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_CAR_CONTROL_ENABLED, false);
    }

    /**
     * Returns true when detailed logging of command processing and server
     * responses is enabled. Default is off to reduce memory use.
     */
    public static boolean isDetailedLogEnabled(Context ctx) {
        return getFileLogMode(ctx) == FILE_LOG_DETAILED;
    }

    /** File logging modes: what reaches the on-disk log continuously. */
    public static final int FILE_LOG_OFF = 0;
    public static final int FILE_LOG_BASIC = 1;
    public static final int FILE_LOG_DETAILED = 2;

    private static final String KEY_FILE_LOG_MODE = "file_log_mode";

    /**
     * File log mode: OFF (file written only on user export), BASIC (I/W/E
     * lines continuously), DETAILED (everything incl. RAW/D lines).
     * Default BASIC. Migrates from the legacy detailed_log_enabled boolean.
     */
    public static int getFileLogMode(Context ctx) {
        if (!prefs(ctx).contains(KEY_FILE_LOG_MODE)) {
            return prefs(ctx).getBoolean(KEY_DETAILED_LOG_ENABLED, false)
                ? FILE_LOG_DETAILED : FILE_LOG_BASIC;
        }
        return prefs(ctx).getInt(KEY_FILE_LOG_MODE, FILE_LOG_BASIC);
    }

    public static void saveFileLogMode(Context ctx, int mode) {
        prefs(ctx).edit().putInt(KEY_FILE_LOG_MODE, mode).apply();
        LogBuffer.setFileLogMode(mode);
    }

    /**
     * Returns true when offline telemetry queue is enabled.
     * When disabled, failed sends are discarded.
     */
    public static boolean isQueueEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_QUEUE_ENABLED, true);
    }

    public static void saveQueueEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_QUEUE_ENABLED, enabled).apply();
    }

    /**
     * Returns the maximum queue size in megabytes.
     * Oldest snapshots are evicted when the queue exceeds this limit.
     */
    public static int getQueueMaxMb(Context ctx) {
        try {
            return Integer.parseInt(prefs(ctx).getString(KEY_QUEUE_MAX_MB, "100"));
        } catch (Exception e) {
            return 100;
        }
    }

    public static void saveQueueMaxMb(Context ctx, int mb) {
        prefs(ctx).edit().putString(KEY_QUEUE_MAX_MB, String.valueOf(mb)).apply();
    }

    /**
     * Returns the maximum age of queued snapshots in days.
     * Snapshots older than this are evicted before enqueueing new ones.
     */
    public static int getQueueMaxDays(Context ctx) {
        try {
            return Integer.parseInt(prefs(ctx).getString(KEY_QUEUE_MAX_DAYS, "7"));
        } catch (Exception e) {
            return 7;
        }
    }

    public static void saveQueueMaxDays(Context ctx, int days) {
        prefs(ctx).edit().putString(KEY_QUEUE_MAX_DAYS, String.valueOf(days)).apply();
    }

    // ---- Cloud (site) telemetry queue ----

    private static final String KEY_CLOUD_QUEUE_ENABLED = "cloud_queue_enabled";
    private static final String KEY_CLOUD_QUEUE_MAX_MB = "cloud_queue_max_mb";
    private static final String KEY_CLOUD_QUEUE_MAX_DAYS = "cloud_queue_max_days";

    /** Persistent site-upload queue; when off, snapshots are discarded (like HA). */
    public static boolean isCloudQueueEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_CLOUD_QUEUE_ENABLED, true);
    }

    public static void setCloudQueueEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_CLOUD_QUEUE_ENABLED, enabled).apply();
    }

    public static int getCloudQueueMaxMb(Context ctx) {
        try {
            return Integer.parseInt(prefs(ctx).getString(KEY_CLOUD_QUEUE_MAX_MB, "100"));
        } catch (Exception e) {
            return 100;
        }
    }

    public static void setCloudQueueMaxMb(Context ctx, int mb) {
        prefs(ctx).edit().putString(KEY_CLOUD_QUEUE_MAX_MB, String.valueOf(mb)).apply();
    }

    public static int getCloudQueueMaxDays(Context ctx) {
        try {
            return Integer.parseInt(prefs(ctx).getString(KEY_CLOUD_QUEUE_MAX_DAYS, "7"));
        } catch (Exception e) {
            return 7;
        }
    }

    public static void setCloudQueueMaxDays(Context ctx, int days) {
        prefs(ctx).edit().putString(KEY_CLOUD_QUEUE_MAX_DAYS, String.valueOf(days)).apply();
    }

    // ---- Phone sensor source ----

    /** Master toggle for phone sensor collection; off by default. */
    public static boolean isPhoneSensorsEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_PHONE_SENSORS_ENABLED, false);
    }

    public static void setPhoneSensorsEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_PHONE_SENSORS_ENABLED, enabled).apply();
    }

    /** Per-sensor opt-ins (default empty; sensitive keys never enabled implicitly). */
    public static Set<String> getPhoneEnabledKeys(Context ctx) {
        String json = prefs(ctx).getString(KEY_PHONE_ENABLED_KEYS, "[]");
        Set<String> set = new HashSet<>();
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) set.add(arr.optString(i));
        } catch (Exception e) {
            // ignore malformed
        }
        return set;
    }

    public static void setPhoneEnabledKey(Context ctx, String key, boolean enabled) {
        if (key == null || key.isEmpty()) return;
        Set<String> set = new HashSet<>(getPhoneEnabledKeys(ctx));
        boolean changed = enabled ? set.add(key) : set.remove(key);
        if (!changed) return;
        JSONArray arr = new JSONArray();
        for (String k : set) arr.put(k);
        prefs(ctx).edit().putString(KEY_PHONE_ENABLED_KEYS, arr.toString()).apply();
    }

    /** User-visible phone name; falls back to the device manufacturer + model. */
    public static String getPhoneName(Context ctx) {
        String name = prefs(ctx).getString(KEY_PHONE_NAME, "");
        if (name == null || name.trim().isEmpty()) return defaultPhoneName();
        return name.trim();
    }

    public static void setPhoneName(Context ctx, String name) {
        prefs(ctx).edit().putString(KEY_PHONE_NAME, name == null ? "" : name.trim()).apply();
    }

    /** True when the phone channel is among the active channels (its master switch). */
    public static boolean isPhoneChannelEnabled(Context ctx) {
        List<String> active = getActiveChannels(ctx);
        return active != null && active.contains("phone");
    }

    /**
     * One-shot migration from the old bespoke phone source: a previously enabled
     * master toggle becomes the phone channel (added + active); the old per-key
     * opt-ins are kept as sensitive opt-ins. The old master pref is then cleared.
     */
    public static void migratePhoneChannel(Context ctx) {
        if (!isPhoneSensorsEnabled(ctx)) return;
        List<String> added = new ArrayList<>(getAddedSources(ctx));
        if (!added.contains("phone")) added.add("phone");
        setAddedSources(ctx, added);
        List<String> active = new ArrayList<>(getActiveChannels(ctx));
        if (!active.contains("phone")) active.add("phone");
        updateActiveChannels(ctx, active);
        setPhoneSensorsEnabled(ctx, false); // migration done
    }

    private static String defaultPhoneName() {
        String manufacturer = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.trim();
        String model = Build.MODEL == null ? "" : Build.MODEL.trim();
        String name = (manufacturer + " " + model).trim();
        return name.isEmpty() ? "Phone" : name;
    }

    /**
     * Device class: {@code "car"} or {@code "phone"}. Auto-detected on first
     * use and overridable by the user. A device that is not Android Automotive
     * and reports telephony hardware is treated as a phone; otherwise (head
     * units, TVs, ...) it is a car.
     */
    public static String getDeviceClass(Context ctx) {
        String stored = prefs(ctx).getString(KEY_DEVICE_CLASS, "");
        if ("phone".equals(stored) || "car".equals(stored)) return stored;
        return detectDeviceClass(ctx);
    }

    public static void setDeviceClass(Context ctx, String deviceClass) {
        String value = "phone".equals(deviceClass) ? "phone" : "car";
        prefs(ctx).edit().putString(KEY_DEVICE_CLASS, value).apply();
    }

    private static String detectDeviceClass(Context ctx) {
        try {
            PackageManager pm = ctx.getPackageManager();
            boolean telephony = pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY);
            boolean automotive = pm.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE);
            if (telephony && !automotive) return "phone";
        } catch (Exception e) {
            LogBuffer.d("AppConfig", "device class detect failed: " + e.getMessage());
        }
        return "car";
    }

    /**
     * Returns the set of signal keys explicitly disabled for HA transmission.
     * An empty set means "all signals enabled".
     */
    public static Set<String> getDisabledSignals(Context ctx) {
        String json = prefs(ctx).getString(KEY_DISABLED_SIGNALS, "[]");
        try {
            JSONArray arr = new JSONArray(json);
            Set<String> set = new HashSet<>();
            for (int i = 0; i < arr.length(); i++) set.add(arr.optString(i));
            return set;
        } catch (Exception e) {
            return new HashSet<>();
        }
    }

    private static final String KEY_EXPANDED_GROUPS = "telemetry_expanded_groups";
    private static final String KEY_EXPANDED_CATEGORIES = "telemetry_expanded_categories";

    /** Telemetry tab availability groups that stay expanded (default: none). */
    public static Set<String> getExpandedGroups(Context ctx) {
        return readStringSet(ctx, KEY_EXPANDED_GROUPS);
    }

    public static void setExpandedGroups(Context ctx, Set<String> groups) {
        writeStringSet(ctx, KEY_EXPANDED_GROUPS, groups);
    }

    /** Expanded signal categories in the telemetry list (default: none). */
    public static Set<String> getExpandedCategories(Context ctx) {
        return readStringSet(ctx, KEY_EXPANDED_CATEGORIES);
    }

    public static void setExpandedCategories(Context ctx, Set<String> categories) {
        writeStringSet(ctx, KEY_EXPANDED_CATEGORIES, categories);
    }

    private static Set<String> readStringSet(Context ctx, String key) {
        String json = prefs(ctx).getString(key, "[]");
        Set<String> set = new HashSet<>();
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) set.add(arr.optString(i));
        } catch (Exception ignored) {}
        return set;
    }

    private static void writeStringSet(Context ctx, String key, Set<String> values) {
        JSONArray arr = new JSONArray();
        if (values != null) for (String v : values) arr.put(v);
        prefs(ctx).edit().putString(key, arr.toString()).apply();
    }

    /**
     * Persist the full set of disabled signal keys.
     */
    public static void setDisabledSignals(Context ctx, Set<String> disabled) {
        JSONArray arr = new JSONArray();
        for (String k : disabled) arr.put(k);
        prefs(ctx).edit().putString(KEY_DISABLED_SIGNALS, arr.toString()).apply();
    }

    /**
     * Add a single signal key to the disabled set.
     */
    public static void addDisabledSignal(Context ctx, String key) {
        if (key == null || key.isEmpty()) return;
        Set<String> disabled = getDisabledSignals(ctx);
        if (disabled.add(key)) {
            setDisabledSignals(ctx, disabled);
        }
    }

    /**
     * Remove a single signal key from the disabled set.
     */
    public static void removeDisabledSignal(Context ctx, String key) {
        if (key == null || key.isEmpty()) return;
        Set<String> disabled = getDisabledSignals(ctx);
        if (disabled.remove(key)) {
            setDisabledSignals(ctx, disabled);
        }
    }

    /**
     * Returns true when a signal is allowed to be transmitted to HA.
     * Null or empty keys are always disabled.
     */
    public static boolean isSignalEnabled(Context ctx, String key) {
        if (key == null || key.isEmpty()) return false;
        return !getDisabledSignals(ctx).contains(key);
    }

    /**
     * Migrate legacy v1.7 enabled-list filter settings to the v1.8
     * disabled-signals list. Safe to call repeatedly; it is a no-op once the
     * legacy {@code KEY_USE_ENABLED_FILTER} preference is absent.
     */
    public static void migrateEnabledToDisabledIfNeeded(Context ctx) {
        if (!prefs(ctx).contains(KEY_USE_ENABLED_FILTER)) return;

        if (CANDataReader.SIGNAL_REGISTRY == null || CANDataReader.SIGNAL_REGISTRY.length == 0) {
            LogBuffer.w("AppConfig", "SIGNAL_REGISTRY unavailable; skipping enabled-filter migration");
            return;
        }

        boolean useEnabled = prefs(ctx).getBoolean(KEY_USE_ENABLED_FILTER, false);
        Set<String> enabled = new HashSet<>(prefs(ctx).getStringSet(KEY_ENABLED_SIGNALS, Collections.emptySet()));

        Set<String> disabled = new HashSet<>();
        if (useEnabled) {
            for (String[] sig : CANDataReader.SIGNAL_REGISTRY) {
                if (sig == null || sig.length < 3) continue;
                String k = sig[2];
                if (!enabled.contains(k)) disabled.add(k);
            }
        }
        setDisabledSignals(ctx, disabled);
        prefs(ctx).edit()
            .remove(KEY_USE_ENABLED_FILTER)
            .remove(KEY_ENABLED_SIGNALS)
            .apply();
    }

    public static void save(Context ctx, String host, int port, String token, String carName,
                            boolean enabled, boolean https) {
        save(ctx, host, port, token, carName, enabled, https,
                isBootAutoStartEnabled(ctx), isCarControlEnabled(ctx), isDetailedLogEnabled(ctx));
    }

    public static void save(Context ctx, String host, int port, String token, String carName,
                            boolean enabled, boolean https, boolean bootAutoStart) {
        save(ctx, host, port, token, carName, enabled, https, bootAutoStart,
                isCarControlEnabled(ctx), isDetailedLogEnabled(ctx));
    }

    public static void save(Context ctx, String host, int port, String token, String carName,
                            boolean enabled, boolean https, boolean bootAutoStart,
                            boolean carControl, boolean detailedLog) {
        // Persist sensitive token encrypted
        getSecureStorage(ctx).saveToken(token != null ? token : "");

        prefs(ctx).edit()
            .putString(KEY_HOST, host)
            .putString(KEY_PORT, String.valueOf(port))
            .putString(KEY_CAR_NAME, carName)
            .putBoolean(KEY_ENABLED, enabled)
            .putBoolean(KEY_HTTPS, https)
            .putBoolean(KEY_BOOT_AUTO_START, bootAutoStart)
            .putBoolean(KEY_CAR_CONTROL_ENABLED, carControl)
            .putBoolean(KEY_DETAILED_LOG_ENABLED, detailedLog)
            .apply();
        cachedCarName = carName;
    }

    public static void saveCarControlEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_CAR_CONTROL_ENABLED, enabled).apply();
    }
    public static void saveBootAutoStartEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_BOOT_AUTO_START, enabled).apply();
    }
    public static void saveHassEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public static void saveCarName(Context ctx, String carName) {
        String value = carName == null ? "" : carName;
        prefs(ctx).edit().putString(KEY_CAR_NAME, value).apply();
        cachedCarName = value;
    }
    /** Mirror the primary endpoint into legacy keys without touching global masters. */
    public static void mirrorLegacyPrimaryEndpoint(Context ctx, String host, int port,
                                                   String carName, boolean enabled,
                                                   boolean https) {
        prefs(ctx).edit()
                .putString(KEY_HOST, host)
                .putString(KEY_PORT, String.valueOf(port))
                .putString(KEY_CAR_NAME, carName)
                .putBoolean(KEY_ENABLED, enabled)
                .putBoolean(KEY_HTTPS, https)
                .apply();
        cachedCarName = carName;
    }

    public static void clearLegacyPrimaryEndpoint(Context ctx) {
        prefs(ctx).edit()
                .remove(KEY_HOST)
                .remove(KEY_PORT)
                .remove(KEY_ENABLED)
                .remove(KEY_HTTPS)
                .apply();
    }

    public static void saveDetailedLogEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_DETAILED_LOG_ENABLED, enabled).apply();
    }

    public static void saveAdbHost(Context ctx, String host) {
        prefs(ctx).edit().putString(KEY_ADB_HOST, host != null ? host : "127.0.0.1").apply();
    }

    public static void saveAdbPort(Context ctx, int port) {
        prefs(ctx).edit().putString(KEY_ADB_PORT, String.valueOf(port)).apply();
    }

    /** Telemetry source: "auto" (default), "native" or "diplus". */
    public static String getTelemetrySource(Context ctx) {
        return prefs(ctx).getString(KEY_TELEMETRY_SOURCE, "auto");
    }

    public static void saveTelemetrySource(Context ctx, String source) {
        prefs(ctx).edit().putString(KEY_TELEMETRY_SOURCE, source != null ? source : "auto").apply();
    }

    /** Auto-fallback: cycle through all selected channels; off = first active channel only. */
    public static boolean isAutoFallback(Context ctx) {
        return prefs(ctx).getBoolean(KEY_AUTO_FALLBACK, true);
    }

    public static void setAutoFallback(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_AUTO_FALLBACK, enabled).apply();
        saveTelemetrySource(ctx, enabled ? "auto" : "diplus");
    }

    public static long getUpdateLastCheckMs(Context ctx) {
        return prefs(ctx).getLong(KEY_UPDATE_LAST_CHECK, 0);
    }

    public static void setUpdateLastCheckMs(Context ctx, long ms) {
        prefs(ctx).edit().putLong(KEY_UPDATE_LAST_CHECK, ms).apply();
    }

    public static String getUpdateChannel(Context ctx) {
        return prefs(ctx).getString(KEY_UPDATE_CHANNEL, "stable");
    }

    public static void setUpdateChannel(Context ctx, String channel) {
        prefs(ctx).edit().putString(KEY_UPDATE_CHANNEL, channel).apply();
    }

    // Last published update the app saw (so a downloaded APK can be offered for
    // install — and SHA-verified — without another network check).
    public static String getPendingUpdateVersion(Context ctx) {
        return prefs(ctx).getString("pending_update_version", "");
    }

    public static String getPendingUpdateSha(Context ctx) {
        return prefs(ctx).getString("pending_update_sha", "");
    }

    public static void setPendingUpdate(Context ctx, String version, String sha) {
        prefs(ctx).edit()
                .putString("pending_update_version", version == null ? "" : version)
                .putString("pending_update_sha", sha == null ? "" : sha)
                .apply();
    }

    // ---- Cloud sync (mytechnic.ru unified account) ----

    public static boolean isCloudSyncEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_CLOUD_ENABLED, false);
    }

    public static void setCloudSyncEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_CLOUD_ENABLED, enabled).apply();
    }

    /** Cloud car name; falls back to the HA car name when not set explicitly. */
    public static String getCloudCarName(Context ctx) {
        String name = prefs(ctx).getString(KEY_CLOUD_CAR_NAME, "");
        if (name == null || name.isEmpty()) name = getCarName(ctx);
        return name == null ? "" : name;
    }

    public static void setCloudCarName(Context ctx, String name) {
        prefs(ctx).edit().putString(KEY_CLOUD_CAR_NAME, name == null ? "" : name.trim()).apply();
    }

    public static String getCloudBaseUrl(Context ctx) {
        String url = prefs(ctx).getString(KEY_CLOUD_BASE_URL, CLOUD_DEFAULT_BASE_URL);
        if (url == null || url.trim().isEmpty()) url = CLOUD_DEFAULT_BASE_URL;
        url = url.trim();
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        return url;
    }

    public static void setCloudBaseUrl(Context ctx, String url) {
        prefs(ctx).edit().putString(KEY_CLOUD_BASE_URL, url == null ? "" : url.trim()).apply();
    }

    public static String getCloudEmail(Context ctx) {
        return prefs(ctx).getString(KEY_CLOUD_EMAIL, "");
    }

    public static void setCloudEmail(Context ctx, String email) {
        prefs(ctx).edit().putString(KEY_CLOUD_EMAIL, email == null ? "" : email.trim()).apply();
    }

    public static long getCloudTokenExpiryMs(Context ctx) {
        return prefs(ctx).getLong(KEY_CLOUD_TOKEN_EXPIRY, 0);
    }

    public static void setCloudTokenExpiryMs(Context ctx, long ms) {
        prefs(ctx).edit().putLong(KEY_CLOUD_TOKEN_EXPIRY, ms).apply();
    }

    public static long getCloudLastSyncMs(Context ctx) {
        return prefs(ctx).getLong(KEY_CLOUD_LAST_SYNC, 0);
    }

    public static void setCloudLastSyncMs(Context ctx, long ms) {
        prefs(ctx).edit().putLong(KEY_CLOUD_LAST_SYNC, ms).apply();
    }

    public static String getCloudLastStatus(Context ctx) {
        return prefs(ctx).getString(KEY_CLOUD_LAST_STATUS, "");
    }

    public static void setCloudLastStatus(Context ctx, String status) {
        prefs(ctx).edit().putString(KEY_CLOUD_LAST_STATUS, status == null ? "" : status).apply();
    }

    public static String getCloudAccessToken(Context ctx) {
        return getSecureStorage(ctx).getCloudToken();
    }

    public static void saveCloudAccessToken(Context ctx, String token) {
        getSecureStorage(ctx).saveCloudToken(token);
    }

    public static String getCloudRefreshToken(Context ctx) {
        return getSecureStorage(ctx).getCloudRefreshToken();
    }

    public static void saveCloudRefreshToken(Context ctx, String token) {
        getSecureStorage(ctx).saveCloudRefreshToken(token);
    }

    public static void clearCloudTokens(Context ctx) {
        getSecureStorage(ctx).clearCloudTokens();
    }

    /** True when a stored cloud secret could not be decrypted (Keystore key lost). */
    public static boolean hadCloudDecryptFailure(Context ctx) {
        return getSecureStorage(ctx).hadDecryptFailure();
    }

    /** True when the car name was already bound on the cloud account. */
    public static boolean isCloudCarBound(Context ctx, String carName) {
        if (carName == null || carName.isEmpty()) return false;
        try {
            JSONArray arr = new JSONArray(prefs(ctx).getString(KEY_CLOUD_BOUND_CARS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                if (carName.equals(arr.optString(i))) return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    public static void setCloudCarBound(Context ctx, String carName) {
        if (carName == null || carName.isEmpty()) return;
        JSONArray arr = new JSONArray();
        try {
            arr = new JSONArray(prefs(ctx).getString(KEY_CLOUD_BOUND_CARS, "[]"));
        } catch (Exception ignored) {
        }
        for (int i = 0; i < arr.length(); i++) {
            if (carName.equals(arr.optString(i))) return;
        }
        arr.put(carName);
        prefs(ctx).edit().putString(KEY_CLOUD_BOUND_CARS, arr.toString()).apply();
    }

    // ---- Cloud settings files (project filesettings) ----

    public static boolean isCloudSettingsEnabled(Context ctx) {
        return prefs(ctx).getBoolean("cloud_settings_enabled", false);
    }

    public static void setCloudSettingsEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean("cloud_settings_enabled", enabled).apply();
    }

    public static boolean isCloudStoreSecret(Context ctx) {
        return prefs(ctx).getBoolean("cloud_store_secret", false);
    }

    public static void setCloudStoreSecret(Context ctx, boolean store) {
        prefs(ctx).edit().putBoolean("cloud_store_secret", store).apply();
    }

    /** Local modification time of one cloud settings file (ms since epoch; 0 = never changed). */
    public static long getCloudFileMtimeMs(Context ctx, String file) {
        return prefs(ctx).getLong("cloud_mtime_" + file, 0L);
    }

    public static void setCloudFileMtimeMs(Context ctx, String file, long ms) {
        prefs(ctx).edit().putLong("cloud_mtime_" + file, ms).apply();
    }

    /** Bumps the local mtime monotonically, so a device clock behind the server still counts as "newer". */
    public static void touchCloudFileMtimeMs(Context ctx, String file) {
        long prev = getCloudFileMtimeMs(ctx, file);
        setCloudFileMtimeMs(ctx, file, Math.max(System.currentTimeMillis(), prev + 1));
    }

    public static boolean isCloudSettingsJoined(Context ctx, String project) {
        return prefs(ctx).getBoolean("cloud_joined_" + project, false);
    }

    public static void setCloudSettingsJoined(Context ctx, String project, boolean joined) {
        prefs(ctx).edit().putBoolean("cloud_joined_" + project, joined).apply();
    }

    public static String getCloudMetaLabel(Context ctx) {
        String s = prefs(ctx).getString("cloud_meta_label", "");
        return s == null ? "" : s;
    }

    public static void setCloudMetaLabel(Context ctx, String label) {
        prefs(ctx).edit().putString("cloud_meta_label", label == null ? "" : label).apply();
    }

    public static String getVehicleProducer(Context ctx) {
        return prefs(ctx).getString(KEY_VEHICLE_PRODUCER, "BYD");
    }

    public static String getVehicleMake(Context ctx) {
        return prefs(ctx).getString(KEY_VEHICLE_MAKE, "");
    }

    public static String getVehicleYear(Context ctx) {
        return prefs(ctx).getString(KEY_VEHICLE_YEAR, "");
    }

    public static VehicleProfile getVehicleProfile(Context ctx) {
        String p = getVehicleProducer(ctx);
        VehicleProducer producer = "UNIVERSAL".equals(p) ? VehicleProducer.UNIVERSAL
                : "VOYAH".equals(p) ? VehicleProducer.VOYAH : VehicleProducer.BYD;
        return new VehicleProfile(producer, getVehicleMake(ctx), getVehicleYear(ctx));
    }

    public static void saveVehicleProfile(Context ctx, VehicleProducer producer, String make, String year) {
        prefs(ctx).edit()
                .putString(KEY_VEHICLE_PRODUCER, producer != null ? producer.name() : "BYD")
                .putString(KEY_VEHICLE_MAKE, make != null ? make : "")
                .putString(KEY_VEHICLE_YEAR, year != null ? year : "")
                .apply();
    }

    public static void saveVehicleProducer(Context ctx, VehicleProducer producer) {
        prefs(ctx).edit()
                .putString(KEY_VEHICLE_PRODUCER, producer != null ? producer.name() : "BYD")
                .apply();
    }

    private static final String KEY_FIRST_RUN_VERSION = "first_run_version";
    private static final String PREFS_FIRST_RUN = "app_first_run";

    public static String getFirstRunVersion(Context ctx) {
        return ctx.getSharedPreferences(PREFS_FIRST_RUN, Context.MODE_PRIVATE)
                .getString(KEY_FIRST_RUN_VERSION, "");
    }

    public static void setFirstRunVersion(Context ctx, String version) {
        ctx.getSharedPreferences(PREFS_FIRST_RUN, Context.MODE_PRIVATE)
                .edit().putString(KEY_FIRST_RUN_VERSION, version).apply();
    }

    /** When enabled, both sources are read each tick and compared in the log. */
    public static boolean isDebugCompareEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_DEBUG_COMPARE, false);
    }

    public static void saveDebugCompareEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_DEBUG_COMPARE, enabled).apply();
    }

    /** Opt-in anonymous probe report upload; off by default (spec Section 5). */
    public static boolean isProbeUploadEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_PROBE_UPLOAD, false);
    }

    public static void setProbeUploadEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_PROBE_UPLOAD, enabled).apply();
    }

    /** Wall-clock time of the last successful probe upload (0 = never). */
    public static long getProbeLastUploadMs(Context ctx) {
        return prefs(ctx).getLong(KEY_PROBE_LAST_UPLOAD_MS, 0L);
    }

    public static void setProbeLastUploadMs(Context ctx, long ms) {
        prefs(ctx).edit().putLong(KEY_PROBE_LAST_UPLOAD_MS, ms).apply();
    }

    /** OBD-II ELM327 channel (TCP/WiFi); off by default. */
    public static boolean isObdEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_OBD_ENABLED, false);
    }

    public static void setObdEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_OBD_ENABLED, enabled).apply();
    }

    public static String getObdHost(Context ctx) {
        String host = prefs(ctx).getString(KEY_OBD_HOST, "192.168.0.10");
        return host != null && !host.isEmpty() ? host : "192.168.0.10";
    }

    public static int getObdPort(Context ctx) {
        try {
            return Integer.parseInt(prefs(ctx).getString(KEY_OBD_PORT, "35000"));
        } catch (Exception e) {
            return 35000;
        }
    }

    /** OBD transport: "bt" (Bluetooth SPP, default) or "wifi" (TCP/ELM327). */
    public static String getObdMode(Context ctx) {
        String mode = prefs(ctx).getString(KEY_OBD_MODE, "bt");
        return "wifi".equals(mode) ? "wifi" : "bt";
    }

    public static void setObdMode(Context ctx, String mode) {
        prefs(ctx).edit().putString(KEY_OBD_MODE, "bt".equals(mode) ? "bt" : "wifi").apply();
    }

    public static String getObdBtAddress(Context ctx) {
        String addr = prefs(ctx).getString(KEY_OBD_BT_ADDR, "");
        return addr != null ? addr : "";
    }

    public static void setObdBtAddress(Context ctx, String addr) {
        prefs(ctx).edit().putString(KEY_OBD_BT_ADDR, addr).apply();
    }

    public static String getObdBtName(Context ctx) {
        String name = prefs(ctx).getString(KEY_OBD_BT_NAME, "");
        return name != null ? name : "";
    }

    public static void setObdBtName(Context ctx, String name) {
        prefs(ctx).edit().putString(KEY_OBD_BT_NAME, name).apply();
    }

    public static String autoGenerateCarName(Context ctx) {
        if (cachedAutoCarName != null) return cachedAutoCarName;
        String obdVin = com.car2hass.vehicle.ValueStore.main() == null ? null
                : com.car2hass.vehicle.ValueStore.main().get("vin");
        String vin = VinResolver.resolve(CANDataReader.sVin, obdVin);
        if ("---".equals(vin)) vin = "";

        String defaultName = "";
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"getprop", "persist.sys.byd.default_name"});
            // waitFor() may hang indefinitely if getprop blocks; cap the wait so
            // this method can never stall the UI thread (review #18). The timed
            // waitFor/destroyForcibly variants need API 26; on API 24-25 fall back
            // to the plain waitFor (still never touches the network).
            boolean done;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                done = p.waitFor(2, TimeUnit.SECONDS);
            } else {
                p.waitFor();
                done = true;
            }
            if (done) {
                BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()));
                defaultName = br.readLine();
                br.close();
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    p.destroyForcibly();
                } else {
                    p.destroy();
                }
                LogBuffer.d("AppConfig", "getprop persist.sys.byd.default_name timed out");
            }
        } catch (Exception e) {
            LogBuffer.d("AppConfig", "getprop persist.sys.byd.default_name failed: " + e.getMessage());
        }
        if (defaultName == null || defaultName.isEmpty()) {
            defaultName = android.os.Build.MODEL;
        }

        String safeName = defaultName.replaceAll("[^a-zA-Z0-9_-]", "_").replaceAll("_+", "_").replaceAll("^_|_$", "");
        String shortVin = vin.length() > 8 ? vin.substring(0, 8) : vin;
        String carName = safeName + (shortVin.isEmpty() ? "" : "_" + shortVin);
        if (carName.isEmpty()) carName = "byd_car";

        cachedAutoCarName = carName;
        return carName;
    }

    /**
     * Persist the ordered list of dashboard tiles. Each tile is encoded via
     * {@link DashboardTile#toJson()}.
     */
    public static void saveDashboardTiles(Context ctx, List<DashboardTile> tiles) {
        if (tiles == null || tiles.isEmpty()) {
            prefs(ctx).edit().remove(KEY_DASHBOARD_TILES).apply();
            return;
        }
        JSONArray arr = new JSONArray();
        for (DashboardTile tile : tiles) {
                try {
                    arr.put(tile.toJson());
                } catch (Exception e) {
                    LogBuffer.e("AppConfig", "saveDashboardTiles error: " + e.getMessage());
                }
            }
        prefs(ctx).edit().putString(KEY_DASHBOARD_TILES, arr.toString()).apply();
    }

    /**
     * Load the ordered list of dashboard tiles. Returns null when the user has
     * never configured the dashboard, so the caller can fall back to defaults.
     */
    public static List<DashboardTile> loadDashboardTiles(Context ctx) {
        String json = prefs(ctx).getString(KEY_DASHBOARD_TILES, null);
        if (json == null || json.isEmpty()) {
            return null;
        }
        List<DashboardTile> tiles = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                String typeStr = obj.optString("type", "sensor");
                String key = obj.optString("key", "");
                String value = obj.optString("value", null);
                String displayType = obj.optString("displayType", null);
                if (key.isEmpty()) continue;
                tiles.add(DashboardTileFactory.create(ctx, typeStr, key, value, displayType));
            }
        } catch (Exception e) {
            LogBuffer.e("AppConfig", "loadDashboardTiles error: " + e.getMessage());
            return null;
        }
        if (tiles.isEmpty()) return null;
        return tiles;
    }

    public static String getRulesJson(Context ctx) {
        return prefs(ctx).getString(KEY_RULES_JSON, null);
    }

    public static void saveRulesJson(Context ctx, String json) {
        prefs(ctx).edit().putString(KEY_RULES_JSON, json).apply();
    }

    public static String getSensorValueHistoryJson(Context ctx) {
        return prefs(ctx).getString(KEY_SENSOR_VALUE_HISTORY_JSON, null);
    }

    public static void saveSensorValueHistoryJson(Context ctx, String json) {
        prefs(ctx).edit().putString(KEY_SENSOR_VALUE_HISTORY_JSON, json).apply();
    }

    public static String getLastValuesJson(Context ctx) {
        return prefs(ctx).getString(KEY_LAST_VALUES_JSON, null);
    }

    public static void saveLastValuesJson(Context ctx, String json) {
        prefs(ctx).edit().putString(KEY_LAST_VALUES_JSON, json).apply();
    }

    public static void saveGeofences(Context ctx, List<GeofenceZone> zones) {
        org.json.JSONArray arr = new org.json.JSONArray();
        if (zones != null) {
            for (GeofenceZone z : zones) arr.put(z.toJson());
        }
        prefs(ctx).edit().putString(KEY_GEOFENCES, arr.toString()).apply();
    }

    public static List<GeofenceZone> loadGeofences(Context ctx) {
        String json = prefs(ctx).getString(KEY_GEOFENCES, "[]");
        List<GeofenceZone> zones = new ArrayList<>();
        try {
            org.json.JSONArray arr = new org.json.JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                zones.add(GeofenceZone.fromJson(arr.getJSONObject(i)));
            }
        } catch (Exception e) {
            LogBuffer.e("AppConfig", "loadGeofences error: " + e.getMessage());
        }
        return zones;
    }

    public static void saveRegistryMeta(Context ctx, int version, long lastCheck) {
        prefs(ctx).edit()
            .putInt(KEY_REGISTRY_VERSION, version)
            .putLong(KEY_REGISTRY_LAST_CHECK, lastCheck)
            .apply();
    }

    public static int getRegistryVersion(Context ctx) {
        return prefs(ctx).getInt(KEY_REGISTRY_VERSION, 0);
    }

    public static long getRegistryLastCheck(Context ctx) {
        return prefs(ctx).getLong(KEY_REGISTRY_LAST_CHECK, 0);
    }

    private static final String KEY_DENIED_PERMISSIONS = "denied_permissions";
    private static final String KEY_PRESET_VERSION = "preset_version";
    private static final String KEY_PRESET_LAST_CHECK = "preset_last_check";

    public static void savePresetMeta(Context ctx, int version, long lastCheck) {
        prefs(ctx).edit()
            .putInt(KEY_PRESET_VERSION, version)
            .putLong(KEY_PRESET_LAST_CHECK, lastCheck)
            .apply();
    }

    public static int getPresetVersion(Context ctx) {
        return prefs(ctx).getInt(KEY_PRESET_VERSION, 0);
    }

    public static long getPresetLastCheck(Context ctx) {
        return prefs(ctx).getLong(KEY_PRESET_LAST_CHECK, 0);
    }

    public static Set<String> getDeniedPermissions(Context ctx) {
        return prefs(ctx).getStringSet(KEY_DENIED_PERMISSIONS, new HashSet<>());
    }

    /** Clears the denied cache so the permissions can be requested again. */
    public static void clearDeniedPermissions(Context ctx) {
        prefs(ctx).edit().remove(KEY_DENIED_PERMISSIONS).apply();
    }

    public static void addDeniedPermission(Context ctx, String permission) {
        Set<String> denied = new HashSet<>(getDeniedPermissions(ctx));
        denied.add(permission);
        prefs(ctx).edit().putStringSet(KEY_DENIED_PERMISSIONS, denied).apply();
    }

    /**
     * Remember parameter values entered for a preset (per command id), e.g.
     * window percentages or AC temperature/fan. {@code null}/empty map removes
     * the preset entry. Stored as one JSON object for all presets.
     */
    public static void savePresetParamValues(Context ctx, String presetId, java.util.Map<String, String> values) {
        java.util.Map<String, java.util.Map<String, String>> all =
                PresetParamValues.fromJson(prefs(ctx).getString(KEY_PRESET_PARAM_VALUES, null));
        if (values == null || values.isEmpty()) {
            all.remove(presetId);
        } else {
            all.put(presetId, new java.util.LinkedHashMap<>(values));
        }
        prefs(ctx).edit().putString(KEY_PRESET_PARAM_VALUES, PresetParamValues.toJson(all)).apply();
    }

    /**
     * Load remembered parameter values for a preset (command id → value).
     * Empty map when nothing was saved.
     */
    public static java.util.Map<String, String> getPresetParamValues(Context ctx, String presetId) {
        java.util.Map<String, java.util.Map<String, String>> all =
                PresetParamValues.fromJson(prefs(ctx).getString(KEY_PRESET_PARAM_VALUES, null));
        java.util.Map<String, String> map = all.get(presetId);
        return map != null ? map : java.util.Collections.emptyMap();
    }

    // ---- Probe engine state (Phase 2) ----

    public static void saveProbeResult(Context ctx, String selectedProfile,
            List<String> activeChannels, String reportPath) {
        SharedPreferences.Editor ed = prefs(ctx).edit();
        if (selectedProfile != null) ed.putString(KEY_PROBE_SELECTED_PROFILE, selectedProfile);
        if (activeChannels != null) {
            ed.putString(KEY_PROBE_ACTIVE_CHANNELS, new org.json.JSONArray(activeChannels).toString());
        }
        if (reportPath != null) ed.putString(KEY_PROBE_REPORT_PATH, reportPath);
        ed.putLong(KEY_PROBE_LAST_FULL_SCAN, System.currentTimeMillis());
        ed.apply();
    }

    public static String getSelectedProfile(Context ctx) {
        return prefs(ctx).getString(KEY_PROBE_SELECTED_PROFILE, null);
    }

    public static List<String> getActiveChannels(Context ctx) {
        String s = prefs(ctx).getString(KEY_PROBE_ACTIVE_CHANNELS, null);
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        try {
            org.json.JSONArray a = new org.json.JSONArray(s);
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception e) {
            // ignore malformed
        }
        return out;
    }

    public static boolean isUserOverridden(Context ctx) {
        return prefs(ctx).getBoolean(KEY_PROBE_USER_OVERRIDDEN, false);
    }

    public static void setUserOverridden(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean(KEY_PROBE_USER_OVERRIDDEN, v).apply();
    }

    /** Sources the user explicitly added in the settings tab (system is always present). */
    public static List<String> getAddedSources(Context ctx) {
        String s = prefs(ctx).getString(KEY_SOURCES_ADDED, null);
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        try {
            org.json.JSONArray a = new org.json.JSONArray(s);
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception e) {
            // ignore malformed
        }
        return out;
    }

    public static void setAddedSources(Context ctx, List<String> sources) {
        if (sources == null) {
            prefs(ctx).edit().remove(KEY_SOURCES_ADDED).apply();
            return;
        }
        prefs(ctx).edit().putString(KEY_SOURCES_ADDED, new org.json.JSONArray(sources).toString()).apply();
    }

    public static boolean isResearchDone(Context ctx) {
        return prefs(ctx).getBoolean(KEY_RESEARCH_DONE, false);
    }

    public static void setResearchDone(Context ctx, boolean done) {
        prefs(ctx).edit().putBoolean(KEY_RESEARCH_DONE, done).apply();
    }

    /** Last known on/off state of a toggle preset ("on"/"off"/"" — unknown). */
    public static String getPresetFlag(Context ctx, String presetId) {
        if (presetId == null) return "";
        String s = prefs(ctx).getString(KEY_PRESET_FLAGS, null);
        if (s == null) return "";
        try {
            return new org.json.JSONObject(s).optString(presetId, "");
        } catch (Exception e) {
            return "";
        }
    }

    public static void setPresetFlag(Context ctx, String presetId, String state) {
        if (presetId == null || state == null || state.isEmpty()) return;
        if (state.equals(getPresetFlag(ctx, presetId))) return;
        try {
            String s = prefs(ctx).getString(KEY_PRESET_FLAGS, null);
            org.json.JSONObject o = s == null ? new org.json.JSONObject() : new org.json.JSONObject(s);
            o.put(presetId, state);
            prefs(ctx).edit().putString(KEY_PRESET_FLAGS, o.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static int getRunsCount(Context ctx) {
        return prefs(ctx).getInt(KEY_PROBE_RUNS_COUNT, 0);
    }

    public static int incRunsCount(Context ctx) {
        int n = getRunsCount(ctx) + 1;
        prefs(ctx).edit().putInt(KEY_PROBE_RUNS_COUNT, n).apply();
        return n;
    }

    public static long getLastFullScanMs(Context ctx) {
        return prefs(ctx).getLong(KEY_PROBE_LAST_FULL_SCAN, 0);
    }

    public static String getProbeReportPath(Context ctx) {
        return prefs(ctx).getString(KEY_PROBE_REPORT_PATH, null);
    }

    /** Light-check update: refresh only the active channel list, keep profile + report. */
    public static void updateActiveChannels(Context ctx, List<String> activeChannels) {
        if (activeChannels == null) return;
        prefs(ctx).edit()
                .putString(KEY_PROBE_ACTIVE_CHANNELS, new org.json.JSONArray(activeChannels).toString())
                .apply();
    }

    private static final String KEY_PROBE_CHANNEL_AVAIL = "probe_channel_avail";

    private static final String KEY_INTEGRATION_API_VERSION = "integration_api_version";

    private static final String KEY_PROBE_RAW = "probe_raw_enabled";

    /** Opt-in verbose raw probe diagnostics (default off). */
    public static boolean isProbeRawEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_PROBE_RAW, false);
    }

    public static void setProbeRawEnabled(Context ctx, boolean enabled) {
        prefs(ctx).edit().putBoolean(KEY_PROBE_RAW, enabled).apply();
    }

    /** Last api_version reported by the HA integration (0 = unknown). */
    public static int getIntegrationApiVersion(Context ctx) {
        return prefs(ctx).getInt(KEY_INTEGRATION_API_VERSION, 0);
    }

    public static void setIntegrationApiVersion(Context ctx, int version) {
        prefs(ctx).edit().putInt(KEY_INTEGRATION_API_VERSION, version).apply();
    }

    /** Merges the per-channel liveness from the latest probe into prefs. */
    public static void saveChannelAvailability(Context ctx, java.util.Map<String, Boolean> availability) {
        if (availability == null || availability.isEmpty()) return;
        try {
            String s = prefs(ctx).getString(KEY_PROBE_CHANNEL_AVAIL, null);
            org.json.JSONObject o = s == null ? new org.json.JSONObject() : new org.json.JSONObject(s);
            for (java.util.Map.Entry<String, Boolean> e : availability.entrySet()) {
                if (e.getKey() != null) o.put(e.getKey(), Boolean.TRUE.equals(e.getValue()));
            }
            prefs(ctx).edit().putString(KEY_PROBE_CHANNEL_AVAIL, o.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /** Last known per-channel liveness; empty when never probed (fail-open). */
    public static java.util.Map<String, Boolean> getChannelAvailability(Context ctx) {
        java.util.Map<String, Boolean> out = new java.util.LinkedHashMap<>();
        String s = prefs(ctx).getString(KEY_PROBE_CHANNEL_AVAIL, null);
        if (s == null) return out;
        try {
            org.json.JSONObject o = new org.json.JSONObject(s);
            java.util.Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                out.put(k, o.optBoolean(k, false));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static final String KEY_APP_INSTANCE_ID = "app_instance_id";

    /** Stable anonymous per-install UUID sent to the site for user counting. */
    public static synchronized String getAppInstanceId(Context ctx) {
        String id = prefs(ctx).getString(KEY_APP_INSTANCE_ID, "");
        if (id == null || id.isEmpty()) {
            id = java.util.UUID.randomUUID().toString();
            prefs(ctx).edit().putString(KEY_APP_INSTANCE_ID, id).apply();
        }
        return id;
    }

    private static final String KEY_LAST_ATTEMPT_TS = "last_attempt_ts";
    private static final String KEY_LAST_ATTEMPT_RESULT = "last_attempt_result";

    public static long getLastAttemptTs(Context ctx) {
        return prefs(ctx).getLong(KEY_LAST_ATTEMPT_TS, 0);
    }

    public static void setLastAttemptTs(Context ctx, long v) {
        prefs(ctx).edit().putLong(KEY_LAST_ATTEMPT_TS, v).apply();
    }

    public static String getLastAttemptResult(Context ctx) {
        return prefs(ctx).getString(KEY_LAST_ATTEMPT_RESULT, "");
    }

    public static void setLastAttemptResult(Context ctx, String v) {
        prefs(ctx).edit().putString(KEY_LAST_ATTEMPT_RESULT, v == null ? "" : v).apply();
    }

    private static final String KEY_OBD_STATUS = "obd_status";
    private static final String KEY_OBD_LAST_ERROR = "obd_last_error";
    private static final String KEY_OBD_PROTOCOL = "obd_protocol";
    private static final String KEY_OBD_SUPPORTED_PIDS = "obd_supported_pids";
    private static final String KEY_OBD_RAW_SAMPLE = "obd_raw_sample";
    private static final String KEY_OBD_DTC = "obd_dtc";

    /** OBD adapter link state: "connected", "connecting", "disconnected" or "". */
    public static String getObdStatus(Context ctx) {
        return prefs(ctx).getString(KEY_OBD_STATUS, "");
    }

    public static void setObdStatus(Context ctx, String v) {
        prefs(ctx).edit().putString(KEY_OBD_STATUS, v == null ? "" : v).apply();
    }

    public static String getObdLastError(Context ctx) {
        return prefs(ctx).getString(KEY_OBD_LAST_ERROR, "");
    }

    public static void setObdLastError(Context ctx, String v) {
        prefs(ctx).edit().putString(KEY_OBD_LAST_ERROR, v == null ? "" : v).apply();
    }

    private static final String KEY_OBD_PHASE = "obd_phase";
    private static final String KEY_OBD_ERROR_COUNT = "obd_error_count";
    private static final String KEY_OBD_BACKOFF_MS = "obd_backoff_ms";

    /** Last OBD worker phase ("open"/"warmUp"/"read"/"done"). */
    public static String getObdPhase(Context ctx) {
        return prefs(ctx).getString(KEY_OBD_PHASE, "");
    }

    public static void setObdPhase(Context ctx, String v) {
        prefs(ctx).edit().putString(KEY_OBD_PHASE, v == null ? "" : v).apply();
    }

    /** Cumulative OBD worker error count. */
    public static int getObdErrorCount(Context ctx) {
        return prefs(ctx).getInt(KEY_OBD_ERROR_COUNT, 0);
    }

    public static void setObdErrorCount(Context ctx, int v) {
        prefs(ctx).edit().putInt(KEY_OBD_ERROR_COUNT, v).apply();
    }

    /** Current OBD retry backoff in ms (base cadence when healthy). */
    public static long getObdBackoffMs(Context ctx) {
        return prefs(ctx).getLong(KEY_OBD_BACKOFF_MS, 0L);
    }

    public static void setObdBackoffMs(Context ctx, long v) {
        prefs(ctx).edit().putLong(KEY_OBD_BACKOFF_MS, v).apply();
    }

    /** Detected ELM327 protocol (ATDP output), "" when not analyzed yet. */
    public static String getObdProtocol(Context ctx) {
        return prefs(ctx).getString(KEY_OBD_PROTOCOL, "");
    }

    public static void setObdProtocol(Context ctx, String v) {
        prefs(ctx).edit().putString(KEY_OBD_PROTOCOL, v == null ? "" : v).apply();
    }

    /** JSON array of supported mode-01 PIDs; "" = unknown (read all). */
    public static String getObdSupportedPids(Context ctx) {
        return prefs(ctx).getString(KEY_OBD_SUPPORTED_PIDS, "");
    }

    public static void setObdSupportedPids(Context ctx, String json) {
        prefs(ctx).edit().putString(KEY_OBD_SUPPORTED_PIDS, json == null ? "" : json).apply();
    }

    public static String getObdDtc(Context ctx) {
        return prefs(ctx).getString(KEY_OBD_DTC, "");
    }

    public static void setObdDtc(Context ctx, String v) {
        prefs(ctx).edit().putString(KEY_OBD_DTC, v == null ? "" : v).apply();
    }

    public static String getObdRawSample(Context ctx) {
        return prefs(ctx).getString(KEY_OBD_RAW_SAMPLE, "");
    }

    public static void setObdRawSample(Context ctx, String v) {
        prefs(ctx).edit().putString(KEY_OBD_RAW_SAMPLE, v == null ? "" : v).apply();
    }

    private static final String KEY_SEND_HISTORY = "send_history";
    private static final String KEY_LAST_SEND_TS = "last_send_ts";
    private static final String KEY_LAST_SEND_BYTES = "last_send_bytes";
    private static final String KEY_LAST_SEND_COUNT = "last_send_count";

    public static String getSendHistory(Context ctx) {
        return prefs(ctx).getString(KEY_SEND_HISTORY, "");
    }

    public static void setSendHistory(Context ctx, String json) {
        prefs(ctx).edit().putString(KEY_SEND_HISTORY, json).apply();
    }

    public static long getLastSendTs(Context ctx) {
        return prefs(ctx).getLong(KEY_LAST_SEND_TS, 0);
    }

    public static void setLastSendTs(Context ctx, long v) {
        prefs(ctx).edit().putLong(KEY_LAST_SEND_TS, v).apply();
    }

    public static long getLastSendBytes(Context ctx) {
        return prefs(ctx).getLong(KEY_LAST_SEND_BYTES, 0);
    }

    public static void setLastSendBytes(Context ctx, long v) {
        prefs(ctx).edit().putLong(KEY_LAST_SEND_BYTES, v).apply();
    }

    public static int getLastSendCount(Context ctx) {
        return prefs(ctx).getInt(KEY_LAST_SEND_COUNT, 0);
    }

    public static void setLastSendCount(Context ctx, int v) {
        prefs(ctx).edit().putInt(KEY_LAST_SEND_COUNT, v).apply();
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }
}
