package com.qeder.baloncuk;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** "Kaldığın yerden devam et" listesi, bölüm dili hafızası ve bölüm geçişi için kardeş listesi. */
final class Library {

    static final class Item {
        Sources.Spec spec;
        int page, total;
        long time;
        String lang;
    }

    /** Okuyucudan sonraki bölüme geçmek için, kütüphanede açılan klasördeki bölümler. */
    static List<Sources.Spec> siblings = new ArrayList<>();
    static int siblingIndex = -1;

    private final SharedPreferences sp;

    Library(Context c) {
        sp = c.getApplicationContext().getSharedPreferences("library", Context.MODE_PRIVATE);
    }

    // ---------------- Spec <-> Intent/JSON ----------------

    static void put(Intent it, Sources.Spec s) {
        it.putExtra("type", s.type);
        it.putExtra("uri", s.uri);
        it.putExtra("tree", s.tree);
        it.putExtra("title", s.title);
        if (s.uris != null) it.putStringArrayListExtra("uris", s.uris);
    }

    static Sources.Spec from(Intent it) {
        if (!it.hasExtra("type")) return null;
        Sources.Spec s = new Sources.Spec();
        s.type = it.getIntExtra("type", 0);
        s.uri = it.getStringExtra("uri");
        s.tree = it.getStringExtra("tree");
        s.title = it.getStringExtra("title");
        s.uris = it.getStringArrayListExtra("uris");
        return s;
    }

    static JSONObject toJson(Sources.Spec s) throws Exception {
        JSONObject o = new JSONObject();
        o.put("type", s.type);
        if (s.uri != null) o.put("uri", s.uri);
        if (s.tree != null) o.put("tree", s.tree);
        o.put("title", s.title == null ? "" : s.title);
        if (s.uris != null) {
            JSONArray a = new JSONArray();
            for (String u : s.uris) a.put(u);
            o.put("uris", a);
        }
        return o;
    }

    static Sources.Spec specFrom(JSONObject o) {
        Sources.Spec s = new Sources.Spec();
        s.type = o.optInt("type", 0);
        s.uri = o.has("uri") ? o.optString("uri") : null;
        s.tree = o.has("tree") ? o.optString("tree") : null;
        s.title = o.optString("title", "Bölüm");
        JSONArray a = o.optJSONArray("uris");
        if (a != null) {
            s.uris = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) s.uris.add(a.optString(i));
        }
        return s;
    }

    // ---------------- Son okunanlar ----------------

    List<Item> recents() {
        List<Item> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp.getString("recents", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Item it = new Item();
                it.spec = specFrom(o.getJSONObject("spec"));
                it.page = o.optInt("page", 0);
                it.total = o.optInt("total", 0);
                it.time = o.optLong("time", 0);
                it.lang = o.has("lang") ? o.optString("lang") : null;
                out.add(it);
            }
        } catch (Exception ignored) { }
        return out;
    }

    private void save(List<Item> items) {
        JSONArray a = new JSONArray();
        for (Item it : items) {
            try {
                JSONObject o = new JSONObject();
                o.put("spec", toJson(it.spec));
                o.put("page", it.page);
                o.put("total", it.total);
                o.put("time", it.time);
                if (it.lang != null) o.put("lang", it.lang);
                a.put(o);
            } catch (Exception ignored) { }
        }
        sp.edit().putString("recents", a.toString()).apply();
    }

    Item find(String key) {
        for (Item it : recents()) if (it.spec.key().equals(key)) return it;
        return null;
    }

    void touch(Sources.Spec s, int page, int total, String lang) {
        List<Item> items = recents();
        String key = s.key();
        Item cur = null;
        for (Item it : items) {
            if (it.spec.key().equals(key)) {
                cur = it;
                break;
            }
        }
        if (cur != null) items.remove(cur);
        else {
            cur = new Item();
            cur.spec = s;
        }
        cur.page = page;
        cur.total = total;
        cur.time = System.currentTimeMillis();
        if (lang != null) cur.lang = lang;
        items.add(0, cur);
        while (items.size() > 30) items.remove(items.size() - 1);
        save(items);
    }

    void remove(String key) {
        List<Item> items = recents();
        List<Item> keep = new ArrayList<>();
        for (Item it : items) if (!it.spec.key().equals(key)) keep.add(it);
        save(keep);
    }

    // ---------------- Bölüm dili hafızası ----------------

    void saveLang(String chapterKey, String script, String lang) {
        sp.edit().putString("lang2_" + chapterKey, script + "|" + (lang == null ? "" : lang)).apply();
    }

    String[] loadLang(String chapterKey) {
        String v = sp.getString("lang2_" + chapterKey, null);
        if (v == null) return null;
        int i = v.indexOf('|');
        if (i <= 0) return null;
        String lang = v.substring(i + 1);
        return new String[]{v.substring(0, i), lang.isEmpty() ? null : lang};
    }

    void clearLang(String chapterKey) {
        sp.edit().remove("lang2_" + chapterKey).apply();
    }
}
