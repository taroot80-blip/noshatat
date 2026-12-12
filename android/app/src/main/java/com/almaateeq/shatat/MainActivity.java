package com.almaateeq.shatat;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.window.OnBackInvokedDispatcher;

public class MainActivity extends Activity {
    WebView web;
    private Bridge bridge;
    private boolean pending;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.rgb(11, 8, 5)));

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(11, 8, 5));
        web = new WebView(this);
        web.setBackgroundColor(Color.rgb(11, 8, 5));
        root.addView(web, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);

        // الواجهة لا تختفي خلف أشرطة النظام ولا لوحة المفاتيح
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener((v, in) -> {
                android.graphics.Insets s = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime()
                        | WindowInsets.Type.displayCutout());
                v.setPadding(s.left, s.top, s.right, s.bottom);
                return WindowInsets.CONSUMED;
            });
        }

        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setTextZoom(100);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        bridge = new Bridge(this);
        web.addJavascriptInterface(bridge, "Shatat");
        web.loadUrl("file:///android_asset/www/index.html");

        Store.onChange = () -> runOnUiThread(this::push);

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }

        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        }
    }

    private void push() {
        if (pending) return;
        pending = true;
        web.postDelayed(() -> {
            pending = false;
            web.evaluateJavascript("window.onShatat&&onShatat()", null);
        }, 120);
    }

    private void back() {
        web.evaluateJavascript("window.shatatBack?shatatBack():false", v -> {
            if (!"true".equals(v)) moveTaskToBack(true);
        });
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() { back(); }

    @Override
    protected void onResume() {
        super.onResume();
        web.evaluateJavascript("window.onShatat&&onShatat(true)", null);
    }

    @Override
    protected void onDestroy() {
        Store.onChange = null;
        web.destroy();
        super.onDestroy();
    }
}
