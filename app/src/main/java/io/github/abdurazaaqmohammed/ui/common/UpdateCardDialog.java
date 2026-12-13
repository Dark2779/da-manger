package io.github.abdurazaaqmohammed.ui.common;

import android.app.Dialog;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import java.io.File;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.abdurazaaqmohammed.feature.apk.InstallUtil;
import io.github.abdurazaaqmohammed.util.misc.UpdateInstaller;
import io.github.abdurazaaqmohammed.util.misc.UpdateUtil;

/**
 * Compact update card: a small transparent rectangle holding the DA Manger
 * logo, the word "تحديث", a determinate progress bar and the percentage. The
 * download starts as soon as the card appears; when it reaches 100% the APK is
 * hash-checked and the system installer is opened. Nothing is painted behind
 * the logo, so the app behind the card shows through.
 *
 * A missing "install unknown apps" permission is asked for explicitly, with a
 * button that opens this app's own settings screen, and the install resumes by
 * itself when the permission is granted - the APK is never downloaded twice.
 */
public final class UpdateCardDialog {

    private UpdateCardDialog() {
    }

    public static void show(final AppCompatActivity activity, final String version,
                            final String apkUrl, final String fileName, final String sha256) {
        boolean night = (activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

        final int textColor = night ? 0xFFF5F5F7 : 0xFF141418;
        final int shadowColor = night ? 0xCC000000 : 0xCCFFFFFF;
        final int dimColor = night ? 0xFFB9B9C0 : 0xFF5A5A63;

        final float density = activity.getResources().getDisplayMetrics().density;
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout root = new FrameLayout(activity);
        root.setBackgroundColor(Color.TRANSPARENT);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(density, 10), dp(density, 6), dp(density, 10), dp(density, 6));

        ImageView logo = new ImageView(activity);
        logo.setImageResource(R.mipmap.ic_launcher);
        logo.setAdjustViewBounds(true);
        LinearLayout.LayoutParams logoParams = new LinearLayout.LayoutParams(dp(density, 58), dp(density, 58));
        box.addView(logo, logoParams);

        final TextView label = new TextView(activity);
        label.setText(R.string.da_update_label);
        label.setTextColor(textColor);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setShadowLayer(6f, 0f, 1f, shadowColor);
        label.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = dp(density, 6);
        box.addView(label, labelParams);

        final ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        int accent = accentColor(activity);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(
                night ? 0x66FFFFFF : 0x33000000));
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(density, 6));
        barParams.topMargin = dp(density, 10);
        box.addView(bar, barParams);

        final TextView percent = new TextView(activity);
        percent.setTextColor(textColor);
        percent.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        percent.setShadowLayer(5f, 0f, 1f, shadowColor);
        percent.setGravity(Gravity.CENTER);
        percent.setText(activity.getString(R.string.da_update_percent, 0));
        LinearLayout.LayoutParams percentParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        percentParams.topMargin = dp(density, 4);
        box.addView(percent, percentParams);

        final TextView message = new TextView(activity);
        message.setTextColor(dimColor);
        message.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        message.setShadowLayer(5f, 0f, 1f, shadowColor);
        message.setGravity(Gravity.CENTER);
        message.setVisibility(View.GONE);
        LinearLayout.LayoutParams messageParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        messageParams.topMargin = dp(density, 6);
        box.addView(message, messageParams);

        final TextView action = new TextView(activity);
        action.setTextColor(0xFFFFFFFF);
        action.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        action.setGravity(Gravity.CENTER);
        action.setPadding(dp(density, 16), dp(density, 8), dp(density, 16), dp(density, 8));
        GradientDrawable actionBg = new GradientDrawable();
        actionBg.setColor(accent);
        actionBg.setCornerRadius(dp(density, 10));
        action.setBackground(actionBg);
        action.setVisibility(View.GONE);
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionParams.topMargin = dp(density, 8);
        box.addView(action, actionParams);

        root.addView(box, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setContentView(root);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams();
            lp.copyFrom(window.getAttributes());
            lp.width = dp(density, 220);
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.dimAmount = 0.25f;
            window.setAttributes(lp);
        }
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();

        final Handler handler = new Handler(Looper.getMainLooper());
        final Runnable[] permissionWatch = new Runnable[1];

        final Runnable[] startDownload = new Runnable[1];
        final Runnable installNow = () -> {
            File apk = UpdateInstaller.apkFile(activity, fileName);
            if (!apk.isFile()) {
                showError(activity, message, action, R.string.da_update_err_file_missing, startDownload[0]);
                return;
            }
            try {
                label.setText(R.string.da_update_installing);
                bar.setProgress(100);
                percent.setText(activity.getString(R.string.da_update_percent, 100));
                InstallUtil.installApk(activity, apk);
                PreferenceManager.getDefaultSharedPreferences(activity).edit()
                        .putString(UpdateUtil.PREF_LAST_VER_CHECKED, version).apply();
                UpdateUtil.setPendingDownloadId(activity, -1L);
                handler.postDelayed(dialog::dismiss, 900);
            } catch (Exception e) {
                showError(activity, message, action, R.string.da_update_err_install, startDownload[0]);
            }
        };

        startDownload[0] = () -> {
            message.setVisibility(View.GONE);
            action.setVisibility(View.GONE);
            label.setText(R.string.da_update_label);
            bar.setProgress(0);
            percent.setText(activity.getString(R.string.da_update_percent, 0));
            final long downloadId;
            try {
                downloadId = UpdateInstaller.start(activity, apkUrl, fileName);
            } catch (Exception e) {
                showError(activity, message, action, R.string.da_update_err_download, startDownload[0]);
                return;
            }
            UpdateInstaller.poll(activity, downloadId, sha256, new UpdateInstaller.Listener() {
                @Override
                public void onProgress(int p) {
                    bar.setProgress(p);
                    percent.setText(activity.getString(R.string.da_update_percent, p));
                }

                @Override
                public void onReady(File apk) {
                    percent.setText(activity.getString(R.string.da_update_percent, 100));
                    bar.setProgress(100);
                    if (!InstallUtil.canInstallPackages(activity)) {
                        showPermission(activity, message, action, handler, permissionWatch, installNow);
                        return;
                    }
                    installNow.run();
                }

                @Override
                public void onError(String reason) {
                    int text = R.string.da_update_err_download;
                    if ("hash_mismatch".equals(reason)) text = R.string.da_update_err_hash;
                    else if ("file_missing".equals(reason)) text = R.string.da_update_err_file_missing;
                    showError(activity, message, action, text, startDownload[0]);
                }
            });
        };

        startDownload[0].run();
    }

    private static void showPermission(final AppCompatActivity activity, TextView message,
                                       TextView action, final Handler handler,
                                       final Runnable[] permissionWatch, final Runnable installNow) {
        message.setText(R.string.da_update_perm_needed);
        message.setVisibility(View.VISIBLE);
        action.setText(R.string.da_update_open_settings);
        action.setVisibility(View.VISIBLE);
        action.setOnClickListener(v -> {
            try {
                activity.startActivity(InstallUtil.unknownAppSourcesSettings(activity));
            } catch (Exception ignored) {
            }
        });
        permissionWatch[0] = new Runnable() {
            int tries = 0;

            @Override
            public void run() {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (InstallUtil.canInstallPackages(activity)) {
                    message.setVisibility(View.GONE);
                    action.setVisibility(View.GONE);
                    installNow.run();
                    return;
                }
                if (++tries < 150) handler.postDelayed(this, 700);
            }
        };
        handler.postDelayed(permissionWatch[0], 700);
    }

    private static void showError(AppCompatActivity activity, TextView message, TextView action,
                                  int textRes, final Runnable retry) {
        message.setText(textRes);
        message.setVisibility(View.VISIBLE);
        action.setText(R.string.da_update_retry);
        action.setVisibility(View.VISIBLE);
        action.setOnClickListener(v -> retry.run());
    }

    private static int accentColor(AppCompatActivity activity) {
        TypedValue value = new TypedValue();
        if (activity.getTheme().resolveAttribute(androidx.appcompat.R.attr.colorAccent, value, true)) {
            return value.data;
        }
        return 0xFF3D7BFF;
    }

    private static int dp(float density, int value) {
        return (int) (value * density + 0.5f);
    }
}
