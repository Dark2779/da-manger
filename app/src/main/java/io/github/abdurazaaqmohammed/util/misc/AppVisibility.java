package io.github.abdurazaaqmohammed.util.misc;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

/**
 * Tracks whether any activity of this app is visible right now.
 *
 * <p>Long operations need to know this for one reason: the progress dialog is
 * the only control surface while the app is open, and the notification is the
 * only one once it is not. Keeping both on screen at the same time would
 * report the same work twice, so the notification is posted only while the app
 * is in the background.
 */
public final class AppVisibility implements Application.ActivityLifecycleCallbacks {

    private static int resumed;
    private static volatile boolean installed;

    private AppVisibility() {
    }

    public static void install(Application application) {
        if (installed || application == null) return;
        installed = true;
        try {
            application.registerActivityLifecycleCallbacks(new AppVisibility());
        } catch (RuntimeException ignored) {
        }
    }

    public static boolean isForeground() {
        return resumed > 0;
    }

    @Override public void onActivityCreated(Activity activity, Bundle savedInstanceState) {}
    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivityDestroyed(Activity activity) {}

    @Override
    public void onActivityResumed(Activity activity) {
        resumed++;
    }

    @Override
    public void onActivityPaused(Activity activity) {
        if (resumed > 0) resumed--;
    }
}
