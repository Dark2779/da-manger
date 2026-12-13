package io.github.abdurazaaqmohammed.util.misc;

import static android.content.Context.DOWNLOAD_SERVICE;

import android.app.DownloadManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.res.Resources;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.DisplayMetrics;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textview.MaterialTextView;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

import org.json.JSONObject;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.abdurazaaqmohammed.ui.common.util.DialogUtil;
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
            DisplayMetrics dm = rss.getDisplayMetrics();
            MaterialTextView tv = new MaterialTextView(context);
            tv.setMaxHeight(dm.heightPixels / 2);
            tv.setText(TextUtils.isEmpty(changelog) ? rss.getString(R.string.new_ver, version) : changelog);
            int p = (int) (16 * dm.density + 0.5f);
            tv.setPadding(p, p, p, p);
            tv.setTextIsSelectable(true);

            MAIN_HANDLER.post(() -> {
                AlertDialog alertDialog = new MaterialAlertDialogBuilder(context)
                        .setTitle(rss.getString(R.string.da_update_title, version))
                        .setView(tv)
                        .setPositiveButton(rss.getString(R.string.da_update_install), (dialog, which) -> {
                            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(apkUrl))
                                    .setTitle(filename).setDescription(filename)
                                    .setMimeType("application/vnd.android.package-archive")
                                    .setDestinationInExternalPublicDir(
                                            Environment.DIRECTORY_DOWNLOADS, filename)
                                    .setNotificationVisibility(
                                            DownloadManager.Request.VISIBILITY_VISIBLE
                                                    | DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                            long downloadId = ((DownloadManager) context.getSystemService(DOWNLOAD_SERVICE)).enqueue(request);
                            prefs.edit().putLong(PREF_DOWNLOAD_ID, downloadId).apply();
                        })
                        .setNegativeButton(rss.getString(android.R.string.cancel), null).create();
                alertDialog.setOnDismissListener(dialog -> prefs.edit()
                        .putString(PREF_LAST_VER_CHECKED, version).apply());
                alertDialog.show();
                DialogUtil.keepButtonsHorizontal(alertDialog);
                alertDialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnLongClickListener(v -> {
                    Extensions.showMessage(context, apkUrl);
                    return false;
                });
            });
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
