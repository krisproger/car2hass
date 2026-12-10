package com.car2hass;

import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/** Android side of the update flow: check, download (DownloadManager), install. */
public final class UpdateDownloader {

    public static final long CHECK_INTERVAL_MS = 10 * 60 * 1000L; // 10 min

    private UpdateDownloader() {}

    /** File plus the SHA-256 of the source that actually produced it. */
    public static final class DownloadResult {
        public final File file;
        public final String sha256;
        public DownloadResult(File file, String sha256) {
            this.file = file;
            this.sha256 = sha256;
        }
    }

    /** True when a check ran recently enough to reuse the result. */
    public static boolean checkedRecently(Context ctx) {
        return System.currentTimeMillis() - AppConfig.getUpdateLastCheckMs(ctx) < CHECK_INTERVAL_MS;
    }

    /**
     * Fetches the endpoint and returns update info when the site version is
     * newer than the installed one; null when up to date / nothing published.
     */
    public static UpdateChecker.UpdateInfo check(Context ctx, String channel) throws Exception {
        AppConfig.setUpdateLastCheckMs(ctx, System.currentTimeMillis());
        String url = UpdateChecker.versionUrl(channel);
        LogBuffer.i("UpdateDownloader", "check: GET " + url);
        UpdateChecker.UpdateInfo info;
        try {
            info = UpdateChecker.parseResponse(httpGet(ctx, url));
        } catch (Exception siteError) {
            // The site is the primary source; fall back to GitHub Releases.
            LogBuffer.w("UpdateDownloader", "check: site failed ("
                    + siteError.getClass().getSimpleName() + ": " + siteError.getMessage()
                    + "), trying GitHub");
            info = checkGithub(ctx, channel);
            if (info == null) throw siteError;
        }
        if (info == null) {
            LogBuffer.i("UpdateDownloader", "check: no release published (channel=" + channel + ")");
            return null;
        }
        String installed = AppInfo.getVersionName(ctx);
        if (!UpdateChecker.isNewer(info.version, installed)) {
            LogBuffer.i("UpdateDownloader", "check: up to date installed=" + installed
                    + " remote=" + info.version);
            // The previously downloaded update has been installed — remove the
            // leftover APK so a re-check cannot offer a stale/broken file again.
            cleanupDownloaded(ctx);
            return null;
        }
        LogBuffer.i("UpdateDownloader", "check: update available installed=" + installed
                + " remote=" + info.version + " apk=" + info.apkUrl
                + " size=" + info.size + " sha256=" + info.sha256);
        return info;
    }

    /**
     * Resolves the latest release from GitHub. Used only when the project site
     * is unreachable; null when GitHub is also unavailable or the release has
     * no APK asset.
     */
    static UpdateChecker.UpdateInfo checkGithub(Context ctx, String channel) {
        boolean beta = "beta".equalsIgnoreCase(channel);
        String url = beta
                ? UpdateChecker.GITHUB_API + "/releases?per_page=15"
                : UpdateChecker.GITHUB_API + "/releases/latest";
        try {
            String body = httpGet(ctx, url);
            UpdateChecker.UpdateInfo info =
                    UpdateChecker.parseGithubReleases(body, beta ? "beta" : "stable");
            LogBuffer.i("UpdateDownloader", "github check: "
                    + (info == null ? "no APK release" : info.version) + " url=" + url);
            return info;
        } catch (Exception e) {
            LogBuffer.w("UpdateDownloader", "github check failed: "
                    + e.getClass().getSimpleName() + ": " + e.getMessage());
            return null;
        }
    }

    /** Fetches the latest published release info, regardless of installed version. */
    public static UpdateChecker.UpdateInfo fetchLatest(Context ctx, String channel) throws Exception {
        String url = UpdateChecker.versionUrl(channel);
        LogBuffer.i("UpdateDownloader", "fetchLatest: GET " + url);
        UpdateChecker.UpdateInfo info;
        try {
            info = UpdateChecker.parseResponse(httpGet(ctx, url));
        } catch (Exception siteError) {
            LogBuffer.w("UpdateDownloader", "fetchLatest: site failed, trying GitHub");
            info = checkGithub(ctx, channel);
            if (info == null) throw siteError;
        }
        LogBuffer.i("UpdateDownloader", "fetchLatest: version="
                + (info == null ? "none" : info.version)
                + " size=" + (info == null ? -1 : info.size));
        return info;
    }

    static String httpGet(Context ctx, String url) throws Exception {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(10_000);
            conn.setReadTimeout(10_000);
            conn.setRequestProperty("User-Agent", "Car2Hass-UpdateCheck");
            conn.setRequestProperty("X-Car2Hass-Id", AppConfig.getAppInstanceId(ctx));
            int code = conn.getResponseCode();
            if (code != 200) throw new Exception("HTTP " + code);
            try (InputStream is = conn.getInputStream()) {
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
                return bos.toString("UTF-8");
            } finally {
                conn.disconnect();
            }
        } catch (java.net.UnknownHostException | java.net.SocketTimeoutException e) {
            LogBuffer.w("UpdateDownloader", "httpGet transient: " + url + ": " + e.getClass().getSimpleName());
            throw e;
        } catch (Exception e) {
            LogBuffer.e("UpdateDownloader", "httpGet failed url=" + url + ": "
                    + e.getClass().getSimpleName() + ": " + e.getMessage());
            throw e;
        }
    }

    /** Enqueues the APK download and returns the DownloadManager id. */
    public static long enqueueDownload(Context ctx, UpdateChecker.UpdateInfo info) {
        String fileName = "Car2Hass-" + info.version + ".apk";
        File dest = new File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                fileName);
        if (dest.exists()) dest.delete();

        DownloadManager dm = (DownloadManager) ctx.getSystemService(Context.DOWNLOAD_SERVICE);
        DownloadManager.Request req = new DownloadManager.Request(Uri.parse(info.apkUrl))
                .setTitle("Car2Hass " + info.version)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE);
        return dm.enqueue(req);
    }

    /**
     * Resolves the actually downloaded APK. Some head units (Voyah) save the
     * file as "*.bin" or without an extension, so the hardcoded ".apk" name
     * must not be trusted. Prefers the DownloadManager's reported path, then
     * scans Downloads for "Car2Hass-<version>*" with any extension.
     */
    public static File findDownloadedFile(Context ctx, long id, String version, String expectedSha256) {
        if (ctx != null && id >= 0) {
            try {
                DownloadManager dm = (DownloadManager) ctx.getSystemService(Context.DOWNLOAD_SERVICE);
                android.database.Cursor c = dm.query(new DownloadManager.Query().setFilterById(id));
                if (c != null) {
                    try {
                        if (c.moveToFirst() && c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                                == DownloadManager.STATUS_SUCCESSFUL) {
                            String localFile = c.getString(
                                    c.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_FILENAME));
                            if (localFile != null) {
                                File f = new File(localFile);
                                if (verifiedOrDrop(f, expectedSha256)) return f;
                            }
                            String localUri = c.getString(
                                    c.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI));
                            if (localUri != null) {
                                try {
                                    File f = new File(Uri.parse(localUri).getPath());
                                    if (verifiedOrDrop(f, expectedSha256)) return f;
                                } catch (Exception ignored) {
                                }
                            }
                        }
                    } finally {
                        c.close();
                    }
                }
            } catch (Exception ignored) {
            }
        }
        File best = null;
        // Public Downloads may not hold the file at all (Voyah head units save
        // elsewhere); also scan the app-private dirs used by download().
        File pub = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        best = better(best, bestMatch(pub, version, expectedSha256));
        if (ctx != null) {
            File priv = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (priv != null) best = better(best, bestMatch(priv, version, expectedSha256));
            best = better(best, bestMatch(ctx.getCacheDir(), version, expectedSha256));
        }
        return best;
    }

    /**
     * True when the file exists and its SHA-256 matches (when known). A
     * mismatching leftover is deleted so a re-check cannot offer it again.
     */
    private static boolean verifiedOrDrop(File f, String expectedSha256) {
        if (f == null || !f.exists() || f.length() <= 0) return false;
        if (verifySha256(f, expectedSha256)) return true;
        LogBuffer.w("UpdateDownloader", "dropping downloaded file with bad SHA-256: " + f);
        f.delete();
        return false;
    }

    /** Largest valid candidate: name contains the version or the app prefix, any
     *  extension (DownloadManager may save "*.bin"), but the bytes must be a zip
     *  (APK). Stale/corrupt leftovers are skipped instead of being installed.
     *  When a specific version is requested, only files carrying that version in
     *  their name qualify — a leftover "Car2Hass-<old>.apk" from a previous
     *  update must never be picked up and installed over the requested one. */
    private static File bestMatch(File dir, String version, String expectedSha256) {
        if (dir == null) return null;
        File[] files = dir.listFiles((d, name) -> {
            String lower = name.toLowerCase(Locale.ROOT);
            if (version != null && !version.isEmpty()) {
                return lower.contains(version.toLowerCase(Locale.ROOT));
            }
            return lower.contains("car2hass") || lower.startsWith("download");
        });
        File best = null;
        if (files != null) {
            for (File f : files) {
                if (!f.isFile() || !isValidApk(f)) continue;
                if (!verifiedOrDrop(f, expectedSha256)) continue;
                if (best == null || f.length() > best.length()) best = f;
            }
        }
        return best;
    }

    /** True when the file starts with a zip local-file header (an APK is a zip). */
    private static boolean isValidApk(File f) {
        if (f == null || !f.exists() || f.length() < 4) return false;
        try (java.io.FileInputStream fis = new java.io.FileInputStream(f)) {
            byte[] head = new byte[4];
            int n = fis.read(head);
            return n == 4 && head[0] == 0x50 && head[1] == 0x4B
                    && head[2] == 0x03 && head[3] == 0x04;
        } catch (IOException e) {
            return false;
        }
    }

    /** First bytes of a file as hex, for diagnostics when a file is rejected. */
    private static String headHex(File f) {
        if (f == null || !f.exists()) return "n/a";
        try (java.io.FileInputStream fis = new java.io.FileInputStream(f)) {
            byte[] head = new byte[8];
            int n = fis.read(head);
            if (n <= 0) return "empty";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < n; i++) {
                if (i > 0) sb.append(' ');
                sb.append(String.format(Locale.ROOT, "%02X", head[i] & 0xff));
            }
            return sb.toString();
        } catch (Exception e) {
            return "read-error:" + e.getMessage();
        }
    }

    private static File better(File a, File b) {
        if (a == null) return b;
        if (b == null) return a;
        return b.length() > a.length() ? b : a;
    }

    /** Fires the package installer for an existing file; false on failure. */
    public static boolean installFile(Context ctx, File file) {
        return installFile(ctx, file, null);
    }

    /**
     * Like {@link #installFile(Context, File)} but also verifies the APK's
     * SHA-256 against {@code expectedSha256} (when known). A file that is a zip
     * but has a mismatching hash is a corrupt download and is deleted instead of
     * being handed to the installer ("invalid package").
     */
    public static boolean installFile(Context ctx, File file, String expectedSha256) {
        if (file == null || !isValidApk(file) || !verifySha256(file, expectedSha256)) {
            LogBuffer.e("UpdateDownloader", "installFile: not a valid/verified APK, refusing file="
                    + file + " length=" + (file == null ? -1 : file.length())
                    + " head=" + headHex(file));
            if (file != null && file.exists() && expectedSha256 != null && !expectedSha256.isEmpty()) {
                file.delete();
            }
            return false;
        }
        try {
            android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(
                    ctx, ctx.getPackageName() + ".fileprovider", file);
            Intent intent = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            ctx.startActivity(intent);
            LogBuffer.i("UpdateDownloader", "installFile: installer launched for " + file
                    + " length=" + file.length());
            return true;
        } catch (Exception e) {
            LogBuffer.e("UpdateDownloader", "installFile failed: " + e.getClass().getSimpleName()
                    + ": " + e.getMessage() + " file=" + file + " length=" + file.length());
            return false;
        }
    }

    /** Progress callback: done bytes / total bytes (total may be -1 when unknown). */
    public interface DownloadProgress {
        void onProgress(long done, long total);
    }

    /**
     * Downloads the APK directly into app-private storage with an explicit
     * ".apk" name, bypassing DownloadManager. DownloadManager on some head
     * units (Voyah PATEO, Android 9) renames the file to "*.bin" or saves it
     * somewhere the public-Downloads scan cannot see, so the app streams the
     * file itself. Returns the ready-to-install file.
     */
    public static DownloadResult download(Context ctx, UpdateChecker.UpdateInfo info,
                                          DownloadProgress progress) throws IOException {
        try {
            return downloadOnce(ctx, info, progress);
        } catch (IOException siteError) {
            // Site check worked but the APK transfer failed: retry from GitHub
            // for the same version (only when the info came from the site).
            if (!"site".equals(info.source)) throw siteError;
            LogBuffer.w("UpdateDownloader", "download: site failed ("
                    + siteError.getMessage() + "), trying GitHub");
            UpdateChecker.UpdateInfo fallback =
                    checkGithub(ctx, AppConfig.getUpdateChannel(ctx));
            if (fallback == null || !fallback.version.equals(info.version)
                    || fallback.apkUrl.isEmpty()) {
                LogBuffer.w("UpdateDownloader", "download: GitHub fallback unavailable for "
                        + info.version);
                throw siteError;
            }
            LogBuffer.i("UpdateDownloader", "download: retrying " + fallback.version
                    + " from GitHub: " + fallback.apkUrl);
            return downloadOnce(ctx, fallback, progress);
        }
    }

    private static DownloadResult downloadOnce(Context ctx, UpdateChecker.UpdateInfo info,
                                               DownloadProgress progress) throws IOException {
        File dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (dir == null) dir = ctx.getCacheDir();
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("cannot create " + dir);
        File target = new File(dir, "Car2Hass-" + info.version + ".apk");
        LogBuffer.i("UpdateDownloader", "download start: version=" + info.version
                + " url=" + info.apkUrl + " expectedSize=" + info.size
                + " expectedSha256=" + info.sha256 + " dest=" + target);
        if (target.exists()) {
            // Reuse only a complete download whose SHA-256 matches the published
            // one; drop a corrupt/stale leftover so it cannot be installed
            // ("broken APK") and re-download it below.
            if (isValidApk(target) && verifySha256(target, info.sha256)) {
                LogBuffer.i("UpdateDownloader", "download: reusing existing verified APK "
                        + target + " length=" + target.length());
                return new DownloadResult(target, info.sha256);
            }
            LogBuffer.w("UpdateDownloader", "download: deleting corrupt/mismatched leftover "
                    + target + " length=" + target.length() + " head=" + headHex(target));
            target.delete();
        }
        File tmp = new File(dir, target.getName() + ".part");
        HttpURLConnection conn = (HttpURLConnection) new URL(info.apkUrl).openConnection();
        try {
            conn.setConnectTimeout(15_000);
            conn.setReadTimeout(15_000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "Car2Hass-Updater");
            conn.setRequestProperty("X-Car2Hass-Id", AppConfig.getAppInstanceId(ctx));
            int code = conn.getResponseCode();
            if (code != 200) {
                LogBuffer.e("UpdateDownloader", "download: HTTP " + code + " for " + info.apkUrl);
                throw new IOException("HTTP " + code);
            }
            long total = conn.getContentLengthLong();
            java.security.MessageDigest digest = null;
            try {
                digest = java.security.MessageDigest.getInstance("SHA-256");
            } catch (java.security.NoSuchAlgorithmException ignored) {
            }
            long done = 0;
            try (InputStream in = conn.getInputStream();
                 java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (digest != null) digest.update(buf, 0, n);
                    done += n;
                    if (progress != null) progress.onProgress(done, total);
                }
                out.getFD().sync();
            }
            LogBuffer.i("UpdateDownloader", "download done: received=" + done
                    + " contentLength=" + total + " tmp=" + tmp);
            if (!isValidApk(tmp)) {
                LogBuffer.e("UpdateDownloader", "download: invalid APK after transfer length="
                        + tmp.length() + " head=" + headHex(tmp) + " received=" + done);
                tmp.delete();
                throw new IOException("downloaded file is not a valid APK");
            }
            // Verify the published SHA-256 when the server provides one; a
            // truncated/mangled transfer must fail instead of installing a
            // broken APK.
            if (digest != null && info.sha256 != null && !info.sha256.isEmpty()) {
                String got = toHex(digest.digest());
                boolean match = got.equalsIgnoreCase(info.sha256);
                LogBuffer.i("UpdateDownloader", "download: sha256 got=" + got
                        + " expected=" + info.sha256 + " match=" + match);
                if (!match) {
                    LogBuffer.e("UpdateDownloader", "download: SHA-256 mismatch got=" + got
                            + " expected=" + info.sha256 + " size=" + tmp.length());
                    tmp.delete();
                    throw new IOException("SHA-256 mismatch (got " + got
                            + ", expected " + info.sha256 + ")");
                }
            } else {
                LogBuffer.w("UpdateDownloader", "download: no expected sha256, skipping verification"
                        + " received=" + done);
            }
            if (!tmp.renameTo(target)) {
                LogBuffer.e("UpdateDownloader", "download: rename failed " + tmp + " -> " + target);
                throw new IOException("rename to " + target + " failed");
            }
            LogBuffer.i("UpdateDownloader", "download: ready " + target
                    + " length=" + target.length());
            return new DownloadResult(target, info.sha256);
        } catch (IOException e) {
            LogBuffer.e("UpdateDownloader", "download failed: " + e.getClass().getSimpleName()
                    + ": " + e.getMessage());
            throw e;
        } finally {
            conn.disconnect();
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        return sb.toString();
    }

    /**
     * True when the file's SHA-256 matches {@code expected} (case-insensitive).
     * A null/empty expectation means "cannot verify" → true (never blocks when
     * the server published no hash). A missing/empty file is always false.
     */
    public static boolean verifySha256(File f, String expected) {
        if (f == null || !f.exists() || f.length() <= 0) return false;
        if (expected == null || expected.isEmpty()) return true;
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            boolean ok = toHex(md.digest()).equalsIgnoreCase(expected);
            if (!ok) LogBuffer.w("UpdateDownloader", "verifySha256 mismatch file=" + f
                    + " length=" + f.length() + " expected=" + expected);
            return ok;
        } catch (Exception e) {
            LogBuffer.e("UpdateDownloader", "verifySha256 failed: " + e.getMessage());
            return false;
        }
    }

    /**
     * Deletes any downloaded update APKs (leftovers from previous updates) once
     * the update is known to be installed. Scans the public Downloads dir, the
     * app-private Downloads dir and the cache — the places download()/DM use.
     */
    public static void cleanupDownloaded(Context ctx) {
        java.util.List<File> dirs = new java.util.ArrayList<>();
        dirs.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS));
        if (ctx != null) {
            File priv = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (priv != null) dirs.add(priv);
            dirs.add(ctx.getCacheDir());
        }
        int deleted = 0;
        for (File dir : dirs) {
            if (dir == null) continue;
            File[] files = dir.listFiles((d, name) ->
                    name.toLowerCase(Locale.ROOT).startsWith("car2hass-"));
            if (files == null) continue;
            for (File f : files) {
                if (f.isFile() && f.delete()) deleted++;
            }
        }
        if (deleted > 0) {
            LogBuffer.i("UpdateDownloader", "cleanup: deleted " + deleted
                    + " downloaded update file(s) after install");
        }
    }

    /** Polls the download status; "done", "failed" or a progress percentage. */
    public static String downloadStatus(Context ctx, long id) {
        DownloadManager dm = (DownloadManager) ctx.getSystemService(Context.DOWNLOAD_SERVICE);
        DownloadManager.Query q = new DownloadManager.Query().setFilterById(id);
        android.database.Cursor c = dm.query(q);
        if (c == null) return "failed";
        try {
            if (!c.moveToFirst()) return "failed";
            int status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            if (status == DownloadManager.STATUS_SUCCESSFUL) return "done";
            if (status == DownloadManager.STATUS_FAILED) return "failed";
            long total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            long got = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
            if (total > 0) return (got * 100 / total) + "%";
            return "...";
        } finally {
            c.close();
        }
    }

    /** UI language of the app ("ru"/"en") for choosing the notes text. */
    public static String uiLanguage(Context ctx) {
        Locale loc = ctx.getResources().getConfiguration().getLocales().get(0);
        return loc.getLanguage();
    }
}
