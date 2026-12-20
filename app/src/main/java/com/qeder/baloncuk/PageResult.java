package com.qeder.baloncuk;

import com.qeder.baloncuk.core.Bubble;
import com.qeder.baloncuk.core.IRect;
import com.qeder.baloncuk.core.TextLine;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Bir sayfanın çeviri sonucu: balonlar, algılanan dil. Diskte JSON olarak saklanır. */
final class PageResult {
    int w, h;
    String lang;
    String script;
    final List<Bubble> bubbles = new ArrayList<>();
    long ms; // işleme süresi (tanı için)
    int ocrLines, deepLines, deepCandidates;
    String engine;

    int drawableCount() {
        int n = 0;
        for (Bubble b : bubbles) if (b.drawable()) n++;
        return n;
    }

    Bubble hit(float x, float y) {
        Bubble best = null;
        long bestArea = Long.MAX_VALUE;
        for (Bubble b : bubbles) {
            IRect r = b.layout.union(b.textBox).expand(8, 8);
            if (r.contains((int) x, (int) y) && r.area() < bestArea) {
                best = b;
                bestArea = r.area();
            }
        }
        return best;
    }

    // ---------------- JSON ----------------

    private static JSONArray rect(IRect r) {
        JSONArray a = new JSONArray();
        a.put(r.l).put(r.t).put(r.r).put(r.b);
        return a;
    }

    private static IRect rect(JSONArray a) throws Exception {
        return new IRect(a.getInt(0), a.getInt(1), a.getInt(2), a.getInt(3));
    }

    JSONObject toJson() throws Exception {
        JSONObject o = new JSONObject();
        o.put("v", 3).put("w", w).put("h", h).put("lang", lang == null ? "" : lang).put("script", script == null ? "" : script);
        o.put("ms", ms).put("ocr", ocrLines).put("deep", deepLines).put("cand", deepCandidates);
        if (engine != null) o.put("engine", engine);
        JSONArray bs = new JSONArray();
        for (Bubble b : bubbles) {
            JSONObject j = new JSONObject();
            JSONArray ls = new JSONArray();
            for (TextLine t : b.lines) {
                JSONObject lj = new JSONObject();
                lj.put("b", rect(t.box)).put("t", t.text).put("k", t.block).put("v", t.vertical).put("bh", t.bgHint);
                ls.put(lj);
            }
            j.put("lines", ls);
            j.put("tb", rect(b.textBox)).put("rg", rect(b.region)).put("ly", rect(b.layout));
            j.put("closed", b.closed).put("bg", b.bg).put("fg", b.fg).put("bgL", b.bgLuma).put("r", b.fillR);
            j.put("size", (double) b.lineSize).put("vert", b.vertical);
            j.put("orig", b.original == null ? "" : b.original);
            if (b.translated != null) j.put("tr", b.translated);
            if (b.lang != null) j.put("lang", b.lang);
            j.put("credit", b.credit).put("sfx", b.sfx).put("skip", b.skip).put("manual", b.manual).put("edited", b.edited);
            bs.put(j);
        }
        o.put("bubbles", bs);
        return o;
    }

    static PageResult fromJson(JSONObject o) throws Exception {
        PageResult r = new PageResult();
        r.w = o.getInt("w");
        r.h = o.getInt("h");
        r.lang = emptyToNull(o.optString("lang", ""));
        r.script = emptyToNull(o.optString("script", ""));
        r.ms = o.optLong("ms", 0);
        r.ocrLines = o.optInt("ocr", 0);
        r.deepLines = o.optInt("deep", 0);
        r.deepCandidates = o.optInt("cand", 0);
        r.engine = o.has("engine") ? o.optString("engine") : null;
        JSONArray bs = o.getJSONArray("bubbles");
        for (int i = 0; i < bs.length(); i++) {
            JSONObject j = bs.getJSONObject(i);
            Bubble b = new Bubble();
            JSONArray ls = j.getJSONArray("lines");
            for (int k = 0; k < ls.length(); k++) {
                JSONObject lj = ls.getJSONObject(k);
                TextLine t = new TextLine(rect(lj.getJSONArray("b")), lj.optString("t", ""), lj.optInt("k", -1));
                t.vertical = lj.optBoolean("v", false);
                t.bgHint = lj.optInt("bh", -1);
                b.lines.add(t);
            }
            b.textBox = rect(j.getJSONArray("tb"));
            b.region = rect(j.getJSONArray("rg"));
            b.layout = rect(j.getJSONArray("ly"));
            b.closed = j.optBoolean("closed", false);
            b.bg = j.optInt("bg", 0xFFFFFFFF);
            b.fg = j.optInt("fg", 0xFF000000);
            b.bgLuma = j.optInt("bgL", 255);
            b.fillR = j.optInt("r", 3);
            b.lineSize = (float) j.optDouble("size", 20);
            b.vertical = j.optBoolean("vert", false);
            b.original = j.optString("orig", "");
            b.translated = j.has("tr") ? j.getString("tr") : null;
            b.lang = j.has("lang") ? j.getString("lang") : null;
            b.credit = j.optBoolean("credit", false);
            b.sfx = j.optBoolean("sfx", false);
            b.skip = j.optBoolean("skip", false);
            b.manual = j.optBoolean("manual", false);
            b.edited = j.optBoolean("edited", false);
            r.bubbles.add(b);
        }
        return r;
    }

    private static String emptyToNull(String s) {
        return s == null || s.isEmpty() ? null : s;
    }

    // ---------------- Disk ----------------

    static File dir(File filesDir, String chapterKey) {
        return new File(new File(filesDir, "results"), chapterKey);
    }

    static File file(File filesDir, String chapterKey, int page, String sig) {
        return new File(dir(filesDir, chapterKey), page + "_" + sig + ".json");
    }

    static PageResult load(File f) {
        if (!f.exists()) return null;
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = Sources.readAll(in);
            return fromJson(new JSONObject(new String(b, "UTF-8")));
        } catch (Exception e) {
            f.delete();
            return null;
        }
    }

    void save(File f) {
        try {
            File d = f.getParentFile();
            if (d != null && !d.exists()) d.mkdirs();
            File tmp = new File(f.getPath() + ".tmp");
            try (OutputStream out = new FileOutputStream(tmp)) {
                out.write(toJson().toString().getBytes("UTF-8"));
            }
            if (!tmp.renameTo(f)) tmp.delete();
        } catch (Exception ignored) { }
    }

    static long dirSize(File d) {
        if (d == null || !d.exists()) return 0;
        if (d.isFile()) return d.length();
        long s = 0;
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) s += dirSize(f);
        return s;
    }

    static void deleteTree(File d) {
        if (d == null || !d.exists()) return;
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) deleteTree(f);
        d.delete();
    }
}
