package io.github.abdurazaaqmohammed.feature.net;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.abdurazaaqmohammed.util.misc.ForegroundServices;

/**
 * Keeps the public tunnel alive while the app is not on screen.
 *
 * <p>A quick tunnel is a child process; without a foreground service Android
 * would kill it as soon as the app leaves the foreground. The notification
 * carries the public URL and a stop action, so the tunnel can be ended without
 * hunting for the screen that started it.
 */
public final class TunnelService extends Service {

    public static final String ACTION_START =
            "io.github.abdurazaaqmohammed.tunnel.START";
    public static final String ACTION_STOP =
            "io.github.abdurazaaqmohammed.tunnel.STOP";
    public static final String EXTRA_PORT = "port";

    private static final int NOTIFICATION_ID = 991;
    private static final String CHANNEL = "public_tunnel";
    private static volatile boolean running;

    public static boolean isRunning() {
        return running;
    }

    public static void start(Context context, int port) {
        if (context == null) return;
        try {
            Intent intent = new Intent(context.getApplicationContext(), TunnelService.class)
                    .setAction(ACTION_START)
                    .putExtra(EXTRA_PORT, port);
            ContextCompat.startForegroundService(context.getApplicationContext(), intent);
        } catch (RuntimeException ignored) {
        }
    }

    public static void stop(Context context) {
        if (context == null) return;
        try {
            Intent intent = new Intent(context.getApplicationContext(), TunnelService.class)
                    .setAction(ACTION_STOP);
            ContextCompat.startForegroundService(context.getApplicationContext(), intent);
        } catch (RuntimeException ignored) {
        }
    }

    /** Repaints the notification after the tunnel state changed. */
    static void refreshNotification(Context context) {
        if (!running || context == null) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null) return;
        try {
            manager.notify(NOTIFICATION_ID, build(context));
        } catch (RuntimeException ignored) {
        }
    }

    private static Notification build(Context context) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = context.getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(new NotificationChannel(CHANNEL,
                        context.getString(R.string.da_tunnel_channel),
                        NotificationManager.IMPORTANCE_LOW));
            }
        }
        Intent open = new Intent(context, TunnelActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        PendingIntent content = PendingIntent.getActivity(context, NOTIFICATION_ID, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stopIntent = PendingIntent.getService(context, NOTIFICATION_ID + 1,
                new Intent(context, TunnelService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        String url = CloudflaredTunnel.url();
        String text;
        switch (CloudflaredTunnel.state()) {
            case RUNNING:
                text = url == null ? context.getString(R.string.da_tunnel_starting)
                        : url;
                break;
            case STARTING:
                text = context.getString(R.string.da_tunnel_starting);
                break;
            case FAILED:
                text = context.getString(R.string.da_tunnel_failed_notification,
                        CloudflaredTunnel.message() == null ? "" : CloudflaredTunnel.message());
                break;
            default:
                text = context.getString(R.string.da_tunnel_stopped);
                break;
        }
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(context.getString(R.string.da_tunnel_title))
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(content)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setPriority(NotificationCompat.PRIORITY_LOW);
        if (url != null && CloudflaredTunnel.state() == CloudflaredTunnel.State.RUNNING) {
            builder.addAction(0, context.getString(R.string.da_tunnel_copy),
                    copyIntent(context, url));
        }
        builder.addAction(0, context.getString(R.string.da_tunnel_stop), stopIntent);
        return builder.build();
    }

    private static PendingIntent copyIntent(Context context, String url) {
        Intent copy = new Intent(context, TunnelActivity.class)
                .setAction(TunnelActivity.ACTION_COPY_URL)
                .putExtra(TunnelActivity.EXTRA_URL, url)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        return PendingIntent.getActivity(context, NOTIFICATION_ID + 2, copy,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            CloudflaredTunnel.stop(this);
            running = false;
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        running = true;
        ForegroundServices.start(this, NOTIFICATION_ID, build(this),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        if (ACTION_START.equals(action) && intent != null) {
            int port = intent.getIntExtra(EXTRA_PORT, 0);
            CloudflaredTunnel.start(this, port);
        } else if (CloudflaredTunnel.state() == CloudflaredTunnel.State.IDLE) {
            // Started only to repaint, with nothing running: nothing to keep alive.
            running = false;
            stopForeground(true);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        running = false;
        super.onDestroy();
    }
}
