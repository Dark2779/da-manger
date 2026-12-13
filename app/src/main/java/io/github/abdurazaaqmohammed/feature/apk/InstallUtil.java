package io.github.abdurazaaqmohammed.feature.apk;

import io.github.abdurazaaqmohammed.feature.apk.ApkInstallDialogHelper;


import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.FileProvider;
import java.io.File;
import java.util.List;

public class InstallUtil {

    /**
     * Authority of this app's own FileProvider. The manifest declares
     * "${applicationId}.provider", so it has to follow the package name: the
     * hard-coded "io.github.abdurazaaqmohammed.MPManager.provider" string used
     * here before the DA Manger rebrand no longer matched, FileProvider threw,
     * and in-app update installs never reached the system installer.
     */
    public static String providerAuthority(Context context) {
        return context.getPackageName() + ".provider";
    }

    /** True when this app may hand an APK to the system installer. */
    public static boolean canInstallPackages(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                return context.getPackageManager().canRequestPackageInstalls();
            } catch (Exception e) {
                return false;
            }
        }
        return true;
    }

    /** Settings screen where the user allows this app to install APKs. */
    public static Intent unknownAppSourcesSettings(Context context) {
        Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + context.getPackageName()));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

    public static void installApk(Context context, File file) {
        Uri uri = Build.VERSION.SDK_INT < 24
                ? Uri.fromFile(file)
                : FileProvider.getUriForFile(context, providerAuthority(context), file);
        try {
            context.startActivity(new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        } catch (Exception ignored) {
        }
        context.startActivity(new Intent(Intent.ACTION_INSTALL_PACKAGE)
                .setData(uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    public static void installApkWithDialog(Activity activity, File file) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        new ApkInstallDialogHelper(activity).installSingleApk(file);
    }

    public static void installSplitApksWithDialog(Activity activity, List<File> apkFiles, String archiveName) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        new ApkInstallDialogHelper(activity).installSplitApks(apkFiles, archiveName);
    }
}
