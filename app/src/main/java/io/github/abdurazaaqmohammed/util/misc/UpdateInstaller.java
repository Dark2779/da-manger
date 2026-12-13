package io.github.abdurazaaqmohammed.util.misc;

import android.app.DownloadManager;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.MessageDigest;

/**
 * Downloads the update APK with DownloadManager into the app's own external
 * files directory (no storage permission needed, and inside the FileProvider
 * paths), reports progress to the caller, checks the sha256 from the manifest
 * and hands back a readable File for the installer.
 */
public final class UpdateInstaller {

    public interface Listener {
        /** Called on the main thread, 0..100. */
        void onProgress(int percent);

        /** Called on the main thread once the APK is on disk and the hash matches. */
        void onReady(File apk);

        /** Called on the main thread with a short machine-readable reason. */
        void onError(String reason);
    }

    private static final String SUBDIR = "updates";
    private static final long POLL_MS = 400L;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private UpdateInstaller() {
    }

    public static File apkFile(Context context, String fileName) {
        File dir = context.getExternalFilesDir(SUBDIR);
        if (dir == null) dir = new File(context.getFilesDir(), SUBDIR);
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, fileName);
    }

    public static long start(Context context, String apkUrl, String fileName) {
        File target = apkFile(context, fileName);
        if (target.exists()) target.delete();
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(apkUrl))
                .setTitle(fileName)
                .setDescription(fileName)
                .setMimeType("application/vnd.android.package-archive")
                .setDestinationInExternalFilesDir(context, null, SUBDIR + "/" + fileName)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_HIDDEN);
        long id = ((DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(request);
        UpdateUtil.setPendingDownloadId(context, id);
        return id;
    }

    public static void poll(final Context context, final long downloadId,
                            final String expectedSha256, final Listener listener) {
        final DownloadManager dm = (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                DownloadManager.Query query = new DownloadManager.Query().setFilterById(downloadId);
                Cursor cursor = null;
                try {
                    cursor = dm.query(query);
                    if (cursor == null || !cursor.moveToFirst()) {
                        fail(listener, "download_lost");
                        return;
                    }
                    int status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                    long done = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                    long total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                    if (status == DownloadManager.STATUS_SUCCESSFUL) {
                        listener.onProgress(100);
                        String local = cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI));
                        deliver(local, expectedSha256, listener);
                        return;
                    }
                    if (status == DownloadManager.STATUS_FAILED) {
                        int reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                        fail(listener, "download_failed_" + reason);
                        return;
                    }
                    int percent = total > 0 ? (int) (done * 100L / total) : 0;
                    listener.onProgress(Math.max(0, Math.min(percent, 99)));
                    MAIN.postDelayed(this, POLL_MS);
                } catch (Exception e) {
                    fail(listener, "download_query_failed");
                } finally {
                    if (cursor != null) cursor.close();
                }
            }
        }, POLL_MS);
    }

    private static void deliver(String localUri, final String expectedSha256, final Listener listener) {
        File file = null;
        if (localUri != null && localUri.startsWith("file:")) {
            file = new File(Uri.parse(localUri).getPath());
        }
        if (file == null || !file.isFile()) {
            fail(listener, "file_missing");
            return;
        }
        final File apk = file;
        if (expectedSha256 == null || expectedSha256.trim().isEmpty()) {
            listener.onReady(apk);
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                final boolean ok = expectedSha256.trim().equalsIgnoreCase(sha256(apk));
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (ok) listener.onReady(apk);
                        else fail(listener, "hash_mismatch");
                    }
                });
            }
        }, "da-update-hash").start();
    }

    private static void fail(Listener listener, String reason) {
        listener.onError(reason);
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
