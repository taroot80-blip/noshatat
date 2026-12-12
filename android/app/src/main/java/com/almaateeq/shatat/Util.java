package com.almaateeq.shatat;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.util.HashMap;

final class Util {
    private static final HashMap<String, String> labels = new HashMap<>();
    private static final HashMap<String, String> icons = new HashMap<>();

    static String str(CharSequence cs) { return cs == null ? "" : cs.toString().trim(); }

    static boolean installed(Context c, String pkg) {
        try { c.getPackageManager().getApplicationInfo(pkg, 0); return true; }
        catch (PackageManager.NameNotFoundException e) { return false; }
    }

    static synchronized String label(Context c, String pkg) {
        String l = labels.get(pkg);
        if (l != null) return l;
        try {
            PackageManager pm = c.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            l = pm.getApplicationLabel(ai).toString();
        } catch (Exception e) { l = Known.name(pkg); }
        labels.put(pkg, l);
        return l;
    }

    static synchronized String icon(Context c, String pkg) {
        String d = icons.get(pkg);
        if (d != null) return d;
        try {
            Drawable dr = c.getPackageManager().getApplicationIcon(pkg);
            d = dataUrl(toBitmap(dr, 96), 96, false);
        } catch (Exception e) { d = ""; }
        icons.put(pkg, d);
        return d;
    }

    static Bitmap toBitmap(Drawable d, int max) {
        if (d instanceof BitmapDrawable && ((BitmapDrawable) d).getBitmap() != null) {
            return ((BitmapDrawable) d).getBitmap();
        }
        int w = d.getIntrinsicWidth() > 0 ? d.getIntrinsicWidth() : max;
        int h = d.getIntrinsicHeight() > 0 ? d.getIntrinsicHeight() : max;
        float s = Math.min(1f, (float) max / Math.max(w, h));
        w = Math.max(1, Math.round(w * s));
        h = Math.max(1, Math.round(h * s));
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        d.setBounds(0, 0, w, h);
        d.draw(cv);
        return b;
    }

    static String dataUrl(Bitmap b, int maxW, boolean jpeg) {
        if (b == null) return null;
        Bitmap s = b;
        if (b.getWidth() > maxW) {
            int h = Math.max(1, Math.round(b.getHeight() * (maxW / (float) b.getWidth())));
            s = Bitmap.createScaledBitmap(b, maxW, h, true);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        s.compress(jpeg ? Bitmap.CompressFormat.JPEG : Bitmap.CompressFormat.PNG, jpeg ? 72 : 100, out);
        return (jpeg ? "data:image/jpeg;base64," : "data:image/png;base64,")
                + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }

    private Util() {}
}
