package io.github.abdurazaaqmohammed.feature.browser;

import android.content.Context;
import android.content.SharedPreferences;

/** Settings for the GeckoView browser. Nothing here affects the rest of the app. */
public final class BrowserPrefs {

    private static final String FILE = "da_browser";

    public static final int PROXY_NONE = 0;
    public static final int PROXY_HTTP = 1;
    public static final int PROXY_HTTPS = 2;
    public static final int PROXY_SOCKS4 = 3;
    public static final int PROXY_SOCKS5 = 4;

    public static final int DNS_DEVICE = 0;
    public static final int DNS_DOH = 1;

    public static final String DEFAULT_HOME = "https://www.google.com";
    public static final String DEFAULT_DOH = "https://dns.google/dns-query";

    private BrowserPrefs() {}

    public static SharedPreferences get(Context context) {
        return context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** SAF tree the user picked, or empty for the public Downloads folder. */
    public static String downloadTree(Context context) {
        return get(context).getString("download_tree", "");
    }

    public static String downloadLabel(Context context) {
        String label = get(context).getString("download_label", "");
        return label == null || label.isEmpty()
                ? context.getString(io.github.abdurazaaqmohammed.MPManager.R.string.browser_downloads_default)
                : label;
    }

    public static void setDownloadTree(Context context, String uri, String label) {
        get(context).edit().putString("download_tree", uri == null ? "" : uri)
                .putString("download_label", label == null ? "" : label).apply();
    }

    public static boolean adBlock(Context context) {
        return get(context).getBoolean("adblock", true);
    }

    public static void setAdBlock(Context context, boolean on) {
        get(context).edit().putBoolean("adblock", on).apply();
    }

    public static int proxyType(Context context) {
        return get(context).getInt("proxy_type", PROXY_NONE);
    }

    public static String proxyHost(Context context) {
        return get(context).getString("proxy_host", "");
    }

    public static int proxyPort(Context context) {
        return get(context).getInt("proxy_port", 0);
    }

    public static void setProxy(Context context, int type, String host, int port) {
        get(context).edit().putInt("proxy_type", type)
                .putString("proxy_host", host == null ? "" : host.trim())
                .putInt("proxy_port", port).apply();
    }

    public static int dnsMode(Context context) {
        return get(context).getInt("dns_mode", DNS_DEVICE);
    }

    public static String dnsUri(Context context) {
        String uri = get(context).getString("dns_uri", "");
        return uri == null || uri.isEmpty() ? DEFAULT_DOH : uri;
    }

    public static void setDns(Context context, int mode, String uri) {
        get(context).edit().putInt("dns_mode", mode)
                .putString("dns_uri", uri == null ? "" : uri.trim()).apply();
    }

    public static String home(Context context) {
        String home = get(context).getString("home", "");
        return home == null || home.isEmpty() ? DEFAULT_HOME : home;
    }

    public static void setHome(Context context, String url) {
        get(context).edit().putString("home", url == null ? "" : url.trim()).apply();
    }

    public static long lastColdStart(Context context) {
        return get(context).getLong("last_cold_start", 0L);
    }

    public static void setLastColdStart(Context context, long millis) {
        get(context).edit().putLong("last_cold_start", millis).apply();
    }
}
