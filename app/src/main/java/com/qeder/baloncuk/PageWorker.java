package com.qeder.baloncuk;

import android.graphics.Bitmap;

import com.qeder.baloncuk.core.Bubble;
import com.qeder.baloncuk.core.BubbleDetector;
import com.qeder.baloncuk.core.BubbleFinder;
import com.qeder.baloncuk.core.IRect;
import com.qeder.baloncuk.core.ScriptDetector;
import com.qeder.baloncuk.core.Sfx;
import com.qeder.baloncuk.core.TextLine;
import com.qeder.baloncuk.core.TextNormalizer;
import com.qeder.baloncuk.core.VerticalText;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Arka planda sayfa sayfa: OCR -> dil -> balon -> çeviri -> çizim.
 * Kuyruktan her seferinde okunan sayfaya en yakın iş seçilir (önce şu an, sonra ileri sayfalar).
 */
final class PageWorker {

    interface Host {
        Chapter chapter();

        int currentPage();

        boolean rtl();

        /** Orijinal bitmap (önbellekten ya da çözerek; bloklar). */
        Bitmap original(int i) throws Exception;

        void onResult(int i, PageResult r, Bitmap composited);

        void onStatus(String s);

        void onLanguage(String script, String lang, boolean fresh);

        void onError(int i, String msg);

        void onModelReady(String lang);

        void onModelError(String lang, String err);
    }

    private final Host host;
    private final Prefs prefs;
    private final File filesDir;
    final OcrEngine ocr = new OcrEngine();
    final TranslatorEngine tr;
    volatile String lastError;
    final Compositor comp;
    private final PageResult[] results;
    private final Set<Integer> pending = new HashSet<>();
    private final java.util.Map<Integer, Integer> retries = new java.util.HashMap<>();
    private final Object lock = new Object();
    private volatile boolean running = true;
    private volatile boolean paused = false;
    private volatile int generation = 0;
    private String sig;
    private final Thread thread;

    PageWorker(android.content.Context ctx, Host host, Prefs prefs, int pageCount) {
        this.host = host;
        this.prefs = prefs;
        this.filesDir = ctx.getFilesDir();
        this.comp = new Compositor(ctx);
        this.tr = new TranslatorEngine(new TranslatorEngine.Listener() {
            @Override
            public void onStatus(String msg) {
                host.onStatus(msg);
            }

            @Override
            public void onModelReady(String lang) {
                host.onModelReady(lang);
            }

            @Override
            public void onModelError(String lang, String err) {
                host.onModelError(lang, err);
            }
        });
        this.results = new PageResult[pageCount];
        this.sig = prefs.translationSig();
        thread = new Thread(this::loop, "baloncuk-worker");
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        thread.start();
    }

    void request(int i) {
        if (i < 0 || i >= results.length) return;
        synchronized (lock) {
            pending.add(i);
            lock.notifyAll();
        }
    }

    void setPaused(boolean p) {
        synchronized (lock) {
            paused = p;
            lock.notifyAll();
        }
    }

    void clearPending() {
        synchronized (lock) {
            pending.clear();
        }
    }

    int pendingCount() {
        synchronized (lock) {
            return pending.size();
        }
    }

    PageResult result(int i) {
        return i >= 0 && i < results.length ? results[i] : null;
    }

    /** Ayarlar değişti: çeviri imzası farklıysa bellek sonuçlarını at. */
    void onPrefsChanged() {
        String s = prefs.translationSig();
        if (!s.equals(sig)) {
            sig = s;
            generation++;
            synchronized (lock) {
                for (int i = 0; i < results.length; i++) results[i] = null;
                pending.clear();
            }
        }
    }

    /** Dili sıfırla ve tüm bölümü yeniden işle. */
    void redetectLanguage() {
        generation++;
        ocr.resetLanguage();
        synchronized (lock) {
            for (int i = 0; i < results.length; i++) results[i] = null;
            pending.clear();
        }
        PageResult.deleteTree(PageResult.dir(filesDir, host.chapter().key));
    }

    /** Kullanıcı bu bölümün dilini elle seçti: kilitle ve bölümü baştan işle. */
    void forceLanguage(String script, String lang) {
        generation++;
        ocr.resetLanguage();
        ocr.setKnownLanguage(script, lang);
        synchronized (lock) {
            for (int i = 0; i < results.length; i++) results[i] = null;
            pending.clear();
        }
        retries.clear();
        PageResult.deleteTree(PageResult.dir(filesDir, host.chapter().key));
    }

    void forget(int i) {
        if (i < 0 || i >= results.length) return;
        generation++;
        results[i] = null;
        File f = PageResult.file(filesDir, host.chapter().key, i, sig);
        f.delete();
    }

    void store(int i, PageResult r) {
        results[i] = r;
        r.save(PageResult.file(filesDir, host.chapter().key, i, sig));
    }

    void shutdown() {
        running = false;
        synchronized (lock) {
            lock.notifyAll();
        }
        thread.interrupt();
        new Thread(() -> {
            try { thread.join(15000); } catch (InterruptedException ignored) { }
            ocr.close();
            tr.close();
        }).start();
    }

    private void loop() {
        while (running) {
            int job;
            synchronized (lock) {
                while (running && (pending.isEmpty() || paused)) {
                    try {
                        lock.wait();
                    } catch (InterruptedException e) {
                        if (!running) return;
                    }
                }
                if (!running) return;
                job = pickNearest();
                pending.remove(job);
            }
            try {
                process(job);
            } catch (Throwable t) {
                lastError = describe(t);
                if (running) host.onError(job, lastError);
            }
        }
    }

    static String describe(Throwable t) {
        if (t instanceof OutOfMemoryError) return "Bellek yetmedi";
        Throwable c = t;
        while (c.getCause() != null && c.getCause() != c) c = c.getCause();
        String m = c.getMessage();
        return m == null ? c.getClass().getSimpleName() : m;
    }

    private int pickNearest() {
        int cur = host.currentPage();
        int best = -1;
        int bestScore = Integer.MAX_VALUE;
        for (int i : pending) {
            int d = i - cur;
            int score = d >= 0 ? d : (-d * 3 + 1);
            if (score < bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    /** Sayfanın sonucunu bellekten/diskten getirir veya hesaplar; sonra çizer. */
    void process(int i) throws Exception {
        int gen = generation;
        Bitmap bmp = host.original(i);
        PageResult r = obtain(i, bmp, gen);
        if (r == null || gen != generation || !running) return;
        Bitmap out = comp.render(bmp, r, prefs);
        host.onResult(i, r, out);
    }

    /** Dışa aktarma gibi eşzamanlı kullanım için: çevrilmiş sayfa bitmap'i (yoksa orijinal). */
    Bitmap renderSync(int i) throws Exception {
        Bitmap bmp = host.original(i);
        PageResult r = obtain(i, bmp, generation);
        return r == null ? bmp : comp.render(bmp, r, prefs);
    }

    private PageResult obtain(int i, Bitmap bmp, int gen) throws Exception {
        PageResult r = results[i];
        if (r != null && (r.w != bmp.getWidth() || r.h != bmp.getHeight())) r = null;
        if (r != null) retryMissing(i, r);
        File f = PageResult.file(filesDir, host.chapter().key, i, sig);
        if (r == null) {
            r = PageResult.load(f);
            if (r != null && (r.w != bmp.getWidth() || r.h != bmp.getHeight())) r = null;
            if (r != null && r.script != null && ocr.lockedScript() == null && "auto".equals(prefs.srcLang())) {
                ocr.setKnownLanguage(r.script, r.lang);
                host.onLanguage(r.script, r.lang, false);
            }
            if (r != null) retryMissing(i, r);
        }
        if (r == null) {
            host.onStatus("Sayfa " + (i + 1) + " okunuyor…");
            r = compute(bmp);
            if (gen != generation) return null;
            r.save(f);
        }
        results[i] = r;
        return r;
    }

    private PageResult compute(Bitmap bmp) throws Exception {
        long t0 = System.currentTimeMillis();
        OcrEngine.Result o = ocr.analyze(bmp, prefs.srcLang());
        if (o.probed && o.script != null && ocr.lockedScript() != null) {
            host.onLanguage(o.script, o.lang, true);
        }
        // Dil belli: cihaz içi modeli şimdiden arka planda indirmeye başla
        if (o.lang != null && !"tr".equals(o.lang) && ("auto".equals(prefs.engine()) || "mlkit".equals(prefs.engine()))) {
            tr.startDownload(o.lang, prefs.wifiOnly());
        }
        int w = bmp.getWidth(), h = bmp.getHeight();
        List<TextLine> lines = new ArrayList<>(o.lines);
        int deepLines = 0, cands = 0;
        List<Bubble> bs;
        {
            int[] px = new int[w * h];
            bmp.getPixels(px, 0, w, 0, 0, w, h);
            boolean vert = OcrEngine.verticalScript(o.script);
            if ((prefs.deepScan() || vert) && o.script != null) {
                List<IRect> known = new ArrayList<>();
                for (TextLine t : lines) known.add(t.box);
                // Dikey yazıda eleme OCR'dan önce ucuzca yapılır (karakter hücresi skoru): daha çok aday bakılabilir
                List<BubbleFinder.Candidate> cs = BubbleFinder.find(px, w, h, known, vert ? 30 : 8);
                int horizontalTries = 0;
                cands = cs.size();
                if (!cs.isEmpty()) host.onStatus("Derin tarama: " + cs.size() + " olası balon okunuyor…");
                int blk = 3000;
                for (BubbleFinder.Candidate c : cs) {
                    List<TextLine> got = null;
                    if (vert) {
                        // Dikey Çince/Japonca: karakterleri yatay dizip oku
                        OcrEngine.Vro v = ocr.readVertical(px, w, h, c.region, c.meanLuma, o.script);
                        if (v != null) {
                            got = v.lines(blk++);
                            // Bu balonda OCR'ın bozuk okuduğu satırları at
                            List<TextLine> keep = new ArrayList<>();
                            for (TextLine k : lines) if (!c.region.contains(k.box.cx(), k.box.cy())) keep.add(k);
                            lines.clear();
                            lines.addAll(keep);
                        }
                    }
                    if (got == null && prefs.deepScan()) {
                        if (vert && VerticalText.columns(px, w, h, c.region, c.meanLuma) != null) continue; // dikey ama yazı değil (yüz vb.)
                        if (++horizontalTries > 6) continue;
                        got = ocrCrop(bmp, c.region.expand(6, 6).clamp(w, h), o.script);
                        if (!ScriptDetector.plausible(OcrEngine.joinAll(got), o.script)) continue;
                    }
                    if (got == null) continue;
                    for (TextLine t : got) {
                        boolean dup = false;
                        for (TextLine k : lines) {
                            if (k.box.overlapOfSmaller(t.box) > 0.5) { dup = true; break; }
                        }
                        if (!dup) {
                            lines.add(t);
                            deepLines++;
                        }
                    }
                }
            }
            bs = BubbleDetector.detect(px, w, h, lines, host.rtl());
            // ML Kit dikey sütunları okuduysa genelde bozuk okur: yatay dizerek yeniden oku
            if (vert) {
                for (Bubble b : bs) {
                    boolean anyVert = false, fromVro = false;
                    for (TextLine t : b.lines) {
                        if (t.vertical) anyVert = true;
                        if (t.block >= 3000) fromVro = true;
                    }
                    if (!anyVert || fromVro) continue;
                    IRect area = b.closed ? b.region : b.textBox.expand((int) (b.lineSize * 0.6), (int) (b.lineSize * 0.6)).clamp(w, h);
                    OcrEngine.Vro v = ocr.readVertical(px, w, h, area, b.bgLuma, o.script);
                    if (v == null) continue;
                    int cur = ScriptDetector.cjkChars(TextNormalizer.joinBubble(b.lines, o.script));
                    if (ScriptDetector.cjkChars(v.text) < cur * 0.7) continue;
                    IRect tb = b.textBox.union(v.box());
                    b.lines.clear();
                    b.lines.addAll(v.lines(3500));
                    b.textBox = tb;
                    if (b.layout != null) b.layout = b.layout.union(tb).intersect(b.closed ? b.region.expand(2, 2) : new IRect(0, 0, w, h));
                    deepLines++;
                }
            }
            if (vert) mergeVerticalNeighbors(bs, w, h);
            // Balonda okunmamış kelime kalmış mı: kalmışsa balonu büyütüp yeniden oku
            if (prefs.deepScan() && o.script != null) {
                int rereads = 0;
                for (Bubble b : bs) {
                    if (rereads >= 12) break;
                    if (!b.closed || BubbleDetector.uncoveredInk(px, w, h, b) < 0.2) continue;
                    rereads++;
                    if (rereadInto(bmp, px, b, o.script)) deepLines++;
                }
            }
        }
        PageResult r = new PageResult();
        r.engine = translateBubbles(bs, o.script, o.lang);
        r.w = w;
        r.h = h;
        r.lang = o.lang;
        r.script = o.script;
        r.bubbles.addAll(bs);
        r.ocrLines = o.lines.size();
        r.deepLines = deepLines;
        r.deepCandidates = cands;
        r.ms = System.currentTimeMillis() - t0;
        return r;
    }

    /**
     * Balonu kırpıp yüksek çözünürlükte yeniden okur; daha çok harf okunduysa satırları değiştirir.
     * @return balonun satırları değiştiyse true
     */
    private boolean rereadInto(Bitmap bmp, int[] px, Bubble b, String script) throws Exception {
        int w = bmp.getWidth(), h = bmp.getHeight();
        IRect area = (b.closed ? b.region : b.textBox.expand((int) b.lineSize, (int) b.lineSize)).expand(4, 4).clamp(w, h);
        if (OcrEngine.verticalScript(script) && replaceWithVertical(px, w, h, b, script, area)) return true;
        float want = Math.max(1f, Math.min(3f, 38f / Math.max(8f, b.lineSize)));
        List<TextLine> got = ocrCrop(bmp, area, script, want);
        String now = OcrEngine.joinAll(got);
        if (!ScriptDetector.plausible(now, script)) return false;
        int oldLetters = ScriptDetector.count(OcrEngine.joinAll(b.lines)).letters;
        int newLetters = ScriptDetector.count(now).letters;
        if (newLetters <= oldLetters) return false;
        IRect tb = b.textBox;
        for (TextLine t : got) tb = tb.union(t.box);
        b.lines.clear();
        b.lines.addAll(got);
        b.textBox = tb.clamp(w, h);
        if (b.layout != null) b.layout = b.layout.union(b.textBox).intersect(b.region.expand(2, 2));
        return true;
    }

    /**
     * Beyaz hâreli balonsuz dikey yazıda her sütun ayrı bölge olarak bulunur ("为什么班里的" | "阳光角色…").
     * Yan yana, boyu örtüşen dikey sütun gruplarını tek cümle olarak birleştir.
     */
    private static void mergeVerticalNeighbors(List<Bubble> bs, int w, int h) {
        boolean changed = true;
        while (changed) {
            changed = false;
            outer:
            for (int i = 0; i < bs.size(); i++) {
                Bubble a = bs.get(i);
                if (!allVertical(a)) continue;
                for (int j = 0; j < bs.size(); j++) {
                    if (i == j) continue;
                    Bubble b = bs.get(j);
                    if (!allVertical(b)) continue;
                    // b, a'nın hemen solunda mı (okuma sırasında a'dan sonra gelir)
                    int gap = a.textBox.l - b.textBox.r;
                    float s = Math.max(a.lineSize, b.lineSize);
                    int ov = Math.min(a.textBox.b, b.textBox.b) - Math.max(a.textBox.t, b.textBox.t);
                    int minH = Math.min(a.textBox.h(), b.textBox.h());
                    if (gap < -s * 0.3f || gap > s * 0.9f || ov < minH * 0.4f) continue;
                    if (Math.abs(a.textBox.t - b.textBox.t) > s * 1.5f) continue;
                    a.lines.addAll(b.lines);
                    a.textBox = a.textBox.union(b.textBox);
                    a.region = a.region.union(b.region);
                    a.layout = a.layout.union(b.layout).clamp(w, h);
                    a.closed = a.closed && b.closed;
                    bs.remove(j);
                    changed = true;
                    break outer;
                }
            }
        }
    }

    private static boolean allVertical(Bubble b) {
        if (b.lines.isEmpty()) return false;
        for (TextLine t : b.lines) if (!t.vertical) return false;
        return true;
    }

    /** Balonun dikey yazısını yatay dizerek okur; başarılıysa satırları değiştirir. */
    private boolean replaceWithVertical(int[] px, int w, int h, Bubble b, String script, IRect area) throws Exception {
        OcrEngine.Vro v = ocr.readVertical(px, w, h, area, b.bgLuma, script);
        if (v == null) return false;
        IRect tb = b.textBox.union(v.box());
        b.lines.clear();
        b.lines.addAll(v.lines(3600));
        b.textBox = tb;
        return true;
    }

    /** Kullanıcı isteğiyle tek balonu yeniden oku + çevir + çiz. */
    boolean rereadBubble(int page, Bubble b) throws Exception {
        PageResult r = results[page];
        if (r == null) return false;
        Bitmap bmp = host.original(page);
        String script = r.script != null ? r.script : ScriptDetector.LATIN;
        IRect area = (b.closed ? b.region : b.textBox.expand((int) b.lineSize, (int) b.lineSize)).expand(6, 6)
                .clamp(bmp.getWidth(), bmp.getHeight());
        boolean done = false;
        if (OcrEngine.verticalScript(script)) {
            int[] px = new int[bmp.getWidth() * bmp.getHeight()];
            bmp.getPixels(px, 0, bmp.getWidth(), 0, 0, bmp.getWidth(), bmp.getHeight());
            done = replaceWithVertical(px, bmp.getWidth(), bmp.getHeight(), b, script, area);
        }
        if (!done) {
            List<TextLine> got = ocrCrop(bmp, area, script, Math.max(1.5f, Math.min(3f, 42f / Math.max(8f, b.lineSize))));
            if (got.isEmpty()) return false;
            IRect tb = b.textBox;
            for (TextLine t : got) tb = tb.union(t.box);
            b.lines.clear();
            b.lines.addAll(got);
            b.textBox = tb;
        }
        b.translated = null;
        b.edited = false;
        b.skip = false;
        b.credit = false;
        b.sfx = false;
        List<Bubble> one = new ArrayList<>();
        one.add(b);
        translateBubbles(one, script, r.lang);
        store(page, r);
        host.onResult(page, r, comp.render(bmp, r, prefs));
        return true;
    }

    /** Diskten gelen sonuçta çevirisi eksik kalan balonları (ör. internet hatası) yeniden çevirmeyi dener. */
    private void retryMissing(int i, PageResult r) {
        List<Bubble> need = new ArrayList<>();
        for (Bubble b : r.bubbles) {
            if (b.translated == null && !b.skip && !b.credit && !b.sfx && TextNormalizer.hasLetters(b.original)) need.add(b);
        }
        if (need.isEmpty()) return;
        Integer n = retries.get(i);
        if (n != null && n >= 2) return;
        retries.put(i, n == null ? 1 : n + 1);
        try {
            translateBubbles(need, r.script != null ? r.script : ScriptDetector.LATIN, r.lang);
            r.save(PageResult.file(filesDir, host.chapter().key, i, sig));
        } catch (Exception ignored) { }
    }

    private List<TextLine> ocrCrop(Bitmap bmp, IRect rr, String script) throws Exception {
        return ocrCrop(bmp, rr, script, 0f);
    }

    /** Bölgeyi kırpıp (gerekirse büyütüp) okur, satırları sayfa koordinatına çevirir. */
    private List<TextLine> ocrCrop(Bitmap bmp, IRect rr, String script, float wantUp) throws Exception {
        List<TextLine> out = new ArrayList<>();
        if (rr.w() < 8 || rr.h() < 8) return out;
        Bitmap crop = Bitmap.createBitmap(bmp, rr.l, rr.t, rr.w(), rr.h());
        float up = wantUp > 0 ? wantUp : Math.max(1f, Math.min(3f, 420f / Math.max(1, Math.min(rr.w(), rr.h()))));
        // Bellek: büyütülmüş kırpıntı 2400 pikseli geçmesin
        up = Math.min(up, 2400f / Math.max(rr.w(), rr.h()));
        if (up < 1f) up = 1f;
        if (up > 1.05f) {
            Bitmap big = Bitmap.createScaledBitmap(crop, Math.round(crop.getWidth() * up), Math.round(crop.getHeight() * up), true);
            if (big != crop) crop.recycle();
            crop = big;
        } else {
            up = 1f;
        }
        List<TextLine> got = ocr.recognize(crop, script);
        crop.recycle();
        for (TextLine t : got) {
            IRect b = new IRect(Math.round(t.box.l / up) + rr.l, Math.round(t.box.t / up) + rr.t,
                    Math.round(t.box.r / up) + rr.l, Math.round(t.box.b / up) + rr.t);
            TextLine k = new TextLine(b, t.text, 1000 + t.block);
            k.vertical = t.vertical;
            out.add(k);
        }
        return out;
    }

    /** Balon metinlerini hazırlar (büyük harf, sözlük, efekt, filigran) ve çevirir. Kullanılan motoru döndürür. */
    String translateBubbles(List<Bubble> bs, String script, String lang) throws Exception {
        List<String[]> g = TextNormalizer.parseGlossary(prefs.glossary());
        List<String> texts = new ArrayList<>();
        List<Bubble> targets = new ArrayList<>();
        for (Bubble b : bs) {
            b.lang = lang;
            b.original = TextNormalizer.joinBubble(b.lines, script);
            if (!TextNormalizer.hasLetters(b.original)) {
                b.skip = true;
                continue;
            }
            if (prefs.skipCredits() && TextNormalizer.isCredit(b.original)) {
                b.credit = true;
                continue;
            }
            if (prefs.sfx()) {
                String s = Sfx.lookup(b.original, script);
                if (s != null) {
                    b.translated = s;
                    b.sfx = true;
                    continue;
                }
            }
            String prepared = TextNormalizer.fixCaps(b.original, lang);
            if (lang == null || lang.startsWith("en")) prepared = TextNormalizer.prepEnglish(prepared);
            prepared = TextNormalizer.applyGlossary(prepared, g);
            texts.add(prepared);
            targets.add(b);
        }
        if (texts.isEmpty()) return null;
        host.onStatus("Çevriliyor (" + texts.size() + " balon)…");
        TranslatorEngine.Out res = tr.translateAll(texts, lang, prefs, g);
        List<String> out = res.texts;
        int got = 0;
        for (int k = 0; k < targets.size() && k < out.size(); k++) {
            String t = out.get(k);
            if (t == null || t.trim().isEmpty()) continue;
            t = TextNormalizer.polishTurkish(TextNormalizer.applyGlossary(t, g));
            targets.get(k).translated = t;
            got++;
        }
        if (got == 0) throw new Exception("Çeviri motoru boş sonuç döndürdü (" + res.engine + ")");
        return res.engine;
    }

    /**
     * Elle seçilen bölgeyi okuyup çevirir ve sayfa sonucuna ekler (çağıran iş parçacığında, bloklar).
     * @return eklenen balon sayısı
     */
    int translateRegion(int i, IRect rect) throws Exception {
        Bitmap bmp = host.original(i);
        PageResult r = obtain(i, bmp, generation);
        if (r == null) throw new Exception("Sayfa hazır değil");
        IRect rr = rect.clamp(bmp.getWidth(), bmp.getHeight());
        if (rr.w() < 8 || rr.h() < 8) return 0;
        Bitmap crop = Bitmap.createBitmap(bmp, rr.l, rr.t, rr.w(), rr.h());
        float up = 1f;
        if (Math.max(crop.getWidth(), crop.getHeight()) < 700) {
            up = 2f;
            Bitmap big = Bitmap.createScaledBitmap(crop, crop.getWidth() * 2, crop.getHeight() * 2, true);
            if (big != crop) crop.recycle();
            crop = big;
        }
        OcrEngine.Result o = ocr.analyze(crop, prefs.srcLang());
        crop.recycle();
        if (o.lines.isEmpty()) return 0;
        List<TextLine> lines = new ArrayList<>();
        for (TextLine t : o.lines) {
            IRect b = new IRect(Math.round(t.box.l / up) + rr.l, Math.round(t.box.t / up) + rr.t,
                    Math.round(t.box.r / up) + rr.l, Math.round(t.box.b / up) + rr.t);
            TextLine k = new TextLine(b, t.text, t.block);
            k.vertical = t.vertical;
            lines.add(k);
        }
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        List<Bubble> bs = BubbleDetector.detect(px, w, h, lines, host.rtl());
        if (bs.isEmpty()) return 0;
        // Seçim kullanıcının niyetidir: hepsini tek balon say
        Bubble one = bs.get(0);
        for (int k = 1; k < bs.size(); k++) {
            Bubble x = bs.get(k);
            one.lines.addAll(x.lines);
            one.textBox = one.textBox.union(x.textBox);
            one.region = one.region.union(x.region);
        }
        one.layout = one.layout.union(rr.inset(rr.w() / 20, rr.h() / 20)).intersect(rr.expand(4, 4));
        if (one.layout.isEmpty()) one.layout = new IRect(rr);
        if (!one.closed) one.region = one.region.union(rr).clamp(w, h);
        one.manual = true;
        List<Bubble> only = new ArrayList<>();
        only.add(one);
        String script = o.script != null ? o.script : ScriptDetector.LATIN;
        translateBubbles(only, script, o.lang);
        one.skip = false;
        one.credit = false;
        if (one.translated == null) one.translated = one.original;
        // Çakışan eski balonları kaldır
        List<Bubble> keep = new ArrayList<>();
        for (Bubble b : r.bubbles) {
            if (b.textBox.overlapOfSmaller(one.textBox) > 0.4) continue;
            keep.add(b);
        }
        keep.add(one);
        r.bubbles.clear();
        r.bubbles.addAll(keep);
        store(i, r);
        Bitmap out = comp.render(bmp, r, prefs);
        host.onResult(i, r, out);
        return 1;
    }

    /** Kullanıcı düzeltmesi/gizleme sonrası yeniden çiz ve kaydet. */
    void recompose(int i) throws Exception {
        PageResult r = results[i];
        if (r == null) return;
        store(i, r);
        Bitmap bmp = host.original(i);
        host.onResult(i, r, comp.render(bmp, r, prefs));
    }
}
