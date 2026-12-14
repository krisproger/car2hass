package com.car2hass.vehicle;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/** Local draft/report storage for the Voyah audit (internal app storage). */
public final class VoyahAuditStore {

    private VoyahAuditStore() {}

    public static File draftFile(Context ctx) {
        return new File(ctx.getFilesDir(), "voyah_audit_draft.json");
    }

    public static File reportFile(Context ctx) {
        return new File(ctx.getFilesDir(), "voyah_audit_report.json");
    }

    public static JSONObject loadDraft(Context ctx) {
        return read(draftFile(ctx));
    }

    public static boolean saveDraft(Context ctx, JSONObject draft) {
        return write(draftFile(ctx), draft);
    }

    public static boolean writeReport(Context ctx, JSONObject report) {
        return write(reportFile(ctx), report);
    }

    public static boolean clearDraft(Context ctx) {
        return !draftFile(ctx).exists() || draftFile(ctx).delete();
    }

    private static JSONObject read(File file) {
        if (!file.isFile()) return null;
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int read = in.read(data);
            if (read <= 0) return null;
            return new JSONObject(new String(data, 0, read, StandardCharsets.UTF_8));
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean write(File file, JSONObject value) {
        if (value == null) return false;
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(ReportPrivacyFilter.sanitize(value).toString(2)
                    .getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
