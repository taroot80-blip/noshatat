package com.almaateeq.shatat;

import android.app.Notification;
import android.app.PendingIntent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** صندوق شتات: في ذاكرة الهاتف المؤقتة فقط، لا يُكتب إلى ملف ولا يُرفع إلى أي مكان. */
final class Store {
    static final int MAX_ITEMS = 300;
    static final int MAX_PICTURES = 40;

    static final class Item {
        long id;
        String key, pkg, app, title, text, picture, kind;
        long time;
        boolean read, replied;
        PendingIntent content;
        Notification.Action[] actions;
        int reply = -1;
    }

    private static final ArrayList<Item> items = new ArrayList<>();
    private static long seq = 1;
    static volatile Runnable onChange;

    static synchronized void add(Item it) {
        it.id = seq++;
        items.add(0, it);
        while (items.size() > MAX_ITEMS) items.remove(items.size() - 1);
        for (int i = MAX_PICTURES; i < items.size(); i++) items.get(i).picture = null;
    }

    static synchronized Item lastFor(String key) {
        for (Item i : items) if (i.key.equals(key)) return i;
        return null;
    }

    static synchronized Item get(long id) {
        for (Item i : items) if (i.id == id) return i;
        return null;
    }

    static synchronized List<Item> all() { return new ArrayList<>(items); }

    static synchronized void remove(long id) { items.removeIf(i -> i.id == id); }

    static synchronized void removePkg(String pkg) { items.removeIf(i -> i.pkg.equals(pkg)); }

    static synchronized void removeSender(String pkg, String title) { items.removeIf(i -> i.pkg.equals(pkg) && i.title.equals(title)); }

    static synchronized void clear() { items.clear(); }

    static synchronized void markRead() { for (Item i : items) i.read = true; }

    /** عدد غير المقروء لكل تطبيق، بترتيب ظهوره. */
    static synchronized Map<String, Integer> unreadByApp() {
        LinkedHashMap<String, Integer> m = new LinkedHashMap<>();
        for (Item i : items) if (!i.read) m.merge(i.app, 1, Integer::sum);
        return m;
    }

    static synchronized Map<String, Integer> unreadByPkg() {
        LinkedHashMap<String, Integer> m = new LinkedHashMap<>();
        for (Item i : items) if (!i.read) m.merge(i.pkg, 1, Integer::sum);
        return m;
    }

    static void changed() {
        Runnable r = onChange;
        if (r != null) r.run();
    }

    private Store() {}
}
