package io.github.abdurazaaqmohammed.util.misc;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.res.Resources;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;


import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

import org.json.JSONObject;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.codehasan.colorpicker.extensions.Extensions;

/**
 * App update check against the DA Manger update manifest, which lives next to
 * the APKs on the project's own storage:
 *
 * <pre>
 * {
 *   "version": "1.1.5",
 *   "versionCode": 15,
 *   "apk": "https://.../DA-Manger-1.1.5.apk",
 *   "sha256": "...",
 *   "changelog": "…",
 *   "published": "2026-12-13"
 * }
 * </pre>
 *
 * The download itself still goes through DownloadManager, and UpdateController
 * hands the finished file to the installer. A failed or offline check is silent
 * unless the user asked for it, and nothing here blocks the UI.
 */
public class UpdateUtil {

    public static final String PREF_LAST_VER_CHECKED = "lastVerChecked";
    public static final String PREF_DOWNLOAD_ID = "downloadId";

    public static final String UPDATE_MANIFEST_URL =
            "https://lywkdnkmsbsiqfcbwotd.supabase.co/storage/v1/object/public/app-updates/damanger-fork/update.json";

    private static final int CONNECT_TIMEOUT_MS = 8000;
    private static final int READ_TIMEOUT_MS = 8000;
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    public static void checkForUpdates(boolean toast, AppCompatActivity context) {
        Resources rss = context.getResources();
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        String lastVerChecked = prefs.getString(PREF_LAST_VER_CHECKED, null);
        AppExecutors.io().execute(() -> {
            JSONObject manifest;
            try {
                manifest = new JSONObject(read(getHttpURLConnection()));
            } catch (Exception e) {
                // Offline or the manifest is unreachable: stay quiet unless the user asked.
                if (toast) MAIN_HANDLER.post(() -> Extensions.showMessage(context, R.string.failed_to_check_for_update));
                return;
            }

            int latestCode = manifest.optInt("versionCode", 0);
            String version = manifest.optString("version", "").trim();
            String apkUrl = manifest.optString("apk", "").trim();
            String changelog = manifest.optString("changelog", "");

            if (latestCode <= 0 || apkUrl.isEmpty() || version.isEmpty()) {
                if (toast) MAIN_HANDLER.post(() -> Extensions.showMessage(context, R.string.no_update_found));
                return;
            }
            if (latestCode <= installedVersionCode(context)) {
                if (toast) MAIN_HANDLER.post(() -> Extensions.showMessage(context, R.string.no_update_found));
                return;
            }
            if (!toast && version.equals(lastVerChecked)) return;

            String filename = "DA-Manger-" + version + ".apk";
            MAIN_HANDLER.post(() -> io.github.abdurazaaqmohammed.ui.common.UpdateCardDialog
                    .show(context, version, changelog, apkUrl, filename));
        });
    }

    /** versionCode of the running app, 0 when it cannot be read. */
    private static int installedVersionCode(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                return (int) info.getLongVersionCode();
            }
            return info.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    private static String read(HttpURLConnection conn) throws IOException {
        try (InputStream inputStream = conn.getInputStream();
             InputStreamReader in = new InputStreamReader(inputStream);
             BufferedReader reader = new BufferedReader(in)) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) sb.append(line);
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }

    @NonNull
    private static HttpURLConnection getHttpURLConnection() throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(UPDATE_MANIFEST_URL).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);
        conn.setRequestProperty("User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36 Edg/128.0.0.0");
        conn.setRequestProperty("Accept", "application/json");
        return conn;
    }
}
