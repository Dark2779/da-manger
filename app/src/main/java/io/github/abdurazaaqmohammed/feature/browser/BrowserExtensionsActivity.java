package io.github.abdurazaaqmohammed.feature.browser;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.WebExtension;
import org.mozilla.geckoview.WebExtensionController;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.abdurazaaqmohammed.ui.common.base.BaseActivity;

/**
 * Extensions for the browser.
 *
 * <p>GeckoView runs real WebExtensions, the same format Firefox uses, so this
 * screen can install a local .xpi, list what is installed, turn an extension on
 * or off, open its options page and remove it.
 *
 * <p>Installing from addons.mozilla.org needs a signed add-on served over
 * https; the engine then asks this app to confirm the permissions before the
 * extension is installed, which is the dialog shown here. Add-ons that draw
 * their own toolbar button or popup will run, but there is no toolbar button
 * to click in this browser, so their blocking and content scripts are what you
 * get.
 */
public final class BrowserExtensionsActivity extends BaseActivity {

    private static final String TAG = "DABrowser";
    private static final int REQUEST_XPI = 0x0B02;

    private GeckoRuntime runtime;
    private WebExtensionController controller;
    private ListView list;
    private TextView empty;
    private final List<WebExtension> installed = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();
    private ArrayAdapter<String> adapter;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildContent());
        runtime = BrowserRuntime.get(this);
        controller = runtime.getWebExtensionController();
        controller.setPromptDelegate(new Prompts());
        refresh();
    }

    private View buildContent() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);

        TextView intro = new TextView(this);
        intro.setText(R.string.browser_extensions_intro);
        intro.setTextSize(13);
        root.addView(intro);

        Button installFile = new Button(this);
        installFile.setText(R.string.browser_extension_install_file);
        installFile.setOnClickListener(view -> pickXpi());
        root.addView(installFile);

        Button amo = new Button(this);
        amo.setText(R.string.browser_extension_open_amo);
        amo.setOnClickListener(view -> {
            Intent intent = new Intent(this, GeckoBrowserActivity.class)
                    .putExtra(Intent.EXTRA_TEXT, "https://addons.mozilla.org/android/");
            startActivity(intent);
        });
        root.addView(amo);

        empty = new TextView(this);
        empty.setText(R.string.browser_extensions_empty);
        empty.setPadding(0, dp(12), 0, 0);
        root.addView(empty);

        list = new ListView(this);
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, labels);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> showActions(position));
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private void refresh() {
        controller.list().accept(extensions -> {
            installed.clear();
            labels.clear();
            if (extensions != null) {
                for (WebExtension extension : extensions) {
                    installed.add(extension);
                    labels.add(label(extension));
                }
            }
            adapter.notifyDataSetChanged();
            empty.setVisibility(labels.isEmpty() ? View.VISIBLE : View.GONE);
        }, error -> {
            Log.w(TAG, "could not list extensions", error);
            Toast.makeText(this, R.string.browser_extensions_failed, Toast.LENGTH_LONG).show();
        });
    }

    private String label(WebExtension extension) {
        String name = extension.metaData != null ? extension.metaData.name : null;
        String version = extension.metaData != null ? extension.metaData.version : null;
        boolean enabled = extension.metaData == null || extension.metaData.enabled;
        if (name == null || name.isEmpty()) name = getString(R.string.browser_extension_unnamed);
        return name + (version == null ? "" : " " + version)
                + (enabled ? "" : "  (" + getString(R.string.browser_extension_disabled) + ")");
    }

    private void pickXpi() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQUEST_XPI);
        } catch (Throwable error) {
            Toast.makeText(this, R.string.browser_extension_no_picker, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_XPI || resultCode != Activity.RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null) return;
        try {
            File directory = new File(getCacheDir(), "extensions");
            if (!directory.exists()) directory.mkdirs();
            String name = uri.getLastPathSegment();
            if (name == null || !name.endsWith(".xpi")) name = "extension.xpi";
            File target = new File(directory, name.replace('/', '_'));
            try (InputStream in = getContentResolver().openInputStream(uri);
                 FileOutputStream out = new FileOutputStream(target)) {
                if (in == null) throw new IllegalStateException("no stream");
                byte[] buffer = new byte[32 * 1024];
                int read;
                while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
            }
            install("file://" + target.getAbsolutePath());
        } catch (Throwable error) {
            Log.w(TAG, "could not read the picked extension", error);
            Toast.makeText(this, R.string.browser_extension_install_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void install(String uri) {
        Toast.makeText(this, R.string.browser_extension_installing, Toast.LENGTH_SHORT).show();
        controller.install(uri).accept(extension -> {
            Toast.makeText(this, getString(R.string.browser_extension_installed,
                    extension.metaData != null && extension.metaData.name != null
                            ? extension.metaData.name : uri), Toast.LENGTH_LONG).show();
            refresh();
        }, error -> {
            Log.w(TAG, "install failed", error);
            Toast.makeText(this, getString(R.string.browser_extension_install_failed_reason,
                    String.valueOf(error.getMessage())), Toast.LENGTH_LONG).show();
        });
    }

    private void showActions(int position) {
        if (position < 0 || position >= installed.size()) return;
        WebExtension extension = installed.get(position);
        boolean enabled = extension.metaData == null || extension.metaData.enabled;
        List<String> actions = new ArrayList<>();
        actions.add(getString(enabled ? R.string.browser_extension_disable
                : R.string.browser_extension_enable));
        String options = optionsPage(extension);
        if (options != null && !options.isEmpty()) actions.add(getString(R.string.browser_extension_options));
        actions.add(getString(R.string.browser_extension_remove));

        new android.app.AlertDialog.Builder(this)
                .setTitle(label(extension))
                .setItems(actions.toArray(new String[0]), (dialog, which) -> {
                    String chosen = actions.get(which);
                    if (chosen.equals(getString(R.string.browser_extension_remove))) {
                        controller.uninstall(extension).accept(done -> refresh(),
                                error -> Toast.makeText(this, R.string.browser_extension_remove_failed,
                                        Toast.LENGTH_LONG).show());
                    } else if (chosen.equals(getString(R.string.browser_extension_options))) {
                        startActivity(new Intent(this, GeckoBrowserActivity.class)
                                .putExtra(Intent.EXTRA_TEXT, options));
                    } else {
                        GeckoResult<WebExtension> result = enabled
                                ? controller.disable(extension, WebExtensionController.EnableSource.USER)
                                : controller.enable(extension, WebExtensionController.EnableSource.USER);
                        result.accept(changed -> refresh(),
                                error -> Toast.makeText(this, R.string.browser_extension_toggle_failed,
                                        Toast.LENGTH_LONG).show());
                    }
                })
                .show();
    }

    /** The options page field has been spelled two ways across versions. */
    @Nullable
    private String optionsPage(WebExtension extension) {
        if (extension.metaData == null) return null;
        for (String field : new String[]{"optionsPageUrl", "optionsPageURL"}) {
            try {
                java.lang.reflect.Field handle = extension.metaData.getClass().getField(field);
                Object value = handle.get(extension.metaData);
                if (value instanceof String text && !text.isEmpty()) return text;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    /** Asks the user before an extension gets its permissions. */
    private final class Prompts implements WebExtensionController.PromptDelegate {
        @Override
        public GeckoResult<WebExtension.PermissionPromptResponse> onInstallPromptRequest(@NonNull WebExtension extension,
                                                               @Nullable String[] permissions,
                                                               @Nullable String[] origins,
                                                               @Nullable String[] dataCollectionPermissions) {
            StringBuilder message = new StringBuilder();
            if (permissions != null && permissions.length > 0) {
                message.append(getString(R.string.browser_extension_permissions)).append('\n');
                for (String permission : permissions) message.append("• ").append(permission).append('\n');
            }
            if (origins != null && origins.length > 0) {
                message.append(getString(R.string.browser_extension_sites)).append('\n');
                for (String origin : origins) message.append("• ").append(origin).append('\n');
            }
            GeckoResult<WebExtension.PermissionPromptResponse> answer = new GeckoResult<>();
            String name = extension.metaData != null ? extension.metaData.name : null;
            runOnUiThread(() -> new android.app.AlertDialog.Builder(BrowserExtensionsActivity.this)
                    .setTitle(name == null ? getString(R.string.browser_extension_install_title) : name)
                    .setMessage(message.length() == 0
                            ? getString(R.string.browser_extension_no_permissions) : message.toString())
                    .setPositiveButton(android.R.string.ok, (dialog, which) ->
                            answer.complete(new WebExtension.PermissionPromptResponse(true, true, true)))
                    .setNegativeButton(android.R.string.cancel, (dialog, which) ->
                            answer.complete(new WebExtension.PermissionPromptResponse(false, false, false)))
                    .setOnCancelListener(dialog ->
                            answer.complete(new WebExtension.PermissionPromptResponse(false, false, false)))
                    .show());
            return answer;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
