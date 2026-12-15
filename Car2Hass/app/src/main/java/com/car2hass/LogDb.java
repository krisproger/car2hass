package com.car2hass;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * SQLite implementation of {@link LogRecordStore}. Tables:
 * {@code log_records(id, ts, level, tag, msg, sent, upload_id, source)} indexed
 * on {@code (sent, ts)}, and {@code crash_records(id, ts, stacktrace,
 * log_snapshot, sent, upload_id)}.
 */
public final class LogDb extends SQLiteOpenHelper implements LogRecordStore {

    private static final String DB_NAME = "car2hass_logs.db";
    private static final int DB_VERSION = 2;

    private static final String T_LOG = "log_records";
    private static final String T_CRASH = "crash_records";
    private final String appVersion;

    public LogDb(Context ctx) {
        super(ctx, DB_NAME, null, DB_VERSION);
        this.appVersion = AppInfo.getVersionName(ctx);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + T_LOG + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "ts INTEGER NOT NULL,"
                + "level TEXT,"
                + "tag TEXT,"
                + "msg TEXT,"
                + "sent INTEGER DEFAULT 0,"
                + "upload_id TEXT,"
                + "source TEXT,"
                + "version TEXT)");
        db.execSQL("CREATE INDEX idx_log_sent_ts ON " + T_LOG + " (sent, ts)");
        db.execSQL("CREATE TABLE " + T_CRASH + " ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "ts INTEGER NOT NULL,"
                + "stacktrace TEXT,"
                + "log_snapshot TEXT,"
                + "sent INTEGER DEFAULT 0,"
                + "upload_id TEXT,"
                + "version TEXT)");
        db.execSQL("CREATE INDEX idx_crash_sent_ts ON " + T_CRASH + " (sent, ts)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Never drop user logs on upgrade. v2 adds the app-version column used
        // by retention (keep current + previous, delete older).
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE " + T_LOG + " ADD COLUMN version TEXT");
            db.execSQL("ALTER TABLE " + T_CRASH + " ADD COLUMN version TEXT");
        }
    }

    @Override
    public long insertLog(long ts, String level, String tag, String msg, String source) {
        ContentValues cv = new ContentValues();
        cv.put("ts", ts);
        cv.put("level", level);
        cv.put("tag", tag);
        cv.put("msg", LogLimits.truncate(msg, LogLimits.MAX_MESSAGE_CHARS));
        cv.put("sent", LogFlags.UNSENT);
        cv.put("source", source);
        cv.put("version", appVersion);
        return getWritableDatabase().insert(T_LOG, null, cv);
    }

    @Override
    public long insertCrash(long ts, String stacktrace, String logSnapshot) {
        ContentValues cv = new ContentValues();
        cv.put("ts", ts);
        cv.put("stacktrace", LogLimits.truncate(stacktrace, LogLimits.MAX_CRASH_CHARS));
        cv.put("log_snapshot", LogLimits.truncate(logSnapshot, LogLimits.MAX_CRASH_CHARS));
        cv.put("sent", LogFlags.UNSENT);
        cv.put("version", appVersion);
        return getWritableDatabase().insert(T_CRASH, null, cv);
    }

    @Override
    public List<LogRecord> unsentLogs(int limit) {
        List<LogRecord> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        // Do not put all message bodies in one CursorWindow: read metadata
        // first, then each body via substr() so an oversized legacy row cannot
        // fail the whole upload with "Row too big to fit into CursorWindow".
        List<long[]> meta = new ArrayList<>();
        List<String[]> text = new ArrayList<>();
        try (Cursor c = db.rawQuery(
                "SELECT id, ts, level, tag, source FROM " + T_LOG
                        + " WHERE sent=? ORDER BY ts ASC LIMIT ?",
                new String[]{String.valueOf(LogFlags.UNSENT), String.valueOf(limit)})) {
            while (c.moveToNext()) {
                meta.add(new long[]{c.getLong(0), c.getLong(1)});
                text.add(new String[]{c.getString(2), c.getString(3), c.getString(4)});
            }
        }
        for (int i = 0; i < meta.size(); i++) {
            long id = meta.get(i)[0];
            String msg = "";
            try (Cursor c = db.rawQuery("SELECT substr(msg,1,?) FROM " + T_LOG + " WHERE id=?",
                    new String[]{String.valueOf(LogLimits.MAX_MESSAGE_CHARS), String.valueOf(id)})) {
                if (c.moveToFirst()) msg = c.getString(0);
            }
            String[] t = text.get(i);
            out.add(new LogRecord(id, meta.get(i)[1], t[0], t[1], msg, t[2]));
        }
        return out;
    }

    @Override
    public List<CrashRecord> unsentCrashes(int limit) {
        List<CrashRecord> out = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();
        List<long[]> ids = new ArrayList<>();
        try (Cursor c = db.rawQuery(
                "SELECT id, ts FROM " + T_CRASH + " WHERE sent=? ORDER BY ts ASC LIMIT ?",
                new String[]{String.valueOf(LogFlags.UNSENT), String.valueOf(limit)})) {
            while (c.moveToNext()) ids.add(new long[]{c.getLong(0), c.getLong(1)});
        }
        for (long[] m : ids) {
            String stack = "", snapshot = "";
            try (Cursor c = db.rawQuery(
                    "SELECT substr(stacktrace,1,?), substr(log_snapshot,1,?) FROM "
                            + T_CRASH + " WHERE id=?",
                    new String[]{String.valueOf(LogLimits.MAX_CRASH_CHARS),
                            String.valueOf(LogLimits.MAX_CRASH_CHARS),
                            String.valueOf(m[0])})) {
                if (c.moveToFirst()) { stack = c.getString(0); snapshot = c.getString(1); }
            }
            out.add(new CrashRecord(m[0], m[1], stack, snapshot));
        }
        return out;
    }

    @Override
    public void markSendingLogs(List<Long> ids, String uploadId) {
        setFlag(T_LOG, ids, LogFlags.SENDING, uploadId);
    }

    @Override
    public void markSendingCrashes(List<Long> ids, String uploadId) {
        setFlag(T_CRASH, ids, LogFlags.SENDING, uploadId);
    }

    @Override
    public void markSentLogs(List<Long> ids) {
        deleteRows(T_LOG, ids);
    }

    @Override
    public void markSentCrashes(List<Long> ids) {
        deleteRows(T_CRASH, ids);
    }

    @Override
    public void resetLogs(List<Long> ids) {
        setFlag(T_LOG, ids, LogFlags.UNSENT, null);
    }

    @Override
    public void resetCrashes(List<Long> ids) {
        setFlag(T_CRASH, ids, LogFlags.UNSENT, null);
    }

    @Override
    public void resetSending() {
        SQLiteDatabase db = getWritableDatabase();
        android.content.ContentValues cv = new android.content.ContentValues();
        cv.put("sent", LogFlags.UNSENT);
        cv.putNull("upload_id");
        db.update(T_LOG, cv, "sent=?", new String[]{String.valueOf(LogFlags.SENDING)});
        db.update(T_CRASH, cv, "sent=?", new String[]{String.valueOf(LogFlags.SENDING)});
    }

    @Override
    public int deleteLogsBefore(long ts) {
        return getWritableDatabase().delete(T_LOG, "ts<?", new String[]{String.valueOf(ts)});
    }

    @Override
    public int deleteCrashesBefore(long ts) {
        return getWritableDatabase().delete(T_CRASH, "ts<?", new String[]{String.valueOf(ts)});
    }

    @Override
    public void assignVersionToNull(String version) {
        SQLiteDatabase db = getWritableDatabase();
        android.content.ContentValues cv = new android.content.ContentValues();
        cv.put("version", version);
        db.update(T_LOG, cv, "version IS NULL OR version=''", null);
        db.update(T_CRASH, cv, "version IS NULL OR version=''", null);
    }

    @Override
    public void deleteLogsNotInVersions(java.util.Set<String> keep) {
        deleteNotInVersions(T_LOG, keep);
    }

    @Override
    public void deleteCrashesNotInVersions(java.util.Set<String> keep) {
        deleteNotInVersions(T_CRASH, keep);
    }

    private void deleteNotInVersions(String table, java.util.Set<String> keep) {
        if (keep == null || keep.isEmpty()) {
            getWritableDatabase().delete(table, null, null);
            return;
        }
        StringBuilder where = new StringBuilder("version IS NULL OR version='' OR version NOT IN (");
        for (int i = 0; i < keep.size(); i++) where.append(i == 0 ? "?" : ",?");
        where.append(')');
        getWritableDatabase().delete(table, where.toString(), keep.toArray(new String[0]));
    }

    @Override
    public void purgeAllLogs() {
        getWritableDatabase().delete(T_LOG, null, null);
    }

    @Override
    public void purgeAllCrashes() {
        getWritableDatabase().delete(T_CRASH, null, null);
    }

    @Override
    public long countLogs() {
        return count(T_LOG);
    }

    @Override
    public long countCrashes() {
        return count(T_CRASH);
    }

    private void setFlag(String table, List<Long> ids, int flag, String uploadId) {
        if (ids == null || ids.isEmpty()) return;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (Long id : ids) {
                ContentValues cv = new ContentValues();
                cv.put("sent", flag);
                if (uploadId == null) cv.putNull("upload_id");
                else cv.put("upload_id", uploadId);
                db.update(table, cv, "id=?", new String[]{String.valueOf(id)});
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private void deleteRows(String table, List<Long> ids) {
        if (ids == null || ids.isEmpty()) return;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (Long id : ids) {
                db.delete(table, "id=?", new String[]{String.valueOf(id)});
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private long count(String table) {
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + table, null)) {
            return c.moveToFirst() ? c.getLong(0) : 0;
        }
    }
}
