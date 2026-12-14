package io.github.abdurazaaqmohammed.util.misc;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;


import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;

import org.json.JSONException;
import org.json.JSONObject;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.codehasan.colorpicker.extensions.Extensions;

/**
 * App update check against the DA Manger update manifest.
 *
 * Two hosts serve the same JSON: the project's own storage and a raw GitHub
 * mirror on the delivery branch, so one unreachable host does not end the
 * check. Failures are reported with the real reason (no network, HTTP status,
 * timeout, invalid JSON) instead of one generic "check your connection".
 *
 * The comparison is on versionCode, never on versionName.
 */
public class UpdateUtil {

    private static final String TAG = "DAUpdate";

    public static final String PREF_LAST_VER_CHECKED = "lastVerChecked";
    public static final String PREF_DOWNLOAD_ID = "downloadId";
    public static final String PREF_PENDING_DOWNLOAD_ID = "pendingUpdateDownloadId";
    /** A postponement is stored for one versionCode only, so a snooze the user set
     *  for an older build can never hide a newer one. */
    public static final String PREF_SNOOZE_CODE = "daUpdateSnoozeCode";
    public static final String PREF_SNOOZE_UNTIL = "daUpdateSnoozeUntil";

    /** One check at a time, and never a second card on top of a card. */
    private static volatile boolean checkInFlight = false;
    private static volatile long checkStartedAt = 0L;
    public static volatile boolean cardShowing = false;

    public static final String UPDATE_MANIFEST_URL =
            "https://lywkdnkmsbsiqfcbwotd.supabase.co/storage/v1/object/public/app-updates/damanger-fork/update.json";

    /** The same JSON, served by a second host. */
    public static final String UPDATE_MANIFEST_MIRROR =
            "https://raw.githubusercontent.com/Dark2779/da-manger/apk-bridge/update.json";

    /** Where the APK itself is mirrored when the primary download fails. */
    public static final String UPDATE_APK_MIRROR_PREFIX =
            "https://raw.githubusercontent.com/Dark2779/da-manger/apk-bridge/";

    private static final int CONNECT_TIMEOUT_MS = 12000;
    private static final int READ_TIMEOUT_MS = 15000;
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    /** Why a fetch failed, in the terms the card shows the user. */
    public enum Failure { NONE, NO_NETWORK, TIMEOUT, HTTP, INVALID, EMPTY, OTHER }

    private static final class Result {
        JSONObject json;
        Failure failure = Failure.OTHER;
        int httpCode;
    }

    public static void checkForUpdates(boolean toast, AppCompatActivity context) {
        long now = System.currentTimeMillis();
        if (checkInFlight && now - checkStartedAt < 60000L) {
            Log.i(TAG, "check already running; skipping this trigger");
            return;
        }
        checkInFlight = true;
        checkStartedAt = now;
        Log.i(TAG, "update check start (installed versionCode " + installedVersionCode(context)
                + ", manual=" + toast + ")");
        AppExecutors.io().execute(() -> {
            try {
                runCheck(toast, context);
            } finally {
                checkInFlight = false;
            }
        });
    }

    private static void runCheck(boolean toast, AppCompatActivity context) {
        {
            if (!hasNetwork(context)) {
                Log.w(TAG, "check skipped: no active network");
                if (toast) MAIN_HANDLER.post(() -> Extensions.showMessage(context, R.string.da_update_err_no_network));
                return;
            }

            Result result = fetch(UPDATE_MANIFEST_URL);
            if (result.json == null) {
                Log.w(TAG, "primary manifest failed: " + result.failure + " http=" + result.httpCode);
                Result mirror = fetch(UPDATE_MANIFEST_MIRROR);
                if (mirror.json != null) {
                    Log.i(TAG, "manifest served by the GitHub mirror");
                    result = mirror;
                } else {
                    Log.w(TAG, "mirror manifest failed: " + mirror.failure + " http=" + mirror.httpCode);
                }
            }

            if (result.json == null) {
                final Result failed = result;
                if (toast) MAIN_HANDLER.post(() -> Extensions.showMessage(context, failureMessage(context, failed)));
                return;
            }

            JSONObject manifest = result.json;
            Log.i(TAG, "manifest parsed: versionCode " + manifest.optInt("versionCode", 0)
                    + " version " + manifest.optString("version", ""));
            int latestCode = manifest.optInt("versionCode", 0);
            String version = manifest.optString("version", "").trim();
            String apkUrl = manifest.optString("apk", "").trim();
            String sha256 = manifest.optString("sha256", "").trim();

            if (latestCode <= 0 || apkUrl.isEmpty() || version.isEmpty()) {
                Log.w(TAG, "manifest is missing fields: code=" + latestCode + " version=" + version);
                if (toast) MAIN_HANDLER.post(() -> Extensions.showMessage(context, R.string.da_update_err_bad_manifest));
                return;
            }
            if (latestCode <= installedVersionCode(context)) {
                Log.i(TAG, "up to date: installed " + installedVersionCode(context) + " latest " + latestCode);
                if (toast) MAIN_HANDLER.post(() -> Extensions.showMessage(context, R.string.no_update_found));
                return;
            }
            if (!toast && cardShowing) {
                Log.i(TAG, "an update card is already on screen; not stacking another");
                return;
            }
            if (!toast && isSnoozed(context, latestCode)) {
                Log.i(TAG, "update " + latestCode + " is snoozed by the user; not prompting");
                return;
            }

            String filename = "DA-Manger-" + version + ".apk";
            Log.i(TAG, "update found: " + version + " (" + latestCode + ")");
            final int code = latestCode;
            MAIN_HANDLER.post(() -> {
                if (cardShowing) return;
                if (context.isFinishing() || context.isDestroyed()) {
                    Log.w(TAG, "not showing the card: the activity is gone");
                    return;
                }
                cardShowing = true;
                Log.i(TAG, "showing update card for versionCode " + code);
                try {
                    io.github.abdurazaaqmohammed.ui.common.UpdateCardDialog
                            .show(context, version, code, apkUrl, filename, sha256);
                } catch (Throwable t) {
                    cardShowing = false;
                    Log.w(TAG, "update card failed to show: " + t);
                }
            });
        }
    }

    private static String failureMessage(Context context, Result result) {
        switch (result.failure) {
            case NO_NETWORK:
                return context.getString(R.string.da_update_err_no_network);
            case TIMEOUT:
                return context.getString(R.string.da_update_err_timeout);
            case HTTP:
                return context.getString(R.string.da_update_err_http, result.httpCode);
            case INVALID:
                return context.getString(R.string.da_update_err_bad_manifest);
            case EMPTY:
                return context.getString(R.string.da_update_err_empty);
            default:
                return context.getString(R.string.da_update_err_unknown);
        }
    }

    private static boolean hasNetwork(Context context) {
        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Network active = cm.getActiveNetwork();
                return active != null;
            }
            NetworkInfo info = cm.getActiveNetworkInfo();
            return info != null && info.isConnected();
        } catch (Exception e) {
            return true;
        }
    }

    private static Result fetch(String url) {
        Result result = new Result();
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(true);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Cache-Control", "no-cache");
            conn.setRequestProperty("User-Agent", "DA-Manger");
            int code = conn.getResponseCode();
            result.httpCode = code;
            if (code < 200 || code >= 300) {
                result.failure = Failure.HTTP;
                Log.w(TAG, url + " -> HTTP " + code);
                return result;
            }
            String body = read(conn);
            if (body == null || body.trim().isEmpty()) {
                result.failure = Failure.EMPTY;
                return result;
            }
            result.json = new JSONObject(body);
            result.failure = Failure.NONE;
            return result;
        } catch (SocketTimeoutException e) {
            result.failure = Failure.TIMEOUT;
        } catch (UnknownHostException | ConnectException e) {
            result.failure = Failure.NO_NETWORK;
        } catch (JSONException e) {
            result.failure = Failure.INVALID;
        } catch (Exception e) {
            result.failure = Failure.OTHER;
        } finally {
            if (conn != null) conn.disconnect();
        }
        return result;
    }

    /** Download id of the update that is being fetched right now, -1 when none. */
    public static long getPendingDownloadId(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context)
                .getLong(PREF_PENDING_DOWNLOAD_ID, -1L);
    }

    public static void setPendingDownloadId(Context context, long id) {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putLong(PREF_PENDING_DOWNLOAD_ID, id).apply();
    }

    /** Hides this versionCode until {@code untilMillis}. A newer build ignores it. */
    public static void snooze(Context context, int versionCode, long untilMillis) {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putInt(PREF_SNOOZE_CODE, versionCode)
                .putLong(PREF_SNOOZE_UNTIL, untilMillis).apply();
        Log.i(TAG, "update " + versionCode + " snoozed until " + untilMillis);
    }

    /** True only while the stored snooze is for this exact versionCode and still running. */
    public static boolean isSnoozed(Context context, int versionCode) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        return prefs.getInt(PREF_SNOOZE_CODE, 0) == versionCode
                && System.currentTimeMillis() < prefs.getLong(PREF_SNOOZE_UNTIL, 0L);
    }

    /** versionCode of the running app, 0 when it cannot be read. */
    public static int installedVersionCode(Context context) {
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
        }
    }
}
