package io.github.abdurazaaqmohammed.feature.browser;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.abdurazaaqmohammed.ui.common.base.BaseActivity;

/** Browser settings: downloads, ad blocking, proxy, DNS, extensions. */
public final class BrowserSettingsActivity extends BaseActivity {

    private static final int REQUEST_FOLDER = 0x0B01;

    private LinearLayout list;
    private TextView folderSummary;
    private TextView proxySummary;
    private TextView dnsSummary;
    private TextView diagnostics;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildContent());
        refresh();
    }

    private View buildContent() {
        ScrollView scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        list.setPadding(pad, pad, pad, pad);
        scroll.addView(list);

        addHeader(R.string.browser_settings_title);
        addHeader(R.string.browser_section_downloads);

        folderSummary = addRow(R.string.browser_download_folder, "", view -> pickFolder());
        addRow(R.string.browser_downloads, getString(R.string.browser_downloads_subtitle),
                view -> startActivity(new Intent(this, BrowserDownloadsActivity.class)));

        addHeader(R.string.browser_section_privacy);

        Switch adBlock = new Switch(this);
        adBlock.setText(R.string.browser_adblock_title);
        adBlock.setChecked(BrowserPrefs.adBlock(this));
        adBlock.setOnCheckedChangeListener((button, checked) -> {
            BrowserPrefs.setAdBlock(this, checked);
            Toast.makeText(this, R.string.browser_adblock_restart, Toast.LENGTH_LONG).show();
        });
        list.addView(adBlock);

        TextView adNote = new TextView(this);
        adNote.setText(R.string.browser_adblock_note);
        adNote.setTextSize(12);
        adNote.setPadding(0, 0, 0, dp(12));
        list.addView(adNote);

        addHeader(R.string.browser_section_network);

        proxySummary = addRow(R.string.browser_proxy, "",
                view -> startActivity(new Intent(this, BrowserProxyActivity.class)));
        dnsSummary = addRow(R.string.browser_dns, "", view -> chooseDns());

        addHeader(R.string.browser_section_extensions);
        addRow(R.string.browser_extensions, getString(R.string.browser_extensions_subtitle),
                view -> startActivity(new Intent(this, BrowserExtensionsActivity.class)));

        addHeader(R.string.browser_section_general);
        addRow(R.string.browser_home_page, BrowserPrefs.home(this), view -> editHome());
        addRow(R.string.browser_about_engine, "", null);

        diagnostics = new TextView(this);
        diagnostics.setTextSize(12);
        diagnostics.setPadding(0, dp(12), 0, 0);
        list.addView(diagnostics);
        return scroll;
    }

    private void refresh() {
        folderSummary.setText(BrowserPrefs.downloadLabel(this));
        proxySummary.setText(proxyLabel());
        dnsSummary.setText(BrowserPrefs.dnsMode(this) == BrowserPrefs.DNS_DOH
                ? getString(R.string.browser_dns_doh_value, BrowserPrefs.dnsUri(this))
                : getString(R.string.browser_dns_device));
        long coldStart = BrowserPrefs.lastColdStart(this);
        diagnostics.setText(getString(R.string.browser_diagnostics,
                org.mozilla.geckoview.BuildConfig.MOZ_APP_VERSION,
                coldStart > 0 ? getString(R.string.browser_cold_start, coldStart) : getString(R.string.browser_cold_start_unknown)));
    }

    private String proxyLabel() {
        int type = BrowserPrefs.proxyType(this);
        if (type == BrowserPrefs.PROXY_NONE) return getString(R.string.browser_proxy_off);
        String host = BrowserPrefs.proxyHost(this);
        int port = BrowserPrefs.proxyPort(this);
        if (host == null || host.isEmpty() || port <= 0) return getString(R.string.browser_proxy_off);
        String scheme = switch (type) {
            case BrowserPrefs.PROXY_HTTP -> "HTTP";
            case BrowserPrefs.PROXY_HTTPS -> "HTTPS";
            case BrowserPrefs.PROXY_SOCKS4 -> "SOCKS4";
            default -> "SOCKS5";
        };
        return scheme + " " + host + ":" + port;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (folderSummary != null) refresh();
    }

    private void pickFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_FOLDER);
        } catch (Throwable error) {
            Toast.makeText(this, R.string.browser_no_folder_picker, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_FOLDER || resultCode != Activity.RESULT_OK || data == null) return;
        Uri tree = data.getData();
        if (tree == null) return;
        try {
            getContentResolver().takePersistableUriPermission(tree,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Throwable ignored) {
            // Without the persistable grant the folder still works for this run.
        }
        String label = tree.getLastPathSegment();
        if (label != null && label.contains(":")) label = label.substring(label.indexOf(':') + 1);
        BrowserPrefs.setDownloadTree(this, tree.toString(), label);
        refresh();
    }

    private void chooseDns() {
        String[] options = {getString(R.string.browser_dns_device), getString(R.string.browser_dns_doh)};
        new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.browser_dns)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        BrowserPrefs.setDns(this, BrowserPrefs.DNS_DEVICE, "");
                        refresh();
                    } else {
                        askDohUri();
                    }
                })
                .show();
    }

    private void askDohUri() {
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        field.setText(BrowserPrefs.dnsUri(this));
        field.setHint(BrowserPrefs.DEFAULT_DOH);
        new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.browser_dns_doh)
                .setView(field)
                .setMessage(R.string.browser_dns_doh_note)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    BrowserPrefs.setDns(this, BrowserPrefs.DNS_DOH, field.getText().toString());
                    Toast.makeText(this, R.string.browser_dns_restart, Toast.LENGTH_LONG).show();
                    refresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void editHome() {
        EditText field = new EditText(this);
        field.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        field.setText(BrowserPrefs.home(this));
        new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.browser_home_page)
                .setView(field)
                .setPositiveButton(android.R.string.ok, (dialog, which) ->
                        BrowserPrefs.setHome(this, field.getText().toString()))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void addHeader(int text) {
        TextView header = new TextView(this);
        header.setText(text);
        header.setTextSize(13);
        header.setAllCaps(true);
        header.setPadding(0, dp(16), 0, dp(6));
        list.addView(header);
    }

    private TextView addRow(int title, String summary, @Nullable View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(10), 0, dp(10));
        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextSize(16);
        row.addView(titleView);
        TextView summaryView = new TextView(this);
        summaryView.setText(summary);
        summaryView.setTextSize(12);
        summaryView.setVisibility(summary == null || summary.isEmpty() ? View.GONE : View.VISIBLE);
        row.addView(summaryView);
        if (click != null) {
            row.setOnClickListener(click);
            row.setClickable(true);
        }
        list.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return summaryView;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
