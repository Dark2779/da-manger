package io.github.abdurazaaqmohammed.feature.net;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.abdurazaaqmohammed.ui.common.base.BaseActivity;

/**
 * Starts and stops a public tunnel to a port on this phone.
 *
 * <p>The screen is deliberately plain: a port, one button, the URL once it
 * exists, and a warning that the URL is reachable by anyone who has it.
 */
public final class TunnelActivity extends BaseActivity
        implements CloudflaredTunnel.Listener {

    public static final String ACTION_COPY_URL =
            "io.github.abdurazaaqmohammed.tunnel.COPY_URL";
    public static final String EXTRA_URL = "url";

    private EditText portField;
    private Button startButton;
    private Button stopButton;
    private Button copyButton;
    private TextView urlView;
    private HorizontalScrollView urlScroll;
    private TextView statusView;
    private TextView warningView;
    private LinearLayout outputBlock;
    private TextView outputView;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildContent());
        CloudflaredTunnel.addListener(this);
        render(CloudflaredTunnel.state(), CloudflaredTunnel.url(), CloudflaredTunnel.message());
        handleIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        if (ACTION_COPY_URL.equals(intent.getAction())) {
            String url = intent.getStringExtra(EXTRA_URL);
            if (!TextUtils.isEmpty(url)) copy(url);
            intent.setAction(null);
        }
    }

    @Override
    protected void onDestroy() {
        CloudflaredTunnel.removeListener(this);
        super.onDestroy();
    }

    @Override
    public void onTunnelState(CloudflaredTunnel.State state, String url, String message) {
        render(state, url, message);
    }

    private void render(CloudflaredTunnel.State state, String url, String message) {
        boolean running = state == CloudflaredTunnel.State.RUNNING;
        boolean busy = state == CloudflaredTunnel.State.STARTING
                || state == CloudflaredTunnel.State.STOPPING;
        boolean available = CloudflaredTunnel.isAvailable(this);

        startButton.setEnabled(available && !running && !busy);
        stopButton.setEnabled(running || busy);
        portField.setEnabled(available && !running && !busy);
        copyButton.setEnabled(running && !TextUtils.isEmpty(url));
        copyButton.setVisibility(running && !TextUtils.isEmpty(url) ? View.VISIBLE : View.GONE);

        if (!available) {
            statusView.setText(R.string.da_tunnel_unavailable);
        } else if (state == CloudflaredTunnel.State.FAILED) {
            statusView.setText(getString(R.string.da_tunnel_failed,
                    TextUtils.isEmpty(message) ? "" : message));
        } else if (state == CloudflaredTunnel.State.STARTING) {
            statusView.setText(R.string.da_tunnel_starting);
        } else if (state == CloudflaredTunnel.State.STOPPING) {
            statusView.setText(R.string.da_tunnel_stopping);
        } else if (running) {
            statusView.setText(R.string.da_tunnel_running);
        } else {
            statusView.setText(R.string.da_tunnel_idle);
        }

        urlView.setText(TextUtils.isEmpty(url) ? "" : url);
        int urlVisibility = TextUtils.isEmpty(url) ? View.GONE : View.VISIBLE;
        urlView.setVisibility(urlVisibility);
        urlScroll.setVisibility(urlVisibility);

        // When cloudflared dies, its own last lines are the only honest
        // explanation there is. Show them unfiltered and let them be copied.
        String output = CloudflaredTunnel.output();
        boolean showOutput = state == CloudflaredTunnel.State.FAILED
                && !TextUtils.isEmpty(output);
        outputBlock.setVisibility(showOutput ? View.VISIBLE : View.GONE);
        outputView.setText(showOutput ? output : "");
        warningView.setVisibility(running ? View.VISIBLE : View.GONE);
    }

    private View buildContent() {
        int pad = dp(20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView intro = new TextView(this);
        intro.setText(R.string.da_tunnel_intro);
        intro.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        root.addView(intro);

        portField = new EditText(this);
        portField.setInputType(InputType.TYPE_CLASS_NUMBER);
        portField.setHint(R.string.da_tunnel_port_hint);
        portField.setText(String.valueOf(CloudflaredTunnel.port() > 0
                ? CloudflaredTunnel.port() : 8080));
        LinearLayout.LayoutParams fieldParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fieldParams.topMargin = dp(16);
        root.addView(portField, fieldParams);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        buttonParams.topMargin = dp(16);

        startButton = new Button(this);
        startButton.setText(R.string.da_tunnel_start);
        startButton.setOnClickListener(v -> startTunnel());
        buttons.addView(startButton, buttonParams);

        stopButton = new Button(this);
        stopButton.setText(R.string.da_tunnel_stop);
        stopButton.setOnClickListener(v -> TunnelService.stop(this));
        LinearLayout.LayoutParams stopParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        stopParams.topMargin = dp(16);
        stopParams.leftMargin = dp(12);
        buttons.addView(stopButton, stopParams);
        root.addView(buttons);

        statusView = new TextView(this);
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.topMargin = dp(18);
        root.addView(statusView, statusParams);

        urlView = new TextView(this);
        urlView.setTextIsSelectable(true);
        urlView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        urlView.setTypeface(urlView.getTypeface(), android.graphics.Typeface.BOLD);
        // The public URL stays on one line and scrolls sideways. A host name
        // broken in the middle reads as a broken link, so the line never wraps
        // and the text is never shrunk to fit: the copy button is the way to
        // take the whole thing.
        urlView.setTextDirection(View.TEXT_DIRECTION_LTR);
        urlView.setSingleLine(true);
        urlView.setHorizontallyScrolling(true);
        urlView.setEllipsize(null);
        urlView.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        urlView.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        urlScroll = new HorizontalScrollView(this);
        urlScroll.setHorizontalScrollBarEnabled(false);
        // The screen is right to left, but the URL is not: without this the
        // scroll view starts at the end of the line and the first thing on
        // screen is the tail of the host name.
        urlScroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        urlScroll.addView(urlView, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams urlParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        urlParams.topMargin = dp(10);
        root.addView(urlScroll, urlParams);

        copyButton = new Button(this);
        copyButton.setText(R.string.da_tunnel_copy);
        copyButton.setOnClickListener(v -> {
            if (!TextUtils.isEmpty(CloudflaredTunnel.url())) copy(CloudflaredTunnel.url());
        });
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        copyParams.topMargin = dp(8);
        root.addView(copyButton, copyParams);

        outputBlock = new LinearLayout(this);
        outputBlock.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams blockParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blockParams.topMargin = dp(18);
        root.addView(outputBlock, blockParams);

        TextView outputTitle = new TextView(this);
        outputTitle.setText(R.string.da_tunnel_output_title);
        outputTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        outputBlock.addView(outputTitle);

        outputView = new TextView(this);
        outputView.setTextIsSelectable(true);
        outputView.setTypeface(android.graphics.Typeface.MONOSPACE);
        outputView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        outputView.setTextDirection(View.TEXT_DIRECTION_LTR);
        outputView.setPadding(dp(10), dp(10), dp(10), dp(10));
        outputView.setBackgroundColor(0x14808080);
        ScrollView outputScroll = new ScrollView(this);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(170));
        scrollParams.topMargin = dp(6);
        outputScroll.addView(outputView, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        outputBlock.addView(outputScroll, scrollParams);

        Button copyOutput = new Button(this);
        copyOutput.setText(R.string.da_tunnel_copy_output);
        copyOutput.setOnClickListener(v -> copyOutput());
        LinearLayout.LayoutParams copyOutputParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        copyOutputParams.topMargin = dp(8);
        outputBlock.addView(copyOutput, copyOutputParams);
        outputBlock.setVisibility(View.GONE);

        warningView = new TextView(this);
        warningView.setText(R.string.da_tunnel_warning);
        warningView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        LinearLayout.LayoutParams warnParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        warnParams.topMargin = dp(20);
        root.addView(warningView, warnParams);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        return scroll;
    }

    private void startTunnel() {
        int port;
        try {
            port = Integer.parseInt(portField.getText().toString().trim());
        } catch (NumberFormatException e) {
            statusView.setText(R.string.da_tunnel_bad_port);
            return;
        }
        if (port < 1 || port > 65535) {
            statusView.setText(R.string.da_tunnel_bad_port);
            return;
        }
        TunnelService.start(this, port);
        statusView.setText(R.string.da_tunnel_starting);
    }

    private void copyOutput() {
        String output = CloudflaredTunnel.output();
        if (TextUtils.isEmpty(output)) return;
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        clipboard.setPrimaryClip(ClipData.newPlainText(
                getString(R.string.da_tunnel_output_title), output));
        statusView.setText(R.string.da_tunnel_output_copied);
    }

    private void copy(String url) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.da_tunnel_title), url));
        statusView.setText(R.string.da_tunnel_copied);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
