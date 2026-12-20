package com.qeder.baloncuk;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Türkçeye çeviri. Varsayılan: ML Kit cihaz içi (dil modeli bir kez iner, sonra internetsiz).
 * İsteğe bağlı: Gemini (kullanıcının kendi anahtarı) — bütün sayfayı tek istekte, bağlamıyla çevirir.
 * Gemini hata verirse sessizce ML Kit'e düşer.
 */
final class TranslatorEngine implements Closeable {

    interface Status {
        void on(String msg);
    }

    private final Map<String, Translator> mlkit = new HashMap<>();
    private final Set<String> ready = new HashSet<>();
    private final Map<String, String> cache = new LinkedHashMap<String, String>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> e) {
            return size() > 800;
        }
    };
    volatile String lastGeminiError;

    /** ML Kit'in desteklediği kaynak dil kodu (desteklenmiyorsa İngilizce). */
    static String mlkitLang(String tag) {
        String s = TranslateLanguage.fromLanguageTag(tag == null ? "en" : tag);
        return s == null ? TranslateLanguage.ENGLISH : s;
    }

    private synchronized Translator translator(String src) {
        Translator t = mlkit.get(src);
        if (t == null) {
            t = Translation.getClient(new TranslatorOptions.Builder()
                    .setSourceLanguage(src)
                    .setTargetLanguage(TranslateLanguage.TURKISH)
                    .build());
            mlkit.put(src, t);
        }
        return t;
    }

    /** Model hazır değilse indirir (ilk sefer ~30 MB). Arka plan iş parçacığında çağrılmalı. */
    void ensureModel(String src, boolean wifiOnly, Status st) throws Exception {
        synchronized (this) {
            if (ready.contains(src)) return;
        }
        Translator t = translator(src);
        DownloadConditions.Builder dc = new DownloadConditions.Builder();
        if (wifiOnly) dc.requireWifi();
        if (st != null) st.on("Çeviri modeli hazırlanıyor: " + Ui.langName(src) + " → Türkçe (ilk sefer ~30 MB iner)");
        Tasks.await(t.downloadModelIfNeeded(dc.build()), 15, TimeUnit.MINUTES);
        synchronized (this) {
            ready.add(src);
        }
    }

    /**
     * Metinleri sırayla çevirir. Dönüş listesi girişle aynı uzunlukta; çevrilemeyen öğe null.
     */
    List<String> translateAll(List<String> texts, String srcTag, Prefs p, List<String[]> glossary, Status st) throws Exception {
        List<String> out = new ArrayList<>();
        if (texts.isEmpty()) return out;
        if ("tr".equals(srcTag)) return new ArrayList<>(texts);
        if ("gemini".equals(p.engine()) && !p.geminiKey().isEmpty()) {
            try {
                List<String> g = gemini(texts, srcTag, p.geminiKey(), p.geminiModel(), glossary);
                if (g != null) {
                    lastGeminiError = null;
                    return g;
                }
            } catch (Exception e) {
                lastGeminiError = e.getMessage();
                if (st != null) st.on("Gemini hata verdi, cihaz içi çeviriye geçildi: " + shortMsg(e.getMessage()));
            }
        }
        String src = mlkitLang(srcTag);
        ensureModel(src, p.wifiOnly(), st);
        Translator t = translator(src);
        for (String s : texts) {
            if (s == null || s.trim().isEmpty()) {
                out.add(null);
                continue;
            }
            String key = src + "|" + s;
            String hit;
            synchronized (cache) {
                hit = cache.get(key);
            }
            if (hit != null) {
                out.add(hit);
                continue;
            }
            String tr = Tasks.await(t.translate(s), 60, TimeUnit.SECONDS);
            if (tr != null) {
                synchronized (cache) {
                    cache.put(key, tr);
                }
            }
            out.add(tr);
        }
        return out;
    }

    static String shortMsg(String m) {
        if (m == null) return "bilinmeyen hata";
        return m.length() > 120 ? m.substring(0, 120) + "…" : m;
    }

    // ---------------- Gemini (isteğe bağlı) ----------------

    private static List<String> gemini(List<String> texts, String srcTag, String key, String model,
                                       List<String[]> glossary) throws Exception {
        StringBuilder prompt = new StringBuilder();
        prompt.append("You are an expert manga/manhwa translator. Translate each speech bubble below from ")
                .append(Ui.langName(srcTag)).append(" (").append(srcTag).append(") into natural, fluent Turkish ")
                .append("that reads like a professional Turkish manga translation: casual spoken tone where the ")
                .append("characters speak casually, keep names and honorifics (-san, -kun, senpai, hyung, oppa) as they are, ")
                .append("translate sound effects into Turkish onomatopoeia. The bubbles are in reading order and belong ")
                .append("to the same page, use the context. Return ONLY a JSON array of exactly ")
                .append(texts.size()).append(" strings, in the same order, nothing else.\n");
        if (glossary != null && !glossary.isEmpty()) {
            prompt.append("Glossary (always use these renderings):\n");
            for (String[] kv : glossary) prompt.append("- ").append(kv[0]).append(" => ").append(kv[1]).append('\n');
        }
        prompt.append("\nBubbles:\n");
        for (int i = 0; i < texts.size(); i++) {
            String s = texts.get(i) == null ? "" : texts.get(i);
            prompt.append(i + 1).append(". ").append(s.replace('\n', ' ')).append('\n');
        }

        JSONObject body = new JSONObject();
        JSONArray contents = new JSONArray();
        JSONObject c = new JSONObject();
        c.put("role", "user");
        JSONArray parts = new JSONArray();
        parts.put(new JSONObject().put("text", prompt.toString()));
        c.put("parts", parts);
        contents.put(c);
        body.put("contents", contents);
        body.put("generationConfig", new JSONObject().put("responseMimeType", "application/json"));

        URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent");
        HttpURLConnection con = (HttpURLConnection) url.openConnection();
        con.setConnectTimeout(15000);
        con.setReadTimeout(60000);
        con.setRequestMethod("POST");
        con.setDoOutput(true);
        con.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        con.setRequestProperty("x-goog-api-key", key);
        try (OutputStream os = con.getOutputStream()) {
            os.write(body.toString().getBytes("UTF-8"));
        }
        int code = con.getResponseCode();
        InputStream in = code >= 200 && code < 300 ? con.getInputStream() : con.getErrorStream();
        String resp;
        try (InputStream is = in) {
            if (is == null) throw new Exception("HTTP " + code);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
            resp = bo.toString("UTF-8");
        } finally {
            con.disconnect();
        }
        if (code < 200 || code >= 300) {
            String msg = resp;
            try {
                msg = new JSONObject(resp).getJSONObject("error").getString("message");
            } catch (Exception ignored) { }
            throw new Exception("HTTP " + code + ": " + msg);
        }
        JSONObject r = new JSONObject(resp);
        JSONArray cands = r.optJSONArray("candidates");
        if (cands == null || cands.length() == 0) throw new Exception("Boş yanıt");
        JSONArray ps = cands.getJSONObject(0).getJSONObject("content").getJSONArray("parts");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ps.length(); i++) {
            JSONObject pj = ps.getJSONObject(i);
            if (pj.optBoolean("thought", false)) continue;
            sb.append(pj.optString("text", ""));
        }
        String txt = sb.toString().trim();
        if (txt.startsWith("```")) {
            int a = txt.indexOf('['), b = txt.lastIndexOf(']');
            if (a >= 0 && b > a) txt = txt.substring(a, b + 1);
        }
        JSONArray arr = new JSONArray(txt);
        if (arr.length() != texts.size()) throw new Exception("Balon sayısı tutmadı (" + arr.length() + "/" + texts.size() + ")");
        List<String> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) out.add(arr.isNull(i) ? null : arr.getString(i));
        return out;
    }

    /** Ayarlar ekranı testi: ML Kit ile tek cümle çevirir (gerekirse modeli indirir). */
    String test(String srcTag, String text, Prefs p) throws Exception {
        List<String> l = new ArrayList<>();
        l.add(text);
        List<String> r = translateAll(l, srcTag, p, null, null);
        return r.isEmpty() ? null : r.get(0);
    }

    @Override
    public synchronized void close() {
        for (Translator t : mlkit.values()) {
            try { t.close(); } catch (Exception ignored) { }
        }
        mlkit.clear();
        ready.clear();
    }
}
