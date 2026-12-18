package com.almaateeq.shatat;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.window.OnBackInvokedDispatcher;

public class MainActivity extends Activity {
    WebView web;
    private FrameLayout root;
    private FrameLayout adBox;
    private boolean pending;

    /** ألوان حافتي الشاشة (خلف شريط الحالة وشريط التنقل) لكل واجهة: أعلى، أسفل، وهل أيقونات الأسفل داكنة. */
    private int[] edges(String theme) {
        switch (theme) {
            case "tasweeq": return new int[]{0xFF173A2B, 0xFFFFFFFF, 1};
            case "maktabi": return new int[]{0xFF1A1209, 0xFF22180D, 0};
            default:        return new int[]{0xFF0B0805, 0xFF100B07, 0};
        }
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        InAppUpdates.attach(this);
        getWindow().setBackgroundDrawable(new ColorDrawable(Color.rgb(11, 8, 5)));

        root = new FrameLayout(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);
        col.addView(web, new LinearLayout.LayoutParams(-1, 0, 1f));
        adBox = new FrameLayout(this);
        adBox.setVisibility(View.GONE);
        col.addView(adBox, new LinearLayout.LayoutParams(-1, -2));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        applyBars();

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
        ws.setTextZoom(100);   // التكبير يتم من «حجم الخط» داخل شتات
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.addJavascriptInterface(new Bridge(this), "Shatat");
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

        Ads.start(this, adBox);
    }

    /** يلوّن حافتي الشاشة ولون أيقونات النظام حسب الواجهة المختارة. */
    @SuppressWarnings("deprecation")
    void applyBars() {
        int[] e = edges(Prefs.theme(this));
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{e[0], e[0], e[1], e[1]}));
        adBox.setBackgroundColor(e[1]);
        if (Build.VERSION.SDK_INT < 35) {
            getWindow().setStatusBarColor(e[0]);
            getWindow().setNavigationBarColor(e[1]);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
                c.setSystemBarsAppearance(e[2] == 1 ? WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS : 0,
                        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
            }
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
