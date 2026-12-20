package com.qeder.baloncuk;

import android.graphics.Bitmap;
import android.graphics.Rect;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.nl.languageid.IdentifiedLanguage;
import com.google.mlkit.nl.languageid.LanguageIdentification;
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions;
import com.google.mlkit.nl.languageid.LanguageIdentifier;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.qeder.baloncuk.core.BubbleFinder;
import com.qeder.baloncuk.core.IRect;
import com.qeder.baloncuk.core.ScriptDetector;
import com.qeder.baloncuk.core.VerticalText;
import com.qeder.baloncuk.core.TextLine;
import com.qeder.baloncuk.core.TextNormalizer;

import java.io.Closeable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Cihaz içi OCR (ML Kit; Latin, Japonca, Korece, Çince modelleri APK içinde) + otomatik dil algılama.
 *
 * Otomatik algılama: bölümün ilk yazılı sayfasında önce Latin tanıyıcı denenir; çıktı gerçek bir dile
 * benziyorsa (dil kimliği güveni yüksek) Latin seçilir. Değilse Japonca/Korece/Çince tanıyıcıların
 * hepsi çalıştırılıp kendi alfabelerinde en çok anlamlı karakter okuyan seçilir. Karar bölüm için kilitlenir.
 * Tüm metotlar arka plan iş parçacığından çağrılmalı.
 */
final class OcrEngine implements Closeable {

    static final class Result {
        final List<TextLine> lines = new ArrayList<>();
        String script;
        String lang;
        float langConf;
        boolean probed;
    }

    private TextRecognizer latin, ja, ko, zh;
    private LanguageIdentifier langId;

    // Bölüm düzeyinde dil durumu
    private String lockedScript;
    private String lockedLang;
    private final Map<String, Integer> latinVotes = new HashMap<>();
    private int latinVotePages;

    synchronized void resetLanguage() {
        lockedScript = null;
        lockedLang = null;
        latinVotes.clear();
        latinVotePages = 0;
    }

    synchronized void setKnownLanguage(String script, String lang) {
        if (script == null) return;
        lockedScript = script;
        lockedLang = lang;
        latinVotePages = 3; // önceki oturumdan biliniyor, yeniden oylama yok
    }

    synchronized String lockedScript() { return lockedScript; }

    synchronized String lockedLang() { return lockedLang; }

    private synchronized TextRecognizer rec(String script) {
        switch (script) {
            case ScriptDetector.JA:
                if (ja == null) ja = TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());
                return ja;
            case ScriptDetector.KO:
                if (ko == null) ko = TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());
                return ko;
            case ScriptDetector.ZH:
                if (zh == null) zh = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
                return zh;
            default:
                if (latin == null) latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
                return latin;
        }
    }

    private synchronized LanguageIdentifier langId() {
        if (langId == null) {
            langId = LanguageIdentification.getClient(new LanguageIdentificationOptions.Builder()
                    .setConfidenceThreshold(0.2f).build());
        }
        return langId;
    }

    /** Tek tanıyıcıyla satırları okur. */
    List<TextLine> recognize(Bitmap bmp, String script) throws Exception {
        Text t = Tasks.await(rec(script).process(InputImage.fromBitmap(bmp, 0)), 60, TimeUnit.SECONDS);
        List<TextLine> out = new ArrayList<>();
        boolean cjk = !ScriptDetector.LATIN.equals(script);
        int blockNo = 0;
        for (Text.TextBlock b : t.getTextBlocks()) {
            for (Text.Line l : b.getLines()) {
                Rect r = l.getBoundingBox();
                String s = l.getText();
                if (r == null || s == null || s.trim().isEmpty()) continue;
                IRect box = new IRect(r.left, r.top, r.right, r.bottom);
                boolean vertical = cjk && TextLine.looksVertical(box, s);
                // Yan yana iki balondaki yazıyı OCR tek satır sanabilir: büyük kelime boşluğundan böl
                List<TextLine> parts = vertical ? null : splitAtGaps(l, blockNo, cjk);
                if (parts == null) {
                    if (TextNormalizer.isNoiseLine(s, script)) continue;
                    TextLine tl = new TextLine(box, s, blockNo);
                    tl.vertical = vertical;
                    out.add(tl);
                } else {
                    for (TextLine p : parts) if (!TextNormalizer.isNoiseLine(p.text, script)) out.add(p);
                    blockNo++;
                }
            }
            blockNo++;
        }
        return out;
    }

    /** Satırdaki kelimeler arasında satır yüksekliğinin 1.2 katından büyük boşluk varsa parçalar; yoksa null. */
    private static List<TextLine> splitAtGaps(Text.Line l, int blockNo, boolean cjk) {
        List<Text.Element> els = l.getElements();
        Rect lr = l.getBoundingBox();
        if (els == null || els.size() < 2 || lr == null) return null;
        int lh = Math.max(1, lr.height());
        List<List<Text.Element>> groups = new ArrayList<>();
        List<Text.Element> cur = new ArrayList<>();
        Rect prev = null;
        for (Text.Element e : els) {
            Rect er = e.getBoundingBox();
            if (er == null) continue;
            if (prev != null && er.left - prev.right > lh * 1.2f) {
                groups.add(cur);
                cur = new ArrayList<>();
            }
            cur.add(e);
            prev = er;
        }
        if (!cur.isEmpty()) groups.add(cur);
        if (groups.size() < 2) return null;
        List<TextLine> out = new ArrayList<>();
        int k = 0;
        for (List<Text.Element> g : groups) {
            IRect box = null;
            StringBuilder sb = new StringBuilder();
            for (Text.Element e : g) {
                Rect er = e.getBoundingBox();
                IRect ir = new IRect(er.left, er.top, er.right, er.bottom);
                box = box == null ? ir : box.union(ir);
                if (sb.length() > 0 && !cjk) sb.append(' ');
                sb.append(e.getText());
            }
            if (box == null) continue;
            out.add(new TextLine(box, sb.toString(), blockNo * 100 + 50 + k++));
        }
        return out;
    }

    // ---------------- Dikey yazı (Çince/Japonca) ----------------

    static final class Vro {
        List<VerticalText.Column> cols;
        String text;
        int cells;

        /** Sütun başına bir satır; metin en sağdaki (okumada ilk) sütunda, diğerleri boş. */
        int bgL = -1;

        List<TextLine> lines(int block) {
            List<TextLine> out = new ArrayList<>();
            for (int i = 0; i < cols.size(); i++) {
                TextLine t = new TextLine(new IRect(cols.get(i).box), i == 0 ? text : "", block);
                t.vertical = true;
                t.bgHint = bgL;
                out.add(t);
            }
            return out;
        }

        IRect box() {
            IRect b = null;
            for (VerticalText.Column c : cols) b = b == null ? new IRect(c.box) : b.union(c.box);
            return b;
        }
    }

    static boolean verticalScript(String script) {
        return ScriptDetector.JA.equals(script) || ScriptDetector.ZH.equals(script);
    }

    /**
     * Bölgedeki dikey yazıyı karakter karakter kesip yatay satıra dizer ve öyle okur.
     * Dikey değilse, yazıya benzemiyorsa (yüz, çizim) ya da okunamadıysa null.
     */
    Vro readVertical(int[] px, int w, int h, IRect area, int bgL, String script) throws Exception {
        List<VerticalText.Column> cols = VerticalText.columns(px, w, h, area, bgL);
        if (cols == null || VerticalText.textScore(cols) < 0.6) return null;
        int cells = 0, maxCell = 1;
        for (VerticalText.Column c : cols) {
            for (IRect r : c.cells) {
                cells++;
                maxCell = Math.max(maxCell, r.h());
            }
        }
        VerticalText.Strip s = VerticalText.strip(px, w, cols, 0xFFFFFF);
        Bitmap b = Bitmap.createBitmap(s.px, s.w, s.h, Bitmap.Config.ARGB_8888);
        float up = Math.max(1f, Math.min(3f, 56f / maxCell));
        up = Math.min(up, 4000f / Math.max(1, s.w));
        if (up > 1.05f) {
            Bitmap big = Bitmap.createScaledBitmap(b, Math.round(s.w * up), Math.round(s.h * up), true);
            if (big != b) b.recycle();
            b = big;
        }
        String text = VerticalText.fixPunctuation(recognizeLine(b, script));
        b.recycle();
        if (ScriptDetector.cjkChars(text) < Math.max(1, cells * 0.4)) return null;
        Vro v = new Vro();
        v.cols = cols;
        v.text = text;
        v.cells = cells;
        v.bgL = bgL;
        return v;
    }

    /** Yatay satır resmini okuyup soldan sağa tek metin yapar. */
    String recognizeLine(Bitmap b, String script) throws Exception {
        Text t = Tasks.await(rec(script).process(InputImage.fromBitmap(b, 0)), 30, TimeUnit.SECONDS);
        List<Text.Line> ls = new ArrayList<>();
        for (Text.TextBlock bl : t.getTextBlocks()) ls.addAll(bl.getLines());
        ls.sort((x, y) -> {
            Rect rx = x.getBoundingBox(), ry = y.getBoundingBox();
            return Integer.compare(rx == null ? 0 : rx.left, ry == null ? 0 : ry.left);
        });
        StringBuilder sb = new StringBuilder();
        for (Text.Line l : ls) sb.append(l.getText().replaceAll("\\s+", ""));
        return sb.toString();
    }

    static String joinAll(List<TextLine> lines) {
        StringBuilder sb = new StringBuilder();
        for (TextLine t : lines) sb.append(t.text).append(' ');
        return sb.toString().trim();
    }

    /** En olası dil ve güveni. Latin-alfabe dışı ("-Latn" romanizasyonları dahil) diller elenebilir. */
    String[] identify(String text, boolean latinOnly) {
        if (text == null || text.trim().length() < 4) return null;
        try {
            List<IdentifiedLanguage> l = Tasks.await(langId().identifyPossibleLanguages(text), 20, TimeUnit.SECONDS);
            for (IdentifiedLanguage il : l) {
                String tag = il.getLanguageTag();
                if (tag == null || "und".equals(tag)) continue;
                if (latinOnly && (tag.contains("-") || tag.equals("ja") || tag.equals("ko") || tag.equals("zh")
                        || tag.equals("ru") || tag.equals("ar") || tag.equals("th") || tag.equals("hi")
                        || tag.equals("el") || tag.equals("uk") || tag.equals("bg") || tag.equals("he"))) continue;
                return new String[]{tag, String.valueOf(il.getConfidence())};
            }
        } catch (Exception ignored) { }
        return null;
    }

    /**
     * Sayfayı okur ve dilini belirler.
     * @param userLang ayarlardaki kaynak dil ("auto" veya etiket)
     */
    Result analyze(Bitmap bmp, String userLang) throws Exception {
        Result res = new Result();
        if (userLang != null && !"auto".equals(userLang)) {
            res.script = ScriptDetector.scriptForLang(userLang);
            res.lang = userLang;
            res.langConf = 1f;
            res.lines.addAll(recognize(bmp, res.script));
            return res;
        }
        String ls, ll;
        synchronized (this) {
            ls = lockedScript;
            ll = lockedLang;
        }
        if (ls != null) {
            res.script = ls;
            res.lines.addAll(recognize(bmp, ls));
            res.lang = ll;
            res.langConf = 1f;
            if (ScriptDetector.LATIN.equals(ls)) voteLatin(res);
            return res;
        }

        // ---- İlk yazılı sayfa: alfabe yoklaması ----
        res.probed = true;
        List<TextLine> lat = recognize(bmp, ScriptDetector.LATIN);
        String latText = TextNormalizer.fixCaps(joinAll(lat), null);
        String[] id = ScriptDetector.latinLooksReal(latText) ? identify(latText, true) : null;
        List<TextLine> jl = null;
        if (id != null && Float.parseFloat(id[1]) >= 0.5f && ScriptDetector.count(latText).latin < 40) {
            // Az yazılı sayfada Latin tanıyıcı Japonca'yı da "dil gibi" okuyabilir: kana ile doğrula
            jl = recognize(bmp, ScriptDetector.JA);
            if (ScriptDetector.count(joinAll(jl)).kana() >= 4) id = null;
        }
        if (id != null && Float.parseFloat(id[1]) >= 0.5f) {
            res.script = ScriptDetector.LATIN;
            res.lines.addAll(lat);
            res.lang = id[0];
            res.langConf = Float.parseFloat(id[1]);
            synchronized (this) {
                lockedScript = ScriptDetector.LATIN;
                lockedLang = id[0];
            }
            voteLatin(res);
            return res;
        }
        if (jl == null) jl = recognize(bmp, ScriptDetector.JA);
        List<TextLine> kl = recognize(bmp, ScriptDetector.KO);
        List<TextLine> zl = recognize(bmp, ScriptDetector.ZH);
        // Sayfada dikey yazı sütunu var mı (OCR'sız, ucuz): varsa Korece olamaz (manhwa yataydır)
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] px = new int[w * h];
        bmp.getPixels(px, 0, w, 0, 0, w, h);
        List<BubbleFinder.Candidate> cands = BubbleFinder.find(px, w, h, Collections.emptyList(), 30);
        int verticalCols = 0;
        for (BubbleFinder.Candidate c : cands) {
            List<VerticalText.Column> cols = VerticalText.columns(px, w, h, c.region, c.meanLuma);
            if (cols != null && VerticalText.textScore(cols) >= 0.6) verticalCols++;
        }
        boolean verticalSeen = verticalCols >= 2;
        String pick = ScriptDetector.pickCjk(joinAll(jl), joinAll(kl), joinAll(zl), verticalSeen);
        if (pick != null && verticalSeen && !ScriptDetector.KO.equals(pick)) {
            // Dikey sayfada tam sayfa OCR bozuk okur: Çince/Japonca kararını yatay dizilmiş balonlarla doğrula
            StringBuilder zhS = new StringBuilder(), jaS = new StringBuilder();
            int tried = 0;
            for (BubbleFinder.Candidate c : cands) {
                if (tried >= 3) break;
                Vro vz = readVertical(px, w, h, c.region, c.meanLuma, ScriptDetector.ZH);
                if (vz == null) continue;
                tried++;
                zhS.append(vz.text);
                Vro vj = readVertical(px, w, h, c.region, c.meanLuma, ScriptDetector.JA);
                if (vj != null) jaS.append(vj.text);
            }
            String vp = ScriptDetector.pickCjk(jaS.toString(), "", zhS.toString(), true);
            if (vp != null) pick = vp;
        }
        if (pick != null) {
            res.script = pick;
            res.lang = ScriptDetector.langForScript(pick);
            res.langConf = 0.9f;
            res.lines.addAll(ScriptDetector.JA.equals(pick) ? jl : ScriptDetector.KO.equals(pick) ? kl : zl);
            synchronized (this) {
                lockedScript = pick;
                lockedLang = res.lang;
            }
            return res;
        }
        // Dikey Çince/Japonca: OCR sütunları okuyamamış olabilir. Balonları bulup karakterleri yatay dizerek dene.
        if (!ScriptDetector.latinLooksReal(latText)) {
            StringBuilder zhS = new StringBuilder(), jaS = new StringBuilder();
            int tried = 0;
            for (BubbleFinder.Candidate c : cands) {
                if (tried >= 4) break;
                Vro vz = readVertical(px, w, h, c.region, c.meanLuma, ScriptDetector.ZH);
                if (vz == null) continue;
                tried++;
                zhS.append(vz.text);
                Vro vj = readVertical(px, w, h, c.region, c.meanLuma, ScriptDetector.JA);
                if (vj != null) jaS.append(vj.text);
            }
            String vp = ScriptDetector.pickCjk(jaS.toString(), "", zhS.toString(), true);
            if (vp == null && ScriptDetector.cjkChars(zhS.toString()) >= 4) vp = ScriptDetector.ZH;
            if (vp != null) {
                res.script = vp;
                res.lang = ScriptDetector.langForScript(vp);
                res.langConf = 0.8f;
                res.lines.addAll(ScriptDetector.JA.equals(vp) ? jl : zl);
                synchronized (this) {
                    lockedScript = vp;
                    lockedLang = res.lang;
                }
                return res;
            }
            // Sayfada CJK izi var ama karar yok: Latin çöpünü çevirme
            if (ScriptDetector.cjkChars(joinAll(jl) + joinAll(zl) + joinAll(kl)) >= 3) {
                res.script = null;
                res.lang = null;
                return res;
            }
        }
        // Karar verilemedi (yazısız sayfa veya çok az yazı): Latin sonucu kullan, kilitleme
        res.script = ScriptDetector.LATIN;
        res.lines.addAll(lat);
        res.lang = id != null ? id[0] : "en";
        res.langConf = id != null ? Float.parseFloat(id[1]) : 0f;
        return res;
    }

    /** Latin dillerde ilk birkaç sayfanın metnine göre dili oylar (İngilizce/İspanyolca karışmasın). */
    private void voteLatin(Result res) {
        boolean need;
        synchronized (this) {
            need = latinVotePages < 3;
        }
        if (!need) return;
        String text = TextNormalizer.fixCaps(joinAll(res.lines), null);
        if (text.length() < 20) return;
        String[] id = identify(text, true);
        if (id == null) return;
        synchronized (this) {
            latinVotePages++;
            Integer v = latinVotes.get(id[0]);
            latinVotes.put(id[0], (v == null ? 0 : v) + text.length());
            String best = null;
            int bv = -1;
            for (Map.Entry<String, Integer> e : latinVotes.entrySet()) {
                if (e.getValue() > bv) {
                    bv = e.getValue();
                    best = e.getKey();
                }
            }
            lockedLang = best;
            res.lang = best;
        }
    }

    @Override
    public synchronized void close() {
        for (TextRecognizer r : new TextRecognizer[]{latin, ja, ko, zh}) {
            if (r != null) {
                try { r.close(); } catch (Exception ignored) { }
            }
        }
        if (langId != null) {
            try { langId.close(); } catch (Exception ignored) { }
        }
        latin = ja = ko = zh = null;
        langId = null;
    }
}
