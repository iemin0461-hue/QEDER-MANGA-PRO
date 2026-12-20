package com.canlialtyazi.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * OCR satırlarını filtreleyip okuma sırasına koyar (saf Java, birim testi yapılabilir).
 *  - Harf içermeyen / sayı ağırlıklı satırlar atılır ("9.6K", "0:05 / 1:37")
 *  - En büyük satırın yarı yüksekliğinden küçük satırlar atılır ("Series", "Episode 1")
 *  - Satır kovası + soldan sağa sıralama (geçişli karşılaştırma: TimSort hatası vermez)
 */
public final class LineJoiner {

    public static final class Item {
        final String text;
        final int left, top, bottom;
        int row;

        public Item(String text, int left, int top, int bottom) {
            this.text = text;
            this.left = left;
            this.top = top;
            this.bottom = bottom;
        }

        int height() { return bottom - top; }
        int centerY() { return (top + bottom) / 2; }
    }

    private LineJoiner() { }

    public static String join(List<Item> items) {
        List<Item> lines = new ArrayList<>();
        int maxH = 0;
        for (Item it : items) {
            if (it == null || it.text == null || it.height() <= 0) continue;
            if (!TextUtil.looksLikeText(it.text)) continue;
            lines.add(it);
            maxH = Math.max(maxH, it.height());
        }
        if (lines.isEmpty()) return "";
        int rowH = Math.max(1, (int) (maxH * 0.8f));
        List<Item> kept = new ArrayList<>();
        for (Item it : lines) {
            if (it.height() * 2 >= maxH) {
                it.row = it.centerY() / rowH;
                kept.add(it);
            }
        }
        Collections.sort(kept, (a, b) -> a.row != b.row ? Integer.compare(a.row, b.row)
                : Integer.compare(a.left, b.left));
        StringBuilder sb = new StringBuilder();
        for (Item it : kept) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(it.text);
        }
        return sb.toString();
    }
}
