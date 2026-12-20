package com.qeder.baloncuk;

import com.qeder.baloncuk.core.Bubble;
import com.qeder.baloncuk.core.BubbleDetector;
import com.qeder.baloncuk.core.BubbleFinder;
import com.qeder.baloncuk.core.IRect;
import com.qeder.baloncuk.core.ScriptDetector;
import com.qeder.baloncuk.core.Sfx;
import com.qeder.baloncuk.core.SliceFinder;
import com.qeder.baloncuk.core.TextLine;
import com.qeder.baloncuk.core.TextNormalizer;
import com.qeder.baloncuk.core.VerticalText;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Saf Java çekirdek testleri. JUnit olmadan da çalışır (main), CI'da CoreTest bunu çağırır.
 */
public final class CoreSelfTest {

    private static int passed = 0;

    static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("BAŞARISIZ: " + name);
        passed++;
    }

    static void eq(Object exp, Object got, String name) {
        if (exp == null ? got != null : !exp.equals(got)) {
            throw new AssertionError("BAŞARISIZ: " + name + "\n  beklenen: " + exp + "\n  gelen:    " + got);
        }
        passed++;
    }

    public static void main(String[] args) {
        runAll();
        System.out.println("Tüm çekirdek testleri geçti: " + passed + " kontrol");
    }

    public static void runAll() {
        passed = 0;
        Locale old = Locale.getDefault();
        try {
            Locale.setDefault(new Locale("tr", "TR")); // Türkçe telefon gibi davran (I/ı tuzağı)
            textTests();
            scriptTests();
            sfxTests();
            glossaryTests();
            sliceTests();
            bubbleTests();
        } finally {
            Locale.setDefault(old);
        }
    }

    static TextLine line(int l, int t, int r, int b, String s, int block) {
        return new TextLine(new IRect(l, t, r, b), s, block);
    }

    static void textTests() {
        eq("I'm going home! What are you doing?",
                TextNormalizer.fixCaps("I'M GOING HOME! WHAT ARE YOU DOING?", "en"), "büyük harf düzeltme");
        eq("It is fine. I think I... No, I know.",
                TextNormalizer.fixCaps("IT IS FINE. I THINK I... NO, I KNOW.", "en"),
                "Türkçe yerelde I harfi bozulmaz");
        check(!TextNormalizer.fixCaps("IT IS FINE.", "en").contains("ı"), "noktasız ı oluşmaz");
        eq("Hello there", TextNormalizer.fixCaps("Hello there", "en"), "normal metin değişmez");
        eq("¿Qué pasa? Nada.", TextNormalizer.fixCaps("¿QUÉ PASA? NADA.", "es"), "İspanyolca büyük harf");

        List<TextLine> ls = new ArrayList<>();
        ls.add(line(100, 140, 300, 170, "ING HERE?", 0));
        ls.add(line(90, 100, 310, 130, "WHAT ARE YOU DO-", 0));
        eq("WHAT ARE YOU DOING HERE?", TextNormalizer.joinBubble(ls, ScriptDetector.LATIN), "tireli kelime birleşir, sıra düzelir");

        List<TextLine> v = new ArrayList<>();
        TextLine c1 = line(150, 100, 180, 260, "元気？", 0);
        TextLine c2 = line(200, 100, 230, 300, "こんにちは", 0);
        c1.vertical = true;
        c2.vertical = true;
        v.add(c1);
        v.add(c2);
        eq("こんにちは元気？", TextNormalizer.joinBubble(v, ScriptDetector.JA), "dikey Japonca sağdan sola");

        List<TextLine> k = new ArrayList<>();
        k.add(line(10, 10, 200, 40, "안녕하세요", 0));
        k.add(line(10, 45, 200, 75, "반가워요", 0));
        eq("안녕하세요 반가워요", TextNormalizer.joinBubble(k, ScriptDetector.KO), "Korece boşlukla birleşir");

        check(!TextNormalizer.hasLetters("!?..."), "harfsiz balon");
        check(TextNormalizer.hasLetters("え？"), "kana harftir");
        check(TextNormalizer.isNoiseLine("|", ScriptDetector.LATIN), "tek sembol gürültü");
        check(TextNormalizer.isNoiseLine("l", ScriptDetector.LATIN), "tek harf gürültü");
        check(!TextNormalizer.isNoiseLine("I", ScriptDetector.LATIN), "I gürültü değil");
        check(!TextNormalizer.isNoiseLine("!?", ScriptDetector.LATIN), "ünlem gürültü değil");
        check(!TextNormalizer.isNoiseLine("あ", ScriptDetector.JA), "tek kana gürültü değil");

        check(TextNormalizer.isCredit("Join our Discord for more chapters"), "discord reklamı");
        check(TextNormalizer.isCredit("READ AT MANGASITE.COM"), "site filigranı");
        check(TextNormalizer.isCredit("TL: Kaze  PR: Mio"), "ekip künyesi");
        check(!TextNormalizer.isCredit("I'm scared of the dark"), "normal cümle");
        check(!TextNormalizer.isCredit("Scanning the area..."), "scanning reklam değil");

        eq("Merhaba... nasılsın?", TextNormalizer.polishTurkish("Merhaba .... nasılsın ?"), "Türkçe cila");
        eq("What are you going to do?", TextNormalizer.prepEnglish("W-what are you gonna do?"), "kekeleme + argo");
        eq("I'm going home, come on!", TextNormalizer.prepEnglish("I-I'm goin' home, c'mon!"), "I-I + düşen g + c'mon");
        eq("No! Stop it!", TextNormalizer.prepEnglish("Noooo! Stop it!"), "uzatma");
        eq("You don't know what I want to say.", TextNormalizer.prepEnglish("Ya dunno what I wanna say."), "büyük harfli argo");
        eq("Wait for them.", TextNormalizer.prepEnglish("Wait for 'em."), "'em");
        eq("Yesterday was fine.", TextNormalizer.prepEnglish("Yesterday was fine."), "ya kelime içinde değişmez");
        eq("Good book, see you.", TextNormalizer.prepEnglish("Good book, see you."), "çift harf bozulmaz");
        check(TextNormalizer.untranslated("Why are you here?", "why are you here"), "çevrilmemiş algılandı");
        check(!TextNormalizer.untranslated("Why are you here?", "Neden buradasın?"), "çevrilmiş");
        check(!TextNormalizer.untranslated("OK", "OK"), "kısa kelime sayılmaz");
        eq("İSTANBUL", TextNormalizer.upperTr("istanbul"), "Türkçe büyük harf");
    }

    static void scriptTests() {
        check(ScriptDetector.latinLooksReal("Hello there, how are you doing today?"), "gerçek Latin");
        check(!ScriptDetector.latinLooksReal("lll1l1 ||| ll1 IIl"), "çöp Latin");
        check(!ScriptDetector.latinLooksReal("ok"), "kısa Latin yetersiz");
        eq(ScriptDetector.JA, ScriptDetector.pickCjk("おはようございます。今日は雨ですね", "ㅁ이 ㄹ", "今日雨"), "Japonca seçilir");
        eq(ScriptDetector.KO, ScriptDetector.pickCjk("イロ", "안녕하세요 오늘은 날씨가 좋네요", ""), "Korece seçilir");
        eq(ScriptDetector.ZH, ScriptDetector.pickCjk("我们今天", "", "我们今天去哪里吃饭呢"), "Çince seçilir");
        eq(null, ScriptDetector.pickCjk("", "", ""), "boş sayfada karar yok");
        // Kullanıcının sayfası: dikey Çince; Japonca tanıyıcı 么'yu ム diye okusa bile Çince seçilmeli
        eq(ScriptDetector.ZH, ScriptDetector.pickCjk("秋穗这家伙很糟糕啊ム为什ム班里的", "", "秋穗这家伙很糟糕啊为什么班里的"), "dikey Çince sayfa Çince seçilir");
        eq(ScriptDetector.ZH, ScriptDetector.pickCjk("所以呢而且这个人还", "", "所以呢而且这个人还"), "Çince işaret karakterleri");
        eq(ScriptDetector.JA, ScriptDetector.pickCjk("秋穂のやつ、ヤバいんだよ！", "", "秋穂的家伙"), "hiraganalı metin Japonca");
        eq(ScriptDetector.JA, ScriptDetector.pickCjk("何で急にクラスの陽キャが私に…", "", "何急陽私"), "Japonca kanji + kana");
        // Kullanıcının v1.4 hatası: Korece tanıyıcı Çince sayfayı uydurma Hangul okudu, Korece seçilmişti
        String zhPage = "和秋穗的不一样连振动棒的尺寸都比不了啊是个废物小鸡鸡啊我第一次见到这么小的那种小鸡鸡就算了吧话说啊这之后就";
        eq(ScriptDetector.ZH, ScriptDetector.pickCjk("和秋穂的不一样连振动棒的尺寸都比不了", "화추덩의부일양련진동봉의척촌도비부료아시개폐물소계계아아제일차견도저마소적", zhPage),
                "uydurma Hangul'a rağmen Çince seçilir");
        eq(ScriptDetector.ZH, ScriptDetector.pickCjk("隔日秋穗家伙很糟糕", "격일추수가화흔조고격일추수", "隔日秋穗家伙很糟糕", true),
                "dikey sütun varsa Korece seçilmez");
        eq(ScriptDetector.KO, ScriptDetector.pickCjk("イロ", "오늘은 날씨가 정말 좋네요 우리 같이 가요", "今日", false), "gerçek Korece hâlâ Korece");
        eq("ja", ScriptDetector.langForScript(ScriptDetector.JA), "alfabe->dil");
        eq(ScriptDetector.KO, ScriptDetector.scriptForLang("ko"), "dil->alfabe");
        eq(ScriptDetector.LATIN, ScriptDetector.scriptForLang("es"), "İspanyolca Latin");
    }

    static void sfxTests() {
        eq("güm güm", Sfx.lookup("ドキドキ", ScriptDetector.JA), "ドキドキ");
        eq("güm güm", Sfx.lookup("どきどき…", ScriptDetector.JA), "hiragana efekt");
        eq("güm!", Sfx.lookup("ドキッ", ScriptDetector.JA), "küçük tsu atılır");
        eq("gümbürtü...", Sfx.lookup("ゴゴゴゴゴゴ", ScriptDetector.JA), "tekrar eden efekt");
        eq(null, Sfx.lookup("シン", ScriptDetector.JA), "isim (Shin) efekt sayılmaz");
        eq(null, Sfx.lookup("ありがとうございます", ScriptDetector.JA), "uzun cümle efekt değil");
        eq("güm güm", Sfx.lookup("두근두근두근", ScriptDetector.KO), "Korece tekrar");
        eq("(başını sallar)", Sfx.lookup("끄덕끄덕", ScriptDetector.KO), "parantezli efekt tekrarlanmaz");
        eq("(iç çeker)", Sfx.lookup("*SIGH*", ScriptDetector.LATIN), "İngilizce efekt");
        eq("BUM!", Sfx.lookup("BOOOOOM!!", ScriptDetector.LATIN), "uzatılmış efekt");
        eq(null, Sfx.lookup("Hello", ScriptDetector.LATIN), "normal kelime efekt değil");
        eq(null, Sfx.lookup("I sigh a lot", ScriptDetector.LATIN), "cümle efekt değil");
        eq("tak tak", Sfx.lookup("KNOCK KNOCK", ScriptDetector.LATIN), "knock knock");
    }

    static void glossaryTests() {
        List<String[]> g = TextNormalizer.parseGlossary("# isimler\nSenpai -> Abla\nKim = Kim\nKim Dokja = Kim Dokja\n\nbad line\nらぎ => Ragi");
        eq(4, g.size(), "sözlük satır sayısı");
        eq("Kim Dokja", g.get(0)[0], "uzun terim önce");
        eq("Thank you, Abla!", TextNormalizer.applyGlossary("Thank you, senpai!", g), "tam kelime değişir");
        eq("Senpaii", TextNormalizer.applyGlossary("Senpaii", g), "kelime içi değişmez");
        eq("Ragiちゃん", TextNormalizer.applyGlossary("らぎちゃん", g), "CJK düz değiştirme");
    }

    static void sliceTests() {
        int w = 100, h = 1000;
        int[] l = new int[w * h];
        Random rnd = new Random(1);
        for (int y = 0; y < h; y++) {
            boolean gap = (y >= 300 && y < 330) || (y >= 640 && y < 660);
            for (int x = 0; x < w; x++) l[y * w + x] = gap ? 255 : 60 + rnd.nextInt(150);
        }
        int[] c = SliceFinder.cuts(l, w, h, 320);
        check(c.length >= 2, "en az iki kesim: " + Arrays.toString(c));
        check(c[0] >= 300 && c[0] < 330, "ilk kesim boşlukta: " + c[0]);
        check(c[1] >= 640 && c[1] < 660, "ikinci kesim boşlukta: " + c[1]);
        eq(0, SliceFinder.cuts(l, w, 300, 320).length, "kısa görüntü kesilmez");
    }

    // ---------------- Balon algılama (sentetik sayfa) ----------------

    static final int W = 600, H = 800;

    static void ellipse(int[] px, int cx, int cy, int rx, int ry, int border, int fill, int outline) {
        for (int y = cy - ry - border; y <= cy + ry + border; y++) {
            for (int x = cx - rx - border; x <= cx + rx + border; x++) {
                if (x < 0 || y < 0 || x >= W || y >= H) continue;
                double dx = (x - cx) / (double) rx, dy = (y - cy) / (double) ry;
                double d = Math.sqrt(dx * dx + dy * dy);
                double dOut = Math.sqrt(Math.pow((x - cx) / (double) (rx + border), 2) + Math.pow((y - cy) / (double) (ry + border), 2));
                if (d <= 1.0) px[y * W + x] = fill;
                else if (dOut <= 1.0) px[y * W + x] = outline;
            }
        }
    }

    /** Harf yerine kalın çubuklar ve "o" benzeri halkalar çizer; satır kutusunu döndürür. */
    static IRect fakeText(int[] px, int l, int t, int len, int size, int color) {
        int x = l;
        for (int i = 0; i < len; i++) {
            int cw = size * 6 / 10;
            if (i % 5 == 4) { x += cw / 2; continue; } // kelime boşluğu
            int sw = Math.max(2, size / 6);
            if (i % 3 == 0) { // halka (içinde delik var)
                for (int y = t; y < t + size; y++)
                    for (int xx = x; xx < x + cw; xx++) {
                        boolean edge = y < t + sw || y >= t + size - sw || xx < x + sw || xx >= x + cw - sw;
                        if (edge) px[y * W + xx] = color;
                    }
            } else {
                for (int y = t; y < t + size; y++)
                    for (int xx = x + cw / 2 - sw / 2; xx < x + cw / 2 + sw / 2 + 1; xx++) px[y * W + xx] = color;
                for (int xx = x; xx < x + cw; xx++)
                    for (int y = t; y < t + sw; y++) px[y * W + xx] = color;
            }
            x += cw + size / 6;
        }
        return new IRect(l, t, x, t + size);
    }

    static int lum(int c) { return BubbleDetector.luma(c); }

    static void bubbleTests() {
        final int WHITE = 0xFFFFFFFF, BLACK = 0xFF000000, GRAY = 0xFF888888;
        int[] px = new int[W * H];
        Random rnd = new Random(7);
        // Arka plan: "çizim" gürültüsü (koyu-orta tonlar)
        for (int i = 0; i < px.length; i++) {
            int v = 40 + rnd.nextInt(140);
            px[i] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        // Üst beyaz kenar boşluğu (sayfa boşluğu) - açık yazı buraya
        for (int y = 0; y < 90; y++) Arrays.fill(px, y * W, y * W + W, WHITE);

        // 1) Kapalı balon, 3 satır
        ellipse(px, 200, 260, 150, 110, 4, WHITE, BLACK);
        List<TextLine> lines = new ArrayList<>();
        lines.add(new TextLine(fakeText(px, 110, 205, 11, 26, BLACK), "WHAT ARE YOU", 0));
        lines.add(new TextLine(fakeText(px, 120, 245, 10, 26, BLACK), "DOING HERE", 0));
        lines.add(new TextLine(fakeText(px, 150, 285, 7, 26, BLACK), "TODAY?", 1)); // farklı ML Kit bloğu
        // 2) Siyah anlatım kutusu, beyaz yazı
        for (int y = 430; y < 520; y++) for (int x = 330; x < 580; x++) px[y * W + x] = BLACK;
        for (int y = 426; y < 524; y++) for (int x = 326; x < 584; x++)
            if (y < 430 || y >= 520 || x < 330 || x >= 580) px[y * W + x] = WHITE;
        lines.add(new TextLine(fakeText(px, 350, 455, 9, 30, WHITE), "MEANWHILE", 2));
        // 3) Sayfa boşluğunda açık yazı
        lines.add(new TextLine(fakeText(px, 40, 30, 16, 24, BLACK), "CHAPTER ONE", 3));
        // 4) İkinci kapalı balon (gri zemin), tek satır
        ellipse(px, 160, 640, 120, 70, 3, 0xFFDDDDDD, BLACK);
        lines.add(new TextLine(fakeText(px, 80, 626, 9, 28, BLACK), "HEY YOU!", 4));

        List<Bubble> bs = BubbleDetector.detect(px, W, H, lines, true);
        eq(4, bs.size(), "4 balon bulunmalı");

        Bubble b1 = find(bs, 200, 245);
        check(b1 != null && b1.closed, "kapalı balon bulundu");
        eq(3, b1.lines.size(), "farklı bloklar aynı balonda birleşti");
        check(b1.region.l >= 200 - 152 && b1.region.r <= 200 + 152 && b1.region.t >= 260 - 112 && b1.region.b <= 260 + 112,
                "balon iç alanı elips sınırında: " + b1.region);
        check(b1.region.w() > 250 && b1.region.h() > 190, "balon iç alanı yeterince büyük: " + b1.region);
        check(b1.layout.w() >= b1.textBox.w() && b1.layout.h() >= b1.textBox.h(), "yazı alanı metinden büyük: tb=" + b1.textBox + " rg=" + b1.region + " ly=" + b1.layout);
        check(lum(b1.bg) > 230 && lum(b1.fg) < 40, "beyaz zemin siyah yazı");

        Bubble b2 = find(bs, 450, 470);
        check(b2 != null && b2.closed, "siyah kutu kapalı: " + (b2 == null ? "yok" : b2.textBox + " rg=" + b2.region + " bgL=" + b2.bgLuma + " r=" + b2.fillR));
        check(b2.isDarkBg() && lum(b2.fg) > 200, "koyu zemin beyaz yazı");

        Bubble b3 = find(bs, 120, 40);
        check(b3 != null && !b3.closed, "sayfa boşluğundaki yazı açık");

        Bubble b4 = find(bs, 150, 640);
        check(b4 != null && b4.closed, "gri balon kapalı");
        check(Math.abs(lum(b4.bg) - 0xDD) < 10, "gri zemin rengi doğru");

        // Balonda okunmamış kelime: 3 satırdan yalnız biri bilinirse mürekkep oranı yüksek olmalı
        double full = BubbleDetector.uncoveredInk(px, W, H, b1);
        Bubble partialB = new Bubble();
        partialB.closed = true;
        partialB.region = b1.region;
        partialB.bgLuma = b1.bgLuma;
        partialB.lineSize = b1.lineSize;
        partialB.lines.add(b1.lines.get(0));
        double part = BubbleDetector.uncoveredInk(px, W, H, partialB);
        check(full < 0.12, "tam okunmuş balonda kaçan mürekkep yok: " + full);
        check(part > 0.3, "eksik okunmuş balon fark edilir: " + part);

        // Sıra: üst bant önce
        check(bs.get(0) == b3, "okuma sırası: en üstteki önce");

        // Silme
        int outlineBefore = px[(260) * W + (200 + 152)];
        for (Bubble b : bs) b.translated = "x";
        int[] copy = px.clone();
        BubbleDetector.eraseAll(copy, W, H, bs);
        int darkLeft = 0;
        for (int y = 205; y < 311; y++)
            for (int x = 110; x < 300; x++)
                if (lum(copy[y * W + x]) < 128) darkLeft++;
        eq(0, darkLeft, "balondaki tüm yazı silindi (halka içleri dahil)");
        eq(outlineBefore, copy[260 * W + 200 + 152], "balon kenarı korunur (sağ)");
        check(lum(copy[(260 - 112) * W + 200]) < 60, "balon kenarı korunur (üst)");
        int lightLeft = 0;
        for (int y = 455; y < 485; y++)
            for (int x = 350; x < 545; x++)
                if (lum(copy[y * W + x]) > 128) lightLeft++;
        eq(0, lightLeft, "siyah kutudaki beyaz yazı silindi");
        check(lum(copy[427 * W + 400]) > 200, "siyah kutunun beyaz çerçevesi korunur");
        int g = 0;
        for (int y = 626; y < 654; y++) for (int x = 80; x < 250; x++) if (lum(copy[y * W + x]) < 128) g++;
        eq(0, g, "gri balondaki yazı silindi");
        // Balon dışı çizim değişmemeli
        int changed = 0;
        for (int y = 560; y < 800; y++)
            for (int x = 320; x < 600; x++)
                if (copy[y * W + x] != px[y * W + x]) changed++;
        eq(0, changed, "balon dışındaki çizime dokunulmaz");

        // Atlanan balon silinmez
        b1.skip = true;
        int[] copy2 = px.clone();
        BubbleDetector.eraseAll(copy2, W, H, bs);
        check(lum(copy2[215 * W + 120]) < 60 || lum(copy2[210 * W + 113]) < 60, "atlanan balonun yazısı kalır");

        // Boş giriş
        eq(0, BubbleDetector.detect(px, W, H, new ArrayList<>(), false).size(), "satır yoksa balon yok");

        // Derin tarama: tüm yazılar biliniyorsa aday çıkmamalı
        List<IRect> all = new ArrayList<>();
        for (TextLine t : lines) all.add(t.box);
        eq(0, BubbleFinder.find(px, W, H, all, 8).size(), "derin tarama: okunmuş sayfada aday yok");
        // OCR ilk balonu ve siyah kutuyu kaçırmış olsun
        List<IRect> partial = new ArrayList<>();
        for (TextLine t : lines) if (t.block != 0 && t.block != 1 && t.block != 2) partial.add(t.box);
        List<BubbleFinder.Candidate> cs = BubbleFinder.find(px, W, H, partial, 8);
        boolean gotBubble = false, gotBox = false;
        for (BubbleFinder.Candidate c : cs) {
            if (c.region.contains(200, 260)) gotBubble = true;
            if (c.region.contains(450, 470)) gotBox = true;
        }
        check(gotBubble, "derin tarama kaçan beyaz balonu buldu: " + cs.size());
        check(gotBox, "derin tarama kaçan siyah kutuyu buldu");
        check(cs.size() <= 3, "derin tarama çizimde boş aday üretmez: " + cs.size());

        edgeCaseTests();
        verticalTests();
    }

    /** Gerçek sayfalarda görülen zor durumlar. */
    static void edgeCaseTests() {
        final int WHITE = 0xFFFFFFFF, BLACK = 0xFF000000;
        // 1) Beyaz zeminde kenarlı balon; OCR kutusu balon kenarına taşıyor
        int w = 300, h = 200;
        int[] px = new int[w * h];
        Arrays.fill(px, WHITE);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double dx = (x - 150) / 110.0, dy = (y - 100) / 60.0, dx2 = (x - 150) / 113.0, dy2 = (y - 100) / 63.0;
                double d = dx * dx + dy * dy, d2 = dx2 * dx2 + dy2 * dy2;
                if (d > 1 && d2 <= 1) px[y * w + x] = BLACK;
            }
        }
        for (int x = 75; x < 236; x += 12) for (int y = 90; y < 112; y++) for (int k = 0; k < 4; k++) px[y * w + x + k] = BLACK;
        List<TextLine> ls = new ArrayList<>();
        ls.add(new TextLine(new IRect(66, 86, 262, 116), "TEXT TOUCHING EDGE", 0)); // sağ kenar balon çizgisinin üstünde
        List<Bubble> bs = BubbleDetector.detect(px, w, h, ls, true);
        eq(1, bs.size(), "kenara taşan kutu: tek balon");
        check(bs.get(0).closed, "kenara taşan OCR kutusunda balon yine kapalı bulunur");

        // 2) Büyük balon, küçük yazı (bol boşluk)
        int W2 = 900, H2 = 700;
        int[] p2 = new int[W2 * H2];
        java.util.Random rnd = new java.util.Random(3);
        for (int i = 0; i < p2.length; i++) {
            int v = 60 + rnd.nextInt(120);
            p2[i] = 0xFF000000 | (v << 16) | (v << 8) | v;
        }
        ellipse2(p2, W2, H2, 450, 350, 380, 280, 3, WHITE, BLACK);
        for (int x = 430; x < 470; x += 8) for (int y = 345; y < 357; y++) for (int k = 0; k < 3; k++) p2[y * W2 + x + k] = BLACK;
        List<TextLine> l2 = new ArrayList<>();
        l2.add(new TextLine(new IRect(428, 343, 472, 359), "hello?", 0));
        List<Bubble> b2 = BubbleDetector.detect(p2, W2, H2, l2, true);
        check(b2.size() == 1 && b2.get(0).closed, "büyük balonda küçük yazı: balon kapalı bulunur");
        check(b2.get(0).region.w() > 600, "büyük balonun tamamı bölge: " + b2.get(0).region);

        // 3) Beyaz zeminde kenarsız yazı: açık, ama çeviriye yer açılır
        int[] p3 = new int[400 * 200];
        Arrays.fill(p3, WHITE);
        for (int x = 150; x < 250; x += 9) for (int y = 95; y < 110; y++) for (int k = 0; k < 3; k++) p3[y * 400 + x + k] = BLACK;
        List<TextLine> l3 = new ArrayList<>();
        l3.add(new TextLine(new IRect(148, 93, 252, 112), "LATER", 0));
        List<Bubble> b3 = BubbleDetector.detect(p3, 400, 200, l3, true);
        check(b3.size() == 1 && !b3.get(0).closed, "beyaz zeminde kenarsız yazı açık");
        check(b3.get(0).layout.w() > 104 * 1.3, "açık yazıya yer açıldı: " + b3.get(0).layout);
    }

    /** Dikey CJK: iki sütun x 4 karakter (karakter benzeri çizgi desenleri) */
    static void verticalTests() {
        final int WHITE = 0xFFFFFFFF, BLACK = 0xFF000000;
        int w = 240, h = 260;
        int[] px = new int[w * h];
        Arrays.fill(px, WHITE);
        Random rnd = new Random(11);
        int cs = 30, gapY = 6;
        int[] colX = {150, 108}; // sağdaki sütun önce okunur
        for (int c = 0; c < 2; c++) {
            for (int k = 0; k < 4; k++) {
                int x0 = colX[c], y0 = 40 + k * (cs + gapY);
                // her karaktere yatay + dikey vuruşlar
                for (int sTk = 0; sTk < 3 + rnd.nextInt(3); sTk++) {
                    int yy = y0 + 3 + rnd.nextInt(cs - 6);
                    for (int x = x0 + 2; x < x0 + cs - 2; x++) for (int t = 0; t < 3; t++) px[(yy + t) * w + x] = BLACK;
                }
                for (int sTk = 0; sTk < 2; sTk++) {
                    int xx = x0 + 4 + rnd.nextInt(cs - 8);
                    for (int y = y0 + 1; y < y0 + cs - 1; y++) for (int t = 0; t < 3; t++) px[y * w + xx + t] = BLACK;
                }
            }
        }
        List<VerticalText.Column> cols = VerticalText.columns(px, w, h, new IRect(20, 10, 220, 250), 255);
        check(cols != null, "dikey yazı algılandı");
        eq(2, cols.size(), "iki sütun");
        check(cols.get(0).box.l > cols.get(1).box.l, "sağdaki sütun önce");
        eq(4, cols.get(0).cells.size(), "sağ sütunda 4 karakter");
        eq(4, cols.get(1).cells.size(), "sol sütunda 4 karakter");
        check(VerticalText.textScore(cols) >= 0.6, "yazı skoru yüksek: " + VerticalText.textScore(cols));
        VerticalText.Strip st = VerticalText.strip(px, w, cols, WHITE);
        check(st.w > st.h * 3, "yatay satır üretildi: " + st.w + "x" + st.h);
        int dark = 0;
        for (int v : st.px) if (BubbleDetector.luma(v) < 128) dark++;
        check(dark > 200, "satırda karakter mürekkebi var");

        // Yatay yazı dikey sayılmamalı
        int[] hp = new int[w * h];
        Arrays.fill(hp, WHITE);
        for (int k = 0; k < 6; k++) for (int x = 30 + k * 32; x < 30 + k * 32 + 26; x++) for (int y = 110; y < 136; y += 6) for (int t = 0; t < 3; t++) hp[(y + t) * w + x] = BLACK;
        check(VerticalText.columns(hp, w, h, new IRect(10, 60, 230, 200), 255) == null, "yatay satır dikey sayılmaz");

        // Yüz benzeri bölge (iri koyu lekeler): skor düşük olmalı
        int[] fp = new int[w * h];
        Arrays.fill(fp, WHITE);
        for (int y = 60; y < 200; y++) for (int x = 90; x < 150; x++) {
            double d1 = Math.hypot(x - 105, y - 90), d2 = Math.hypot(x - 135, y - 90);
            if (d1 < 10 || d2 < 10 || (y > 160 && y < 168 && x > 105 && x < 135)) fp[y * w + x] = BLACK;
        }
        List<VerticalText.Column> fc = VerticalText.columns(fp, w, h, new IRect(60, 40, 180, 220), 255);
        check(fc == null || VerticalText.textScore(fc) < 0.6, "yüz benzeri bölge yazı sayılmaz");
    }

    static void ellipse2(int[] px, int W, int H, int cx, int cy, int rx, int ry, int border, int fill, int outline) {
        for (int y = Math.max(0, cy - ry - border); y <= Math.min(H - 1, cy + ry + border); y++) {
            for (int x = Math.max(0, cx - rx - border); x <= Math.min(W - 1, cx + rx + border); x++) {
                double dx = (x - cx) / (double) rx, dy = (y - cy) / (double) ry;
                double d = Math.sqrt(dx * dx + dy * dy);
                double dOut = Math.sqrt(Math.pow((x - cx) / (double) (rx + border), 2) + Math.pow((y - cy) / (double) (ry + border), 2));
                if (d <= 1.0) px[y * W + x] = fill;
                else if (dOut <= 1.0) px[y * W + x] = outline;
            }
        }
    }

    static Bubble find(List<Bubble> bs, int x, int y) {
        for (Bubble b : bs) if (b.textBox.expand(4, 4).contains(x, y)) return b;
        return null;
    }
}
