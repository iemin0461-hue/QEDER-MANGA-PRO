package com.qeder.baloncuk.core;

import java.util.ArrayList;
import java.util.List;

/**
 * "Derin tarama": OCR'ın kaçırdığı balonları resimden bulur.
 *
 * Sayfayı küçültüp düz renkli (beyaz veya açık renkli) bölgeleri bölge büyütmeyle ayırır.
 * İçinde çok sayıda küçük, zıt renkli "delik" (harf) olan, derli toplu bir bölge balon adayıdır.
 * OCR'ın zaten okuduğu yazıyı içeren adaylar atlanır. Kalan adaylar büyütülüp tek tek yeniden okunur.
 */
public final class BubbleFinder {

    private BubbleFinder() { }

    public static final class Candidate {
        /** Balonun tamamı (tam ölçek). */
        public IRect region;
        /** İçindeki yazının kapladığı alan (tam ölçek). */
        public IRect text;
        public int holeComps;
        public int meanLuma;
    }

    /**
     * @param known OCR'ın bulduğu satır kutuları (tam ölçek)
     * @param maxOut en fazla kaç aday
     */
    public static List<Candidate> find(int[] px, int w, int h, List<IRect> known, int maxOut) {
        List<Candidate> out = new ArrayList<>();
        if (w < 32 || h < 32) return out;
        int s = Math.max(1, (int) Math.ceil(Math.max(w, h) / 1100.0));
        int sw = w / s, sh = h / s;
        int n = sw * sh;
        int[] l = new int[n];
        for (int y = 0; y < sh; y++) {
            for (int x = 0; x < sw; x++) {
                int sum = 0;
                for (int dy = 0; dy < s; dy++) {
                    int row = (y * s + dy) * w + x * s;
                    for (int dx = 0; dx < s; dx++) sum += BubbleDetector.luma(px[row + dx]);
                }
                l[y * sw + x] = sum / (s * s);
            }
        }
        // Kenar haritası (komşuyla büyük parlaklık farkı) + 1 piksel genişletme = duvar
        byte[] edge = new byte[n];
        for (int y = 0; y < sh; y++) {
            for (int x = 0; x < sw; x++) {
                int i = y * sw + x, v = l[i];
                if (x + 1 < sw && Math.abs(v - l[i + 1]) > 30) { edge[i] = 1; edge[i + 1] = 1; }
                if (y + 1 < sh && Math.abs(v - l[i + sw]) > 30) { edge[i] = 1; edge[i + sw] = 1; }
            }
        }
        byte[] bar = new byte[n];
        for (int y = 0; y < sh; y++) {
            for (int x = 0; x < sw; x++) {
                if (edge[y * sw + x] == 0) continue;
                for (int dy = -1; dy <= 1; dy++) {
                    int yy = y + dy;
                    if (yy < 0 || yy >= sh) continue;
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx;
                        if (xx >= 0 && xx < sw) bar[yy * sw + xx] = 1;
                    }
                }
            }
        }
        // Bilinen yazılar (küçük ölçek)
        List<IRect> knownS = new ArrayList<>();
        if (known != null) for (IRect k : known) knownS.add(new IRect(k.l / s, k.t / s, (k.r + s - 1) / s, (k.b + s - 1) / s));

        int[] lab = new int[n];
        int[] q = new int[n];
        long minArea = Math.max(80, (long) (0.0008 * n));
        long maxArea = (long) (0.2 * n);
        int id = 0;
        List<Candidate> all = new ArrayList<>();
        for (int start = 0; start < n; start++) {
            if (lab[start] != 0 || bar[start] == 1) continue;
            id++;
            int seedL = l[start];
            int qn = 0, head = 0;
            q[qn++] = start;
            lab[start] = id;
            int minX = sw, minY = sh, maxX = -1, maxY = -1;
            long sumL = 0;
            while (head < qn) {
                int p = q[head++];
                int x = p % sw, y = p / sw;
                sumL += l[p];
                if (x < minX) minX = x;
                if (x > maxX) maxX = x;
                if (y < minY) minY = y;
                if (y > maxY) maxY = y;
                if (x > 0) qn = grow(l, bar, lab, q, qn, p - 1, seedL, id);
                if (x < sw - 1) qn = grow(l, bar, lab, q, qn, p + 1, seedL, id);
                if (y > 0) qn = grow(l, bar, lab, q, qn, p - sw, seedL, id);
                if (y < sh - 1) qn = grow(l, bar, lab, q, qn, p + sw, seedL, id);
            }
            long area = qn;
            if (area < minArea || area > maxArea) continue;
            int bw = maxX - minX + 1, bh = maxY - minY + 1;
            if (bw < 12 || bh < 10) continue;
            double asp = bw / (double) bh;
            if (asp < 0.12 || asp > 8) continue;
            int meanL = (int) (sumL / area);
            if (meanL < 150 && meanL > 70) continue; // balonlar açık renkli, anlatım kutuları koyu olur
            int border = (minX == 0 ? 1 : 0) + (minY == 0 ? 1 : 0) + (maxX == sw - 1 ? 1 : 0) + (maxY == sh - 1 ? 1 : 0);
            if (border >= 2) continue;
            Candidate c = holes(l, lab, sw, minX, minY, maxX, maxY, id, area, meanL);
            if (c == null) continue;
            IRect tS = c.text;
            // OCR bu yazıyı zaten okuduysa atla
            long cov = 0;
            for (IRect k : knownS) cov += k.intersect(tS).area();
            if (cov >= tS.area() * 0.45) continue;
            c.region = new IRect(minX * s, minY * s, Math.min(w, (maxX + 1) * s), Math.min(h, (maxY + 1) * s));
            c.text = new IRect(tS.l * s, tS.t * s, Math.min(w, tS.r * s), Math.min(h, tS.b * s));
            c.meanLuma = meanL;
            all.add(c);
        }
        all.sort((a, b) -> Integer.compare(b.holeComps, a.holeComps));
        for (int i = 0; i < all.size() && out.size() < maxOut; i++) out.add(all.get(i));
        return out;
    }

    private static int grow(int[] l, byte[] bar, int[] lab, int[] q, int qn, int np, int seedL, int id) {
        if (lab[np] == 0 && bar[np] == 0 && Math.abs(l[np] - seedL) <= 32) {
            lab[np] = id;
            q[qn++] = np;
        }
        return qn;
    }

    /** Bölgenin içindeki kapalı delikleri (harfleri) inceler; yazı gibi değilse null. */
    private static Candidate holes(int[] l, int[] lab, int sw, int minX, int minY, int maxX, int maxY,
                                   int id, long area, int meanL) {
        int bw = maxX - minX + 1, bh = maxY - minY + 1;
        int m = bw * bh;
        // 0 = bilinmiyor, 1 = bölge, 2 = dış, 3 = delik
        byte[] mk = new byte[m];
        for (int y = 0; y < bh; y++) {
            for (int x = 0; x < bw; x++) {
                if (lab[(minY + y) * sw + minX + x] == id) mk[y * bw + x] = 1;
            }
        }
        int[] q = new int[m];
        int qn = 0;
        for (int x = 0; x < bw; x++) {
            qn = out(mk, q, qn, x);
            qn = out(mk, q, qn, (bh - 1) * bw + x);
        }
        for (int y = 0; y < bh; y++) {
            qn = out(mk, q, qn, y * bw);
            qn = out(mk, q, qn, y * bw + bw - 1);
        }
        int head = 0;
        while (head < qn) {
            int p = q[head++];
            int x = p % bw, y = p / bw;
            if (x > 0) qn = out(mk, q, qn, p - 1);
            if (x < bw - 1) qn = out(mk, q, qn, p + 1);
            if (y > 0) qn = out(mk, q, qn, p - bw);
            if (y < bh - 1) qn = out(mk, q, qn, p + bw);
        }
        long holePx = 0, ink = 0;
        int tMinX = bw, tMinY = bh, tMaxX = -1, tMaxY = -1;
        for (int i = 0; i < m; i++) {
            if (mk[i] != 0) continue;
            mk[i] = 3;
            holePx++;
            int x = i % bw, y = i / bw;
            if (Math.abs(l[(minY + y) * sw + minX + x] - meanL) >= 60) {
                ink++;
                if (x < tMinX) tMinX = x;
                if (x > tMaxX) tMaxX = x;
                if (y < tMinY) tMinY = y;
                if (y > tMaxY) tMaxY = y;
            }
        }
        if (ink < 6 || tMaxX < 0) return null;
        double solid = (area + holePx) / (double) m;
        if (solid < 0.5) return null;
        double inkFrac = ink / (double) (area + holePx);
        if (inkFrac < 0.01 || inkFrac > 0.5) return null;
        // Delik bileşenleri (harf/kelime parçaları)
        int comps = 0;
        for (int i = 0; i < m; i++) {
            if (mk[i] != 3) continue;
            int sz = 0;
            qn = 0;
            head = 0;
            q[qn++] = i;
            mk[i] = 4;
            while (head < qn) {
                int p = q[head++];
                sz++;
                int x = p % bw, y = p / bw;
                if (x > 0 && mk[p - 1] == 3) { mk[p - 1] = 4; q[qn++] = p - 1; }
                if (x < bw - 1 && mk[p + 1] == 3) { mk[p + 1] = 4; q[qn++] = p + 1; }
                if (y > 0 && mk[p - bw] == 3) { mk[p - bw] = 4; q[qn++] = p - bw; }
                if (y < bh - 1 && mk[p + bw] == 3) { mk[p + bw] = 4; q[qn++] = p + bw; }
            }
            if (sz >= 2 && sz < m * 0.25) comps++;
        }
        if (comps < 2) return null;
        // Yazı balonun ortasına yakın olmalı
        double tcx = (tMinX + tMaxX) / 2.0 / bw, tcy = (tMinY + tMaxY) / 2.0 / bh;
        if (tcx < 0.15 || tcx > 0.85 || tcy < 0.15 || tcy > 0.85) return null;
        Candidate c = new Candidate();
        c.text = new IRect(minX + tMinX, minY + tMinY, minX + tMaxX + 1, minY + tMaxY + 1);
        c.holeComps = comps;
        return c;
    }

    private static int out(byte[] mk, int[] q, int qn, int p) {
        if (mk[p] == 0) {
            mk[p] = 2;
            q[qn++] = p;
        }
        return qn;
    }
}
