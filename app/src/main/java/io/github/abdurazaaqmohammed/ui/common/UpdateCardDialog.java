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
 * download starts as soon as the card appears and is done by the app itself,
 * so a failure can say what actually failed. If the project's storage host
 * fails, the same APK is fetched from the GitHub mirror before giving up.
 *
 * A missing "install unknown apps" permission is asked for explicitly, with a
 * button that opens this app's own settings screen, and the install resumes by
 * itself when the permission is granted - the APK is never downloaded twice.
 */
public final class UpdateCardDialog {

    private UpdateCardDialog() {
    }

    public static void show(final AppCompatActivity activity, final String version, final int versionCode,
                            final String apkUrl, final String fileName, final String sha256) {
        boolean night = (activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

        final int textColor = night ? 0xFFF5F5F7 : 0xFF141418;
        final int shadowColor = night ? 0x66000000 : 0x33FFFFFF;
        final int dimColor = night ? 0xFFC9C9D0 : 0xFF4E4E57;
        // A readable surface: soft translucent fill that follows the theme plus a
        // hairline stroke, so the logo and the text stay legible over whatever is
        // behind the card without turning into an opaque block.
        final int surfaceColor = night ? 0xE61B1D23 : 0xEAF7F8FB;
        final int strokeColor = night ? 0x33FFFFFF : 0x1F000000;

        final float density = activity.getResources().getDisplayMetrics().density;
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout root = new FrameLayout(activity);
        root.setBackgroundColor(Color.TRANSPARENT);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(density, 16), dp(density, 16), dp(density, 16), dp(density, 16));
        // One drawable, no child view: the soft rainbow from the approved artwork is
        // blended into the translucent surface, so the card measures to its content.
        // (A MATCH_PARENT child inside a WRAP_CONTENT FrameLayout made the card
        // stretch to the whole dialog height on the device.)
        GradientDrawable cardBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                blendStops(night ? 0x1B1D23 : 0xF7F8FB));
        cardBg.setCornerRadius(dp(density, 22));
        cardBg.setStroke(Math.max(1, dp(density, 1)), strokeColor);
        box.setBackground(cardBg);
        box.setElevation(dp(density, 8));


        ImageView logo = new ImageView(activity);
        logo.setImageResource(R.mipmap.ic_launcher);
        logo.setAdjustViewBounds(true);
        box.addView(logo, new LinearLayout.LayoutParams(dp(density, 58), dp(density, 58)));

        final TextView label = new TextView(activity);
        label.setText(R.string.da_update_label);
        label.setTextColor(textColor);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setShadowLayer(2f, 0f, 1f, shadowColor);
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
        percent.setShadowLayer(2f, 0f, 1f, shadowColor);
        percent.setGravity(Gravity.CENTER);
        percent.setText(activity.getString(R.string.da_update_percent, 0));
        LinearLayout.LayoutParams percentParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        percentParams.topMargin = dp(density, 4);
        box.addView(percent, percentParams);

        final TextView message = new TextView(activity);
        message.setTextColor(dimColor);
        message.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        message.setShadowLayer(2f, 0f, 1f, shadowColor);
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
            lp.width = dp(density, 232);
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.dimAmount = 0.45f;
            window.setAttributes(lp);
        }
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(d -> {
            UpdateUtil.cardShowing = false;
            // Remember what was offered only once it actually reached the screen,
            // so a card that never appeared cannot silence the next launch.
            PreferenceManager.getDefaultSharedPreferences(activity).edit()
                    .putInt(UpdateUtil.PREF_LAST_NOTIFIED_CODE, versionCode).apply();
        });
        dialog.show();

        final Handler handler = new Handler(Looper.getMainLooper());
        final Runnable[] permissionWatch = new Runnable[1];
        final Runnable[] startDownload = new Runnable[1];
        final boolean[] usedMirror = new boolean[1];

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

        final Runnable[] downloadFrom = new Runnable[1];
        downloadFrom[0] = null;

        final Runnable primary = () -> {
            message.setVisibility(View.GONE);
            action.setVisibility(View.GONE);
            label.setText(R.string.da_update_label);
            bar.setProgress(0);
            percent.setText(activity.getString(R.string.da_update_percent, 0));
            usedMirror[0] = false;
            begin(activity, apkUrl, fileName, sha256, handler, bar, percent, label,
                    message, action, usedMirror, installNow, downloadFrom);
        };
        downloadFrom[0] = primary;
        startDownload[0] = primary;
        primary.run();
    }

    private static void begin(final AppCompatActivity activity, final String url, final String fileName,
                              final String sha256, final Handler handler, final ProgressBar bar,
                              final TextView percent, final TextView label, final TextView message,
                              final TextView action, final boolean[] usedMirror,
                              final Runnable installNow, final Runnable[] downloadFrom) {
        UpdateInstaller.start(activity, url, fileName, sha256, new UpdateInstaller.Listener() {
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
                    showPermission(activity, message, action, handler, installNow);
                    return;
                }
                installNow.run();
            }

            @Override
            public void onError(String reason) {
                if (!usedMirror[0]) {
                    usedMirror[0] = true;
                    final String mirror = UpdateUtil.UPDATE_APK_MIRROR_PREFIX + fileName;
                    label.setText(R.string.da_update_label);
                    bar.setProgress(0);
                    percent.setText(activity.getString(R.string.da_update_percent, 0));
                    begin(activity, mirror, fileName, sha256, handler, bar, percent, label,
                            message, action, usedMirror, installNow, downloadFrom);
                    return;
                }
                final int text = reasonText(reason);
                showError(activity, message, action, text, downloadFrom[0]);
            }
        });
    }

    private static int reasonText(String reason) {
        if (reason == null) return R.string.da_update_err_unknown;
        if (reason.startsWith("http:")) return R.string.da_update_err_http_download;
        if ("timeout".equals(reason)) return R.string.da_update_err_timeout;
        if ("no_network".equals(reason)) return R.string.da_update_err_no_network;
        if ("hash_mismatch".equals(reason)) return R.string.da_update_err_hash;
        if ("incomplete".equals(reason) || "file_error".equals(reason)) return R.string.da_update_err_file_missing;
        if ("io".equals(reason)) return R.string.da_update_err_download;
        return R.string.da_update_err_download;
    }

    private static void showPermission(final AppCompatActivity activity, TextView message,
                                       TextView action, final Handler handler,
                                       final Runnable installNow) {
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
        handler.postDelayed(new Runnable() {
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
        }, 700);
    }

    private static void showError(AppCompatActivity activity, TextView message, TextView action,
                                  int textRes, final Runnable retry) {
        message.setText(textRes);
        message.setVisibility(View.VISIBLE);
        action.setText(R.string.da_update_retry);
        action.setVisibility(View.VISIBLE);
        action.setOnClickListener(v -> retry.run());
    }

    private static final int[] RAINBOW = {
            0xFFFF3B30, 0xFFFF9500, 0xFFFFD60A, 0xFF34C759, 0xFF32ADE6, 0xFF5E5CE6, 0xFFAF52DE
    };

    /** The rainbow washed into the surface colour, so the text stays readable. */
    private static int[] blendStops(int surfaceRgb) {
        int[] out = new int[RAINBOW.length];
        for (int i = 0; i < RAINBOW.length; i++) {
            out[i] = blend(surfaceRgb, RAINBOW[i], 0.17f);
        }
        return out;
    }

    private static int blend(int base, int over, float ratio) {
        int r = (int) (Color.red(base) * (1 - ratio) + Color.red(over) * ratio);
        int g = (int) (Color.green(base) * (1 - ratio) + Color.green(over) * ratio);
        int b = (int) (Color.blue(base) * (1 - ratio) + Color.blue(over) * ratio);
        return Color.argb(0xE6, r, g, b);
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
