package com.qeder.baloncuk.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Uzun webtoon şeritlerini telefona uygun parçalara böler.
 * Kesim, hedef yüksekliğe yakın en "sakin" satırdan (panel arası boşluk) yapılır;
 * böylece balonlar ve yazılar ortadan bölünmez.
 */
public final class SliceFinder {

    private SliceFinder() { }

    /**
     * @param luma    küçültülmüş gri görüntü (0..255), w*h
     * @param targetH hedef parça yüksekliği (aynı küçük ölçekte)
     * @return kesim satırları (artan, 0 ve h hariç)
     */
    public static int[] cuts(int[] luma, int w, int h, int targetH) {
        if (targetH < 8 || h <= targetH * 1.35) return new int[0];
        double[] busy = new double[h];
        for (int y = 0; y < h; y++) {
            int row = y * w;
            long grad = 0;
            long sum = 0;
            for (int x = 0; x < w; x++) {
                int v = luma[row + x];
                sum += v;
                if (x > 0) grad += Math.abs(v - luma[row + x - 1]);
            }
            int mean = (int) (sum / Math.max(1, w));
            long dev = 0;
            for (int x = 0; x < w; x++) dev += Math.abs(luma[row + x] - mean);
            busy[y] = (grad + dev * 0.5) / Math.max(1, w);
        }
        // Komşu satırları da hesaba kat: tek satırlık boşluk değil, birkaç satırlık şerit ara
        double[] smooth = new double[h];
        for (int y = 0; y < h; y++) {
            double m = 0;
            int c = 0;
            for (int k = -2; k <= 2; k++) {
                int yy = y + k;
                if (yy < 0 || yy >= h) continue;
                m = Math.max(m, busy[yy]);
                c++;
            }
            smooth[y] = c == 0 ? busy[y] : m;
        }
        List<Integer> out = new ArrayList<>();
        int y0 = 0;
        while (h - y0 > targetH * 1.35) {
            int lo = y0 + (int) (targetH * 0.6);
            int hi = Math.min(h - (int) (targetH * 0.3), y0 + (int) (targetH * 1.4));
            if (hi <= lo) break;
            int ideal = y0 + targetH;
            int best = -1;
            double bestScore = Double.MAX_VALUE;
            for (int y = lo; y <= hi; y++) {
                double score = smooth[y] * (1.0 + 0.35 * Math.abs(y - ideal) / (double) targetH)
                        + 0.02 * Math.abs(y - ideal) / (double) targetH;
                if (score < bestScore) {
                    bestScore = score;
                    best = y;
                }
            }
            if (best <= y0) break;
            out.add(best);
            y0 = best;
        }
        int[] r = new int[out.size()];
        for (int i = 0; i < r.length; i++) r[i] = out.get(i);
        return r;
    }
}
