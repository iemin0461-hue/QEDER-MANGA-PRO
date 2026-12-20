package com.qeder.baloncuk.core;

/**
 * Hangi OCR alfabesinin (Latin / Japonca / Korece / Çince) sayfaya uyduğunu karakter sayımlarından seçer.
 * Her tanıyıcı kendi alfabesinde güçlüdür; yanlış alfabede ya az şey okur ya da gürültü üretir.
 */
public final class ScriptDetector {

    public static final String LATIN = "latin";
    public static final String JA = "ja";
    public static final String KO = "ko";
    public static final String ZH = "zh";

    private ScriptDetector() { }

    public static final class Counts {
        public int latin, hira, kata, hangul, han, digits, letters;

        public int kana() { return hira + kata; }
    }

    public static Counts count(String s) {
        Counts c = new Counts();
        if (s == null) return c;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isDigit(cp)) { c.digits++; continue; }
            if (!Character.isLetter(cp)) continue;
            c.letters++;
            Character.UnicodeScript sc;
            try {
                sc = Character.UnicodeScript.of(cp);
            } catch (IllegalArgumentException e) {
                continue;
            }
            switch (sc) {
                case LATIN: c.latin++; break;
                case HIRAGANA: c.hira++; break;
                case KATAKANA: c.kata++; break;
                case HANGUL: c.hangul++; break;
                case HAN: c.han++; break;
                default: break;
            }
        }
        // Uzatma işareti (ー) harf sayılmaz ama Japonca belirtisidir
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == '\u30FC') c.kata++;
        return c;
    }

    /**
     * Latin dışı üç tanıyıcının çıktısından alfabe seçer. Hiçbiri yeterli değilse null.
     * Korece tanıyıcı Korece sayfada çok sayıda Hangul okur; Japonca tanıyıcı ise
     * Korece sayfada az ve dağınık kana üretir. Kana yoksa ama Han çoksa Çince.
     */
    public static String pickCjk(String jaText, String koText, String zhText) {
        return pickCjk(jaText, koText, zhText, false);
    }

    /**
     * @param verticalSeen sayfada dikey yazı sütunları görüldü mü (Korece manhwa yataydır: o zaman Korece değildir)
     */
    public static String pickCjk(String jaText, String koText, String zhText, boolean verticalSeen) {
        Counts ja = count(jaText), ko = count(koText), zh = count(zhText);
        String both = (zhText == null ? "" : zhText) + (jaText == null ? "" : jaText);
        int zm = zhMarkers(both);
        // 1) Hiragana Japonca'yı kesin gösterir (Çince/Korece'de yoktur)
        if (ja.hira >= 3 && ja.hira * 2 >= zm) return JA;
        // 2) Çinceye özgü sık karakterler (这们么吗呢说还…): Korece tanıyıcı Çince'yi uydurma Hangul'a çevirse bile
        if (zm >= 3 && ja.hira < 2 && zm >= Math.max(zh.han, ja.han) * 0.05) return ZH;
        // 3) Korece: yalnız dikey yazı yoksa ve Hangul baskınsa
        if (!verticalSeen && ko.hangul >= 6 && ko.hangul >= ja.kana() * 1.5 && ko.hangul * 2 >= ko.letters) return KO;
        if (ja.hira >= 2 && ja.hira * 2 >= zm) return JA;
        if (zm >= 2 && ja.hira < 2) return ZH;
        if (ja.kana() >= 4 && (ja.kana() + ja.han) * 2 >= ja.letters) return JA;
        if (zh.han >= 6 && ja.kana() < 3 && zh.han * 2 >= zh.letters) return ZH;
        if (ja.han >= 6 && ja.han * 2 >= ja.letters) return JA;
        if (!verticalSeen && ko.hangul >= 4) return KO;
        return null;
    }

    private static final String ZH_ONLY = "这们么吗呢吧说没还个哪啊呀嘛咱俩谁给让对样该怎为过儿";

    /** Japoncada hiç kullanılmayan, Çincede çok sık geçen karakter sayısı. */
    public static int zhMarkers(String s) {
        if (s == null) return 0;
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (ZH_ONLY.indexOf(s.charAt(i)) >= 0) n++;
        return n;
    }

    /** CJK karakter sayısı (Han + kana + Hangul). */
    public static int cjkChars(String s) {
        Counts c = count(s);
        return c.han + c.kana() + c.hangul;
    }

    /** Latin tanıyıcının çıktısı gerçek bir Latin metni gibi mi (yeterli harf, sesli harf oranı makul). */
    public static boolean latinLooksReal(String text) {
        if (text == null) return false;
        Counts c = count(text);
        if (c.latin < 12) return false;
        int vowels = 0, letters = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = Character.toLowerCase(text.charAt(i));
            if (ch >= 'a' && ch <= 'z') {
                letters++;
                if ("aeiouy".indexOf(ch) >= 0) vowels++;
            } else if ("àáâãäåèéêëìíîïòóôõöùúûüýÿıœæ".indexOf(ch) >= 0) {
                letters++;
                vowels++;
            }
        }
        if (letters == 0) return false;
        double r = (double) vowels / letters;
        return r > 0.22 && r < 0.68;
    }

    /**
     * Derin taramada kırpılarak okunan metin gerçek yazı mı (çizimden çıkan "lI1" gibi çöpleri eler).
     */
    public static boolean plausible(String text, String script) {
        if (text == null) return false;
        Counts c = count(text);
        if (JA.equals(script)) return c.kana() + c.han >= 1 && c.letters >= 1;
        if (KO.equals(script)) return c.hangul >= 1;
        if (ZH.equals(script)) return c.han >= 1;
        if (c.latin < 2) return false;
        if (c.latin < 5) return true;
        int vowels = 0, letters = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = Character.toLowerCase(text.charAt(i));
            if (ch >= 'a' && ch <= 'z') {
                letters++;
                if ("aeiouy".indexOf(ch) >= 0) vowels++;
            }
        }
        if (letters == 0) return true;
        double r = (double) vowels / letters;
        return r > 0.15 && r < 0.75;
    }

    /** Alfabe kodu ve dil etiketinden ML Kit OCR alfabesi. */
    public static String scriptForLang(String lang) {
        if (lang == null) return LATIN;
        if (lang.startsWith("ja")) return JA;
        if (lang.startsWith("ko")) return KO;
        if (lang.startsWith("zh")) return ZH;
        return LATIN;
    }

    /** CJK alfabesinde dil zaten bellidir. */
    public static String langForScript(String script) {
        if (JA.equals(script)) return "ja";
        if (KO.equals(script)) return "ko";
        if (ZH.equals(script)) return "zh";
        return null;
    }
}
