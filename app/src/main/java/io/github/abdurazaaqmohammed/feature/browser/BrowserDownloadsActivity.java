package io.github.abdurazaaqmohammed.feature.browser;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.abdurazaaqmohammed.ui.common.base.BaseActivity;

/** Files the browser saved, newest first. */
public final class BrowserDownloadsActivity extends BaseActivity {

    private final List<BrowserDownloads.Entry> entries = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private TextView empty;
    private TextView folder;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildContent());
        refresh();
    }

    private android.view.View buildContent() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);

        folder = new TextView(this);
        folder.setTextSize(12);
        root.addView(folder);

        empty = new TextView(this);
        empty.setText(R.string.browser_downloads_empty);
        empty.setPadding(0, dp(12), 0, 0);
        root.addView(empty);

        ListView list = new ListView(this);
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, labels);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> open(position));
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            confirmDelete(position);
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private void refresh() {
        entries.clear();
        entries.addAll(BrowserDownloads.list(this));
        labels.clear();
        for (BrowserDownloads.Entry entry : entries) {
            labels.add(entry.name + "\n" + BrowserDownloads.describe(entry.size) + " · "
                    + BrowserDownloads.date(entry.time)
                    + (entry.complete ? "" : " · " + getString(R.string.browser_download_partial)));
        }
        adapter.notifyDataSetChanged();
        empty.setVisibility(labels.isEmpty() ? android.view.View.VISIBLE : android.view.View.GONE);
        folder.setText(getString(R.string.browser_download_folder_value, BrowserPrefs.downloadLabel(this)));
    }

    private void open(int position) {
        if (position < 0 || position >= entries.size()) return;
        BrowserDownloads.Entry entry = entries.get(position);
        try {
            Intent intent;
            if (entry.uri.startsWith("file://")) {
                Uri uri = androidx.core.content.FileProvider.getUriForFile(this,
                        io.github.abdurazaaqmohammed.feature.apk.InstallUtil.providerAuthority(this),
                        new File(Uri.parse(entry.uri).getPath()));
                intent = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "*/*")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else {
                intent = new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(entry.uri), "*/*")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            }
            startActivity(intent);
        } catch (Throwable error) {
            Toast.makeText(this, R.string.browser_open_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void confirmDelete(int position) {
        if (position < 0 || position >= entries.size()) return;
        BrowserDownloads.Entry entry = entries.get(position);
        new android.app.AlertDialog.Builder(this)
                .setTitle(entry.name)
                .setMessage(R.string.browser_download_delete_note)
                .setPositiveButton(R.string.browser_delete, (dialog, which) -> {
                    BrowserDownloads.remove(this, position);
                    refresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
