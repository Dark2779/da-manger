package io.github.abdurazaaqmohammed.util.misc;

import io.github.abdurazaaqmohammed.util.io.OperationNotifier;
import io.github.abdurazaaqmohammed.util.io.ProgressManager;

import android.app.Notification;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import androidx.core.content.ContextCompat;

/**
 * Keeps long operations alive while the app is not on screen.
 *
 * <p>File work runs on worker threads owned by {@link ProgressManager}, so the
 * work itself does not need an activity. What it does need is a process that
 * Android will not reclaim: this service is that anchor, started as soon as a
 * controllable operation begins rather than only when the progress dialog is
 * hidden. Swiping the app away therefore leaves the operation running, and the
 * single ongoing notification is the way back to it.
 */
public final class BackgroundOperationService extends Service {

    /** Rebuilds the notification from the current state of the running operations. */
    public static final String ACTION_REFRESH =
            "io.github.abdurazaaqmohammed.operations.REFRESH";

    private PowerManager.WakeLock wakeLock;
    /** True between the first startForeground and onDestroy. */
    private static volatile boolean running;

    /** Starts the service if it is not already up. Returns false only if the OS refuses. */
    public static boolean ensureRunning(Context context) {
        if (context == null) return false;
        try {
            ContextCompat.startForegroundService(context.getApplicationContext(),
                    new Intent(context.getApplicationContext(), BackgroundOperationService.class));
            return true;
        } catch (RuntimeException refused) {
            return false;
        }
    }

    /** Asks a running service to repaint its notification. */
    public static void refresh(Context context) {
        if (context == null) return;
        if (!running) {
            ensureRunning(context);
            return;
        }
        // Repainting by id avoids starting a service from the background just to
        // move a progress bar; the notification already belongs to this service.
        OperationNotifier.notifyProgress(context.getApplicationContext(),
                ProgressManager.notificationTarget());
    }

    /** Stops the service once nothing is left to keep alive. */
    public static void stopIfIdle(Context context) {
        if (context == null) return;
        if (ProgressManager.hasLiveOperations()) return;
        try {
            context.getApplicationContext()
                    .stopService(new Intent(context.getApplicationContext(), BackgroundOperationService.class));
        } catch (RuntimeException ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification notification;
        ProgressManager operation = ProgressManager.notificationTarget();
        if (operation != null) {
            notification = OperationNotifier.buildProgress(this, operation);
        } else {
            notification = OperationNotifier.buildIdle(this);
        }
        ForegroundServices.start(this, OperationNotifier.FOREGROUND_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        running = true;
        acquireWakeLock();

        if (!ProgressManager.hasLiveOperations()) {
            stopSelf();
        }
        return START_NOT_STICKY; // Process death cannot safely replay file operations.
    }

    @Override
    public void onTimeout(int startId, int foregroundServiceType) {
        ProgressManager.cancelAll();
        stopSelf();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        running = false;
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        super.onDestroy();
    }

    private void acquireWakeLock() {
        if (wakeLock != null) return;
        PowerManager power = getSystemService(PowerManager.class);
        if (power == null) return;
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                getPackageName() + ":file-operations");
        wakeLock.setReferenceCounted(false);
        // Same upper bound as Android's data-sync service quota. The lock is
        // released as soon as the last operation ends and the service stops.
        wakeLock.acquire(6L * 60 * 60 * 1000);
    }
}
