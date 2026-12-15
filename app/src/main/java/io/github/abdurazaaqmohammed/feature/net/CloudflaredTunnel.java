package io.github.abdurazaaqmohammed.feature.net;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runs cloudflared as a child process and reports the public URL it prints.
 *
 * <p>The binary ships inside the APK as a bundled native library and is started
 * from the native library directory. That is not a style choice: since Android
 * 10 an app may not execute a file it wrote into its own storage, so a binary
 * downloaded at first use would land, chmod fine and then fail with permission
 * denied on exec. This app already runs its bundled tools the same way.
 */
public final class CloudflaredTunnel {

    /** Where the tunnel is in its life cycle. */
    public enum State { IDLE, STARTING, RUNNING, STOPPING, FAILED }

    public interface Listener {
        void onTunnelState(State state, String url, String message);
    }

    private static final Pattern URL_PATTERN =
            Pattern.compile("https://[a-z0-9-]+\\.trycloudflare\\.com");
    private static final String BINARY_NAME = "libcloudflared.so";

    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static volatile State state = State.IDLE;
    private static volatile String url;
    private static volatile String message;
    private static volatile int port;
    private static Process process;
    private static Thread reader;

    private CloudflaredTunnel() {
    }

    /** The bundled binary, or null when this build or device cannot run it. */
    public static File binary(Context context) {
        try {
            File file = new File(context.getApplicationInfo().nativeLibraryDir, BINARY_NAME);
            return file.isFile() ? file : null;
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** Whether a tunnel can be started at all on this device. */
    public static boolean isAvailable(Context context) {
        return binary(context) != null;
    }

    public static State state() {
        return state;
    }

    public static String url() {
        return url;
    }

    public static String message() {
        return message;
    }

    public static int port() {
        return port;
    }

    public static void addListener(Listener listener) {
        if (listener != null && !LISTENERS.contains(listener)) LISTENERS.add(listener);
    }

    public static void removeListener(Listener listener) {
        LISTENERS.remove(listener);
    }

    private static void publish(State newState, String newUrl, String newMessage) {
        state = newState;
        url = newUrl;
        message = newMessage;
        final State s = newState;
        final String u = newUrl;
        final String m = newMessage;
        MAIN.post(() -> {
            for (Listener listener : new ArrayList<>(LISTENERS)) {
                try {
                    listener.onTunnelState(s, u, m);
                } catch (RuntimeException ignored) {
                }
            }
        });
    }

    /** Starts the tunnel for a local port. Returns false when it could not start. */
    public static synchronized boolean start(Context context, int localPort) {
        if (state == State.STARTING || state == State.RUNNING) return true;
        File binary = binary(context);
        if (binary == null) {
            publish(State.FAILED, null, "cloudflared is not bundled for this device");
            return false;
        }
        if (localPort < 1 || localPort > 65535) {
            publish(State.FAILED, null, "port out of range");
            return false;
        }
        port = localPort;
        publish(State.STARTING, null, "starting cloudflared");
        try {
            ProcessBuilder builder = new ProcessBuilder(binary.getAbsolutePath(),
                    "tunnel", "--no-autoupdate", "--url", "http://127.0.0.1:" + localPort);
            builder.redirectErrorStream(true);
            process = builder.start();
        } catch (Exception e) {
            publish(State.FAILED, null, describe(e));
            process = null;
            return false;
        }
        reader = new Thread(() -> readOutput(context), "cloudflared-output");
        reader.setDaemon(true);
        reader.start();
        return true;
    }

    private static void readOutput(Context context) {
        Process current = process;
        if (current == null) return;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(current.getInputStream()))) {
            String line;
            while ((line = in.readLine()) != null) {
                if (TextUtils.isEmpty(url)) {
                    Matcher matcher = URL_PATTERN.matcher(line);
                    if (matcher.find()) {
                        publish(State.RUNNING, matcher.group(), "tunnel is up");
                        TunnelService.refreshNotification(context);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        // The reader ends when the process does.
        int exit = -1;
        try {
            exit = current.waitFor();
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        if (state == State.STOPPING || state == State.IDLE) {
            publish(State.IDLE, null, "stopped");
        } else if (exit != 0) {
            publish(State.FAILED, null, "cloudflared exited with code " + exit);
        } else {
            publish(State.IDLE, null, "cloudflared exited");
        }
        process = null;
        TunnelService.refreshNotification(context);
    }

    /** Stops the child process. Safe to call when nothing is running. */
    public static synchronized void stop(Context context) {
        Process current = process;
        if (current == null) {
            publish(State.IDLE, null, "stopped");
            return;
        }
        publish(State.STOPPING, url, "stopping");
        try {
            current.destroy();
            final Process dying = current;
            MAIN.postDelayed(() -> {
                try {
                    dying.destroyForcibly();
                } catch (RuntimeException ignored) {
                }
            }, 1500L);
        } catch (RuntimeException ignored) {
        }
    }

    private static String describe(Exception e) {
        String text = e.getMessage();
        return TextUtils.isEmpty(text) ? e.getClass().getSimpleName() : text;
    }
}
