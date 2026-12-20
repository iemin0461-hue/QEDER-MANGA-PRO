package com.qeder.baloncuk;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Rect;

import com.qeder.baloncuk.core.SliceFinder;

import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Açık bölüm: kaynak + "sanal sayfalar".
 * Uzun webtoon şeritleri panel aralarından dilimlenir, istenirse çift sayfalar ikiye bölünür.
 */
final class Chapter implements Closeable {

    /** OCR ve görüntü için sayfa genişliği üst sınırı (bellek/kalite dengesi). */
    static final int MAX_W = 1600;

    static final class VPage {
        int src;
        Rect rect;      // kaynaktaki bölge, null = tamamı
        int srcW, srcH; // kaynak resim boyutu
        int outW, outH; // çözülmüş bitmap boyutu (sabit: önbellekteki çeviri koordinatları buna göre)
        boolean sliced;

        float aspect() { return outH / (float) Math.max(1, outW); }
    }

    final Sources.Spec spec;
    final Sources.Source source;
    final List<VPage> pages;
    final String key;
    final String title;
    final boolean hasSlices;

    private Chapter(Sources.Spec spec, Sources.Source src, List<VPage> pages) {
        this.spec = spec;
        this.source = src;
        this.pages = pages;
        this.key = spec.key();
        this.title = spec.title == null ? "Bölüm" : spec.title;
        boolean s = false;
        for (VPage p : pages) if (p.sliced) { s = true; break; }
        this.hasSlices = s;
    }

    static Chapter build(Context c, Sources.Spec spec, boolean splitSpreads, boolean rtl, Sources.Progress pr) throws IOException {
        Sources.Source src = Sources.open(c, spec, pr);
        try {
            List<VPage> pages = new ArrayList<>();
            int n = src.count();
            if (n == 0) throw new IOException("Bu kaynakta okunabilir sayfa bulunamadı");
            for (int i = 0; i < n; i++) {
                if (pr != null && (i % 4 == 0 || i == n - 1)) pr.on("Sayfalar hazırlanıyor… " + (i + 1) + " / " + n);
                if (src.pdf()) {
                    int[] sz = src.pdfSize(i);
                    VPage p = new VPage();
                    p.src = i;
                    p.srcW = sz[0];
                    p.srcH = sz[1];
                    p.outW = MAX_W;
                    p.outH = Math.max(1, Math.round(sz[1] * (MAX_W / (float) Math.max(1, sz[0]))));
                    pages.add(p);
                    continue;
                }
                byte[] b = src.read(i);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(b, 0, b.length, o);
                int w = o.outWidth, h = o.outHeight;
                if (w <= 0 || h <= 0) continue; // bozuk/desteklenmeyen resim
                if (h > w * 2.2f) {
                    addSlices(pages, i, b, w, h);
                } else if (splitSpreads && w > h * 1.15f) {
                    Rect left = new Rect(0, 0, w / 2, h), right = new Rect(w / 2, 0, w, h);
                    pages.add(page(i, w, h, rtl ? right : left));
                    pages.add(page(i, w, h, rtl ? left : right));
                } else {
                    pages.add(page(i, w, h, null));
                }
            }
            if (pages.isEmpty()) throw new IOException("Resimler çözülemedi (desteklenmeyen biçim?)");
            return new Chapter(spec, src, pages);
        } catch (IOException | RuntimeException e) {
            src.close();
            throw e;
        }
    }

    private static VPage page(int src, int w, int h, Rect r) {
        VPage p = new VPage();
        p.src = src;
        p.srcW = w;
        p.srcH = h;
        p.rect = r;
        int rw = r == null ? w : r.width(), rh = r == null ? h : r.height();
        p.outW = Math.min(MAX_W, rw);
        p.outH = Math.max(1, Math.round(rh * (p.outW / (float) rw)));
        return p;
    }

    /** Uzun şeridi panel aralarındaki sakin satırlardan keser. */
    private static void addSlices(List<VPage> pages, int src, byte[] b, int w, int h) {
        int sample = 1;
        while (w / (sample * 2) >= 180) sample *= 2;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap small = null;
        try {
            small = BitmapFactory.decodeByteArray(b, 0, b.length, o);
        } catch (OutOfMemoryError ignored) { }
        int[] cuts = new int[0];
        if (small != null) {
            int sw = small.getWidth(), sh = small.getHeight();
            int[] px = new int[sw * sh];
            small.getPixels(px, 0, sw, 0, 0, sw, sh);
            small.recycle();
            for (int k = 0; k < px.length; k++) {
                int c = px[k];
                px[k] = (((c >> 16) & 255) * 77 + ((c >> 8) & 255) * 150 + (c & 255) * 29) >> 8;
            }
            int[] sc = SliceFinder.cuts(px, sw, sh, Math.round(sw * 1.5f));
            cuts = new int[sc.length];
            for (int k = 0; k < sc.length; k++) cuts[k] = Math.round(sc[k] * (h / (float) sh));
        } else {
            // Çözülemedi: eşit parçalara böl
            int step = Math.round(w * 1.5f);
            List<Integer> l = new ArrayList<>();
            for (int y = step; y < h - step / 3; y += step) l.add(y);
            cuts = new int[l.size()];
            for (int k = 0; k < cuts.length; k++) cuts[k] = l.get(k);
        }
        int y0 = 0;
        for (int k = 0; k <= cuts.length; k++) {
            int y1 = k < cuts.length ? cuts[k] : h;
            if (y1 - y0 < 4) continue;
            VPage p = page(src, w, h, new Rect(0, y0, w, y1));
            p.sliced = true;
            pages.add(p);
            y0 = y1;
        }
    }

    int count() { return pages.size(); }

    VPage get(int i) { return pages.get(i); }

    /** Sayfayı çözer (arka plan iş parçacığında). Boyut her zaman outW x outH. */
    @SuppressWarnings("deprecation")
    Bitmap decode(int index) throws IOException {
        VPage p = pages.get(index);
        Bitmap bm;
        if (source.pdf()) {
            bm = source.renderPdf(p.src, p.outW);
        } else {
            byte[] b = source.read(p.src);
            int regionW = p.rect == null ? p.srcW : p.rect.width();
            int sample = 1;
            while (regionW / (sample * 2) >= p.outW) sample *= 2;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            if (p.rect == null) {
                bm = BitmapFactory.decodeByteArray(b, 0, b.length, o);
            } else {
                bm = null;
                try {
                    BitmapRegionDecoder d = BitmapRegionDecoder.newInstance(b, 0, b.length, false);
                    try {
                        bm = d.decodeRegion(p.rect, o);
                    } finally {
                        d.recycle();
                    }
                } catch (Exception e) {
                    bm = null;
                }
                if (bm == null) {
                    Bitmap full = BitmapFactory.decodeByteArray(b, 0, b.length, o);
                    if (full != null) {
                        float s = full.getWidth() / (float) p.srcW;
                        int l = Math.round(p.rect.left * s), t = Math.round(p.rect.top * s);
                        int rw = Math.max(1, Math.min(full.getWidth() - l, Math.round(p.rect.width() * s)));
                        int rh = Math.max(1, Math.min(full.getHeight() - t, Math.round(p.rect.height() * s)));
                        bm = Bitmap.createBitmap(full, l, t, rw, rh);
                        if (bm != full) full.recycle();
                    }
                }
            }
        }
        if (bm == null) throw new IOException("Sayfa " + (index + 1) + " çözülemedi");
        if (bm.getWidth() != p.outW || bm.getHeight() != p.outH) {
            Bitmap s = Bitmap.createScaledBitmap(bm, p.outW, p.outH, true);
            if (s != bm) bm.recycle();
            bm = s;
        }
        if (bm.getConfig() != Bitmap.Config.ARGB_8888) {
            Bitmap c = bm.copy(Bitmap.Config.ARGB_8888, false);
            bm.recycle();
            bm = c;
        }
        return bm;
    }

    @Override
    public void close() {
        source.close();
    }
}
