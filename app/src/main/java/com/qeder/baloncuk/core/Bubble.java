package com.qeder.baloncuk.core;

import java.util.ArrayList;
import java.util.List;

/** Algılanan bir konuşma balonu (veya balonsuz yazı bloğu) ve çevirisi. */
public final class Bubble {
    public final List<TextLine> lines = new ArrayList<>();
    /** Satırların birleşimi. */
    public IRect textBox;
    /** Kapalı balonda balonun iç alanı, açık yazıda yazının biraz genişletilmişi. */
    public IRect region;
    /** Çevirinin yazılacağı alan. */
    public IRect layout;
    /** Kenarı kapalı bir balon bulundu mu (taşma yok). */
    public boolean closed;
    public int bg = 0xFFFFFFFF;
    public int fg = 0xFF000000;
    public int bgLuma = 255;
    /** Ortanca harf boyu (piksel). */
    public float lineSize = 20f;
    public boolean vertical;
    /** Algılamada kullanılan aşındırma yarıçapı (silmede aynı bölgeyi yeniden bulmak için). */
    public int fillR = 3;

    public String original = "";
    public String translated;
    public String lang;

    /** Scanlation/filigran yazısı: çevrilmez. */
    public boolean credit;
    /** Ses efekti sözlüğünden çevrildi. */
    public boolean sfx;
    /** Kullanıcı gizledi veya çevrilecek harf yok: orijinal kalır. */
    public boolean skip;
    /** Elle seçilen bölgeden geldi. */
    public boolean manual;
    /** Kullanıcı çeviriyi elle düzeltti. */
    public boolean edited;

    /** Çevirisi sayfaya basılacak mı. */
    public boolean drawable() {
        return !skip && !credit && translated != null && !translated.trim().isEmpty();
    }

    public boolean isDarkBg() {
        return bgLuma < 110;
    }
}
