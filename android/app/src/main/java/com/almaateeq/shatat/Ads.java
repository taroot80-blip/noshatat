package com.almaateeq.shatat;

import android.util.DisplayMetrics;
import android.view.View;
import android.widget.FrameLayout;

import com.google.android.gms.ads.AdListener;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdSize;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.RequestConfiguration;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.UserMessagingPlatform;

/**
 * شريط إعلان AdMob أسفل الشاشة.
 * تصنيف المحتوى G (للجميع) مفروض من الكود، والموافقة على الخصوصية تُطلب حيث يلزم القانون.
 * المعرّفات تأتي من أسرار المستودع (ADMOB_APP وADMOB_BANNER)، وإن غابت تُستعمل معرّفات Google التجريبية.
 */
final class Ads {
    private static boolean started;

    static void start(MainActivity a, FrameLayout box) {
        try {
            ConsentInformation ci = UserMessagingPlatform.getConsentInformation(a);
            ConsentRequestParameters p = new ConsentRequestParameters.Builder().build();
            ci.requestConsentInfoUpdate(a, p,
                    () -> UserMessagingPlatform.loadAndShowConsentFormIfRequired(a, err -> init(a, box, ci)),
                    err -> init(a, box, ci));
            if (ci.canRequestAds()) init(a, box, ci);
        } catch (Throwable t) { /* الإعلان لا يعطّل شتات أبدًا */ }
    }

    private static void init(MainActivity a, FrameLayout box, ConsentInformation ci) {
        if (started || !ci.canRequestAds()) return;
        started = true;
        MobileAds.setRequestConfiguration(new RequestConfiguration.Builder()
                .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_G)
                .build());
        new Thread(() -> {
            MobileAds.initialize(a, s -> {});
            a.runOnUiThread(() -> banner(a, box));
        }).start();
    }

    private static void banner(MainActivity a, FrameLayout box) {
        if (a.isFinishing() || a.isDestroyed()) return;
        AdView v = new AdView(a);
        v.setAdUnitId(a.getString(R.string.admob_banner));
        DisplayMetrics dm = a.getResources().getDisplayMetrics();
        int w = (int) (dm.widthPixels / dm.density);
        v.setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(a, w));
        box.removeAllViews();
        box.addView(v, new FrameLayout.LayoutParams(-2, -2, android.view.Gravity.CENTER));
        v.setAdListener(new AdListener() {
            @Override public void onAdLoaded() { box.setVisibility(View.VISIBLE); }
            @Override public void onAdFailedToLoad(LoadAdError e) { box.setVisibility(View.GONE); }
        });
        v.loadAd(new AdRequest.Builder().build());
    }

    private Ads() {}
}
