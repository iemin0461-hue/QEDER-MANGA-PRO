package com.qeder.baloncuk.core;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Ses efekti sözlüğü. Makine çevirmenleri "ドキドキ" veya "두근두근" gibi yansımaları ya çevirmez ya saçmalar.
 * Kısa ve sözlükte olan efektler buradan Türkçeleştirilir.
 */
public final class Sfx {

    private Sfx() { }

    private static final Map<String, String> JA = new HashMap<>();
    private static final Map<String, String> KO = new HashMap<>();
    private static final Map<String, String> EN = new HashMap<>();

    private static void ja(String v, String... keys) { for (String k : keys) JA.put(k, v); }

    private static void ko(String v, String... keys) { for (String k : keys) KO.put(k, v); }

    private static void en(String v, String... keys) { for (String k : keys) EN.put(k, v); }

    static {
        // Japonca (katakanaya çevrilerek aranır)
        ja("güm güm", "ドキドキ", "ドクドク");
        ja("güm!", "ドキ", "ドクン", "ドキン");
        ja("gümbürtü...", "ゴゴゴ", "ゴゴゴゴ", "ドドド", "ドドドド");
        ja("GÜM!", "ドン", "ドーン", "ズドン", "ドスン");
        ja("BAM!", "バン", "バーン");
        ja("KABUM!", "ドカン", "ドカーン", "ドッカーン", "チュドーン");
        ja("KÜT!", "バキ", "ボカ", "ゴン", "ガン", "ボコ");
        ja("KIRT!", "ボキ", "ポキ");
        ja("PAT!", "ドサ", "バタ", "バタン", "ドタ");
        ja("ŞANGIR!", "ガシャン", "ガシャーン", "パリン", "パリーン");
        ja("TAK!", "ガタ", "ガタン", "カタ", "コン");
        ja("takır takır", "ガタガタ", "カタカタ");
        ja("klik", "カチ", "カチャ", "カチッ");
        ja("tak tak", "トントン", "コンコン", "ドンドン");
        ja("tık tık", "コツコツ", "カツカツ");
        ja("VINN!", "ブン", "ブオン", "ヒュン", "ビュン");
        ja("VŞŞT!", "シュ", "シュッ", "サッ", "スッ");
        ja("(sessizlik)", "シーン");
        ja("(gülümser)", "ニコ", "ニコニコ", "ニッコリ", "ニコリ");
        ja("(sırıtır)", "ニヤ", "ニヤリ", "ニヤニヤ", "ニッ");
        ja("(şok!)", "ガーン", "ガーーン");
        ja("(dik dik bakar)", "ジー", "ジーー", "ジト", "ジロ", "ジロジロ");
        ja("(ters bakış)", "ギロ", "ギロリ", "キッ");
        ja("(ürperti)", "ゾク", "ゾクゾク", "ゾクッ");
        ja("(heyecan)", "ワクワク");
        ja("(sinir)", "イライラ", "ムカ", "ムカムカ", "ピキ");
        ja("(çiğner)", "モグモグ", "モグ");
        ja("(yutkunur)", "ゴクリ", "ゴク", "ゴクン");
        ja("(alkış)", "パチパチ");
        ja("(nefes nefese)", "ハァハァ", "ハアハア", "ゼェゼェ");
        ja("(iç çeker)", "ハァ", "ハア", "フゥ", "フー");
        ja("(fısıltılar)", "ザワザワ", "ザワ", "ヒソヒソ");
        ja("(eğilir)", "ペコリ", "ペコ");
        ja("hı hı hı", "フフ", "フフフ", "ウフフ");
        ja("(kıkırdar)", "クスクス", "クス", "クスッ");
        ja("Hahaha!", "ハハハ", "アハハ", "ワハハ", "ハハ");
        ja("Ding dong", "ピンポン", "ピンポーン");
        ja("(irkilir)", "ビク", "ビクッ", "ビクン");
        ja("(sıkıca sarılır)", "ギュ", "ギュッ", "ギュー");
        ja("(öpücük)", "チュ", "チュッ", "チュー");
        ja("(gözyaşı)", "ポロ", "ポロポロ", "グス", "グスン");
        ja("(ışıl ışıl)", "キラキラ", "キラ", "キラッ");
        ja("(yumuşacık)", "フワフワ", "フワ", "モフモフ");
        ja("(gürleme)", "ゴロゴロ");
        ja("(şimşek)", "ピカ", "ピカッ");
        ja("HAM!", "ガブ", "ガブッ", "パク", "パクッ");
        ja("(kızarır)", "カァ", "カァァ", "カー");
        ja("(titrer)", "ブルブル", "プルプル", "ガクガク");
        ja("(koşar)", "タタタ", "ダダダ", "タッタッ");
        ja("(sendeler)", "フラ", "フラフラ", "ヨロ", "ヨロヨロ");
        ja("Zzz", "グー", "スヤスヤ", "クー");

        // Korece
        ko("GÜM!", "쾅", "꽝", "쿵", "쿠궁", "콰앙");
        ko("güm güm", "두근두근", "쿵쾅쿵쾅");
        ko("güm!", "두근", "쿵쾅");
        ko("TAK!", "덜컥", "탁", "딱", "툭");
        ko("tık tık", "똑똑");
        ko("VINN!", "휙", "휘익", "쉭");
        ko("VŞŞT!", "슉", "슈욱", "샥");
        ko("KÜT!", "퍽", "빡", "퍼억", "콱");
        ko("ŞAP!", "짝", "철썩", "찰싹");
        ko("şak şak", "짝짝", "짝짝짝");
        ko("Hık!", "헉", "허억", "힉");
        ko("Hmm", "흠", "흐음");
        ko("(hıçkırır)", "흑", "흐흑", "흑흑");
        ko("(burnunu çeker)", "훌쩍");
        ko("(başını sallar)", "끄덕", "끄덕끄덕");
        ko("(ışıltı)", "반짝", "반짝반짝");
        ko("(süzülür)", "스윽", "슥");
        ko("(burun kıvırıp güler)", "피식");
        ko("(sırıtır)", "히죽", "씨익", "씩");
        ko("(irkilir)", "움찔", "흠칫", "화들짝");
        ko("ŞANGIR!", "와장창", "쨍그랑", "쨍");
        ko("(titrer)", "부들부들", "덜덜");
        ko("(kızarır)", "화끈", "화악");
        ko("DÜ-DÜM!", "두둥");
        ko("PAT!", "털썩", "풀썩");
        ko("(yutkunur)", "꿀꺽", "꼴깍");
        ko("hap hup", "냠냠", "우물우물");
        ko("Haha!", "하하", "하하하", "아하하");
        ko("Hı hı", "흐흐", "후후", "흐흐흐");
        ko("(kıkırdar)", "킥킥", "킥");
        ko("Zzz", "쿨쿨", "드르렁", "새근새근");
        ko("(iç çeker)", "하아", "후우", "휴");

        // İngilizce (çevirmen genelde olduğu gibi bırakır)
        en("BUM!", "BOOM", "KABOOM", "BOOOM");
        en("BAM!", "BAM", "BANG", "POW");
        en("PAT!", "THUD", "THUMP", "PLOP");
        en("ÇAT!", "SLAM", "WHAM", "SMACK", "SLAP");
        en("ŞANGIR!", "CRASH", "SMASH", "SHATTER");
        en("(iç çeker)", "SIGH");
        en("(nefesi kesilir)", "GASP");
        en("(yutkunur)", "GULP");
        en("güm güm", "BADUMP", "BADUM", "THUMPTHUMP", "DOKIDOKI");
        en("(burnunu çeker)", "SNIFF", "SNIFFLE");
        en("(hıçkırır)", "SOB", "HIC");
        en("(kıkırdar)", "GIGGLE", "GIGGLES", "SNICKER");
        en("(sırıtır)", "SMIRK", "GRIN");
        en("(ters bakış)", "GLARE");
        en("(dik dik bakar)", "STARE");
        en("(başını sallar)", "NOD");
        en("(kızarır)", "BLUSH");
        en("(seğirir)", "TWITCH");
        en("(şok!)", "SHOCK");
        en("(yakalar)", "GRAB", "GRIP");
        en("(sarılır)", "HUG", "SQUEEZE");
        en("tak tak", "KNOCK", "KNOCKKNOCK");
        en("zırr", "RING", "RIIING", "BRRING");
        en("klik", "CLICK", "CLACK");
        en("VUŞŞ!", "WHOOSH", "SWISH", "SWOOSH", "FWOOSH");
        en("GÜM GÜM", "STOMP");
        en("tık", "TAP");
        en("tıp", "DRIP");
        en("(öpücük)", "CHU", "SMOOCH", "KISS");
        en("Hmm", "HMM", "HMMM", "HM");
    }

    /** Hiragana -> katakana, noktalama/boşluk ve sondaki küçük tsu atılır. */
    static String normJa(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u3041' && c <= '\u3096') c = (char) (c + 0x60);
            if (c == '〜' || c == '~' || c == '～') c = 'ー';
            if (Character.isLetter(c) || c == 'ー') sb.append(c);
        }
        while (sb.length() > 1 && (sb.charAt(sb.length() - 1) == 'ッ' || sb.charAt(sb.length() - 1) == 'ー')) {
            String withBar = sb.toString();
            if (JA.containsKey(withBar)) break;
            sb.deleteCharAt(sb.length() - 1);
        }
        return sb.toString();
    }

    static String normKo(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetter(c)) sb.append(c);
        }
        return sb.toString();
    }

    static String normEn(String s) {
        String u = s.toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "");
        // BOOOOOM -> BOOM (2'den uzun tekrarları 2'ye indir)
        return u.replaceAll("(.)\\1{2,}", "$1$1");
    }

    /**
     * Balon metni sözlükteki bir ses efektiyse Türkçesini döndürür, değilse null.
     * @param script ScriptDetector alfabe kodu
     */
    public static String lookup(String text, String script) {
        if (text == null) return null;
        String t = text.trim();
        if (t.isEmpty()) return null;
        if (ScriptDetector.JA.equals(script)) {
            String k = normJa(t);
            if (k.isEmpty() || k.length() > 8) return null;
            return withRepeat(JA, k);
        }
        if (ScriptDetector.KO.equals(script)) {
            String k = normKo(t);
            if (k.isEmpty() || k.length() > 6) return null;
            return withRepeat(KO, k);
        }
        if (ScriptDetector.LATIN.equals(script)) {
            if (t.trim().contains(" ") && !t.matches("(?i)^[\\s*\\-!.]*(knock\\s*knock|thump\\s*thump)[\\s*!.]*$")) return null;
            String k = normEn(t);
            if (k.length() < 2 || k.length() > 12) return null;
            String v = EN.get(k);
            if (v == null && k.length() >= 3) v = EN.get(k.replaceAll("(.)\\1", "$1"));
            return v;
        }
        return null;
    }

    /** "ドキドキドキドキ" gibi tekrarları da yakalar. */
    private static String withRepeat(Map<String, String> m, String k) {
        String v = m.get(k);
        if (v != null) return v;
        for (int unit = 1; unit <= k.length() / 2; unit++) {
            if (k.length() % unit != 0) continue;
            String u = k.substring(0, unit);
            boolean rep = true;
            for (int i = unit; i < k.length(); i += unit) {
                if (!k.startsWith(u, i)) { rep = false; break; }
            }
            if (!rep) continue;
            String uu = u + u;
            if (m.containsKey(uu)) return m.get(uu);
            String uv = m.get(u);
            if (uv != null) return uv.startsWith("(") ? uv : uv + " " + uv;
        }
        return null;
    }
}
