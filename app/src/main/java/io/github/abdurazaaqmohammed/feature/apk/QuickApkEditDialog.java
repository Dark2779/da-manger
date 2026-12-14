package io.github.abdurazaaqmohammed.feature.apk;

import android.app.Dialog;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Environment;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.abdurazaaqmohammed.ui.editor.FilePickerDialog;
import io.github.abdurazaaqmohammed.ui.main.ApkManifestEditor;
import io.github.abdurazaaqmohammed.ui.main.MainActivity;
import io.github.abdurazaaqmohammed.util.io.FileUtils;
import io.github.abdurazaaqmohammed.util.io.ProgressManager;
import io.github.abdurazaaqmohammed.util.misc.AppExecutors;
import io.github.abdurazaaqmohammed.util.misc.ErrorUtil;
import io.github.codehasan.colorpicker.extensions.Extensions;
import io.github.abdurazaaqmohammed.utils.ApkZipAlignUtil;

/**
 * One screen for the quick APK edits: the label, the launcher icon, the version
 * name, the version code and the declared permissions.
 *
 * Everything is applied in a single decode/encode pass and then signed once with
 * the signing profile the app already uses, so the file is not rewritten once per
 * field. The original APK is backed up before the first byte is written.
 */
public final class QuickApkEditDialog {

    private QuickApkEditDialog() {
    }

    /** One declared permission, with the state it had when the screen opened. */
    private static final class PermRow {
        final String baseName;
        final boolean originallyDisabled;
        boolean enabled;

        PermRow(String baseName, boolean originallyDisabled) {
            this.baseName = baseName;
            this.originallyDisabled = originallyDisabled;
            this.enabled = !originallyDisabled;
        }
    }

    public static void show(final ApkManifestEditor editor, final MainActivity activity, final File apkFile) {
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        final View root = LayoutInflater.from(activity)
                .inflate(R.layout.dialog_quick_apk_edit, null, false);
        dialog.setContentView(root);
        dialog.setOnShowListener(d -> {
            Window window = dialog.getWindow();
            if (window != null) {
                window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.MATCH_PARENT);
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            }
        });

        MaterialToolbar toolbar = root.findViewById(R.id.qeToolbar);
        toolbar.setNavigationOnClickListener(v -> dialog.dismiss());

        final ImageView iconView = root.findViewById(R.id.qeIcon);
        final TextView packageView = root.findViewById(R.id.qePackage);
        final EditText nameInput = root.findViewById(R.id.qeName);
        final TextView resolvedView = root.findViewById(R.id.qeResolvedName);
        final EditText versionNameInput = root.findViewById(R.id.qeVersionName);
        final EditText versionCodeInput = root.findViewById(R.id.qeVersionCode);
        final TextView permCount = root.findViewById(R.id.qePermCount);
        final LinearLayout permList = root.findViewById(R.id.qePermList);

        final String[] originalLabel = {""};
        final String[] originalVersionName = {""};
        final String[] originalVersionCode = {""};
        final List<PermRow> perms = new ArrayList<>();
        final byte[][] pickedIcon = new byte[1][];

        final ProgressManager pm = new ProgressManager(activity, true).show();
        pm.setText(activity.rss.getString(R.string.da_qedit_loading));
        AppExecutors.io().execute(() -> {
            PackageInfo info = null;
            Drawable icon = null;
            List<PermRow> loaded = new ArrayList<>();
            try {
                PackageManager packageManager = activity.getPackageManager();
                info = packageManager.getPackageArchiveInfo(apkFile.getPath(), PackageManager.GET_PERMISSIONS);
                if (info != null && info.applicationInfo != null) {
                    ApplicationInfo app = info.applicationInfo;
                    app.sourceDir = apkFile.getPath();
                    app.publicSourceDir = apkFile.getPath();
                    try {
                        icon = app.loadIcon(packageManager);
                    } catch (Exception ignored) {
                    }
                    try {
                        CharSequence label = app.loadLabel(packageManager);
                        if (label != null) originalLabel[0] = label.toString();
                    } catch (Exception ignored) {
                    }
                    if (TextUtils.isEmpty(originalLabel[0]) && app.nonLocalizedLabel != null) {
                        originalLabel[0] = app.nonLocalizedLabel.toString();
                    }
                }
                if (info != null) {
                    originalVersionName[0] = info.versionName == null ? "" : info.versionName;
                    originalVersionCode[0] = String.valueOf(
                            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P
                                    ? info.getLongVersionCode() : info.versionCode);
                }
                if (info != null && info.requestedPermissions != null) {
                    for (String raw : info.requestedPermissions) {
                        if (raw == null || raw.trim().isEmpty()) continue;
                        boolean disabled = raw.startsWith(ApkManifestEditor.DISABLED_PREFIX);
                        String base = disabled
                                ? raw.substring(ApkManifestEditor.DISABLED_PREFIX.length()) : raw;
                        loaded.add(new PermRow(base, disabled));
                    }
                }
            } catch (Exception e) {
                pm.dismiss();
                activity.handler.post(() -> new ErrorUtil(activity).showError(e));
                return;
            }
            final PackageInfo packageInfo = info;
            final Drawable loadedIcon = icon;
            final List<PermRow> loadedPerms = loaded;
            pm.dismiss();
            activity.handler.post(() -> {
                if (dialog.isShowing() && dialog.getWindow() != null) {
                    dialog.getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                            WindowManager.LayoutParams.MATCH_PARENT);
                }
                if (loadedIcon != null) iconView.setImageDrawable(loadedIcon);
                else iconView.setImageResource(R.mipmap.ic_launcher);
                if (packageInfo != null) packageView.setText(packageInfo.packageName);
                nameInput.setText(originalLabel[0]);
                resolvedView.setText(activity.getString(R.string.da_qedit_current_name, originalLabel[0]));
                versionNameInput.setText(originalVersionName[0]);
                versionCodeInput.setText(originalVersionCode[0]);
                perms.clear();
                perms.addAll(loadedPerms);
                buildPermissionRows(activity, permList, perms, permCount);

                root.findViewById(R.id.qeChangeIcon).setOnClickListener(v -> pickIcon(activity, pickedIcon, iconView, resolvedView));
                root.findViewById(R.id.qeSave).setOnClickListener(v ->
                        confirmAndSave(editor, activity, dialog, apkFile, nameInput, versionNameInput,
                                versionCodeInput, perms, pickedIcon[0], originalLabel[0],
                                originalVersionName[0], originalVersionCode[0]));
            });
        });

        dialog.show();
    }

    private static void buildPermissionRows(AppCompatActivity activity, LinearLayout container,
                                            List<PermRow> perms, TextView countView) {
        container.removeAllViews();
        if (perms.isEmpty()) {
            countView.setText("");
            TextView empty = new TextView(activity);
            empty.setText(R.string.da_qedit_no_perms);
            empty.setTextSize(12f);
            empty.setPadding(0, 8, 0, 8);
            container.addView(empty);
            return;
        }
        countView.setText(activity.getString(R.string.da_qedit_perms_count, perms.size()));
        LayoutInflater inflater = LayoutInflater.from(activity);
        for (PermRow row : perms) {
            View item = inflater.inflate(R.layout.item_quick_edit_permission, container, false);
            MaterialSwitch toggle = item.findViewById(R.id.qePermSwitch);
            TextView name = item.findViewById(R.id.qePermName);
            TextView full = item.findViewById(R.id.qePermFull);
            String shortName = row.baseName.startsWith("android.permission.")
                    ? row.baseName.substring("android.permission.".length()) : row.baseName;
            name.setText(row.originallyDisabled
                    ? shortName + " " + activity.getString(R.string.da_qedit_disabled_suffix)
                    : shortName);
            full.setText(row.baseName);
            toggle.setChecked(row.enabled);
            toggle.setOnCheckedChangeListener((buttonView, checked) -> row.enabled = checked);
            container.addView(item);
        }
    }

    private static void pickIcon(final AppCompatActivity activity, final byte[][] pickedIcon,
                                 final ImageView iconView, final TextView hintView) {
        FilePickerDialog.Properties properties = new FilePickerDialog.Properties();
        properties.selection_mode = FilePickerDialog.SINGLE_MODE;
        properties.selection_type = FilePickerDialog.FILE_SELECT;
        properties.root = new File(Environment.getExternalStorageDirectory().getPath());
        properties.offset = new File(Environment.getExternalStorageDirectory().getPath());
        properties.preferenceKey = "icon";
        properties.extensions = new String[]{"png", "webp", "jpg", "jpeg"};
        FilePickerDialog picker = new FilePickerDialog(activity, properties);
        picker.setTitle(activity.getString(R.string.da_qedit_change_icon));
        picker.setDialogSelectionListener(files -> {
            if (files == null || files.length == 0 || TextUtils.isEmpty(files[0])) return;
            final String path = files[0];
            AppExecutors.io().execute(() -> {
                byte[] bytes = null;
                try (InputStream in = FileUtils.getInputStream(path)) {
                    bytes = readAll(in);
                } catch (Exception e) {
                    activity.handler.post(() -> new ErrorUtil(activity).showError(e));
                    return;
                }
                final byte[] read = bytes;
                activity.handler.post(() -> {
                    pickedIcon[0] = read;
                    hintView.setText(activity.getString(R.string.da_qedit_current_name, path));
                });
            });
        });
        picker.show();
    }

    private static void confirmAndSave(final ApkManifestEditor editor, final MainActivity activity,
                                       final Dialog dialog, final File apkFile,
                                       final EditText nameInput, final EditText versionNameInput,
                                       final EditText versionCodeInput, final List<PermRow> perms,
                                       final byte[] iconBytes, final String originalLabel,
                                       final String originalVersionName, final String originalVersionCode) {
        final String label = nameInput.getText().toString().trim();
        final String versionName = versionNameInput.getText().toString().trim();
        final String versionCode = versionCodeInput.getText().toString().trim();

        final ApkManifestEditor.QuickEditRequest request = new ApkManifestEditor.QuickEditRequest();
        if (!TextUtils.isEmpty(label) && !label.equals(originalLabel)) request.label = label;
        if (!TextUtils.isEmpty(versionName) && !versionName.equals(originalVersionName)) request.versionName = versionName;
        if (!TextUtils.isEmpty(versionCode) && !versionCode.equals(originalVersionCode)) request.versionCode = versionCode;
        for (PermRow row : perms) {
            if (row.enabled == !row.originallyDisabled) continue;
            if (row.enabled) request.enable.add(row.baseName);
            else request.disable.add(row.baseName);
        }
        request.iconBytes = iconBytes;

        if (!request.hasChanges()) {
            Extensions.showMessage(activity, R.string.da_qedit_no_changes);
            return;
        }

        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.da_qedit_title)
                .setMessage(R.string.da_qedit_save_question)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.da_qedit_save, (d, which) ->
                        save(editor, activity, dialog, apkFile, request))
                .show();
    }

    private static void save(final ApkManifestEditor editor, final MainActivity activity,
                             final Dialog dialog, final File apkFile,
                             final ApkManifestEditor.QuickEditRequest request) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(activity);
        final boolean doSign = prefs.getBoolean("autosign", true);
        final SignWrapper[] wrapper = new SignWrapper[1];
        final Runnable work = () -> {
            final ProgressManager pm = new ProgressManager(activity, true).show();
            pm.setText(activity.rss.getString(R.string.saving));
            AppExecutors.io().execute(() -> {
                try {
                    boolean changed = editor.applyQuickEdit(apkFile, request);
                    if (changed) {
                        ApkZipAlignUtil.ensureInstallable(apkFile);
                        if (doSign && wrapper[0] != null) wrapper[0].signApk(apkFile);
                    }
                    pm.dismiss();
                    activity.handler.post(() -> {
                        if (changed) {
                            Extensions.showMessage(activity, R.string.da_qedit_saved);
                            dialog.dismiss();
                            try {
                                activity.refreshAllPanes();
                            } catch (Exception ignored) {
                            }
                        } else {
                            Extensions.showMessage(activity, R.string.da_qedit_no_changes);
                        }
                    });
                } catch (Exception e) {
                    pm.dismiss();
                    activity.handler.post(() -> new ErrorUtil(activity).showError(e));
                }
            });
        };
        if (doSign) {
            SignWrapper.requireAuth(activity, sw -> {
                wrapper[0] = sw;
                work.run();
            });
        } else {
            work.run();
        }
    }

    private static byte[] readAll(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
        return out.toByteArray();
    }
}
