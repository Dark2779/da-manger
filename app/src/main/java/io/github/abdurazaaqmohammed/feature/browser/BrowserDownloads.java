package io.github.abdurazaaqmohammed.feature.browser;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import org.json.JSONArray;
import org.json.JSONObject;
import org.mozilla.geckoview.WebResponse;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Saves files the browser downloads and remembers where they went.
 *
 * <p>GeckoView hands the response over and stops caring, so the copy is done
 * here: into the folder the user picked, or into Downloads/DA Manger when no
 * folder was picked. Every finished download is written to a small JSON list so
 * the browser can show what it saved.
 */
public final class BrowserDownloads {

    private static final String TAG = "DABrowser";
    private static final String FILE = "browser_downloads.json";
    private static final String CHANNEL = "browser_downloads";
    private static final int NOTIFICATION_ID = 0x0DA01;

    public static final class Entry {
        public final String name;
        public final String uri;
        public final long size;
        public final long time;
        public final boolean complete;

        Entry(String name, String uri, long size, long time, boolean complete) {
            this.name = name;
            this.uri = uri;
            this.size = size;
            this.time = time;
            this.complete = complete;
        }
    }

    private BrowserDownloads() {}

    /** Starts saving a response in the background and returns immediately. */
    public static void save(Context context, WebResponse response) {
        Context app = context.getApplicationContext();
        String name = fileNameFor(response);
        String mime = header(response, "Content-Type");
        showNotification(app, app.getString(io.github.abdurazaaqmohammed.MPManager.R.string.browser_download_started, name), true);
        new Thread(() -> {
            String destination = null;
            long written = 0L;
            boolean complete = false;
            try (InputStream in = response.getBody()) {
                if (in == null) throw new IllegalStateException("empty body");
                OutputStream out;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !BrowserPrefs.downloadTree(app).isEmpty()) {
                    Uri tree = Uri.parse(BrowserPrefs.downloadTree(app));
                    Uri target = DocumentsContract.createDocument(app.getContentResolver(), tree,
                            mime == null || mime.isEmpty() ? "application/octet-stream" : mime, name);
                    if (target == null) throw new IllegalStateException("could not create document");
                    out = app.getContentResolver().openOutputStream(target);
                    destination = target.toString();
                } else {
                    File dir = new File(Environment.getExternalStoragePublicDirectory(
                            Environment.DIRECTORY_DOWNLOADS), "DA Manger");
                    if (!dir.exists() && !dir.mkdirs()) {
                        dir = new File(app.getExternalFilesDir(null), "Downloads");
                        if (!dir.exists()) dir.mkdirs();
                    }
                    File target = new File(dir, name);
                    destination = Uri.fromFile(target).toString();
                    out = new FileOutputStream(target);
                }
                if (out == null) throw new IllegalStateException("could not open destination");
                try (OutputStream stream = out) {
                    byte[] buffer = new byte[64 * 1024];
                    int read;
                    while ((read = in.read(buffer)) > 0) {
                        stream.write(buffer, 0, read);
                        written += read;
                    }
                    stream.flush();
                }
                complete = true;
            } catch (Throwable error) {
                Log.w(TAG, "download failed", error);
            }
            append(app, new Entry(name, destination, written, System.currentTimeMillis(), complete));
            showNotification(app, app.getString(complete
                            ? io.github.abdurazaaqmohammed.MPManager.R.string.browser_download_done
                            : io.github.abdurazaaqmohammed.MPManager.R.string.browser_download_failed, name),
                    false);
        }, "da-browser-download").start();
    }

    private static void showNotification(Context context, String text, boolean ongoing) {
        try {
            NotificationManager manager =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    && manager.getNotificationChannel(CHANNEL) == null) {
                manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                        context.getString(io.github.abdurazaaqmohammed.MPManager.R.string.browser_download_channel),
                        NotificationManager.IMPORTANCE_LOW));
            }
            NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_sys_download)
                    .setContentTitle(context.getString(io.github.abdurazaaqmohammed.MPManager.R.string.browser_download_channel))
                    .setContentText(text)
                    .setOngoing(ongoing)
                    .setOnlyAlertOnce(true);
            manager.notify(NOTIFICATION_ID, builder.build());
            if (!ongoing) {
                // The list is the record; the notification only says it finished.
                manager.cancel(NOTIFICATION_ID);
            }
        } catch (Throwable error) {
            Log.w(TAG, "download notification failed", error);
        }
    }

    private static String header(WebResponse response, String name) {
        try {
            if (response.getHeaders() != null) return response.getHeaders().get(name);
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** A safe, unique-ish file name from the response. */
    static String fileNameFor(WebResponse response) {
        String fromDisposition = null;
        String disposition = header(response, "Content-Disposition");
        if (disposition != null) {
            int marker = disposition.toLowerCase(Locale.US).indexOf("filename=");
            if (marker >= 0) {
                fromDisposition = disposition.substring(marker + 9).replace("\"", "").trim();
                int semi = fromDisposition.indexOf(';');
                if (semi > 0) fromDisposition = fromDisposition.substring(0, semi).trim();
            }
        }
        String name = fromDisposition;
        if (name == null || name.isEmpty()) {
            String path = response.getUri();
            try {
                Uri uri = Uri.parse(path);
                name = uri.getLastPathSegment();
            } catch (Throwable ignored) {
            }
            if (name == null || name.isEmpty()) name = "download";
            try {
                name = URLDecoder.decode(name, "UTF-8");
            } catch (Throwable ignored) {
            }
        }
        name = name.replace('/', '_').replace('\\', '_').replace('\u0000', '_').trim();
        if (name.isEmpty()) name = "download";
        if (name.length() > 120) name = name.substring(name.length() - 120);
        return name;
    }

    private static synchronized void append(Context context, Entry entry) {
        List<Entry> entries = list(context);
        entries.add(0, entry);
        JSONArray array = new JSONArray();
        for (Entry item : entries) {
            try {
                JSONObject object = new JSONObject();
                object.put("name", item.name);
                object.put("uri", item.uri == null ? "" : item.uri);
                object.put("size", item.size);
                object.put("time", item.time);
                object.put("complete", item.complete);
                array.put(object);
            } catch (Throwable ignored) {
            }
        }
        try (FileOutputStream out = new FileOutputStream(new File(context.getFilesDir(), FILE))) {
            out.write(array.toString().getBytes("UTF-8"));
        } catch (Throwable error) {
            Log.w(TAG, "could not write the download list", error);
        }
    }

    public static synchronized List<Entry> list(Context context) {
        List<Entry> entries = new ArrayList<>();
        File file = new File(context.getFilesDir(), FILE);
        if (!file.exists()) return entries;
        try {
            JSONArray array = new JSONArray(readFile(file));
            for (int i = 0; i < array.length(); i++) {
                JSONObject object = array.getJSONObject(i);
                entries.add(new Entry(object.optString("name"), object.optString("uri"),
                        object.optLong("size"), object.optLong("time"), object.optBoolean("complete")));
            }
        } catch (Throwable error) {
            Log.w(TAG, "could not read the download list", error);
        }
        return entries;
    }

    public static synchronized void remove(Context context, int index) {
        List<Entry> entries = list(context);
        if (index < 0 || index >= entries.size()) return;
        Entry removed = entries.remove(index);
        try {
            String uri = removed.uri == null ? "" : removed.uri;
            if (uri.startsWith("content://")) {
                DocumentsContract.deleteDocument(context.getContentResolver(), Uri.parse(uri));
            } else if (uri.startsWith("file://")) {
                new File(Uri.parse(uri).getPath()).delete();
            }
        } catch (Throwable error) {
            Log.w(TAG, "could not delete the file", error);
        }
        rewrite(context, entries);
    }

    public static synchronized void clear(Context context) {
        rewrite(context, new ArrayList<>());
    }

    private static void rewrite(Context context, List<Entry> entries) {
        JSONArray array = new JSONArray();
        for (Entry item : entries) {
            try {
                JSONObject object = new JSONObject();
                object.put("name", item.name);
                object.put("uri", item.uri == null ? "" : item.uri);
                object.put("size", item.size);
                object.put("time", item.time);
                object.put("complete", item.complete);
                array.put(object);
            } catch (Throwable ignored) {
            }
        }
        try (FileOutputStream out = new FileOutputStream(new File(context.getFilesDir(), FILE))) {
            out.write(array.toString().getBytes("UTF-8"));
        } catch (Throwable error) {
            Log.w(TAG, "could not write the download list", error);
        }
    }

    private static String readFile(File file) throws Exception {
        try (InputStream in = new java.io.FileInputStream(file)) {
            java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = in.read(chunk)) > 0) buffer.write(chunk, 0, read);
            return buffer.toString("UTF-8");
        }
    }

    public static String describe(long size) {
        if (size < 1024) return size + " B";
        if (size < 1024 * 1024) return String.format(Locale.US, "%.1f KB", size / 1024.0);
        if (size < 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f MB", size / 1048576.0);
        return String.format(Locale.US, "%.2f GB", size / 1073741824.0);
    }

    public static String date(long time) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(time));
    }
}
