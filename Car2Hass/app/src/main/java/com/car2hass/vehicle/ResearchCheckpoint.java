package com.car2hass.vehicle;

import org.json.JSONObject;

import java.io.File;
import java.io.FileWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Crash-safe partial research report stored between channels/sensor batches. */
public final class ResearchCheckpoint {
    public static final String NAME = "research_partial.json";

    private ResearchCheckpoint() {}

    public interface Listener {
        void onProgress(JSONObject report, int done, int total);
    }

    public static File file(File dir) {
        return new File(dir, NAME);
    }

    public static boolean write(File dir, JSONObject report, String status, int done, int total) {
        if (dir == null || report == null) return false;
        try {
            JSONObject copy = new JSONObject(report.toString());
            copy.put("status", status);
            copy.put("done", done);
            copy.put("total", total);
            copy.put("updated_at", System.currentTimeMillis());
            dir.mkdirs();
            try (FileWriter w = new FileWriter(file(dir))) {
                w.write(copy.toString(2));
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static JSONObject read(File dir) {
        if (dir == null) return null;
        try {
            File f = file(dir);
            if (!f.isFile()) return null;
            return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean markStatus(File dir, String status) {
        JSONObject saved = read(dir);
        if (saved == null) return false;
        try {
            saved.put("status", status);
            saved.put("updated_at", System.currentTimeMillis());
            try (FileWriter w = new FileWriter(file(dir))) {
                w.write(saved.toString(2));
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isUnfinished(JSONObject report) {
        if (report == null) return false;
        String s = report.optString("status", "");
        return "running".equals(s) || "incomplete".equals(s);
    }

    public static void clear(File dir) {
        if (dir != null) file(dir).delete();
    }
}
