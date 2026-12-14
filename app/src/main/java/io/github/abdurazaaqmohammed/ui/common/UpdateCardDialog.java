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
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.File;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.abdurazaaqmohammed.feature.apk.InstallUtil;
import io.github.abdurazaaqmohammed.util.misc.UpdateInstaller;
import io.github.abdurazaaqmohammed.util.misc.UpdateUtil;

/**
 * Compact update card in the rainbow palette.
 *
 * The card only offers the update. "تحديث" downloads and installs it, "لاحقاً"
 * closes the card and it comes back on the next launch, and the period chips
 * under "عدم العرض مجدداً" hide this versionCode for a day, two days or three
 * days. Nothing is downloaded until the user presses تحديث, and a postponement
 * always points at Settings - "التحقق من التحديث الآن".
 *
 * A missing "install unknown apps" permission is asked for explicitly, with a
 * button that opens this app's own settings screen, and the install resumes by
 * itself when the permission is granted - the APK is never downloaded twice.
 */
public final class UpdateCardDialog {

    private static final long DAY_MS = 24L * 60L * 60L * 1000L;

    private UpdateCardDialog() {
    }

    public static void show(final AppCompatActivity activity, final String version, final int versionCode,
                            final String apkUrl, final String fileName, final String sha256) {
        boolean night = (activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

        final int textColor = night ? 0xFFF5F5F7 : 0xFF141418;
        final int shadowColor = night ? 0x66000000 : 0x33FFFFFF;
        final int dimColor = night ? 0xFFC9C9D0 : 0xFF4E4E57;
        final int surfaceColor = night ? 0x1B1D23 : 0xF7F8FB;
        final int strokeColor = night ? 0x33FFFFFF : 0x1F000000;

        final float density = activity.getResources().getDisplayMetrics().density;
        final int accent = accentColor(activity);
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout root = new FrameLayout(activity);
        root.setBackgroundColor(Color.TRANSPARENT);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(density, 14), dp(density, 14), dp(density, 14), dp(density, 14));
        // One drawable, no child view: the soft rainbow from the approved artwork is
        // blended into the translucent surface, so the card measures to its content.
        GradientDrawable cardBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                blendStops(surfaceColor));
        cardBg.setCornerRadius(dp(density, 22));
        cardBg.setStroke(Math.max(1, dp(density, 1)), strokeColor);
        box.setBackground(cardBg);
        box.setElevation(dp(density, 8));

        ImageView logo = new ImageView(activity);
        logo.setImageResource(R.mipmap.ic_launcher);
        logo.setAdjustViewBounds(true);
        box.addView(logo, new LinearLayout.LayoutParams(dp(density, 52), dp(density, 52)));

        final TextView title = new TextView(activity);
        title.setText(activity.getString(R.string.da_update_title, version));
        title.setTextColor(textColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setShadowLayer(2f, 0f, 1f, shadowColor);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleParams.topMargin = dp(density, 6);
        box.addView(title, titleParams);

        // تحديث / لاحقاً
        final LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionsParams.topMargin = dp(density, 10);
        box.addView(actions, actionsParams);

        final TextView updateNow = pill(activity, density,
                activity.getString(R.string.da_update_install), 0xFFFFFFFF, accent, 0, 11f);
        actions.addView(updateNow);

        final TextView later = pill(activity, density,
                activity.getString(R.string.da_update_later), textColor, Color.TRANSPARENT,
                night ? 0x55FFFFFF : 0x33000000, 11f);
        LinearLayout.LayoutParams laterParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        laterParams.setMarginStart(dp(density, 8));
        actions.addView(later, laterParams);

        // عدم العرض مجدداً — يوم / يومين / 3 أيام
        final TextView snoozeLabel = new TextView(activity);
        snoozeLabel.setText(R.string.da_update_snooze_label);
        snoozeLabel.setTextColor(dimColor);
        snoozeLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        snoozeLabel.setGravity(Gravity.CENTER);
        snoozeLabel.setShadowLayer(2f, 0f, 1f, shadowColor);
        LinearLayout.LayoutParams snoozeLabelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        snoozeLabelParams.topMargin = dp(density, 12);
        box.addView(snoozeLabel, snoozeLabelParams);

        final LinearLayout snoozeRow = new LinearLayout(activity);
        snoozeRow.setOrientation(LinearLayout.HORIZONTAL);
        snoozeRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams snoozeRowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        snoozeRowParams.topMargin = dp(density, 6);
        box.addView(snoozeRow, snoozeRowParams);

        final int chipText = dimColor;
        final int chipStroke = night ? 0x3DFFFFFF : 0x29000000;
        final int[] snoozeDays = {1, 2, 3};
        final int[] snoozeLabels = {
                R.string.da_update_snooze_1, R.string.da_update_snooze_2, R.string.da_update_snooze_3};
        for (int i = 0; i < snoozeDays.length; i++) {
            final int days = snoozeDays[i];
            final String chipLabel = activity.getString(snoozeLabels[i]);
            TextView chip = pill(activity, density, chipLabel, chipText, Color.TRANSPARENT,
                    chipStroke, 8f);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            chip.setPadding(dp(density, 10), dp(density, 5), dp(density, 10), dp(density, 5));
            if (i > 0) {
                LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                chipParams.setMarginStart(dp(density, 6));
                snoozeRow.addView(chip, chipParams);
            } else {
                snoozeRow.addView(chip);
            }
            chip.setOnClickListener(v -> {
                UpdateUtil.snooze(activity, versionCode, System.currentTimeMillis() + days * DAY_MS);
                dialog.dismiss();
                toast(activity, activity.getString(R.string.da_update_snoozed, chipLabel));
            });
        }

        final ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(
                night ? 0x66FFFFFF : 0x33000000));
        bar.setVisibility(View.GONE);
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
        percent.setVisibility(View.GONE);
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

        final TextView action = pill(activity, density,
                activity.getString(R.string.da_update_retry), 0xFFFFFFFF, accent, 0, 10f);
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
            lp.width = dp(density, 272);
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.dimAmount = 0.45f;
            window.setAttributes(lp);
        }
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(d -> UpdateUtil.cardShowing = false);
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
                title.setText(R.string.da_update_installing);
                bar.setProgress(100);
                percent.setText(activity.getString(R.string.da_update_percent, 100));
                InstallUtil.installApk(activity, apk);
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
            title.setText(activity.getString(R.string.da_update_title, version));
            bar.setProgress(0);
            percent.setText(activity.getString(R.string.da_update_percent, 0));
            usedMirror[0] = false;
            begin(activity, apkUrl, fileName, sha256, handler, bar, percent, title,
                    message, action, usedMirror, installNow, downloadFrom);
        };
        downloadFrom[0] = primary;
        startDownload[0] = primary;

        updateNow.setOnClickListener(v -> {
            actions.setVisibility(View.GONE);
            snoozeLabel.setVisibility(View.GONE);
            snoozeRow.setVisibility(View.GONE);
            bar.setVisibility(View.VISIBLE);
            percent.setVisibility(View.VISIBLE);
            primary.run();
        });
        later.setOnClickListener(v -> {
            dialog.dismiss();
            toast(activity, activity.getString(R.string.da_update_hint_settings));
        });
    }

    private static TextView pill(AppCompatActivity activity, float density, String text, int textColor,
                                 int fillColor, int strokeColor, float radiusDp) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextColor(textColor);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(density, 16), dp(density, 8), dp(density, 16), dp(density, 8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fillColor);
        bg.setCornerRadius(dp(density, radiusDp));
        if (strokeColor != 0) bg.setStroke(Math.max(1, dp(density, 1)), strokeColor);
        view.setBackground(bg);
        view.setClickable(true);
        view.setFocusable(true);
        return view;
    }

    private static void toast(AppCompatActivity activity, String text) {
        try {
            Toast.makeText(activity, text, Toast.LENGTH_LONG).show();
        } catch (Exception ignored) {
        }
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
