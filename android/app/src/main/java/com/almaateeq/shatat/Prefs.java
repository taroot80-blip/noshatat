package com.almaateeq.shatat;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/** الإعدادات وحدها هي ما يُحفظ: المنصات وحالاتها، ووضع المفتاح، والمستثنون. لا رسائل. */
final class Prefs {
    static final String ON = "on", MUTE = "mute", OFF = "off";

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("shatat", Context.MODE_PRIVATE);
    }

    static JSONObject platforms(Context c) {
        try { return new JSONObject(sp(c).getString("platforms", "{}")); }
        catch (Exception e) { return new JSONObject(); }
    }

    /** حالة المنصة: on أو mute أو off، أو null إن لم تُضف. */
    static String state(Context c, String pkg) {
        String s = platforms(c).optString(pkg, "");
        return s.isEmpty() ? null : s;
    }

    static synchronized void setState(Context c, String pkg, String st) {
        JSONObject o = platforms(c);
        try {
            if (st == null) o.remove(pkg); else o.put(pkg, st);
        } catch (Exception ignored) {}
        sp(c).edit().putString("platforms", o.toString()).apply();
    }

    static String mode(Context c) { return sp(c).getString("mode", "pass"); }

    static void setMode(Context c, String m) { sp(c).edit().putString("mode", m).apply(); }

    static String theme(Context c) { return sp(c).getString("theme", "basma"); }

    static void setTheme(Context c, String t) { sp(c).edit().putString("theme", t).apply(); }

    static boolean consent(Context c) { return sp(c).getBoolean("consent", false); }

    static void setConsent(Context c, boolean v) { sp(c).edit().putBoolean("consent", v).apply(); }

    static String view(Context c) { return sp(c).getString("view", "single"); }

    static void setView(Context c, String v) { sp(c).edit().putString("view", v).apply(); }

    static String fontScale(Context c) { return sp(c).getString("fontScale", "1"); }

    static void setFontScale(Context c, String v) { sp(c).edit().putString("fontScale", v).apply(); }

    /** المحظورون داخل شتات: [{pkg, name}] — لا يمس حساب المنصة نفسها. */
    static JSONArray blocked(Context c) {
        try { return new JSONArray(sp(c).getString("blocked", "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }

    static boolean isBlocked(Context c, String pkg, String name) {
        JSONArray a = blocked(c);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && pkg.equals(o.optString("pkg")) && name.equals(o.optString("name"))) return true;
        }
        return false;
    }

    static synchronized void setBlocked(Context c, String pkg, String name, boolean on) {
        JSONArray a = blocked(c), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o == null || (pkg.equals(o.optString("pkg")) && name.equals(o.optString("name")))) continue;
            out.put(o);
        }
        if (on) {
            try { out.put(new JSONObject().put("pkg", pkg).put("name", name)); } catch (Exception ignored) {}
        }
        sp(c).edit().putString("blocked", out.toString()).apply();
    }

    static JSONArray vip(Context c) {
        try { return new JSONArray(sp(c).getString("vip", "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }

    static void setVip(Context c, String json) {
        try { sp(c).edit().putString("vip", new JSONArray(json).toString()).apply(); }
        catch (Exception ignored) {}
    }

    private Prefs() {}
}
