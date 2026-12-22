package io.github.abdurazaaqmohammed.feature.browser;

import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.abdurazaaqmohammed.ui.common.base.BaseActivity;

/**
 * Proxy for the browser.
 *
 * <p>The browser engine takes the proxy from Firefox's own network preferences,
 * so all four types below go through the same code path: HTTP, HTTPS, SOCKS4
 * and SOCKS5, each with a host and a port. Username and password are not
 * offered because the engine has nowhere to put them: a SOCKS proxy that
 * demands a login cannot work here, and a field that does nothing would be
 * worse than no field.
 */
public final class BrowserProxyActivity extends BaseActivity {

    private RadioGroup types;
    private EditText host;
    private EditText port;
    private TextView status;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildContent());
        load();
    }

    private View buildContent() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        TextView intro = new TextView(this);
        intro.setText(R.string.browser_proxy_intro);
        intro.setTextSize(13);
        root.addView(intro);

        types = new RadioGroup(this);
        root.addView(types);
        addType(types, R.string.browser_proxy_none);
        addType(types, R.string.browser_proxy_http);
        addType(types, R.string.browser_proxy_https);
        addType(types, R.string.browser_proxy_socks4);
        addType(types, R.string.browser_proxy_socks5);

        host = new EditText(this);
        host.setHint(R.string.browser_proxy_host_hint);
        host.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        root.addView(host);

        port = new EditText(this);
        port.setHint(R.string.browser_proxy_port_hint);
        port.setInputType(InputType.TYPE_CLASS_NUMBER);
        root.addView(port);

        Button save = new Button(this);
        save.setText(R.string.browser_proxy_apply);
        save.setOnClickListener(view -> apply());
        root.addView(save);

        status = new TextView(this);
        status.setTextSize(13);
        status.setPadding(0, dp(12), 0, 0);
        root.addView(status);
        return scroll;
    }

    private void addType(RadioGroup group, int label) {
        RadioButton button = new RadioButton(this);
        button.setId(View.generateViewId());
        button.setText(label);
        group.addView(button);
    }

    private void load() {
        int type = BrowserPrefs.proxyType(this);
        if (types.getChildCount() > type) {
            ((RadioButton) types.getChildAt(type)).setChecked(true);
        }
        host.setText(BrowserPrefs.proxyHost(this));
        int portValue = BrowserPrefs.proxyPort(this);
        port.setText(portValue > 0 ? String.valueOf(portValue) : "");
        String last = BrowserRuntime.lastProxyStatus();
        status.setText(last == null ? "" : getString(R.string.browser_proxy_current, last));
    }

    private void apply() {
        int index = 0;
        for (int i = 0; i < types.getChildCount(); i++) {
            if (((RadioButton) types.getChildAt(i)).isChecked()) {
                index = i;
                break;
            }
        }
        String hostText = host.getText().toString().trim();
        int portValue;
        try {
            portValue = Integer.parseInt(port.getText().toString().trim());
        } catch (Throwable error) {
            portValue = 0;
        }
        if (index != BrowserPrefs.PROXY_NONE && (hostText.isEmpty() || portValue <= 0 || portValue > 65535)) {
            status.setText(R.string.browser_proxy_incomplete);
            return;
        }
        BrowserPrefs.setProxy(this, index, hostText, portValue);
        BrowserRuntime.applyProxy(this);
        status.setText(getString(R.string.browser_proxy_applied,
                BrowserRuntime.lastProxyStatus() == null ? "?" : BrowserRuntime.lastProxyStatus()));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
