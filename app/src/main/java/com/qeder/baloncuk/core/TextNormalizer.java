package com.qeder.baloncuk.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** OCR satırlarını çeviriye hazır cümleye çevirir. Saf Java, birim testli. */
public final class TextNormalizer {

    private TextNormalizer() { }

    /**
     * Balondaki satırları okuma sırasıyla birleştirir.
     * Dikey CJK: sütunlar sağdan sola; yatay: yukarıdan aşağı.
     * Latin: satır sonundaki tire ile bölünmüş kelimeler birleştirilir.
     */
    public static String joinBubble(List<TextLine> lines, String script) {
        List<TextLine> ls = new ArrayList<>(lines);
        int vert = 0;
        for (TextLine t : ls) if (t.vertical) vert++;
        boolean vertical = vert * 2 > ls.size();
        // Geçişli (tutarlı) sıralama: önce tek anahtar, sonra aynı sıra/sütundaki parçaları düzelt
        if (vertical) {
            ls.sort((a, b) -> Integer.compare(b.box.cx(), a.box.cx()));
            ls = regroup(ls, true);
        } else {
            ls.sort((a, b) -> Integer.compare(a.box.cy(), b.box.cy()));
            ls = regroup(ls, false);
        }
        boolean cjkNoSpace = ScriptDetector.JA.equals(script) || ScriptDetector.ZH.equals(script);
        StringBuilder sb = new StringBuilder();
        for (TextLine t : ls) {
            String s = t.text == null ? "" : t.text.trim();
            if (s.isEmpty()) continue;
            if (cjkNoSpace) s = s.replaceAll("\\s+", "");
            if (sb.length() == 0) {
                sb.append(s);
                continue;
            }
            if (cjkNoSpace) {
                sb.append(s);
                continue;
            }
            int last = sb.length() - 1;
            char lc = sb.charAt(last);
            char prev = last > 0 ? sb.charAt(last - 1) : ' ';
            char fc = s.charAt(0);
            if (lc == '-' && Character.isLetter(prev) && Character.isLetter(fc)) {
                sb.deleteCharAt(last); // "DO-" + "ING" -> "DOING"
                sb.append(s);
            } else {
                sb.append(' ').append(s);
            }
        }
        return cleanup(sb.toString());
    }

    /**
     * Ardışık ve birbiriyle büyük ölçüde örtüşen satırları (aynı sıra / aynı sütun) gruplayıp
     * grup içini okuma yönüne göre sıralar: yatayda soldan sağa, dikeyde yukarıdan aşağı.
     */
    private static List<TextLine> regroup(List<TextLine> sorted, boolean vertical) {
        List<TextLine> out = new ArrayList<>();
        int i = 0;
        while (i < sorted.size()) {
            List<TextLine> g = new ArrayList<>();
            g.add(sorted.get(i));
            int j = i + 1;
            while (j < sorted.size()) {
                TextLine a = g.get(0), b = sorted.get(j);
                int ov = vertical
                        ? Math.min(a.box.r, b.box.r) - Math.max(a.box.l, b.box.l)
                        : Math.min(a.box.b, b.box.b) - Math.max(a.box.t, b.box.t);
                int minDim = vertical ? Math.min(a.box.w(), b.box.w()) : Math.min(a.box.h(), b.box.h());
                if (ov * 2 >= minDim) {
                    g.add(b);
                    j++;
                } else {
                    break;
                }
            }
            if (vertical) g.sort((a, b) -> Integer.compare(a.box.t, b.box.t));
            else g.sort((a, b) -> Integer.compare(a.box.l, b.box.l));
            out.addAll(g);
            i = j;
        }
        return out;
    }

    /** Boşluk ve noktalama temizliği. */
    public static String cleanup(String s) {
        if (s == null) return "";
        String r = s.replace('\u00A0', ' ')
                .replaceAll("[ \\t\\r\\n]+", " ")
                .replaceAll(" +([,.!?;:…])", "$1")
                .replaceAll("([¿¡]) +", "$1")
                .replace("。。", "。")
                .trim();
        return r;
    }

    /**
     * Tamamı büyük harfli scanlation metnini cümle düzenine çevirir ("I'M GOING HOME!" -> "I'm going home!").
     * Çevirmenler büyük harfli metni kötü çevirir. Türkçe telefonda "I".toLowerCase() = "ı" hatası olmasın diye Locale.ROOT.
     */
    public static String fixCaps(String s, String lang) {
        if (s == null || s.isEmpty()) return s;
        int up = 0, letters = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetter(c) && Character.UnicodeScript.of(c) == Character.UnicodeScript.LATIN) {
                letters++;
                if (Character.isUpperCase(c)) up++;
            }
        }
        if (letters < 3 || up < letters * 0.7) return s;
        String low = s.toLowerCase(Locale.ROOT);
        StringBuilder sb = new StringBuilder(low.length());
        boolean cap = true;
        for (int i = 0; i < low.length(); i++) {
            char c = low.charAt(i);
            if (cap && Character.isLetter(c)) {
                sb.append(Character.toUpperCase(c));
                cap = false;
            } else {
                sb.append(c);
            }
            if (c == '.' || c == '!' || c == '?' || c == '…') cap = true;
            else if (Character.isLetterOrDigit(c)) cap = false;
        }
        String r = sb.toString();
        if (lang == null || lang.startsWith("en")) {
            r = r.replaceAll("(?<![\\p{L}\\p{N}'’])i(?![\\p{L}\\p{N}])", "I");
        }
        return r;
    }

    /** Hiç harf yoksa (yalnız "!?", "..." vb.) çevrilecek bir şey yoktur. */
    public static boolean hasLetters(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            if (Character.isLetter(cp)) return true;
            i += Character.charCount(cp);
        }
        return false;
    }

    /** OCR gürültüsü gibi görünen tek satırlık çöp (ör. tek Latin harf, sembol yığını). */
    public static boolean isNoiseLine(String s, String script) {
        if (s == null) return true;
        String t = s.trim();
        if (t.isEmpty()) return true;
        int letters = 0, symbols = 0;
        for (int i = 0; i < t.length(); ) {
            int cp = t.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isLetterOrDigit(cp)) letters++;
            else if (!Character.isWhitespace(cp) && "!?！？…・.,~〜ー-—「」『』()（）\"'".indexOf(cp) < 0) symbols++;
        }
        if (letters == 0) return symbols > 0 || t.length() > 6;
        if (ScriptDetector.LATIN.equals(script) && letters == 1) {
            String u = t.replaceAll("[^\\p{L}]", "");
            return !(u.equals("I") || u.equals("A") || u.equals("O") || u.equals("a"));
        }
        return symbols > letters * 2;
    }

    private static final Pattern CREDIT = Pattern.compile(
            "(https?://|www\\.|\\.com\\b|\\.net\\b|\\.org\\b|\\.io\\b|discord|patreon|ko-?fi|scanlat|\\bscans?\\b"
                    + "|translat(or|ed by|ion by)|proofread|typeset|redraw|cleaner|raw provider|quality check"
                    + "|read (it )?(at|on)\\b|mangadex|webtoons?\\.|\\btl\\s*:|\\bpr\\s*:|\\bts\\s*:)",
            Pattern.CASE_INSENSITIVE);

    /** Scanlation ekibi / site reklamı / filigran yazısı mı. */
    public static boolean isCredit(String s) {
        return s != null && CREDIT.matcher(s).find();
    }

    // ---------------- Sözlük / isim hafızası ----------------

    /** "kaynak = hedef" satırlarını çözümler. "->" ve "=>" de kabul edilir. # ile başlayan satır yorumdur. */
    public static List<String[]> parseGlossary(String text) {
        List<String[]> out = new ArrayList<>();
        if (text == null) return out;
        for (String raw : text.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] kv = null;
            for (String sep : new String[]{"=>", "->", "="}) {
                int i = line.indexOf(sep);
                if (i > 0) {
                    kv = new String[]{line.substring(0, i).trim(), line.substring(i + sep.length()).trim()};
                    break;
                }
            }
            if (kv != null && !kv[0].isEmpty()) out.add(kv);
        }
        // Uzun terimler önce (ör. "Kim Dokja" "Kim"den önce)
        out.sort((a, b) -> Integer.compare(b[0].length(), a[0].length()));
        return out;
    }

    /** Terimleri tam kelime ve büyük-küçük harf duyarsız değiştirir (CJK'da düz değiştirir). */
    public static String applyGlossary(String s, List<String[]> g) {
        if (s == null || g == null || g.isEmpty()) return s;
        String r = s;
        for (String[] kv : g) {
            String k = kv[0];
            boolean latinKey = ScriptDetector.count(k).latin > 0 && ScriptDetector.count(k).latin * 2 >= k.length();
            if (latinKey) {
                Pattern p = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(k) + "(?![\\p{L}\\p{N}])",
                        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
                r = p.matcher(r).replaceAll(Matcher.quoteReplacement(kv[1]));
            } else {
                r = r.replace(k, kv[1]);
            }
        }
        return r;
    }

    /** Türkçe büyük harf (i -> İ) — çizgi roman tarzı yazı seçeneği için. */
    public static String upperTr(String s) {
        return s == null ? null : s.toUpperCase(new Locale("tr", "TR"));
    }

    /** Çeviri çıktısındaki küçük kusurları düzeltir. */
    public static String polishTurkish(String s) {
        if (s == null) return null;
        String r = cleanup(s);
        r = r.replaceAll("\\.{4,}", "...");
        r = r.replace(" ...", "...");
        return r;
    }
}
