package com.canlialtyazi.app;

import java.util.Locale;

/**
 * Saf Java metin yardımcıları (Android'e bağımlı değil, birim testi yapılabilir).
 *
 * ÖNEMLİ: Büyük/küçük harf dönüşümlerinde ASLA cihazın varsayılan dili kullanılmaz.
 * Telefon Türkçe olduğunda "I".toLowerCase() -> "ı" olur ve İngilizce metin bozulur.
 */
public final class TextUtil {

    private TextUtil() { }

    /** OCR çıktısını temizler: satır sonları, tırnaklar, fazla boşluklar, | -> I. */
    public static String clean(String s) {
        if (s == null) return "";
        String t = s.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
        t = t.replace('\u2019', '\'').replace('\u2018', '\'').replace('\u00B4', '\'').replace('`', '\'');
        t = t.replace('\u201C', '"').replace('\u201D', '"');
        t = t.replaceAll("\\s+", " ").trim();
        // Tek başına duran | karakteri OCR'da genelde büyük I harfidir ("| ENDED UP")
        t = t.replaceAll("(^|\\s)\\|(?=\\s|$)", "$1I");
        // Noktalama öncesi boşluğu sil
        t = t.replaceAll("\\s+([,.!?;:])", "$1");
        return t.trim();
    }

    public static int letterCount(String s) {
        if (s == null) return 0;
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            if (Character.isLetter(s.charAt(i))) n++;
        }
        return n;
    }

    /** Harflerin en az %70'i büyük harfse true (altyazı tarzı BÜYÜK HARF metin). */
    public static boolean isMostlyUpper(String s) {
        if (s == null) return false;
        int letters = 0, upper = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetter(c)) {
                letters++;
                if (Character.isUpperCase(c)) upper++;
            }
        }
        return letters >= 3 && upper * 10 >= letters * 7;
    }

    /**
     * "SO MY DAD GOT A NEW JOB. HE PACKED" -> "So my dad got a new job. He packed".
     * İngilizce için tek başına "i" -> "I" ("i'm" -> "I'm").
     */
    public static String sentenceCase(String s, String lang) {
        if (s == null || s.isEmpty()) return "";
        Locale loc = Locale.ROOT;
        String lower = s.toLowerCase(loc);
        StringBuilder sb = new StringBuilder(lower.length());
        boolean capNext = true;
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (capNext && Character.isLetter(c)) {
                sb.append(Character.toUpperCase(c));
                capNext = false;
            } else {
                sb.append(c);
            }
            if (c == '.' || c == '!' || c == '?' || c == '\u2026') capNext = true;
        }
        String out = sb.toString();
        if (lang == null || lang.startsWith("en")) {
            out = out.replaceAll("\\bi\\b", "I");
        }
        return out;
    }

    /** Karşılaştırma için: büyük harf, sadece harf/rakam ve tek boşluk. */
    public static String normalizeForCompare(String s) {
        if (s == null) return "";
        String up = s.toUpperCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(up.length());
        boolean space = false;
        for (int i = 0; i < up.length(); i++) {
            char c = up.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                sb.append(c);
                space = false;
            } else if (!space && sb.length() > 0) {
                sb.append(' ');
                space = true;
            }
        }
        int len = sb.length();
        if (len > 0 && sb.charAt(len - 1) == ' ') sb.setLength(len - 1);
        return sb.toString();
    }

    /** 0..1 arası benzerlik (Levenshtein oranı). OCR titremesini yakalamak için. */
    public static double similarity(String a, String b) {
        String x = normalizeForCompare(a);
        String y = normalizeForCompare(b);
        if (x.length() > 200) x = x.substring(0, 200);
        if (y.length() > 200) y = y.substring(0, 200);
        int max = Math.max(x.length(), y.length());
        if (max == 0) return 1.0;
        return 1.0 - (double) levenshtein(x, y) / max;
    }

    static int levenshtein(String a, String b) {
        int n = a.length(), m = b.length();
        if (n == 0) return m;
        if (m == 0) return n;
        int[] prev = new int[m + 1];
        int[] cur = new int[m + 1];
        for (int j = 0; j <= m; j++) prev[j] = j;
        for (int i = 1; i <= n; i++) {
            cur[0] = i;
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= m; j++) {
                int cost = ca == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[m];
    }

    /** Cümle bitiyor mu? (. ! ? … ile; sondaki tırnak/parantez yok sayılır) */
    public static boolean endsSentence(String s) {
        if (s == null) return false;
        String t = s.trim();
        while (!t.isEmpty()) {
            char c = t.charAt(t.length() - 1);
            if (c == '"' || c == '\'' || c == ')' || c == ']') t = t.substring(0, t.length() - 1);
            else break;
        }
        if (t.isEmpty()) return false;
        char last = t.charAt(t.length() - 1);
        return last == '.' || last == '!' || last == '?' || last == '\u2026';
    }

    public static int wordCount(String s) {
        if (s == null) return 0;
        String t = s.trim();
        if (t.isEmpty()) return 0;
        return t.split("\\s+").length;
    }

    /** Satırın büyük kısmı harf mi? ("9.6K", "0:05 / 1:37" gibi arayüz yazılarını eler) */
    public static boolean looksLikeText(String s) {
        if (s == null) return false;
        int letters = 0, other = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) continue;
            if (Character.isLetter(c)) letters++;
            else if (c != '\'' && c != ',' && c != '.' && c != '!' && c != '?' && c != '-') other++;
        }
        return letters >= 2 && letters >= other * 2;
    }
}
