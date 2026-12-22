package io.github.abdurazaaqmohammed.feature.browser;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

import androidx.annotation.Nullable;

import io.github.abdurazaaqmohammed.MPManager.R;
import io.github.abdurazaaqmohammed.ui.common.base.BaseActivity;

/**
 * Entry point for the browser tool.
 *
 * <p>The browser engine needs Android 8 or newer, while the rest of the app
 * still runs from Android 6. This class holds no engine types at all, so it
 * loads safely on the older versions and says plainly why the browser is not
 * there instead of crashing.
 */
public final class BrowserActivity extends BaseActivity {

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !hasArm64()) {
            android.widget.TextView message = new android.widget.TextView(this);
            int pad = Math.round(24 * getResources().getDisplayMetrics().density);
            message.setPadding(pad, pad, pad, pad);
            message.setText(Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                    ? R.string.browser_needs_android8
                    : R.string.browser_needs_arm64);
            setContentView(message);
            return;
        }
        // Named rather than referenced as a class so the engine classes are
        // never resolved on Android 6 and 7.
        startActivity(new Intent().setClassName(this,
                "io.github.abdurazaaqmohammed.feature.browser.GeckoBrowserActivity"));
        finish();
    }

    /** The engine ships for 64-bit arm only, so 32-bit phones get the message. */
    private static boolean hasArm64() {
        for (String abi : Build.SUPPORTED_64_BIT_ABIS) {
            if ("arm64-v8a".equals(abi)) return true;
        }
        return false;
    }
}
