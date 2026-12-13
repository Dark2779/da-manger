package io.github.abdurazaaqmohammed.ui.main;

import io.github.abdurazaaqmohammed.ui.main.SignatureKeyDialog;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.common.io.Files;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.github.abdurazaaqmohammed.ui.common.theme.ThemeRegistry;
import io.github.abdurazaaqmohammed.ui.main.MainActivity;
import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.abdurazaaqmohammed.util.io.FileUtils;

public class UIHelper {
    private final AppCompatActivity context;
    public record AboutLibrary(String name, String author, String url, String licenseName,
                                String licenseFile) {
    }

    public int dp(int dp) {
        return (int) (dp * context.getResources().getDisplayMetrics().density + 0.5f);
    }

    private void showLibraryDialog(AboutLibrary lib) {
        StringBuilder message = new StringBuilder(lib.licenseName).append('\n');
        try {
            message.append('\n').append(Files.asCharSource(FileUtils.copyFileFromAssetsAndGetFile(lib.licenseFile, context), StandardCharsets.UTF_8).read());
            //license.replaceFirst("[<\\[](?:yyyy|year)[]>]\\s+[\\[<]name of (?:author|copyright owner)[>\\]]", copyright[which])).
        } catch (Exception ignored) {
        }
        String url = lib.url;
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context)
                .setTitle(lib.name)
                .setMessage(message);
        if(!TextUtils.isEmpty(url)) builder.setPositiveButton(context.getString(R.string.github), (dialog, which) -> context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))));
        builder.setNegativeButton(context.getString(R.string.close), null).show();
    }

    public void showAboutDialog() {
        View aboutView = LayoutInflater.from(context).inflate(R.layout.dialog_about, null);

        TextView versionText = aboutView.findViewById(R.id.aboutVersion);
        try {
            versionText.setText(context.getString(R.string.about_version, context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName));
        } catch (PackageManager.NameNotFoundException ignored) {
        }

        // Contact and source, instead of the old GitHub button and the library list.
        View whatsapp = aboutView.findViewById(R.id.aboutWhatsapp);
        if (whatsapp != null) {
            whatsapp.setOnClickListener(v -> {
                try {
                    context.startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://wa.me/" + context.getString(R.string.da_about_whatsapp_number))));
                } catch (Exception ignored) {
                }
            });
        }
        View telegram = aboutView.findViewById(R.id.aboutTelegram);
        if (telegram != null) {
            telegram.setOnClickListener(v -> {
                String user = context.getString(R.string.da_about_telegram_user).trim();
                if (user.isEmpty()) return;
                try {
                    context.startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse("https://t.me/" + user)));
                } catch (Exception ignored) {
                }
            });
        }
        View telegramChat = aboutView.findViewById(R.id.aboutTelegramChat);
        if (telegramChat != null) {
            telegramChat.setOnClickListener(v -> {
                String chat = context.getString(R.string.da_about_telegram_chat_user).trim();
                if (chat.isEmpty()) return;
                try {
                    context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/" + chat)));
                } catch (Exception ignored) {
                }
            });
        }
        AlertDialog aboutDialog = new MaterialAlertDialogBuilder(context)
                .setPositiveButton(context.getString(R.string.close), null)
                .setView(aboutView)
                .show();

        // Shortcut back into Settings (About is reached from the sidebar
        // header or from inside Settings itself).
        aboutView.findViewById(R.id.aboutSettings).setOnClickListener(v -> {
            aboutDialog.dismiss();
            if (context instanceof MainActivity main) main.showSettingsDialog();
        });
    }

    public UIHelper (AppCompatActivity context) {
        this.context = context;
    }

    public View.OnClickListener showSignSettingsDialog() {
        return v -> SignatureKeyDialog.show(context);
    }

    public static String radioGroupValue(RadioGroup group, String defaultValue) {
        int id = group.getCheckedRadioButtonId();
        if (id == -1) return defaultValue;
        RadioButton rb = group.findViewById(id);
        Object tag = rb.getTag();
        return (tag == null) ? defaultValue : tag.toString();
    }

    public RadioButton makeRadioButton(String value, String label) {
        RadioButton rb = new RadioButton(context);
        rb.setText(label);
        rb.setId(View.generateViewId());
        rb.setTag(value);
        return rb;
    }

    public static void selectRadioByValue(RadioGroup group, String valueToSelect) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof RadioButton rb) {
                Object tag = rb.getTag();
                if (tag != null && tag.toString().equals(valueToSelect)) {
                    group.check(rb.getId());
                    return;
                }
            }
        }
        if (group.getCheckedRadioButtonId() == -1 && group.getChildCount() > 0) {
            RadioButton first = (RadioButton) group.getChildAt(0);
            group.check(first.getId());
        }
    }

    public void styleEditText(EditText editText) {
        editText.setBackgroundColor(Color.TRANSPARENT);
        editText.setTextColor(resolveOnSurfaceColor());
        editText.setHintTextColor(resolveOnSurfaceVariantColor());
    }

    public static String fullTextOf(TextView textView) {
        if (textView == null) return "";
        Object full = textView.getTag(R.id.compress_path_full);
        if (full instanceof String s) return s;
        CharSequence text = textView.getText();
        return text != null ? text.toString() : "";
    }

    public void scrollTextView(TextView textView) {
        clearPendingCompressListener(textView);
        textView.setSingleLine(true);

        textView.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        textView.setMarqueeRepeatLimit(-1);
        textView.setHorizontallyScrolling(true);
        textView.setSelected(true); // Start without focus
    }

    public void applyFolderPath(TextView textView, String fullPath) {
        String resolved = fullPath != null ? fullPath : "";
        textView.setTag(R.id.compress_path_full, resolved);
        clearPendingCompressListener(textView);
        if (PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean("compress_path_display", false)) {
            compressPath(textView, resolved);
            return;
        }
        textView.setText(resolved);
        scrollTextView(textView);
    }

    private static void clearPendingCompressListener(TextView textView) {
        Object prev = textView.getTag(R.id.compress_path_pending);
        if (prev instanceof ViewTreeObserver.OnPreDrawListener listener) {
            ViewTreeObserver vto = textView.getViewTreeObserver();
            if (vto.isAlive()) vto.removeOnPreDrawListener(listener);
        }
        textView.setTag(R.id.compress_path_pending, null);
    }

    // Keeps the head and tail of an overlong path, dropping middle segments,
    // so the current folder stays visible and the bar stays as full as fits.
    // Short paths are shown untouched.
    private void compressPath(TextView textView, String fullPath) {
        textView.setSingleLine(true);
        textView.setEllipsize(TextUtils.TruncateAt.END);
        textView.setHorizontallyScrolling(false);
        textView.setSelected(false);

        int available = textView.getWidth() - textView.getPaddingLeft() - textView.getPaddingRight();
        if (available <= 0) {
            textView.setText(fullPath);
            // View not laid out yet (first draw); retry once right before draw.
            if (textView.getTag(R.id.compress_path_pending) == null) {
                ViewTreeObserver vto = textView.getViewTreeObserver();
                if (vto.isAlive()) {
                    ViewTreeObserver.OnPreDrawListener listener = new ViewTreeObserver.OnPreDrawListener() {
                        @Override
                        public boolean onPreDraw() {
                            ViewTreeObserver currentVto = textView.getViewTreeObserver();
                            if (currentVto.isAlive()) currentVto.removeOnPreDrawListener(this);
                            if (textView.getTag(R.id.compress_path_pending) == this) {
                                textView.setTag(R.id.compress_path_pending, null);
                            }
                            String latest = fullTextOf(textView);
                            if (PreferenceManager.getDefaultSharedPreferences(context)
                                    .getBoolean("compress_path_display", false)) {
                                compressPath(textView, latest);
                            } else {
                                textView.setText(latest);
                                scrollTextView(textView);
                            }
                            return true;
                        }
                    };
                    textView.setTag(R.id.compress_path_pending, listener);
                    vto.addOnPreDrawListener(listener);
                }
            }
            return;
        }

        String full = fullPath != null ? fullPath : "";
        TextPaint paint = textView.getPaint();
        if (paint.measureText(full) <= available) {
            textView.setText(full);
            return;
        }

        String head = leadingSegment(full);
        // Drop tail segments from the front until the compressed form fits.
        List<String> middle = new ArrayList<>();
        String tail = full.substring(head.length());
        String sep = head.endsWith("/") ? "…" : "/…";
        while (!tail.isEmpty() && paint.measureText(head + sep + tail) > available) {
            String seg = leadingSegment(tail);
            middle.add(seg);
            tail = tail.substring(seg.length());
        }
        if (tail.isEmpty()) {
            textView.setText(full);
            return; // even the head alone does not fit; keep END ellipsize
        }

        // Grow the head back into the dropped middle, as far as still fits.
        StringBuilder grown = new StringBuilder(head);
        for (String seg : middle) {
            if (paint.measureText(grown + seg + sep + tail) <= available) grown.append(seg);
            else break;
        }
        textView.setText(grown + sep + tail);
    }

    private static String leadingSegment(String path) {
        int scheme = path.indexOf("://");
        if (scheme > 0) {
            int slash = path.indexOf('/', scheme + 3);
            return slash < 0 ? path : path.substring(0, slash);
        }
        // Keep a leading "/" attached to the first segment.
        int i = path.indexOf('/', 1);
        return i < 0 ? path : path.substring(0, i);
    }

    public LinearLayout getProperties() {
        LinearLayout parentLayout = new LinearLayout(context);
        parentLayout.setOrientation(LinearLayout.HORIZONTAL);
        parentLayout.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
        ));

        LinearLayout firstVerticalLayout = new LinearLayout(context);
        firstVerticalLayout.setOrientation(LinearLayout.VERTICAL);
        firstVerticalLayout.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.MATCH_PARENT
        ));

        int labelTextColor = resolveOnSurfaceColor();
        String[] labels = {"Name", "Parent", "Type", "Size", "Modified", "Permissions", "Owner", "Group"};
        for (String label : labels) {
            TextView textView = new TextView(context);
            textView.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            ));
            textView.setText(label);
            textView.setTextColor(labelTextColor);
            textView.setPadding(10, 10, 10, 10);
            firstVerticalLayout.addView(textView);
        }

        LinearLayout secondVerticalLayout = new LinearLayout(context);
        secondVerticalLayout.setOrientation(LinearLayout.VERTICAL);
        secondVerticalLayout.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.MATCH_PARENT
        ));

        for (int i = 0; i < labels.length; i++) {
            TextView textView = new TextView(context);
            textView.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            ));
            textView.setTextColor(labelTextColor);
            textView.setPadding(10, 10, 10, 10);
            secondVerticalLayout.addView(textView);
        }

        parentLayout.addView(firstVerticalLayout);
        parentLayout.addView(secondVerticalLayout);
        return parentLayout;
    }

    private int resolveOnSurfaceColor() {
        return ThemeRegistry.onSurfaceColor(context, ThemeRegistry.elevatedSurfaceColor(context));
    }

    private int resolveOnSurfaceVariantColor() {
        return MaterialColors.getColor(context,
                com.google.android.material.R.attr.colorOnSurfaceVariant,
                Color.GRAY);
    }
}
