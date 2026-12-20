package com.qeder.baloncuk;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.TranslateRemoteModel;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import com.qeder.baloncuk.core.TextNormalizer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Türkçeye çeviri motorları:
 * - Otomatik (varsayılan): cihaz içi model hazırsa ML Kit; değilse model arka planda inerken internet çevirisi
 *   (MyMemory, ücretsiz, anahtarsız). ML Kit hata verirse de internete düşer.
 * - Cihaz içi: yalnız ML Kit (model inene kadar bekler).
 * - İnternet: yalnız MyMemory.
 * - Gemini: kullanıcının anahtarıyla, sayfayı bağlamıyla çevirir; hata olursa Otomatik zincire döner.
 */
final class TranslatorEngine implements Closeable {

    interface Listener {
        void onStatus(String msg);

        void onModelReady(String lang);

        void onModelError(String lang, String err);
    }

    static final String E_MLKIT = "Cihaz içi (ML Kit)", E_ONLINE = "İnternet (MyMemory)", E_GEMINI = "Gemini";

    static final class Out {
        final List<String> texts = new ArrayList<>();
        String engine;
    }

    private final Listener listener;
    private final Map<String, Translator> mlkit = new HashMap<>();
    private final Set<String> ready = new HashSet<>();
    private final Set<String> downloading = new HashSet<>();
    private final Map<String, Long> downloadStart = new HashMap<>();
    private final Map<String, String> cache = new LinkedHashMap<String, String>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> e) {
            return size() > 1500;
        }
    };
    private final ExecutorService net = Executors.newFixedThreadPool(2);
    private volatile boolean quotaHit;
    volatile String lastError;
    volatile String lastModelError;
    volatile String lastGeminiError;
    volatile String lastEngine;

    TranslatorEngine(Listener l) {
        listener = l;
    }

    private void status(String s) {
        if (listener != null) listener.onStatus(s);
    }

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

    // ---------------- Cihaz içi model durumu ----------------

    private static boolean downloaded(String lang) {
        if (TranslateLanguage.ENGLISH.equals(lang)) return true; // İngilizce her zaman cihazda
        try {
            Boolean b = Tasks.await(RemoteModelManager.getInstance()
                    .isModelDownloaded(new TranslateRemoteModel.Builder(lang).build()), 10, TimeUnit.SECONDS);
            return b != null && b;
        } catch (Exception e) {
            return false;
        }
    }

    /** Kaynak ve Türkçe modelleri cihazda mı (bloklar, kısa). */
    boolean isReady(String src) {
        synchronized (this) {
            if (ready.contains(src)) return true;
        }
        boolean ok = downloaded(src) && downloaded(TranslateLanguage.TURKISH);
        if (ok) {
            synchronized (this) {
                ready.add(src);
            }
        }
        return ok;
    }

    synchronized boolean isDownloading(String src) {
        return downloading.contains(src);
    }

    synchronized long downloadSeconds(String src) {
        Long t = downloadStart.get(src);
        return t == null ? 0 : (System.currentTimeMillis() - t) / 1000;
    }

    /** Modeli arka planda indirmeye başlar (zaten iniyorsa/hazırsa bir şey yapmaz). */
    void startDownload(String srcTag, boolean wifiOnly) {
        final String src = mlkitLang(srcTag);
        synchronized (this) {
            if (ready.contains(src) || downloading.contains(src)) return;
            downloading.add(src);
            downloadStart.put(src, System.currentTimeMillis());
        }
        new Thread(() -> {
            try {
                if (!isReady(src)) {
                    DownloadConditions.Builder dc = new DownloadConditions.Builder();
                    if (wifiOnly) dc.requireWifi();
                    Tasks.await(translator(src).downloadModelIfNeeded(dc.build()), 6, TimeUnit.MINUTES);
                    synchronized (this) {
                        ready.add(src);
                    }
                }
                lastModelError = null;
                if (listener != null) listener.onModelReady(src);
            } catch (java.util.concurrent.TimeoutException e) {
                lastModelError = "6 dakikada inmedi (telefon büyük indirmeleri yalnız Wi-Fi'ye bırakmış olabilir)";
                if (listener != null) listener.onModelError(src, lastModelError);
            } catch (Exception e) {
                lastModelError = PageWorker.describe(e);
                if (listener != null) listener.onModelError(src, lastModelError);
            } finally {
                synchronized (this) {
                    downloading.remove(src);
                    downloadStart.remove(src);
                }
            }
        }, "baloncuk-model").start();
    }

    // ---------------- Çeviri ----------------

    /** Metinleri sırayla çevirir. Dönüş listesi girişle aynı uzunlukta; çevrilemeyen öğe null. */
    Out translateAll(List<String> texts, String srcTag, Prefs p, List<String[]> glossary) throws Exception {
        Out out = new Out();
        if (texts.isEmpty()) return out;
        if ("tr".equals(srcTag)) {
            out.texts.addAll(texts);
            out.engine = "(zaten Türkçe)";
            return out;
        }
        String engine = p.engine();
        if ("gemini".equals(engine)) {
            if (p.geminiKey().isEmpty()) {
                lastGeminiError = "Gemini anahtarı girilmemiş";
            } else {
                try {
                    out.texts.addAll(gemini(texts, srcTag, p.geminiKey(), p.geminiModel(), glossary));
                    out.engine = E_GEMINI;
                    lastGeminiError = null;
                    lastEngine = out.engine;
                    return out;
                } catch (Exception e) {
                    lastGeminiError = e.getMessage();
                    status("Gemini hata verdi, diğer motorlara geçildi: " + shortMsg(e.getMessage()));
                }
            }
            engine = "auto";
        }
        String src = mlkitLang(srcTag);
        if ("online".equals(engine)) {
            out.texts.addAll(online(texts, srcTag, p));
            out.engine = E_ONLINE;
            lastEngine = out.engine;
            return out;
        }
        if ("mlkit".equals(engine)) {
            if (!isReady(src)) {
                startDownload(srcTag, p.wifiOnly());
                status("Cihaz içi model iniyor: " + Ui.langName(src) + " → Türkçe (ilk sefer ~30 MB)…");
                long t0 = System.currentTimeMillis();
                while (!isReady(src)) {
                    if (!isDownloading(src)) {
                        throw new Exception("Cihaz içi model inmedi: " + (lastModelError == null ? "bilinmeyen hata" : lastModelError)
                                + ". Ayarlar → Çeviri motoru → Otomatik seçersen internetle çevirir.");
                    }
                    if (System.currentTimeMillis() - t0 > 6 * 60_000L) throw new Exception("Cihaz içi model 6 dakikada inmedi");
                    Thread.sleep(1500);
                }
            }
            out.texts.addAll(mlkitAll(texts, src));
            out.engine = E_MLKIT;
            lastEngine = out.engine;
            return out;
        }
        // Otomatik: cihaz içi hazırsa onu kullan; eksik/çevrilmemiş kalanları internete, o da olmazsa modele bırak
        List<String> res = null;
        String used = null;
        if (isReady(src)) {
            try {
                res = mlkitAll(texts, src);
                used = E_MLKIT;
                lastError = null;
            } catch (Exception e) {
                lastError = "Cihaz içi: " + PageWorker.describe(e);
            }
        } else {
            startDownload(srcTag, p.wifiOnly());
        }
        List<Integer> missing = missing(texts, res);
        String onlineErr = null;
        if (!missing.isEmpty() && !quotaHit) {
            try {
                List<String> sub = new ArrayList<>();
                for (int i : missing) sub.add(texts.get(i));
                List<String> on = online(sub, srcTag, p);
                if (res == null) {
                    res = new ArrayList<>();
                    for (int i = 0; i < texts.size(); i++) res.add(null);
                }
                int filled = 0;
                for (int k = 0; k < missing.size(); k++) {
                    String t = on.get(k);
                    if (t == null || TextNormalizer.untranslated(sub.get(k), t)) continue;
                    res.set(missing.get(k), t);
                    filled++;
                }
                if (filled > 0) used = used == null ? E_ONLINE : used + " + " + E_ONLINE;
            } catch (Exception e) {
                onlineErr = PageWorker.describe(e);
                lastError = "İnternet çevirisi: " + onlineErr;
            }
        }
        if (res == null || missing(texts, res).size() == texts.size()) {
            // Hiçbiri çevrilemedi: model inmek üzereyse kısa süre bekle
            long t0 = System.currentTimeMillis();
            while (isDownloading(src) && System.currentTimeMillis() - t0 < 90_000L) Thread.sleep(1500);
            if (isReady(src)) {
                res = mlkitAll(texts, src);
                used = E_MLKIT;
            } else {
                String model = lastModelError != null ? "cihaz içi model inmedi (" + lastModelError + ")"
                        : isDownloading(src) ? "cihaz içi model hâlâ iniyor" : "cihaz içi model yok";
                throw new Exception("Çevrilemedi: " + model + "; internet çevirisi de başarısız ("
                        + (onlineErr == null ? (quotaHit ? "günlük kota doldu" : "sonuç boş") : onlineErr) + ")");
            }
        }
        out.texts.addAll(res);
        out.engine = used;
        lastEngine = used;
        return out;
    }

    /** Çevrilmemiş (null ya da kaynakla aynı) öğelerin sırası. */
    private static List<Integer> missing(List<String> texts, List<String> res) {
        List<Integer> m = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            String src = texts.get(i);
            if (src == null || src.trim().isEmpty()) continue;
            String t = res == null ? null : res.get(i);
            if (t == null || t.trim().isEmpty() || TextNormalizer.untranslated(src, t)) m.add(i);
        }
        return m;
    }

    private List<String> mlkitAll(List<String> texts, String src) throws Exception {
        Translator t = translator(src);
        List<String> out = new ArrayList<>();
        for (String s : texts) {
            if (s == null || s.trim().isEmpty()) {
                out.add(null);
                continue;
            }
            String key = "m|" + src + "|" + s;
            String hit = cached(key);
            if (hit == null) {
                hit = Tasks.await(t.translate(s), 60, TimeUnit.SECONDS);
                if (hit != null) remember(key, hit);
            }
            out.add(hit);
        }
        return out;
    }

    private String cached(String k) {
        synchronized (cache) {
            return cache.get(k);
        }
    }

    private void remember(String k, String v) {
        synchronized (cache) {
            cache.put(k, v);
        }
    }

    // ---------------- İnternet: MyMemory (ücretsiz, anahtarsız) ----------------

    private List<String> online(List<String> texts, String srcTag, Prefs p) throws Exception {
        final String email = p.str("mm_email", "").trim();
        List<Future<String>> fs = new ArrayList<>();
        for (String s : texts) {
            fs.add(net.submit(() -> {
                if (s == null || s.trim().isEmpty()) return null;
                String key = "o|" + srcTag + "|" + s;
                String hit = cached(key);
                if (hit != null) return hit;
                Exception last = null;
                for (int attempt = 0; attempt < 3; attempt++) {
                    if (quotaHit) break;
                    try {
                        String r = myMemoryLong(s, srcTag, email);
                        if (r != null) remember(key, r);
                        return r;
                    } catch (QuotaException q) {
                        quotaHit = true;
                        throw q;
                    } catch (Exception e) {
                        last = e;
                        Thread.sleep(600L * (attempt + 1)); // hız sınırı: biraz bekleyip tekrar
                    }
                }
                if (last != null) throw last;
                return null;
            }));
        }
        List<String> out = new ArrayList<>();
        Exception first = null;
        int ok = 0;
        for (Future<String> f : fs) {
            try {
                String r = f.get(60, TimeUnit.SECONDS);
                out.add(r);
                if (r != null) ok++;
            } catch (java.util.concurrent.ExecutionException e) {
                out.add(null);
                if (first == null) first = e.getCause() instanceof Exception ? (Exception) e.getCause() : e;
            } catch (Exception e) {
                out.add(null);
                if (first == null) first = e;
            }
        }
        if (ok == 0 && first != null) throw first;
        return out;
    }

    static final class QuotaException extends Exception {
        QuotaException(String m) { super(m); }
    }

    /** 500 bayt sınırı için uzun metni cümlelerden böler. */
    private static String myMemoryLong(String s, String srcTag, String email) throws Exception {
        if (s.getBytes("UTF-8").length <= 480) return myMemory(s, srcTag, email);
        StringBuilder res = new StringBuilder();
        StringBuilder cur = new StringBuilder();
        for (String part : s.split("(?<=[.!?…。！？])\\s*")) {
            if (cur.length() > 0 && (cur + part).getBytes("UTF-8").length > 480) {
                res.append(myMemory(cur.toString(), srcTag, email)).append(' ');
                cur.setLength(0);
            }
            cur.append(part).append(' ');
        }
        if (cur.length() > 0) res.append(myMemory(cur.toString().trim(), srcTag, email));
        return res.toString().trim();
    }

    private static String mmLang(String tag) {
        if (tag == null) return "en";
        if (tag.startsWith("zh")) return "zh-CN";
        return tag;
    }

    static String myMemory(String text, String srcTag, String email) throws Exception {
        String url = "https://api.mymemory.translated.net/get?q=" + URLEncoder.encode(text, "UTF-8")
                + "&langpair=" + URLEncoder.encode(mmLang(srcTag) + "|tr", "UTF-8")
                + (email.isEmpty() ? "" : "&de=" + URLEncoder.encode(email, "UTF-8"));
        String resp = http(url, null, null, 20000);
        JSONObject r = new JSONObject(resp);
        String t = r.optJSONObject("responseData") == null ? "" : r.getJSONObject("responseData").optString("translatedText", "");
        int st = 200;
        try {
            st = Integer.parseInt(String.valueOf(r.opt("responseStatus")));
        } catch (Exception ignored) { }
        if (r.optBoolean("quotaFinished", false) || t.startsWith("MYMEMORY WARNING")) {
            throw new QuotaException("internet çevirisinin günlük ücretsiz kotası doldu (Ayarlar'a e-posta yazarsan kota 10 katına çıkar)");
        }
        if (st != 200 || t.isEmpty()) throw new Exception("MyMemory " + st + ": " + r.optString("responseDetails", ""));
        return unescape(t);
    }

    static String unescape(String s) {
        return s.replace("&#39;", "'").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&amp;", "&");
    }

    /** Basit HTTP: body null ise GET. */
    static String http(String url, String body, String apiKey, int readTimeout) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(12000);
        con.setReadTimeout(readTimeout);
        con.setRequestProperty("User-Agent", "Baloncuk-Manga/1.1 (Android)");
        if (body != null) {
            con.setRequestMethod("POST");
            con.setDoOutput(true);
            con.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            if (apiKey != null) con.setRequestProperty("x-goog-api-key", apiKey);
            try (OutputStream os = con.getOutputStream()) {
                os.write(body.getBytes("UTF-8"));
            }
        }
        int code;
        try {
            code = con.getResponseCode();
        } catch (java.net.UnknownHostException e) {
            throw new Exception("internet bağlantısı yok");
        }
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
            } catch (Exception ignored) {
                if (msg.length() > 200) msg = msg.substring(0, 200);
            }
            throw new Exception("HTTP " + code + ": " + msg);
        }
        return resp;
    }

    static String shortMsg(String m) {
        if (m == null) return "bilinmeyen hata";
        return m.length() > 140 ? m.substring(0, 140) + "…" : m;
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
        String resp = http("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent",
                body.toString(), key, 60000);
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
        int a = txt.indexOf('['), b = txt.lastIndexOf(']');
        if (a >= 0 && b > a) txt = txt.substring(a, b + 1);
        JSONArray arr = new JSONArray(txt);
        if (arr.length() != texts.size()) throw new Exception("Balon sayısı tutmadı (" + arr.length() + "/" + texts.size() + ")");
        List<String> out = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) out.add(arr.isNull(i) ? null : arr.getString(i));
        return out;
    }

    /** Ayarlar ekranı testi. */
    Out test(String srcTag, String text, Prefs p) throws Exception {
        List<String> l = new ArrayList<>();
        l.add(text);
        return translateAll(l, srcTag, p, null);
    }

    @Override
    public synchronized void close() {
        for (Translator t : mlkit.values()) {
            try { t.close(); } catch (Exception ignored) { }
        }
        mlkit.clear();
        net.shutdownNow();
    }
}
