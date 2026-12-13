package io.github.abdurazaaqmohammed.ui.common;

import static android.content.Context.DOWNLOAD_SERVICE;

import android.app.Dialog;
import android.app.DownloadManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Environment;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.abdurazaaqmohammed.util.misc.UpdateUtil;

/**
 * Translucent update card.
 *
 * The card is a rounded surface with a real semi-transparent fill over a
 * transparent dialog window, so the app behind it shows through the card, not
 * just through the dim behind the dialog. A very low-opacity horizontal
 * rainbow gradient is painted on top of that surface and under the text, so it
 * reads as a tint rather than a colour block. Text and buttons pick their
 * colours from the light or dark theme and stay high contrast.
 */
public final class UpdateCardDialog {

    private static final int RAINBOW_ALPHA = 30;

    private UpdateCardDialog() {
    }

    public static void show(AppCompatActivity activity, String version, String changelog,
                            String apkUrl, String fileName) {
        boolean night = (activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;

        int surface = night ? 0xF21A1A1C : 0xF2FFFFFF;
        int textColor = night ? 0xFFF3F3F5 : 0xFF111114;
        int subTextColor = night ? 0xFFC9C9CE : 0xFF55555C;
        int positiveBg = night ? 0xFF3D7BFF : 0xFF1B5FE0;
        int positiveText = 0xFFFFFFFF;
        int negativeText = night ? 0xFFC9C9CE : 0xFF55555C;

        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        float density = activity.getResources().getDisplayMetrics().density;
        int pad = dp(density, 22);
        int radius = dp(density, 26);

        FrameLayout card = new FrameLayout(activity);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(surface);
        cardBg.setCornerRadius(radius);
        card.setBackground(cardBg);
        card.setClipToOutline(true);

        // rainbow tint layer, horizontal, drawn over the translucent surface
        View rainbow = new View(activity);
        rainbow.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{
                        withAlpha(0xFFFF3B30, RAINBOW_ALPHA),
                        withAlpha(0xFFFF9500, RAINBOW_ALPHA),
                        withAlpha(0xFFFFD60A, RAINBOW_ALPHA),
                        withAlpha(0xFF34C759, RAINBOW_ALPHA),
                        withAlpha(0xFF32ADE6, RAINBOW_ALPHA),
                        withAlpha(0xFF5E5CE6, RAINBOW_ALPHA),
                        withAlpha(0xFFAF52DE, RAINBOW_ALPHA)
                }));
        card.addView(rainbow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(pad, pad, pad, dp(density, 12));

        TextView title = new TextView(activity);
        title.setText(activity.getString(R.string.da_update_title, version));
        title.setTextColor(textColor);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        content.addView(title);

        TextView body = new TextView(activity);
        body.setText(TextUtils.isEmpty(changelog)
                ? activity.getString(R.string.new_ver, version) : changelog);
        body.setTextColor(subTextColor);
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        body.setLineSpacing(dp(density, 3), 1f);
        body.setTextIsSelectable(true);
        int maxHeight = (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.42f);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, maxHeight);
        bodyParams.topMargin = dp(density, 10);
        ScrollView scroller = new ScrollView(activity);
        scroller.addView(body);
        content.addView(scroller, bodyParams);

        LinearLayout buttons = new LinearLayout(activity);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.END);
        LinearLayout.LayoutParams buttonsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        buttonsParams.topMargin = dp(density, 14);

        TextView cancel = new TextView(activity);
        cancel.setText(activity.getString(android.R.string.cancel));
        cancel.setTextColor(negativeText);
        cancel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(dp(density, 16), dp(density, 12), dp(density, 16), dp(density, 12));
        cancel.setOnClickListener(v -> dialog.dismiss());
        buttons.addView(cancel);

        TextView install = new TextView(activity);
        install.setText(activity.getString(R.string.da_update_install));
        install.setTextColor(positiveText);
        install.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        install.setGravity(Gravity.CENTER);
        install.setPadding(dp(density, 22), dp(density, 12), dp(density, 22), dp(density, 12));
        GradientDrawable installBg = new GradientDrawable();
        installBg.setColor(positiveBg);
        installBg.setCornerRadius(dp(density, 14));
        install.setBackground(installBg);
        LinearLayout.LayoutParams installParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        installParams.leftMargin = dp(density, 8);
        install.setOnClickListener(v -> {
            enqueueDownload(activity, apkUrl, fileName);
            dialog.dismiss();
        });
        buttons.addView(install, installParams);

        content.addView(buttons, buttonsParams);
        card.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog.setContentView(card);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams();
            lp.copyFrom(window.getAttributes());
            lp.width = (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.88f);
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.dimAmount = 0.35f;
            window.setAttributes(lp);
        }
        dialog.setOnDismissListener(d -> {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
            prefs.edit().putString(UpdateUtil.PREF_LAST_VER_CHECKED, version).apply();
        });
        dialog.show();
    }

    private static void enqueueDownload(Context context, String apkUrl, String fileName) {
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(apkUrl))
                .setTitle(fileName).setDescription(fileName)
                .setMimeType("application/vnd.android.package-archive")
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                .setNotificationVisibility(
                        DownloadManager.Request.VISIBILITY_VISIBLE
                                | DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        long downloadId = ((DownloadManager) context.getSystemService(DOWNLOAD_SERVICE)).enqueue(request);
        PreferenceManager.getDefaultSharedPreferences(context).edit()
                .putLong(UpdateUtil.PREF_DOWNLOAD_ID, downloadId).apply();
    }

    private static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    private static int dp(float density, int value) {
        return (int) (value * density + 0.5f);
    }
}
