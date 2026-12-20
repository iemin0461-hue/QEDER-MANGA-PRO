package com.qeder.baloncuk.core;

/** OCR'ın bulduğu tek satır (veya dikey Japonca'da tek sütun). Koordinatlar sayfa bitmap'ine göre. */
public final class TextLine {
    public final IRect box;
    public String text;
    /** ML Kit'in aynı paragraf saydığı satırlar aynı block numarasını taşır. */
    public final int block;
    /** Dikey yazı (Japonca/Çince sütun). Yalnızca CJK alfabelerinde işaretlenir. */
    public boolean vertical;
    /** Zemin parlaklığı biliniyorsa (ör. beyaz hâreli yazı) tahmin yerine bu kullanılır; -1 = bilinmiyor. */
    public int bgHint = -1;

    public TextLine(IRect box, String text, int block) {
        this.box = box;
        this.text = text == null ? "" : text;
        this.block = block;
    }

    /** Harf yüksekliği tahmini: yatayda satır yüksekliği, dikeyde sütun genişliği. */
    public int size() {
        return Math.max(1, vertical ? box.w() : box.h());
    }

    /** CJK sütunu gibi görünüyor mu (uzun ve dar kutu, en az 2 karakter). */
    public static boolean looksVertical(IRect box, String text) {
        if (text == null) return false;
        int n = text.codePointCount(0, text.length());
        return n >= 2 && box.h() > box.w() * 1.5;
    }
}
