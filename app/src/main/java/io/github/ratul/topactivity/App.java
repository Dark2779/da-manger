/*
 *   Copyright (C) 2022 Ratul Hasan
 *
 *   This program is free software: you can redistribute it and/or modify
 *   it under the terms of the GNU General Public License as published by
 *   the Free Software Foundation, either version 3 of the License, or
 *   (at your option) any later version.
 *
 *   This program is distributed in the hope that it will be useful,
 *   but WITHOUT ANY WARRANTY; without even the implied warranty of
 *   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *   GNU General Public License for more details.
 *
 *   You should have received a copy of the GNU General Public License
 *   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package io.github.ratul.topactivity;

import android.app.Activity;
import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.widget.Toast;

import io.github.abdurazaaqmohammed.plugins.packs.PackManager;
import io.github.abdurazaaqmohammed.privilege.api.PrivilegeManager;
import io.github.abdurazaaqmohammed.privilege.backend.DhizukuBackend;
import io.github.abdurazaaqmohammed.privilege.backend.RootBackend;
import io.github.abdurazaaqmohammed.privilege.backend.ShizukuBackend;
import io.github.abdurazaaqmohammed.privilege.internal.Registry;
import io.github.codehasan.colorpicker.extensions.Extensions;

import androidx.core.app.NotificationManagerCompat;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.abdurazaaqmohammed.app.ServiceLocator;
import io.github.abdurazaaqmohammed.data.DexWorkspaceStore;
import io.github.abdurazaaqmohammed.util.misc.AppLogs;
import io.github.ratul.topactivity.manager.NotificationUiManager;
import io.github.ratul.topactivity.ui.ClipboardActivity;
import io.github.abdurazaaqmohammed.util.misc.AppExecutors;

public class App extends Application {

    private static App instance;

    public static final String REPO = "codehasan/Current-Activity";
    public static final String REPO_URL = "https://github.com/" + REPO;

    private ClipboardManager clipboardManager;

    /** The first main-screen resume of this process always checks for an update. */
    private static boolean firstResumeChecked = false;

    public ClipboardManager getClipboardManager() {
        return clipboardManager;
    }

    public static App getInstance() {
        return instance;
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        instance = this;
        AppLogs.install(base);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        io.github.abdurazaaqmohammed.util.misc.SettingsAutoBackupManager.init(this);
        // One-time migration: installs that shipped before the default was fixed
        // stored checkForUpdates=false, which silently disabled the automatic
        // check forever. Flip it on exactly once; after this the toggle is the
        // user's and is never touched again.
        try {
            android.content.SharedPreferences updatePrefs =
                    androidx.preference.PreferenceManager.getDefaultSharedPreferences(this);
            if (!updatePrefs.getBoolean("updateCheckDefaultMigrated", false)) {
                updatePrefs.edit()
                        .putBoolean("checkForUpdates", true)
                        .putBoolean("updateCheckDefaultMigrated", true)
                        .apply();
            }
        } catch (Exception ignored) {
        }
        // In-app update check on every foreground entry, not only on a cold
        // start. A process that stays in memory never runs the launch hook
        // again, which is why the update only appeared after a manual check.
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity activity, android.os.Bundle state) {
            }

            @Override
            public void onActivityStarted(Activity activity) {
            }

            @Override
            public void onActivityResumed(final Activity activity) {
                if (!(activity instanceof androidx.appcompat.app.AppCompatActivity)) return;
                if (!(activity instanceof io.github.abdurazaaqmohammed.ui.main.MainActivity)) return;
                try {
                    android.content.SharedPreferences prefs =
                            androidx.preference.PreferenceManager.getDefaultSharedPreferences(activity);
                    if (!prefs.getBoolean("checkForUpdates", true)) return;
                    boolean firstOfProcess = !firstResumeChecked;
                    firstResumeChecked = true;
                    if (!firstOfProcess) {
                        long now = System.currentTimeMillis();
                        long last = prefs.getLong("lastAutoUpdateCheckAt", 0L);
                        if (now - last < 20L * 60L * 1000L) return;
                        prefs.edit().putLong("lastAutoUpdateCheckAt", now).apply();
                    }
                    activity.getWindow().getDecorView().postDelayed(() -> {
                        try {
                            io.github.abdurazaaqmohammed.util.misc.UpdateUtil.checkForUpdates(
                                    false, (androidx.appcompat.app.AppCompatActivity) activity);
                        } catch (Exception ignored) {
                        }
                    }, 1500L);
                } catch (Exception ignored) {
                }
            }

            @Override
            public void onActivityPaused(Activity activity) {
            }

            @Override
            public void onActivityStopped(Activity activity) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity activity, android.os.Bundle state) {
            }

            @Override
            public void onActivityDestroyed(Activity activity) {
            }
        });

        ServiceLocator.init(this);
        // APK tools can be opened directly without starting MainActivity first.
        io.github.abdurazaaqmohammed.data.prefs.UiPrefs.frameworkDir(this);
        io.github.abdurazaaqmohammed.feature.webpreview.detector.WebProjectDetector.initAsync(this);
        try {
            DexWorkspaceStore.initialize(getFilesDir());
        } catch (java.io.IOException ignored) {
        }
        // Privilege layer (M3/M4): register the available backends. Selection
        // order lives in Registry: DHIZUKU > SHIZUKU > ROOT > NONE.
        Registry.register(DhizukuBackend.get());
        Registry.register(ShizukuBackend.get());
        Registry.register(RootBackend.get());
        // Cold-start optimization: each pack costs an asset read, a signature
        // check (PackageManager IPC), a resources.arsc parse and a
        // DexClassLoader dexopt. None of it is needed before first paint;
        // ToolsHub rebuilds its list in onResume, so late arrival is picked up.
        AppExecutors.io().execute(() -> {
            try {
                // Tools (except a few built-ins like Storage Manager) ship as
                // downloadable packs now; load whatever the user installed.
                PackManager.loadInstalledPacks(this);
            } catch (Exception ignored) {
            }
        });
        AppExecutors.io().execute(() -> {
            try {
                // Allow a restored task to claim its existing workspace before orphan cleanup.
                Thread.sleep(60_000);
                DexWorkspaceStore.cleanup(getFilesDir(), getCacheDir());
                PrivilegeManager.Staging.cleanup(this, 60L * 60L * 1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        clipboardManager = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    NotificationUiManager.CHANNEL_ID,
                    getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription(getString(R.string.notification_channel_description));
            NotificationManagerCompat.from(this).createNotificationChannel(channel);
        }
    }

    public static void copyString(Context context, String str, String msg) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            instance.clipboardManager.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), str));
        } else {
            try {
                context.startActivity(new Intent(context, ClipboardActivity.class)
                        .putExtra(Intent.EXTRA_TEXT, str)
                        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e) {
                // Launching an activity from the background can be blocked by the
                // system; writing the clip directly always works (only *reading*
                // the clipboard is background-restricted), so fall back to that
                // instead of crashing.
                try {
                    instance.clipboardManager.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.app_name), str));
                } catch (Exception ignored) {
                }
            }
        }
        showToast(context, msg);
    }

    public static void showToast(Context context, String message) {
        try {
            Extensions.showMessage((Activity) context, message);
        } catch (Exception ignored) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
        }
    }
}
