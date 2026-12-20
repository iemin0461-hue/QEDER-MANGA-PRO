package com.canlialtyazi.app;

import java.util.ArrayList;
import java.util.List;

/**
 * Ekrandan okunan altyazı parçalarını birleştirir (saf Java, birim testi yapılabilir).
 *
 * Bu tarz kısa animasyon dizilerinde cümleler parça parça gelir:
 *   "HE PACKED THE CAR TO THE ROOF" -> "AND THAT'S HOW I ENDED UP" -> ...
 * Her parçayı ayrı çevirmek kopuk Türkçe verir. Cümle modunda parçalar
 * cümle bitene kadar (. ! ?) biriktirilir ve her seferinde birikmiş cümlenin tamamı
 * yeniden çevrilir. Çeviri cihazda yapıldığı için bu ucuzdur.
 */
public final class SubtitleAssembler {

    private final List<String> parts = new ArrayList<>();
    private String lastFragment = "";
    private long lastTextTime = 0;
    private boolean sentenceMode;
    private long clearAfterMs;
    private final double sameThreshold;
    private final int maxWords;

    public SubtitleAssembler(boolean sentenceMode, long clearAfterMs) {
        this(sentenceMode, clearAfterMs, 0.80, 40);
    }

    public SubtitleAssembler(boolean sentenceMode, long clearAfterMs, double sameThreshold, int maxWords) {
        this.sentenceMode = sentenceMode;
        this.clearAfterMs = clearAfterMs;
        this.sameThreshold = sameThreshold;
        this.maxWords = maxWords;
    }

    public void setSentenceMode(boolean on) { this.sentenceMode = on; }

    public void setClearAfterMs(long ms) { this.clearAfterMs = ms; }

    public boolean hasText() { return !parts.isEmpty(); }

    /**
     * Yeni okunan parçayı verir.
     * @return null  -> değişiklik yok (ekranda aynı şey kalsın)
     *         ""    -> altyazı kayboldu, balonu boşalt
     *         metin -> çevrilecek/gösterilecek güncel metin
     */
    public String feed(String fragment, long now) {
        if (fragment == null || !TextUtil.looksLikeText(fragment)) {
            if (!parts.isEmpty() && now - lastTextTime >= clearAfterMs) {
                reset();
                return "";
            }
            return null;
        }
        lastTextTime = now;

        String nf = TextUtil.normalizeForCompare(fragment);
        String nl = TextUtil.normalizeForCompare(lastFragment);

        if (!lastFragment.isEmpty()) {
            // Aynı altyazı hâlâ ekranda (OCR titremesi dahil)
            if (TextUtil.similarity(fragment, lastFragment) >= sameThreshold) {
                if (nf.length() > nl.length() + 2 && !parts.isEmpty()) {
                    // OCR bu sefer daha fazlasını okudu: son parçayı güncelle
                    replaceLast(fragment);
                    return current();
                }
                return null;
            }
            // Kelime kelime açılan altyazı: yeni parça eskisinin devamı
            if (!nl.isEmpty() && nf.startsWith(nl) && !parts.isEmpty()) {
                replaceLast(fragment);
                return current();
            }
            // Kısmi okuma (eskisinin başı): yok say
            if (!nf.isEmpty() && nl.startsWith(nf)) {
                return null;
            }
        }

        if (!sentenceMode) {
            parts.clear();
        } else if (!parts.isEmpty()) {
            String prev = parts.get(parts.size() - 1);
            int words = TextUtil.wordCount(current()) + TextUtil.wordCount(fragment);
            if (TextUtil.endsSentence(prev) || words > maxWords) {
                parts.clear();
            }
        }
        parts.add(fragment);
        lastFragment = fragment;
        return current();
    }

    private void replaceLast(String fragment) {
        parts.set(parts.size() - 1, fragment);
        lastFragment = fragment;
    }

    public String current() {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(p);
        }
        return sb.toString();
    }

    public void reset() {
        parts.clear();
        lastFragment = "";
    }
}
