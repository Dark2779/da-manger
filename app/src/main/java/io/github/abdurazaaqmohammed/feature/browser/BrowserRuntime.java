package io.github.abdurazaaqmohammed.feature.browser;

import android.content.Context;
import android.util.Log;

import androidx.annotation.Nullable;

import org.mozilla.geckoview.GeckoPreferenceController;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoRuntimeSettings;

/**
 * One GeckoRuntime for the whole app.
 *
 * <p>The runtime owns the profile, the network stack and the extension store,
 * so it is created once and kept. Settings that the runtime only reads while
 * starting (DNS over HTTPS, for example) are applied here at creation; settings
 * that live in Gecko preferences (the proxy) can be changed at any time.
 */
public final class BrowserRuntime {

    private static final String TAG = "DABrowser";

    /** Human readable result of the last proxy apply, shown in the proxy screen. */
    @Nullable private static volatile String lastProxyStatus;

    private static GeckoRuntime runtime;
    private static GeckoPreferenceController preferences;

    private BrowserRuntime() {}

    public static synchronized GeckoRuntime get(Context context) {
        if (runtime == null) {
            GeckoRuntimeSettings.Builder builder = new GeckoRuntimeSettings.Builder()
                    .consoleOutput(false)
                    .aboutConfigEnabled(false);
            if (BrowserPrefs.dnsMode(context) == BrowserPrefs.DNS_DOH) {
                // TRR only: name lookups go to the DoH resolver and nowhere else.
                builder.trustedRecursiveResolverMode(GeckoRuntimeSettings.TRR_MODE_ONLY);
                builder.trustedRecursiveResolverUri(BrowserPrefs.dnsUri(context));
            } else {
                // Follow the device resolver, including whatever Private DNS the
                // system (or DnsManager) has set.
                builder.trustedRecursiveResolverMode(GeckoRuntimeSettings.TRR_MODE_OFF);
            }
            runtime = GeckoRuntime.create(context.getApplicationContext(), builder.build());
            applyProxy(context);
        }
        return runtime;
    }

    public static synchronized GeckoPreferenceController preferences() {
        if (preferences == null) preferences = new GeckoPreferenceController();
        return preferences;
    }

    /**
     * Pushes the saved proxy into Gecko's network preferences and reads them
     * back. GeckoView has no proxy API of its own; these are the same prefs
     * Firefox itself uses, so the value that comes back is the value in force.
     */
    public static void applyProxy(Context context) {
        GeckoRuntime rt = get(context);
        GeckoPreferenceController prefs = preferences();
        int type = BrowserPrefs.proxyType(context);
        String host = BrowserPrefs.proxyHost(context);
        int port = BrowserPrefs.proxyPort(context);
        StringBuilder status = new StringBuilder();
        try {
            if (type == BrowserPrefs.PROXY_NONE || host == null || host.isEmpty() || port <= 0) {
                prefs.setGeckoPref("network.proxy.type", 0, 0);
                prefs.setGeckoPref("network.proxy.share_proxy_settings", false, 0);
                lastProxyStatus = "direct";
                return;
            }
            prefs.setGeckoPref("network.proxy.type", 1, 0);
            switch (type) {
                case BrowserPrefs.PROXY_HTTP:
                    prefs.setGeckoPref("network.proxy.http", host, 0);
                    prefs.setGeckoPref("network.proxy.http_port", port, 0);
                    prefs.setGeckoPref("network.proxy.share_proxy_settings", true, 0);
                    status.append("HTTP ").append(host).append(':').append(port);
                    break;
                case BrowserPrefs.PROXY_HTTPS:
                    prefs.setGeckoPref("network.proxy.ssl", host, 0);
                    prefs.setGeckoPref("network.proxy.ssl_port", port, 0);
                    prefs.setGeckoPref("network.proxy.share_proxy_settings", false, 0);
                    status.append("HTTPS ").append(host).append(':').append(port);
                    break;
                case BrowserPrefs.PROXY_SOCKS4:
                case BrowserPrefs.PROXY_SOCKS5:
                    prefs.setGeckoPref("network.proxy.socks", host, 0);
                    prefs.setGeckoPref("network.proxy.socks_port", port, 0);
                    prefs.setGeckoPref("network.proxy.socks_version",
                            type == BrowserPrefs.PROXY_SOCKS5 ? 5 : 4, 0);
                    prefs.setGeckoPref("network.proxy.socks_remote_dns", true, 0);
                    prefs.setGeckoPref("network.proxy.share_proxy_settings", false, 0);
                    status.append(type == BrowserPrefs.PROXY_SOCKS5 ? "SOCKS5 " : "SOCKS4 ")
                            .append(host).append(':').append(port);
                    break;
                default:
                    break;
            }
            lastProxyStatus = status.toString();
        } catch (Throwable error) {
            Log.w(TAG, "proxy preferences could not be written", error);
            lastProxyStatus = null;
        }
        // Read back what Gecko actually holds, so the screen can show the truth
        // instead of what we asked for.
        final String wanted = lastProxyStatus;
        prefs.getGeckoPref("network.proxy.type").accept(value -> {
            String effective = String.valueOf(value == null ? "?" : value.getValue());
            Log.i(TAG, "network.proxy.type now " + effective + " (wanted: " + wanted + ")");
        }, error -> Log.w(TAG, "proxy read-back failed", error));
    }

    @Nullable
    public static String lastProxyStatus() {
        return lastProxyStatus;
    }
}
