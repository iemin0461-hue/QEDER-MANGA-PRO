package com.qeder.baloncuk.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Dikey (yukarıdan aşağı, sağdan sola) Çince/Japonca yazıyı yatay satıra dönüştürür.
 *
 * Telefon OCR'ı dikey sütunları iyi okuyamıyor ama yatay CJK satırını çok iyi okuyor. Bu yüzden:
 * 1. Bölgedeki yazı mürekkebinden sütunlar bulunur (dikey izdüşüm),
 * 2. her sütun karakter hücrelerine bölünür (yatay izdüşüm + kare hücre varsayımı),
 * 3. hücreler okuma sırasıyla (sağ sütundan başlayarak) yan yana dizilip yeni bir resim yapılır.
 * Bu resim OCR'a verilir; karakterler dik kaldığı için doğru okunur.
 */
public final class VerticalText {

    private VerticalText() { }

    public static final class Column {
        /** Sütunun sayfadaki kutusu. */
        public IRect box;
        /** Analiz edilen bölge ve oradaki (kenar temizlenmiş) yazı mürekkebi maskesi. */
        IRect area;
        byte[] ink;
        /** Karakter hücreleri (sayfa koordinatı), yukarıdan aşağı. */
        public final List<IRect> cells = new ArrayList<>();
    }

    public static final class Strip {
        public int[] px;
        public int w, h;
    }

    /**
     * Bölgedeki yazı dikey mi; dikeyse sütunları sağdan sola sırayla döndürür, değilse null.
     *
     * @param bgL bölgenin zemin parlaklığı (beyaz balonda ~255)
     */
    public static List<Column> columns(int[] px, int w, int h, IRect area0, int bgL) {
        IRect a = area0.clamp(w, h);
        int aw = a.w(), ah = a.h();
        if (aw < 8 || ah < 16) return null;
        int n = aw * ah;
        byte[] ink = new byte[n];
        for (int y = 0; y < ah; y++) {
            int src = (a.t + y) * w + a.l;
            for (int x = 0; x < aw; x++) {
                if (Math.abs(BubbleDetector.luma(px[src + x]) - bgL) > 70) ink[y * aw + x] = 1;
            }
        }
        // Bölge kenarına değen mürekkep balon çizgisi ya da çizimdir: at
        int[] q = new int[n];
        int qn = 0;
        for (int x = 0; x < aw; x++) {
            qn = drop(ink, q, qn, x);
            qn = drop(ink, q, qn, (ah - 1) * aw + x);
        }
        for (int y = 0; y < ah; y++) {
            qn = drop(ink, q, qn, y * aw);
            qn = drop(ink, q, qn, y * aw + aw - 1);
        }
        int head = 0;
        while (head < qn) {
            int p = q[head++];
            int x = p % aw, y = p / aw;
            if (x > 0) qn = drop(ink, q, qn, p - 1);
            if (x < aw - 1) qn = drop(ink, q, qn, p + 1);
            if (y > 0) qn = drop(ink, q, qn, p - aw);
            if (y < ah - 1) qn = drop(ink, q, qn, p + aw);
        }
        // Dikey izdüşüm -> sütun bantları
        int[] col = new int[aw];
        int totalInk = 0;
        for (int y = 0; y < ah; y++) {
            for (int x = 0; x < aw; x++) {
                if (ink[y * aw + x] == 1) {
                    col[x]++;
                    totalInk++;
                }
            }
        }
        if (totalInk < 30) return null;
        List<int[]> bands = new ArrayList<>();
        int s = -1;
        for (int x = 0; x <= aw; x++) {
            boolean on = x < aw && col[x] > 0;
            if (on && s < 0) s = x;
            if (!on && s >= 0) {
                bands.add(new int[]{s, x});
                s = -1;
            }
        }
        if (bands.isEmpty()) return null;
        // Karakter içi dikey boşlukları birleştir (川, 什 gibi sol/sağ parçalı karakterler)
        int[] widths = new int[bands.size()];
        for (int i = 0; i < bands.size(); i++) widths[i] = bands.get(i)[1] - bands.get(i)[0];
        int maxW = Arrays.stream(widths).max().orElse(4);
        int mergeGap = Math.max(2, (int) (maxW * 0.35));
        List<int[]> merged = new ArrayList<>();
        for (int[] b : bands) {
            if (!merged.isEmpty()) {
                int[] last = merged.get(merged.size() - 1);
                int gap = b[0] - last[1];
                int combined = b[1] - last[0];
                if (gap < mergeGap && combined <= maxW * 1.35) {
                    last[1] = b[1];
                    continue;
                }
            }
            merged.add(new int[]{b[0], b[1]});
        }
        // Bant başına dikey kapsam ve mürekkep
        List<int[]> good = new ArrayList<>(); // l, r, t, b
        for (int[] b : merged) {
            int top = -1, bot = -1, cnt = 0;
            for (int y = 0; y < ah; y++) {
                boolean any = false;
                for (int x = b[0]; x < b[1]; x++) {
                    if (ink[y * aw + x] == 1) {
                        any = true;
                        cnt++;
                    }
                }
                if (any) {
                    if (top < 0) top = y;
                    bot = y + 1;
                }
            }
            if (top < 0 || cnt < 12 || b[1] - b[0] < 4) continue;
            good.add(new int[]{b[0], b[1], top, bot});
        }
        if (good.isEmpty()) return null;
        int[] ws = new int[good.size()], hs = new int[good.size()];
        for (int i = 0; i < good.size(); i++) {
            ws[i] = good.get(i)[1] - good.get(i)[0];
            hs[i] = good.get(i)[3] - good.get(i)[2];
        }
        Arrays.sort(ws);
        Arrays.sort(hs);
        int medW = ws[ws.length / 2], medH = hs[hs.length / 2];
        boolean vertical = medH >= 1.8 * medW;
        if (!vertical) return null;
        // Sağdan sola
        good.sort((p1, p2) -> Integer.compare(p2[0], p1[0]));
        List<Column> out = new ArrayList<>();
        for (int[] g : good) {
            int bw = g[1] - g[0];
            // Çok dar bant (furigana, gürültü) atla
            if (bw < medW * 0.45) continue;
            Column c = new Column();
            c.area = a;
            c.ink = ink;
            c.box = new IRect(a.l + g[0], a.t + g[2], a.l + g[1], a.t + g[3]);
            // Yatay izdüşüm -> satır parçaları
            List<int[]> segs = new ArrayList<>();
            int st = -1;
            for (int y = g[2]; y <= g[3]; y++) {
                boolean any = false;
                if (y < g[3]) {
                    for (int x = g[0]; x < g[1]; x++) {
                        if (ink[y * aw + x] == 1) {
                            any = true;
                            break;
                        }
                    }
                }
                if (any && st < 0) st = y;
                if (!any && st >= 0) {
                    segs.add(new int[]{st, y});
                    st = -1;
                }
            }
            // Parçaları kare hücrelere topla
            List<int[]> cells = new ArrayList<>();
            int[] cur = null;
            for (int[] sg : segs) {
                if (cur == null) {
                    cur = new int[]{sg[0], sg[1]};
                } else if (sg[1] - cur[0] <= bw * 1.2) {
                    cur[1] = sg[1];
                } else {
                    cells.add(cur);
                    cur = new int[]{sg[0], sg[1]};
                }
            }
            if (cur != null) cells.add(cur);
            for (int[] cl : cells) {
                int ch = cl[1] - cl[0];
                int k = ch > bw * 1.5 ? Math.max(1, Math.round(ch / (float) bw)) : 1;
                for (int i = 0; i < k; i++) {
                    int t0 = cl[0] + ch * i / k, t1 = cl[0] + ch * (i + 1) / k;
                    c.cells.add(new IRect(a.l + g[0], a.t + t0, a.l + g[1], a.t + t1));
                }
            }
            if (!c.cells.isEmpty()) out.add(c);
        }
        return out.isEmpty() ? null : out;
    }

    /**
     * Sütunlar gerçekten yazı mı: karakter hücreleri kareye yakın, benzer genişlikte ve makul mürekkep
     * yoğunluğunda olmalı. Yüz, saç, çizim gibi bölgeler burada elenir (OCR'a hiç gitmez). 0..1 arası.
     */
    public static double textScore(List<Column> cols) {
        if (cols == null || cols.isEmpty()) return 0;
        int good = 0, total = 0;
        List<Integer> widths = new ArrayList<>();
        for (Column c : cols) widths.add(c.box.w());
        widths.sort(Integer::compare);
        int medW = widths.get(widths.size() / 2);
        for (Column c : cols) {
            int aw = c.area.w();
            for (IRect r : c.cells) {
                total++;
                double asp = r.h() / (double) Math.max(1, r.w());
                int inkPx = 0;
                for (int y = r.t; y < r.b; y++) {
                    for (int x = r.l; x < r.r; x++) {
                        if (c.ink[(y - c.area.t) * aw + (x - c.area.l)] == 1) inkPx++;
                    }
                }
                double dens = inkPx / (double) Math.max(1, r.area());
                boolean widthOk = c.box.w() >= medW * 0.6 && c.box.w() <= medW * 1.6;
                if (asp >= 0.55 && asp <= 1.55 && dens >= 0.07 && dens <= 0.75 && widthOk) good++; // yatay kısa satırlar (asp~0.4) dikey sayılmasın
            }
        }
        if (total < 2) return 0;
        return good / (double) total;
    }

    private static int drop(byte[] ink, int[] q, int qn, int p) {
        if (ink[p] == 1) {
            ink[p] = 0;
            q[qn++] = p;
        }
        return qn;
    }

    /**
     * Hücreleri yan yana dizerek yatay satır resmi üretir: beyaz zemin üstüne yalnız yazı mürekkebi
     * (gri tonuyla) çizilir; hücreye taşan çizim/doku parçaları atılır, böylece OCR temiz satır görür.
     */
    public static Strip strip(int[] px, int w, List<Column> cols, int bgUnused) {
        // Her hücrenin yalnız mürekkep kısmını sıkı kırp; boş hücreleri at (dikey "…" boşluk üretmesin)
        List<int[]> boxes = new ArrayList<>(); // l,t,r,b (sayfa) + hücre indeksi için kolon/hücre
        List<byte[]> masks = new ArrayList<>();
        List<IRect> cellsOf = new ArrayList<>();
        int maxH = 1, maxColW = 1;
        for (Column c : cols) maxColW = Math.max(maxColW, c.box.w());
        for (Column c : cols) {
            for (IRect r : c.cells) {
                byte[] keep = cellInk(c, r);
                int l = r.w(), t = r.h(), rr = -1, bb = -1;
                for (int y = 0; y < r.h(); y++) {
                    for (int x = 0; x < r.w(); x++) {
                        if (keep[y * r.w() + x] == 0) continue;
                        if (x < l) l = x;
                        if (x > rr) rr = x;
                        if (y < t) t = y;
                        if (y > bb) bb = y;
                    }
                }
                if (rr < 0) continue; // boş hücre
                int iw = rr + 1 - l, ih = bb + 1 - t;
                boolean small = iw < r.w() * 0.55 && ih < r.h() * 0.55;
                // Normal karakter: eşit genişlikli kutu (basılı CJK gibi); yalnız noktalama sıkı kırpılır
                boxes.add(new int[]{l, t, rr + 1, bb + 1});
                masks.add(keep);
                cellsOf.add(r);
                maxH = Math.max(maxH, r.h());
            }
        }
        int gap = Math.max(2, maxColW / 8), margin = Math.max(8, maxH * 2 / 3), marginX = Math.max(14, maxH * 6 / 5);
        int totalW = 0;
        for (int[] b : boxes) totalW += b[2] - b[0];
        Strip s = new Strip();
        s.w = marginX * 2 + totalW + gap * Math.max(0, boxes.size() - 1);
        s.h = maxH + margin * 2;
        s.px = new int[s.w * s.h];
        Arrays.fill(s.px, 0xFFFFFFFF);
        int x0 = marginX;
        for (int i = 0; i < boxes.size(); i++) {
            int[] b = boxes.get(i);
            byte[] keep = masks.get(i);
            IRect r = cellsOf.get(i);
            int bw = b[2] - b[0], bh = b[3] - b[1];
            // Dikey konum: hücre içindeki yerini koru (noktalama satırın altında/ortasında kalsın)
            int y0 = margin + (maxH - r.h()) / 2;
            for (int y = b[1]; y < b[3]; y++) {
                for (int x = b[0]; x < b[2]; x++) {
                    if (keep[y * r.w() + x] == 0) continue;
                    int v = BubbleDetector.luma(px[(r.t + y) * w + r.l + x]);
                    int lum = v > 127 ? 255 - v : v; // koyu zeminde açık yazıyı da koyuya çevir
                    lum = Math.min(110, lum);
                    s.px[(y0 + y) * s.w + x0 + (x - b[0])] = 0xFF000000 | (lum << 16) | (lum << 8) | lum;
                }
            }
            x0 += bw + gap;
        }
        return s;
    }

    /** Yatay dizilince dikey üç nokta "︙" iki nokta üst üste gibi okunur: düzelt. */
    public static String fixPunctuation(String t) {
        if (t == null) return null;
        return t.replaceAll("[：:︙；;]+", "…").replaceAll("…{2,}", "……").replace('\u3000', ' ').trim();
    }

    /**
     * Hücredeki mürekkebin, hücre biraz genişletilince kenara taşmayan kısmı (karakterin kendisi).
     * Komşu hücrenin karakterleri ve arka plan dokusu genişletilmiş kenara değdiği için elenir.
     */
    private static byte[] cellInk(Column c, IRect r) {
        IRect a = c.area;
        int aw = a.w();
        int pad = Math.max(2, r.w() / 8);
        IRect e = r.expand(pad, pad).intersect(a);
        int ew = e.w(), eh = e.h();
        byte[] m = new byte[ew * eh];
        for (int y = 0; y < eh; y++) {
            for (int x = 0; x < ew; x++) {
                if (c.ink[(e.t - a.t + y) * aw + (e.l - a.l + x)] == 1) m[y * ew + x] = 1;
            }
        }
        // Genişletilmiş kutunun kenarına değen bileşenleri at
        int[] q = new int[ew * eh];
        int qn = 0;
        boolean[] touchTop = new boolean[1];
        for (int x = 0; x < ew; x++) {
            if (e.t < r.t - 0) qn = drop(m, q, qn, x);
            if (e.b > r.b) qn = drop(m, q, qn, (eh - 1) * ew + x);
        }
        for (int y = 0; y < eh; y++) {
            if (e.l < r.l) qn = drop(m, q, qn, y * ew);
            if (e.r > r.r) qn = drop(m, q, qn, y * ew + ew - 1);
        }
        int head = 0;
        while (head < qn) {
            int p = q[head++];
            int x = p % ew, y = p / ew;
            if (x > 0) qn = drop(m, q, qn, p - 1);
            if (x < ew - 1) qn = drop(m, q, qn, p + 1);
            if (y > 0) qn = drop(m, q, qn, p - ew);
            if (y < eh - 1) qn = drop(m, q, qn, p + ew);
        }
        byte[] out = new byte[r.w() * r.h()];
        for (int y = 0; y < r.h(); y++) {
            for (int x = 0; x < r.w(); x++) {
                int ex = r.l - e.l + x, ey = r.t - e.t + y;
                if (m[ey * ew + ex] == 1) out[y * r.w() + x] = 1;
            }
        }
        return out;
    }
}
