package io.github.abdurazaaqmohammed.util.misc;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.security.MessageDigest;

/**
 * Downloads the update APK inside the app and reports what actually happened.
 *
 * This used to hand the download to DownloadManager and point it at the app's
 * external files directory. On Android 11+ DownloadManager is a separate
 * provider process and some devices refuse to write into another app's
 * Android/data tree, so the download failed before it began and every failure
 * looked the same to the user. Downloading it ourselves into the app's own
 * cache directory removes that dependency, keeps the bytes private, and gives
 * one precise reason for each failure: no connection, timeout, HTTP status,
 * no space, or a hash that does not match.
 */
public final class UpdateInstaller {

    private static final String TAG = "DAUpdate";

    public interface Listener {
        /** Called on the main thread, 0..100. */
        void onProgress(int percent);

        /** Called on the main thread once the APK is on disk and the hash matches. */
        void onReady(File apk);

        /** Called on the main thread with a short reason key the card translates. */
        void onError(String reason);
    }

    private static final String SUBDIR = "updates";
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 20000;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private UpdateInstaller() {
    }

    public static File apkFile(Context context, String fileName) {
        File dir = new File(context.getCacheDir(), SUBDIR);
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, fileName);
    }

    /** Downloads url into the app cache. Returns nothing; the listener drives the UI. */
    public static void start(final Context context, final String url, final String fileName,
                             final String expectedSha256, final Listener listener) {
        final File target = apkFile(context, fileName);
        new Thread(() -> {
            HttpURLConnection conn = null;
            FileOutputStream out = null;
            try {
                if (target.exists() && !target.delete()) {
                    MAIN.post(() -> listener.onError("file_error"));
                    return;
                }
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setRequestMethod("GET");
                conn.setInstanceFollowRedirects(true);
                conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(READ_TIMEOUT_MS);
                conn.setRequestProperty("Accept", "application/vnd.android.package-archive,*/*");
                conn.setRequestProperty("User-Agent", "DA-Manger");
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    Log.w(TAG, "apk download -> HTTP " + code + " from " + url);
                    MAIN.post(() -> listener.onError("http:" + code));
                    return;
                }
                long total = conn.getContentLengthLong();
                InputStream in = conn.getInputStream();
                out = new FileOutputStream(target);
                byte[] buffer = new byte[64 * 1024];
                long done = 0L;
                int lastPercent = -1;
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                    done += read;
                    if (total > 0) {
                        final int percent = (int) (done * 100L / total);
                        if (percent != lastPercent) {
                            lastPercent = percent;
                            MAIN.post(() -> listener.onProgress(Math.min(percent, 99)));
                        }
                    }
                }
                out.flush();
                out.close();
                out = null;
                in.close();

                if (total > 0 && target.length() != total) {
                    Log.w(TAG, "short download: " + target.length() + " of " + total);
                    MAIN.post(() -> listener.onError("incomplete"));
                    return;
                }
                if (expectedSha256 != null && !expectedSha256.trim().isEmpty()
                        && !expectedSha256.trim().equalsIgnoreCase(sha256(target))) {
                    Log.w(TAG, "sha256 mismatch for " + fileName);
                    MAIN.post(() -> listener.onError("hash_mismatch"));
                    return;
                }
                MAIN.post(() -> {
                    listener.onProgress(100);
                    listener.onReady(target);
                });
            } catch (SocketTimeoutException e) {
                Log.w(TAG, "apk download timed out");
                MAIN.post(() -> listener.onError("timeout"));
            } catch (UnknownHostException | ConnectException e) {
                Log.w(TAG, "apk download: no connection (" + e.getClass().getSimpleName() + ")");
                MAIN.post(() -> listener.onError("no_network"));
            } catch (IOException e) {
                Log.w(TAG, "apk download failed: " + e);
                MAIN.post(() -> listener.onError("io"));
            } catch (Exception e) {
                Log.w(TAG, "apk download failed: " + e);
                MAIN.post(() -> listener.onError("other"));
            } finally {
                if (out != null) {
                    try {
                        out.close();
                    } catch (IOException ignored) {
                    }
                }
                if (conn != null) conn.disconnect();
            }
        }, "da-update-download").start();
    }

    public static String sha256(File file) {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) digest.update(buffer, 0, read);
            StringBuilder sb = new StringBuilder();
            for (byte b : digest.digest()) sb.append(String.format("%02x", b & 0xff));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
