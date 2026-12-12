package com.almaateeq.shatat;

/** منصات التواصل المعروفة، تُقترح إن كانت مثبتة على الهاتف. ويمكن إضافة أي تطبيق آخر. */
final class Known {
    static final String[][] LIST = {
            {"com.whatsapp", "واتساب"},
            {"com.whatsapp.w4b", "واتساب للأعمال"},
            {"com.instagram.android", "إنستغرام"},
            {"org.telegram.messenger", "تليجرام"},
            {"org.telegram.messenger.web", "تليجرام"},
            {"com.snapchat.android", "سناب شات"},
            {"com.imo.android.imoim", "إيمو"},
            {"com.imo.android.imoimbeta", "إيمو"},
            {"com.facebook.katana", "فيسبوك"},
            {"com.facebook.lite", "فيسبوك لايت"},
            {"com.facebook.orca", "ماسنجر"},
            {"com.twitter.android", "إكس"},
            {"com.zhiliaoapp.musically", "تيك توك"},
            {"com.ss.android.ugc.trill", "تيك توك"},
            {"com.instagram.barcelona", "ثريدز"},
            {"com.google.android.youtube", "يوتيوب"},
            {"org.thoughtcrime.securesms", "سيغنال"},
            {"com.viber.voip", "فايبر"},
            {"im.thebot.messenger", "بوتيم"},
            {"com.discord", "ديسكورد"},
            {"com.linkedin.android", "لينكدإن"},
            {"com.pinterest", "بنترست"},
            {"com.skype.raider", "سكايب"},
            {"jp.naver.line.android", "لاين"},
    };

    static String name(String pkg) {
        for (String[] k : LIST) if (k[0].equals(pkg)) return k[1];
        return pkg;
    }

    private Known() {}
}
