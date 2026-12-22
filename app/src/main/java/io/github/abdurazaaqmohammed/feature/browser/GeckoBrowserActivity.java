package io.github.abdurazaaqmohammed.feature.browser;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.ContentBlocking;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebResponse;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.abdurazaaqmohammed.ui.common.base.BaseActivity;

/**
 * The browser screen: one GeckoView, one session, a URL bar and a bottom bar.
 *
 * <p>Everything the browser does to the network goes through Gecko, so the
 * proxy, DNS and ad blocking settings apply to it and to nothing else in the
 * app.
 */
public final class GeckoBrowserActivity extends BaseActivity {

    private static final String TAG = "DABrowser";
    private static final String STATE_URL = "browser_url";

    private GeckoView geckoView;
    private GeckoSession session;
    private GeckoRuntime runtime;
    private EditText urlBar;
    private ProgressBar progress;
    private ImageButton backButton;
    private ImageButton forwardButton;
    private TextView blockedChip;

    private boolean canGoBack;
    private boolean canGoForward;
    private int blockedThisPage;
    private long createdUptime;
    private boolean firstPaintReported;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        createdUptime = SystemClock.elapsedRealtime();
        setContentView(buildContent());
        runtime = BrowserRuntime.get(this);
        openSession();
        String start = savedInstanceState != null ? savedInstanceState.getString(STATE_URL) : null;
        if (TextUtils.isEmpty(start) && getIntent() != null) {
            start = getIntent().getStringExtra(Intent.EXTRA_TEXT);
            if (start == null && getIntent().getData() != null) {
                start = getIntent().getData().toString();
            }
        }
        load(TextUtils.isEmpty(start) ? BrowserPrefs.home(this) : start);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (urlBar != null) outState.putString(STATE_URL, currentUrl());
    }

    @Override
    protected void onDestroy() {
        if (session != null) {
            session.setActive(false);
            if (isFinishing()) {
                session.close();
            }
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (canGoBack) {
            session.goBack();
            return;
        }
        super.onBackPressed();
    }

    // ---------------------------------------------------------------- layout

    private View buildContent() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        int pad = dp(6);
        top.setPadding(pad, pad, pad, 0);

        urlBar = new EditText(this);
        urlBar.setSingleLine(true);
        urlBar.setImeOptions(EditorInfo.IME_ACTION_GO);
        urlBar.setHint(R.string.browser_url_hint);
        urlBar.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO) {
                load(urlBar.getText().toString());
                return true;
            }
            return false;
        });
        top.addView(urlBar, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageButton reload = iconButton(android.R.drawable.ic_menu_rotate, R.string.browser_reload);
        reload.setOnClickListener(view -> {
            if (session != null) session.reload();
        });
        top.addView(reload);

        ImageButton menu = iconButton(android.R.drawable.ic_menu_more, R.string.browser_menu);
        menu.setOnClickListener(this::showMenu);
        top.addView(menu);
        root.addView(top);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setVisibility(View.GONE);
        root.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

        geckoView = new GeckoView(this);
        root.addView(geckoView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(pad, pad, pad, pad);

        backButton = iconButton(android.R.drawable.ic_media_previous, R.string.browser_back);
        backButton.setEnabled(false);
        backButton.setOnClickListener(view -> {
            if (canGoBack) session.goBack();
        });
        bottom.addView(backButton);

        forwardButton = iconButton(android.R.drawable.ic_media_next, R.string.browser_forward);
        forwardButton.setEnabled(false);
        forwardButton.setOnClickListener(view -> {
            if (canGoForward) session.goForward();
        });
        bottom.addView(forwardButton);

        ImageButton home = iconButton(android.R.drawable.ic_menu_view, R.string.browser_home);
        home.setOnClickListener(view -> load(BrowserPrefs.home(this)));
        bottom.addView(home);

        blockedChip = new TextView(this);
        blockedChip.setTextSize(12);
        blockedChip.setVisibility(View.GONE);
        blockedChip.setOnClickListener(view -> Toast.makeText(this,
                getString(R.string.browser_blocked_hint), Toast.LENGTH_SHORT).show());
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipParams.leftMargin = dp(8);
        bottom.addView(blockedChip, chipParams);

        View spacer = new View(this);
        bottom.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        ImageButton downloads = iconButton(android.R.drawable.stat_sys_download,
                R.string.browser_downloads);
        downloads.setOnClickListener(view ->
                startActivity(new Intent(this, BrowserDownloadsActivity.class)));
        bottom.addView(downloads);

        root.addView(bottom);
        return root;
    }

    private ImageButton iconButton(int icon, int description) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(icon);
        button.setBackgroundColor(0x00000000);
        button.setContentDescription(getString(description));
        int size = dp(40);
        button.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void showMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, R.string.browser_settings);
        menu.getMenu().add(0, 2, 1, R.string.browser_downloads);
        menu.getMenu().add(0, 3, 2, R.string.browser_extensions);
        menu.getMenu().add(0, 4, 3, R.string.browser_share);
        menu.getMenu().add(0, 5, 4, R.string.browser_copy_url);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    startActivity(new Intent(this, BrowserSettingsActivity.class));
                    return true;
                case 2:
                    startActivity(new Intent(this, BrowserDownloadsActivity.class));
                    return true;
                case 3:
                    startActivity(new Intent(this, BrowserExtensionsActivity.class));
                    return true;
                case 4:
                    shareCurrent();
                    return true;
                case 5:
                    copyCurrent();
                    return true;
                default:
                    return false;
            }
        });
        menu.show();
    }

    private void shareCurrent() {
        String url = currentUrl();
        if (TextUtils.isEmpty(url)) return;
        Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, url);
        startActivity(Intent.createChooser(share, getString(R.string.browser_share)));
    }

    private void copyCurrent() {
        String url = currentUrl();
        if (TextUtils.isEmpty(url)) return;
        android.content.ClipboardManager clipboard =
                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("url", url));
            Toast.makeText(this, R.string.browser_url_copied, Toast.LENGTH_SHORT).show();
        }
    }

    private String currentUrl() {
        return urlBar == null ? "" : urlBar.getText().toString();
    }

    // --------------------------------------------------------------- session

    @SuppressLint("ClickableViewAccessibility")
    private void openSession() {
        GeckoSessionSettings settings = new GeckoSessionSettings.Builder()
                .useTrackingProtection(BrowserPrefs.adBlock(this))
                .suspendMediaWhenInactive(true)
                .build();
        session = new GeckoSession(settings);
        session.setNavigationDelegate(new Navigation());
        session.setProgressDelegate(new Progress());
        session.setContentDelegate(new Content());
        session.setContentBlockingDelegate(new Blocking());
        session.open(runtime);
        geckoView.setSession(session);
    }

    private void load(String input) {
        String url = normalize(input);
        if (TextUtils.isEmpty(url) || session == null) return;
        session.loadUri(url);
    }

    /** Turns what was typed into something Gecko can load. */
    static String normalize(String input) {
        if (input == null) return null;
        String text = input.trim();
        if (text.isEmpty()) return null;
        if (text.contains(" ") || !text.contains(".")) {
            if (text.startsWith("http://") || text.startsWith("https://")
                    || text.startsWith("about:") || text.startsWith("file:")) {
                return text;
            }
            try {
                return "https://www.google.com/search?q=" + Uri.encode(text);
            } catch (Throwable ignored) {
                return null;
            }
        }
        if (!text.contains("://") && !text.startsWith("about:")) {
            text = "https://" + text;
        }
        return text;
    }

    private final class Navigation implements GeckoSession.NavigationDelegate {
        @Override
        @SuppressWarnings("rawtypes")
        public void onLocationChange(@NonNull GeckoSession session, @Nullable String url,
                                     @NonNull java.util.List list,
                                     @Nullable Boolean sameDocument) {
            if (url != null && urlBar != null) {
                urlBar.setText(url);
                urlBar.setSelection(url.length());
            }
        }

        @Override
        public void onCanGoBack(@NonNull GeckoSession session, boolean value) {
            canGoBack = value;
            if (backButton != null) backButton.setEnabled(value);
        }

        @Override
        public void onCanGoForward(@NonNull GeckoSession session, boolean value) {
            canGoForward = value;
            if (forwardButton != null) forwardButton.setEnabled(value);
        }

        @Nullable
        @Override
        public GeckoResult<AllowOrDeny> onLoadRequest(@NonNull GeckoSession session,
                                                      @NonNull LoadRequest request) {
            String uri = request.uri;
            if (uri == null) return GeckoResult.allow();
            if (uri.startsWith("http://") || uri.startsWith("https://")
                    || uri.startsWith("file:") || uri.startsWith("about:")
                    || uri.startsWith("data:") || uri.startsWith("blob:")) {
                return GeckoResult.allow();
            }
            // Everything else belongs to another app: mail, phone, app links.
            try {
                Intent external = Intent.parseUri(uri, Intent.URI_INTENT_SCHEME);
                external.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(external);
            } catch (Throwable error) {
                Log.w(TAG, "no app for " + uri);
                Toast.makeText(GeckoBrowserActivity.this, R.string.browser_no_app,
                        Toast.LENGTH_SHORT).show();
            }
            return GeckoResult.deny();
        }

    }

    private final class Progress implements GeckoSession.ProgressDelegate {
        @Override
        public void onPageStart(@NonNull GeckoSession session, @NonNull String url) {
            blockedThisPage = 0;
            updateBlockedChip();
            progress.setVisibility(View.VISIBLE);
            progress.setProgress(0);
        }

        @Override
        public void onPageStop(@NonNull GeckoSession session, boolean success) {
            progress.setVisibility(View.GONE);
            updateBlockedChip();
        }

        @Override
        public void onProgressChange(@NonNull GeckoSession session, int value) {
            progress.setProgress(value);
            progress.setVisibility(value >= 100 ? View.GONE : View.VISIBLE);
        }
    }

    private final class Content implements GeckoSession.ContentDelegate {
        @Override
        public void onExternalResponse(@NonNull GeckoSession session,
                                       @NonNull WebResponse response) {
            BrowserDownloads.save(GeckoBrowserActivity.this, response);
            Toast.makeText(GeckoBrowserActivity.this,
                    R.string.browser_download_queued, Toast.LENGTH_SHORT).show();
        }

        @Override
        public void onFirstContentfulPaint(@NonNull GeckoSession session) {
            if (firstPaintReported) return;
            firstPaintReported = true;
            long elapsed = SystemClock.elapsedRealtime() - createdUptime;
            BrowserPrefs.setLastColdStart(GeckoBrowserActivity.this, elapsed);
            Log.i(TAG, "first contentful paint after " + elapsed + " ms");
        }

        @Override
        public void onCrash(@NonNull GeckoSession session) {
            Log.w(TAG, "content process crashed");
            Toast.makeText(GeckoBrowserActivity.this, R.string.browser_crashed,
                    Toast.LENGTH_LONG).show();
        }
    }

    private final class Blocking implements ContentBlocking.Delegate {
        @Override
        public void onContentBlocked(@NonNull GeckoSession session,
                                     @NonNull ContentBlocking.BlockEvent event) {
            blockedThisPage++;
            updateBlockedChip();
        }
    }

    private void updateBlockedChip() {
        if (blockedChip == null) return;
        if (blockedThisPage <= 0) {
            blockedChip.setVisibility(View.GONE);
            return;
        }
        blockedChip.setVisibility(View.VISIBLE);
        blockedChip.setText(getString(R.string.browser_blocked_count, blockedThisPage));
    }
}
