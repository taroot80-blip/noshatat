package com.almaateeq.shatat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcelable;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import org.json.JSONArray;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * يستلم إشعارات المنصات التي أضافها صاحب الهاتف فقط.
 * لا يغيّر إعدادات أي تطبيق: الإخفاء يعني إزالة الإشعار من الشريط بعد أن يُنقل إلى صندوق شتات.
 */
public class ShatatListener extends NotificationListenerService {
    static volatile boolean connected;
    static final int DIGEST_ID = 7;
    private static final String CHANNEL = "digest";

    private static final Pattern REQUEST = Pattern.compile(
            "طلب صداقة|طلب متابعة|طلب انضمام|يريد متابعتك|طلب متابعتك|أرسل إليك طلب|أرسل لك طلب|أضافك|يطلب|موافقة"
                    + "|friend request|follow request|requested to follow|wants to follow|added you|request",
            Pattern.CASE_INSENSITIVE);

    @Override public void onListenerConnected() { connected = true; Store.changed(); }

    @Override public void onListenerDisconnected() { connected = false; Store.changed(); }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try { handle(sbn); } catch (Throwable ignored) {}
    }

    private void handle(StatusBarNotification sbn) {
        String pkg = sbn.getPackageName();
        if (pkg.equals(getPackageName())) return;

        String st = Prefs.state(this, pkg);
        if (st == null || Prefs.OFF.equals(st)) return;          // لم تُضف أو موقوفة: لا يستقبل منها شيئًا

        Notification n = sbn.getNotification();
        // المكالمات الجارية والخدمات الدائمة تبقى كما هي
        if ((n.flags & Notification.FLAG_ONGOING_EVENT) != 0
                || (n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0) return;

        Bundle x = n.extras;
        String title = Util.str(x.getCharSequence(Notification.EXTRA_TITLE));
        String conv = Util.str(x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE));
        String text = Util.str(x.getCharSequence(Notification.EXTRA_BIG_TEXT));
        if (text.isEmpty()) text = Util.str(x.getCharSequence(Notification.EXTRA_TEXT));

        boolean mine = false;
        Parcelable[] msgs = x.getParcelableArray(Notification.EXTRA_MESSAGES);
        if (msgs != null && msgs.length > 0 && msgs[msgs.length - 1] instanceof Bundle) {
            Bundle m = (Bundle) msgs[msgs.length - 1];
            CharSequence t = m.getCharSequence("text");
            if (t != null) text = t.toString().trim();
            String sender = Util.str(m.getCharSequence("sender"));
            if (sender.isEmpty() && Build.VERSION.SDK_INT >= 28) sender = personName(m);
            if (sender.isEmpty()) mine = true;                    // آخر رسالة من صاحب الهاتف نفسه (رده)
            else if (!conv.isEmpty()) { title = conv; text = sender + ": " + text; }
            else title = sender;
        }

        // محظور في شتات: يُرفع إشعاره ولا يدخل الصندوق
        if (!title.isEmpty() && Prefs.isBlocked(this, pkg, title)) {
            cancelNotification(sbn.getKey());
            return;
        }

        String mode = Prefs.mode(this);
        boolean hide = shouldHide(st, mode, title + " " + conv);

        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) {
            if (hide) cancelNotification(sbn.getKey());
            return;
        }
        if (title.isEmpty() && text.isEmpty()) return;

        boolean added = false;
        if (!mine) {
            Store.Item last = Store.lastFor(sbn.getKey());
            if (last == null || !(text.equals(last.text) && title.equals(last.title))) {
                Store.add(build(sbn, n, x, pkg, title, text));
                added = true;
            }
        }
        if (hide) cancelNotification(sbn.getKey());
        if (added && "digest".equals(mode)) postDigest();
        if (added) Store.changed();
    }

    private Store.Item build(StatusBarNotification sbn, Notification n, Bundle x,
                             String pkg, String title, String text) {
        Store.Item it = new Store.Item();
        it.key = sbn.getKey();
        it.pkg = pkg;
        it.app = Util.label(this, pkg);
        it.title = title;
        it.text = text;
        it.time = sbn.getPostTime();
        it.content = n.contentIntent;
        it.actions = n.actions;
        if (n.actions != null) {
            for (int i = 0; i < n.actions.length; i++) {
                RemoteInput[] ri = n.actions[i].getRemoteInputs();
                if (ri != null && ri.length > 0) { it.reply = i; break; }
            }
        }
        it.picture = picture(x);
        if (it.picture != null) it.kind = "photo";
        else if (REQUEST.matcher(title + " " + text).find()) it.kind = "req";
        else if (it.reply >= 0 || Notification.CATEGORY_MESSAGE.equals(n.category)) it.kind = "msg";
        else it.kind = "alert";
        return it;
    }

    private String picture(Bundle x) {
        try {
            Bitmap b = null;
            Object p = x.get(Notification.EXTRA_PICTURE);
            if (p instanceof Bitmap) b = (Bitmap) p;
            if (b == null && Build.VERSION.SDK_INT >= 31) {
                Object ic = x.get("android.pictureIcon");
                if (ic instanceof Icon) {
                    Drawable d = ((Icon) ic).loadDrawable(this);
                    if (d != null) b = Util.toBitmap(d, 640);
                }
            }
            return b == null ? null : Util.dataUrl(b, 640, true);
        } catch (Throwable t) { return null; }
    }

    private static String personName(Bundle m) {
        Object p = m.get("sender_person");
        if (p instanceof Person) return Util.str(((Person) p).getName());
        return "";
    }

    private boolean shouldHide(String st, String mode, String who) {
        if (Prefs.MUTE.equals(st)) return true;
        switch (mode) {
            case "gather":
            case "digest": return true;
            case "silent": return !isVip(who);
            default: return false;
        }
    }

    private boolean isVip(String who) {
        JSONArray v = Prefs.vip(this);
        for (int i = 0; i < v.length(); i++) {
            String name = v.optString(i).trim();
            if (!name.isEmpty() && who.contains(name)) return true;
        }
        return false;
    }

    /** إشعار واحد يعدّ ما وصل، بدل سيل الإشعارات. */
    private void postDigest() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "ملخص شتات",
                    NotificationManager.IMPORTANCE_DEFAULT));
        }
        Map<String, Integer> m = Store.unreadByApp();
        int total = 0;
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : m.entrySet()) {
            total += e.getValue();
            if (sb.length() > 0) sb.append(" • ");
            sb.append(e.getValue()).append(' ').append(e.getKey());
        }
        if (total == 0) return;
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification note = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setColor(0xFFF2B632)
                .setContentTitle("شتات: " + total + " جديد")
                .setContentText(sb.toString())
                .setStyle(new Notification.BigTextStyle().bigText(sb.toString()))
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(open)
                .build();
        try { nm.notify(DIGEST_ID, note); } catch (SecurityException ignored) {}
    }
}
