package com.almaateeq.shatat;

import android.app.ActivityOptions;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** الجسر بين الواجهة (www) وخدمة شتات. */
final class Bridge {
    private final MainActivity act;

    Bridge(MainActivity act) { this.act = act; }

    boolean granted() {
        String flat = Settings.Secure.getString(act.getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(act.getPackageName() + "/");
    }

    @JavascriptInterface
    public String state() {
        try {
            JSONObject o = new JSONObject();
            o.put("granted", granted());
            o.put("mode", Prefs.mode(act));
            o.put("theme", Prefs.theme(act));
            o.put("fontScale", Prefs.fontScale(act));
            o.put("view", Prefs.view(act));
            o.put("consent", Prefs.consent(act));
            o.put("vip", Prefs.vip(act));
            JSONArray bl = Prefs.blocked(act);
            for (int i = 0; i < bl.length(); i++) {
                JSONObject b = bl.optJSONObject(i);
                if (b != null) b.put("app", Util.label(act, b.optString("pkg")));
            }
            o.put("blocked", bl);
            Map<String, Integer> unread = Store.unreadByPkg();

            JSONArray plats = new JSONArray();
            JSONObject saved = Prefs.platforms(act);
            Iterator<String> keys = saved.keys();
            while (keys.hasNext()) {
                String pkg = keys.next();
                JSONObject p = new JSONObject();
                p.put("pkg", pkg);
                p.put("name", Util.label(act, pkg));
                p.put("icon", Util.icon(act, pkg));
                p.put("state", saved.optString(pkg));
                p.put("installed", Util.installed(act, pkg));
                Integer u = unread.get(pkg);
                p.put("unread", u == null ? 0 : u);
                plats.put(p);
            }
            o.put("platforms", plats);

            JSONArray sug = new JSONArray();
            ArrayList<String> seenNames = new ArrayList<>();
            for (String[] k : Known.LIST) {
                if (saved.has(k[0]) || !Util.installed(act, k[0])) continue;
                String name = Util.label(act, k[0]);
                if (seenNames.contains(name)) continue;
                seenNames.add(name);
                JSONObject p = new JSONObject();
                p.put("pkg", k[0]);
                p.put("name", name);
                p.put("icon", Util.icon(act, k[0]));
                sug.put(p);
            }
            o.put("suggestions", sug);
            return o.toString();
        } catch (Exception e) { return "{}"; }
    }

    @JavascriptInterface
    public String feed() {
        JSONArray a = new JSONArray();
        try {
            for (Store.Item i : Store.all()) {
                JSONObject o = new JSONObject();
                o.put("id", i.id);
                o.put("pkg", i.pkg);
                o.put("app", i.app);
                o.put("title", i.title);
                o.put("text", i.text);
                o.put("kind", i.kind);
                o.put("time", i.time);
                o.put("read", i.read);
                o.put("replied", i.replied);
                o.put("reply", i.reply);
                if (i.picture != null) o.put("picture", i.picture);
                JSONArray acts = new JSONArray();
                if (i.actions != null) {
                    for (int k = 0; k < i.actions.length; k++) {
                        if (k == i.reply || i.actions[k] == null || i.actions[k].title == null) continue;
                        JSONObject ac = new JSONObject();
                        ac.put("i", k);
                        ac.put("t", i.actions[k].title.toString());
                        acts.put(ac);
                    }
                }
                o.put("actions", acts);
                a.put(o);
            }
        } catch (Exception ignored) {}
        return a.toString();
    }

    @JavascriptInterface
    public String launcherApps() {
        JSONArray a = new JSONArray();
        try {
            PackageManager pm = act.getPackageManager();
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> list = pm.queryIntentActivities(q, 0);
            JSONObject saved = Prefs.platforms(act);
            ArrayList<String> seen = new ArrayList<>();
            for (ResolveInfo r : list) {
                String pkg = r.activityInfo.packageName;
                if (pkg.equals(act.getPackageName()) || saved.has(pkg) || seen.contains(pkg)) continue;
                seen.add(pkg);
                JSONObject o = new JSONObject();
                o.put("pkg", pkg);
                o.put("name", Util.label(act, pkg));
                o.put("icon", Util.icon(act, pkg));
                a.put(o);
            }
        } catch (Exception ignored) {}
        return a.toString();
    }

    @JavascriptInterface
    public void setMode(String m) {
        Prefs.setMode(act, m);
        if (!"digest".equals(m)) cancelDigest();
    }

    /** st: on أو mute أو off، أو remove للحذف من شتات. */
    @JavascriptInterface
    public void setPlatform(String pkg, String st) {
        if ("remove".equals(st)) { Prefs.setState(act, pkg, null); Store.removePkg(pkg); }
        else Prefs.setState(act, pkg, st);
    }

    @JavascriptInterface
    public void setTheme(String t) {
        Prefs.setTheme(act, t);
        act.runOnUiThread(act::applyBars);
    }

    @JavascriptInterface
    public void setConsent(boolean v) { Prefs.setConsent(act, v); }

    @JavascriptInterface
    public void openUrl(String url) {
        if (!url.startsWith("https://")) return;
        act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
    }

    @JavascriptInterface
    public void setView(String v) { Prefs.setView(act, v); }

    @JavascriptInterface
    public void setFontScale(String v) { Prefs.setFontScale(act, v); }

    @JavascriptInterface
    public void setVip(String json) { Prefs.setVip(act, json); }

    @JavascriptInterface
    public String reply(long id, String text) {
        Store.Item it = Store.get(id);
        if (it == null || it.reply < 0 || it.actions == null) return "gone";
        try {
            Notification.Action a = it.actions[it.reply];
            RemoteInput[] ris = a.getRemoteInputs();
            Intent intent = new Intent();
            Bundle b = new Bundle();
            for (RemoteInput ri : ris) b.putCharSequence(ri.getResultKey(), text);
            RemoteInput.addResultsToIntent(ris, intent, b);
            a.actionIntent.send(act, 0, intent);
            it.replied = true;
            it.read = true;
            return "ok";
        } catch (PendingIntent.CanceledException e) {
            return "expired";
        } catch (Exception e) {
            return "error";
        }
    }

    @JavascriptInterface
    public String action(long id, int idx) {
        Store.Item it = Store.get(id);
        if (it == null || it.actions == null || idx < 0 || idx >= it.actions.length) return "gone";
        try {
            send(it.actions[idx].actionIntent);
            it.read = true;
            return "ok";
        } catch (Exception e) { return "expired"; }
    }

    @JavascriptInterface
    public void open(long id) {
        Store.Item it = Store.get(id);
        if (it == null) return;
        it.read = true;
        if (it.content != null) {
            try { send(it.content); return; } catch (Exception ignored) {}
        }
        Intent l = act.getPackageManager().getLaunchIntentForPackage(it.pkg);
        if (l != null) {
            l.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(l);
        }
    }

    @SuppressWarnings("deprecation")
    private void send(PendingIntent pi) throws PendingIntent.CanceledException {
        if (Build.VERSION.SDK_INT >= 34) {
            ActivityOptions o = ActivityOptions.makeBasic();
            o.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
            pi.send(act, 0, null, null, null, null, o.toBundle());
        } else {
            pi.send();
        }
    }

    /** حظر المرسل داخل شتات، ويُرجَع الاسم المحظور. */
    @JavascriptInterface
    public String block(long id) {
        Store.Item it = Store.get(id);
        if (it == null || it.title == null || it.title.isEmpty()) return "";
        Prefs.setBlocked(act, it.pkg, it.title, true);
        Store.removeSender(it.pkg, it.title);
        return it.pkg + "\n" + it.title;
    }

    @JavascriptInterface
    public void unblock(String pkg, String name) { Prefs.setBlocked(act, pkg, name, false); }

    @JavascriptInterface
    public void dismiss(long id) { Store.remove(id); }

    @JavascriptInterface
    public void clearAll() { Store.clear(); cancelDigest(); }

    @JavascriptInterface
    public void markRead() { Store.markRead(); cancelDigest(); }

    @JavascriptInterface
    public void openAccess() {
        act.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
    }

    /** في أندرويد 13 فما بعد، التطبيق المثبت من ملف يحتاج «السماح بالإعدادات المقيدة» من صفحة معلوماته. */
    @JavascriptInterface
    public void openAppInfo() {
        act.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + act.getPackageName())));
    }

    @JavascriptInterface
    public int sdk() { return Build.VERSION.SDK_INT; }

    @JavascriptInterface
    public void haptic() {
        act.runOnUiThread(() -> act.web.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP));
    }

    private void cancelDigest() {
        NotificationManager nm = act.getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(ShatatListener.DIGEST_ID);
    }
}
