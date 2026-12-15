package com.car2hass;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Collects the app log + a filtered logcat snapshot and writes it to Downloads.
 * Used both by the manual "Send log" button and by the automatic boot dump.
 */
public class LogExportHelper {

    private static final String LOG_FILE_PREFIX = "Car2Hass_log_";
    private static final String LOG_FILE_SUFFIX = ".txt";
    private static final SimpleDateFormat FILE_DATE = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US);

    private static String logFileName() {
        return LOG_FILE_PREFIX + FILE_DATE.format(new Date()) + LOG_FILE_SUFFIX;
    }

    public static byte[] buildLogBytes(Context context) {
        StringBuilder fullLog = new StringBuilder();

        fullLog.append(buildPreamble(context));
        fullLog.append("\n");

        // In-memory buffer and persistent file log overlap (same events
        // replayed into both sections). Dedup by full line text (timestamp
        // included): a repeated timestamp line is the same event seen again.
        // Legitimate repeats carry different timestamps and survive.
        java.util.List<String> memoryLines = LogDedup.dedupeLines(LogBuffer.getText());
        fullLog.append("--- In-memory App Log ---\n");
        appendLines(fullLog, memoryLines);
        fullLog.append("\n");

        fullLog.append("--- Persistent File Log ---\n");
        appendLines(fullLog, LogDedup.dedupeLines(LogBuffer.getFileLogText(), memoryLines));
        fullLog.append("\n");

        appendCrashLogs(context, fullLog);

        fullLog.append("--- Logcat (Car2Hass) ---\n");
        try {
            Process p = Runtime.getRuntime().exec(
                    new String[]{"logcat", "-d", "-t", "500", "-s",
                            "Car2Hass", "CANReader", "Main", "TelemetryService",
                            "BootReceiver", "BootActivity", "HassSettings", "HassClient",
                            "CloudSyncClient", "RuleEngine", "ResearchEnv",
                            "ActivityManager", "ActivityTaskManager", "WindowManager",
                            "AndroidRuntime", "LowMemoryKiller", "libc"});
            BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()));
            // Bound the read: logcat can block without EOF on some ROMs, which
            // would hang the log send forever (the toast never appears).
            int lines = 0;
            long deadline = System.currentTimeMillis() + 3000;
            String line;
            while (lines < 500 && System.currentTimeMillis() < deadline
                    && (line = br.readLine()) != null) {
                fullLog.append(line).append('\n');
                lines++;
            }
            br.close();
            try { p.destroy(); } catch (Exception ignored) {}
        } catch (Exception e) {
            fullLog.append("(logcat error: ").append(e.getMessage()).append(")\n");
        }

        return fullLog.toString().getBytes();
    }

    /**
     * Collect the log bytes like {@link #buildLogBytes(Context)} and, when a
     * vehicle research report path is given, append its contents.
     */
    public static byte[] buildLogBytes(Context context, String researchPath) {
        byte[] base = buildLogBytes(context);
        if (researchPath == null) return base;
        File f = new File(researchPath);
        if (!f.isFile()) return base;
        // Append bytes directly instead of round-tripping the whole log through a
        // String (which doubled the memory footprint of a multi-MB log).
        try (FileInputStream in = new FileInputStream(f);
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(base.length + 65536)) {
            out.write(base);
            out.write("\n--- Research Report ---\n".getBytes(StandardCharsets.UTF_8));
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        } catch (Exception e) {
            LogBuffer.w("LogExportHelper", "research attach fail: " + e.getMessage());
            return base;
        }
    }

    private static void appendLines(StringBuilder sb, java.util.List<String> lines) {
        for (String line : lines) {
            sb.append(line).append('\n');
        }
    }

    /**
     * Append any crash logs written by {@link CrashLogger} (timestamped files and
     * the private fallback). A "вылет" that never reaches LogBuffer still leaves a
     * crash file on disk — it must be part of the exported log for diagnosis.
     */
    private static void appendCrashLogs(Context context, StringBuilder sb) {
        if (context == null) return;
        try {
            File dir = context.getFilesDir();
            File[] files = dir == null ? null : dir.listFiles((d, name) ->
                    name.startsWith("Car2Hass_crash_") || name.equals("crash_log.txt"));
            if (files == null || files.length == 0) return;
            sb.append("--- Crash Logs ---\n");
            for (File f : files) {
                if (!f.isFile()) continue;
                sb.append("### ").append(f.getName()).append('\n');
                try (FileInputStream in = new FileInputStream(f)) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
                } catch (Exception ignored) {}
                sb.append('\n');
            }
            sb.append("\n");
        } catch (Exception e) {
            LogBuffer.w("LogExportHelper", "crash attach fail: " + e.getMessage());
        }
    }

    /** Header + one-glance diagnostics prepended to every uploaded/exported log. */
    public static String buildPreamble(Context context) {
        return LogPreamble.header(AppInfo.getVersionString(context), getDeviceInfo(),
                new Date().toString()) + buildDiagnostics(context);
    }

    /** One-glance channel/link state at send time (OBD, protocol, DiPlus…). */
    private static String buildDiagnostics(Context context) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        lines.add("Profile: " + AppConfig.getSelectedProfile(context));
        lines.add("Active channels: " + AppConfig.getActiveChannels(context));
        String vin = com.car2hass.CANDataReader.sVin;
        lines.add("VVIN: " + VinResolver.forServer(vin));
        String fw = com.car2hass.CANDataReader.sFirmware;
        lines.add("Firmware: " + (fw != null ? fw : ""));
        lines.add("OBD: enabled=" + AppConfig.isObdEnabled(context)
                + " mode=" + AppConfig.getObdMode(context)
                + " status=" + AppConfig.getObdStatus(context)
                + " phase=" + AppConfig.getObdPhase(context)
                + " protocol=" + AppConfig.getObdProtocol(context)
                + " supported_pids=" + countPids(AppConfig.getObdSupportedPids(context))
                + " error_count=" + AppConfig.getObdErrorCount(context)
                + " backoff_ms=" + AppConfig.getObdBackoffMs(context)
                + " last_error=" + AppConfig.getObdLastError(context));
        String dtc = AppConfig.getObdDtc(context);
        if (dtc != null && !dtc.isEmpty()) lines.add("OBD DTC: " + dtc);
        lines.add("OBD device: " + AppConfig.getObdBtName(context)
                + " (" + AppConfig.getObdBtAddress(context) + ")");
        lines.add("RuleEngine: " + ruleCount(context) + " rule(s) loaded");
        try {
            for (com.car2hass.rules.Rule r : com.car2hass.rules.RuleRegistry.load(context)) {
                lines.add("Rule: " + com.car2hass.rules.RuleDescribe.config(r));
            }
        } catch (Exception ignored) {
        }
        return LogPreamble.diagnosticsBlock(lines.toArray(new String[0]));
    }

    private static int ruleCount(Context context) {
        try {
            return com.car2hass.rules.RuleRegistry.load(context).size();
        } catch (Exception e) {
            return -1;
        }
    }

    private static int countPids(String json) {
        if (json == null || json.isEmpty()) return 0;
        try {
            return new org.json.JSONArray(json).length();
        } catch (Exception e) {
            return 0;
        }
    }

    /**
     * Save log bytes to Downloads. Returns the URI if saved via MediaStore, or a file URI if
     * saved directly. Returns null if all attempts failed.
     */
    public static Uri saveLogToDownloads(Context context, byte[] data) {
        return saveLogToDownloads(context, data, logFileName());
    }

    /**
     * Save log bytes to Downloads with a custom file name.
     */
    public static Uri saveLogToDownloads(Context context, byte[] data, String fileName) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Uri uri = saveViaMediaStore(context, data, fileName);
            if (uri != null) return uri;
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            File file = saveViaDirectFile(data, fileName);
            if (file != null) return Uri.fromFile(file);
        }

        LogBuffer.w("LogExportHelper", "All file saves failed");
        return null;
    }

    private static Uri saveViaMediaStore(Context context, byte[] data, String fileName) {
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            cv.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
            cv.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri uri = context.getContentResolver().insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) return null;
            try (OutputStream os = context.getContentResolver().openOutputStream(uri)) {
                if (os != null) {
                    os.write(data);
                    os.flush();
                }
            }
            cv.clear();
            cv.put(MediaStore.Downloads.IS_PENDING, 0);
            context.getContentResolver().update(uri, cv, null, null);
            LogBuffer.i("LogExportHelper", "Log saved via MediaStore: " + uri);
            return uri;
        } catch (Exception e) {
            LogBuffer.w("LogExportHelper", "MediaStore fail: " + e.getMessage());
            return null;
        }
    }

    private static File saveViaDirectFile(byte[] data, String fileName) {
        try {
            File dir = new File("/storage/emulated/0/Download/");
            if (!dir.exists()) dir = new File("/sdcard/Download/");
            if (!dir.exists()) {
                File pub = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                dir = pub != null ? pub : dir;
            }
            if (!dir.exists()) dir.mkdirs();
            if (dir.exists()) {
                File logFile = new File(dir, fileName);
                try (FileOutputStream fos = new FileOutputStream(logFile)) {
                    fos.write(data);
                }
                LogBuffer.i("LogExportHelper", "Log saved: " + logFile.getAbsolutePath());
                return logFile;
            }
        } catch (Exception e) {
            LogBuffer.w("LogExportHelper", "Direct write fail: " + e.getMessage());
        }
        return null;
    }

    private static String getDeviceInfo() {
        StringBuilder sb = new StringBuilder();
        sb.append("Brand=").append(android.os.Build.BRAND);
        sb.append(", Model=").append(android.os.Build.MODEL);
        sb.append(", Android=").append(android.os.Build.VERSION.RELEASE);
        sb.append(", SDK=").append(android.os.Build.VERSION.SDK_INT);
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"getprop", "ro.build.display.id"});
            BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line = br.readLine();
            br.close();
            if (line != null && !line.isEmpty()) sb.append(", Build=").append(line);
        } catch (Exception ignored) {}
        return sb.toString();
    }
}
