package io.github.abdurazaaqmohammed.util.io;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.app.NotificationCompat;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.abdurazaaqmohammed.ui.main.MainActivity;

/**
 * The one place that builds operation notifications.
 *
 * <p>There is a single ongoing notification for whatever is running, owned by
 * {@link io.github.abdurazaaqmohammed.util.misc.BackgroundOperationService} as
 * its foreground notification. Building it here keeps the progress text, the
 * cancel action and the tap target in one place, and keeps the dialog and the
 * notification from reporting the same operation twice.
 */
public final class OperationNotifier {

    /** Notification id the foreground service uses for its single notification. */
    public static final int FOREGROUND_ID = 990;
    private static final String CHANNEL_PROGRESS = "progress_channel";
    private static final String CHANNEL_RESULTS = "operation_results";
    private static int nextResultId = 20000;

    private OperationNotifier() {
    }

    public static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        NotificationChannel progress = new NotificationChannel(CHANNEL_PROGRESS,
                context.getString(R.string.notif_channel_progress), NotificationManager.IMPORTANCE_LOW);
        progress.setShowBadge(false);
        manager.createNotificationChannel(progress);
        NotificationChannel results = new NotificationChannel(CHANNEL_RESULTS,
                context.getString(R.string.da_op_results_channel), NotificationManager.IMPORTANCE_DEFAULT);
        manager.createNotificationChannel(results);
    }

    /**
     * Repaints the ongoing notification in place.
     *
     * <p>Updating by id keeps the notification the service already owns as its
     * foreground notification, so a refresh never has to start anything.
     */
    public static void notifyProgress(Context context, ProgressManager operation) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        try {
            manager.notify(FOREGROUND_ID, operation == null
                    ? buildIdle(context) : buildProgress(context, operation));
        } catch (RuntimeException ignored) {
        }
    }

    /** The ongoing notification for a running operation. */
    public static Notification buildProgress(Context context, ProgressManager operation) {
        ensureChannels(context);
        Intent restore = new Intent(context, MainActivity.class)
                .setAction("io.github.abdurazaaqmohammed.RESTORE_PROGRESS")
                .putExtra("restore_progress", true)
                .putExtra("operation_id", operation.operationId())
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        PendingIntent content = PendingIntent.getActivity(context, operation.operationId(), restore,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        String title = operation.notificationTitle(context);
        String body = operation.notificationBody(context);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(content)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setPriority(NotificationCompat.PRIORITY_LOW);

        if (operation.notificationDeterminate()) {
            builder.setProgress(operation.notificationBarMax(), operation.notificationBarValue(), false);
        } else {
            builder.setProgress(0, 0, true);
        }

        if (operation.notificationControllable()) {
            builder.addAction(0, context.getString(operation.notificationPaused()
                            ? R.string.resume : R.string.progress_pause),
                    action(context, ProgressActionReceiver.ACTION_TOGGLE_PAUSE,
                            operation.operationId(), 1));
            builder.addAction(0, context.getString(R.string.cancel),
                    action(context, ProgressActionReceiver.ACTION_CANCEL,
                            operation.operationId(), 2));
        }
        return builder.build();
    }

    /** Fallback for the few moments the service runs with nothing left to show. */
    public static Notification buildIdle(Context context) {
        ensureChannels(context);
        Intent restore = new Intent(context, MainActivity.class)
                .putExtra("restore_progress", true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        PendingIntent content = PendingIntent.getActivity(context, FOREGROUND_ID, restore,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(context.getString(R.string.background_operations))
                .setContentText(context.getString(R.string.background_operations_message))
                .setContentIntent(content)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }

    /**
     * Tells the user how an operation ended when they were not watching it.
     *
     * <p>Only called for operations that had gone to the background; a finished
     * operation whose dialog was on screen already reported itself there.
     */
    public static void postResult(Context context, ProgressManager operation, boolean cancelled) {
        ensureChannels(context);
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        Intent open = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        PendingIntent content = PendingIntent.getActivity(context, FOREGROUND_ID + 1, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        String label = operation.notificationLabel(context);
        String detail = operation.notificationDetail(context);
        String title = context.getString(cancelled ? R.string.da_op_cancelled_title
                : R.string.da_op_finished_title, label);
        String text = cancelled
                ? context.getString(R.string.da_op_cancelled_text)
                : (detail.isEmpty() ? context.getString(R.string.da_op_finished_text)
                        : context.getString(R.string.da_op_finished_text_with_target, detail));

        Notification notification = new NotificationCompat.Builder(context, CHANNEL_RESULTS)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(content)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .build();
        try {
            manager.notify(nextResultId++, notification);
        } catch (RuntimeException ignored) {
        }
    }

    private static PendingIntent action(Context context, String action, int operationId, int slot) {
        Intent intent = new Intent(context, ProgressActionReceiver.class);
        intent.setAction(action);
        intent.putExtra("operation_id", operationId);
        return PendingIntent.getBroadcast(context, operationId * 4 + slot, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
