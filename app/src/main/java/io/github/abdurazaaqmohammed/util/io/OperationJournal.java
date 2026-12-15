package io.github.abdurazaaqmohammed.util.io;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Durable record of the operations that are running right now.
 *
 * <p>The record deliberately outlives the process. If Android kills the app in
 * the middle of a copy, an extract or an APK rebuild, the next launch can tell
 * the user which operation was cut off instead of showing a clean state that
 * pretends it finished.
 *
 * <p>Each record carries the id of the process that wrote it. A record left
 * behind by an earlier process is therefore proof that the operation did not
 * finish, and it is consumed once so the notice appears exactly once.
 */
public final class OperationJournal {

    private static final String PREFS = "da_operation_journal";
    private static final String KEY_PREFIX = "op_";
    private static final String FIELD_SEPARATOR = "\u0001";

    /** Identifies this process. A record from another session means the process died. */
    private static final String SESSION = UUID.randomUUID().toString();

    private static final int REQUEST_NOTIFICATIONS = 4711;
    private static boolean permissionAsked;

    private OperationJournal() {
    }

    /** One operation that was running when the previous process ended. */
    public static final class Entry {
        public final String label;
        public final String detail;
        public final long startedAt;

        Entry(String label, String detail, long startedAt) {
            this.label = label;
            this.detail = detail;
            this.startedAt = startedAt;
        }

        /** What the user sees: the operation name plus the file or paths it touched. */
        public String describe() {
            if (detail == null || detail.isEmpty()) return label == null ? "" : label;
            if (label == null || label.isEmpty()) return detail;
            return label + " — " + detail;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Records an operation as running, so a process death leaves a trace. */
    public static void begin(Context context, int id, String label, String detail) {
        if (context == null) return;
        try {
            String value = SESSION + FIELD_SEPARATOR + System.currentTimeMillis()
                    + FIELD_SEPARATOR + safe(label) + FIELD_SEPARATOR + safe(detail);
            prefs(context).edit().putString(KEY_PREFIX + id, value).apply();
        } catch (RuntimeException ignored) {
        }
    }

    /** Clears the record once the operation ended, whether it finished or was cancelled. */
    public static void end(Context context, int id) {
        if (context == null) return;
        try {
            prefs(context).edit().remove(KEY_PREFIX + id).apply();
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * Returns the operations a previous process left running, and forgets them.
     *
     * <p>An empty list is the normal case: every operation that ended cleanly
     * removed its own record.
     */
    public static List<Entry> takeInterrupted(Context context) {
        List<Entry> out = new ArrayList<>();
        if (context == null) return out;
        SharedPreferences preferences;
        try {
            preferences = prefs(context);
        } catch (RuntimeException ignored) {
            return out;
        }
        SharedPreferences.Editor editor = null;
        for (Map.Entry<String, ?> raw : preferences.getAll().entrySet()) {
            String key = raw.getKey();
            if (!key.startsWith(KEY_PREFIX) || !(raw.getValue() instanceof String)) continue;
            String[] parts = ((String) raw.getValue()).split(FIELD_SEPARATOR, -1);
            if (parts.length < 4) continue;
            if (SESSION.equals(parts[0])) continue; // still ours: the operation is alive
            long startedAt = 0L;
            try {
                startedAt = Long.parseLong(parts[1]);
            } catch (NumberFormatException ignored) {
            }
            out.add(new Entry(parts[2], parts[3], startedAt));
            if (editor == null) editor = preferences.edit();
            editor.remove(key);
        }
        if (editor != null) editor.apply();
        return out;
    }

    /**
     * Asks for the notification permission the first time a long operation runs.
     *
     * <p>The operation itself does not depend on the answer: a foreground service
     * keeps running without the permission, its notification is just not shown.
     * Asking here means the prompt arrives while the user is already looking at
     * a progress dialog, which is the one moment it makes sense.
     */
    public static void requestNotificationPermission(Activity activity) {
        if (activity == null || Build.VERSION.SDK_INT < 33) return;
        if (permissionAsked) return;
        permissionAsked = true;
        try {
            if (ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED) {
                return;
            }
            ActivityCompat.requestPermissions(activity,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQUEST_NOTIFICATIONS);
        } catch (RuntimeException ignored) {
        }
    }

    /** Whether the operation notification can actually be shown right now. */
    public static boolean canPostNotifications(Context context) {
        if (context == null) return false;
        try {
            return androidx.core.app.NotificationManagerCompat.from(context)
                    .areNotificationsEnabled();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static String safe(String value) {
        if (value == null) return "";
        return value.replace(FIELD_SEPARATOR, " ");
    }
}
