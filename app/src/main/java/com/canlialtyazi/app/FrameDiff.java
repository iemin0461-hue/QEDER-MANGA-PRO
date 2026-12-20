package com.canlialtyazi.app;

/**
 * Tarama bölgesinin değişip değişmediğini ucuza anlar (saf Java).
 * Bölge değişmediyse OCR çalıştırılmaz: pil ve işlemci tasarrufu.
 *
 * RGBA baytları küçük bir ızgaraya (gridW x gridH) indirgenir, her hücrenin
 * ortalama parlaklığı önceki kareyle karşılaştırılır.
 */
public final class FrameDiff {

    private final int gridW;
    private final int gridH;
    private int[] prev;

    public FrameDiff(int gridW, int gridH) {
        this.gridW = gridW;
        this.gridH = gridH;
    }

    public void reset() { prev = null; }

    /** rgba: satır başına width*4 bayt, sıkışık (padding yok). */
    public int[] signature(byte[] rgba, int width, int height) {
        int[] sum = new int[gridW * gridH];
        int[] cnt = new int[gridW * gridH];
        for (int y = 0; y < height; y += 2) {
            int gy = Math.min(gridH - 1, y * gridH / height);
            int row = y * width * 4;
            for (int x = 0; x < width; x += 2) {
                int gx = Math.min(gridW - 1, x * gridW / width);
                int i = row + x * 4;
                int r = rgba[i] & 0xFF, g = rgba[i + 1] & 0xFF, b = rgba[i + 2] & 0xFF;
                int lum = (r * 3 + g * 6 + b) / 10;
                int cell = gy * gridW + gx;
                sum[cell] += lum;
                cnt[cell]++;
            }
        }
        for (int i = 0; i < sum.length; i++) sum[i] = cnt[i] == 0 ? 0 : sum[i] / cnt[i];
        return sum;
    }

    /** İmzanın ortalama parlaklığı (0-255). ~0 ise yakalanan görüntü simsiyahtır. */
    public static int meanLuminance(int[] sig) {
        if (sig == null || sig.length == 0) return 0;
        long t = 0;
        for (int v : sig) t += v;
        return (int) (t / sig.length);
    }

    /** Bölge tamamen siyah mı? (DRM korumalı video ya da güvenli pencere engeli belirtisi) */
    public static boolean isBlack(int[] sig) {
        if (sig == null || sig.length == 0) return false;
        int max = 0;
        for (int v : sig) max = Math.max(max, v);
        return max <= 6;
    }

    /**
     * @param threshold hücre başına parlaklık farkı eşiği (0-255). 12 iyi bir başlangıç.
     * @return bölge anlamlı derecede değiştiyse true. İlk karede her zaman true.
     */
    public boolean changed(int[] sig, int threshold) {
        if (prev == null || prev.length != sig.length) {
            prev = sig;
            return true;
        }
        int total = 0, maxCell = 0;
        for (int i = 0; i < sig.length; i++) {
            int d = Math.abs(sig[i] - prev[i]);
            total += d;
            if (d > maxCell) maxCell = d;
        }
        boolean ch = maxCell >= threshold * 3 || total >= threshold * sig.length / 4;
        if (ch) prev = sig;
        return ch;
    }
}
