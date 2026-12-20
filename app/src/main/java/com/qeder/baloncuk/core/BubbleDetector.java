package com.qeder.baloncuk.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * OCR satırlarından konuşma balonlarını çıkarır ve orijinal yazıyı siler.
 *
 * Yöntem (saf Java, Android'siz, birim testli):
 * 1. Her satırın etrafındaki halkadan zemin rengini bulur (beyaz balon, gri balon, siyah anlatım kutusu…).
 * 2. Satırın çevresindeki zemin renkli piksellerden sınırlı bir taşma doldurma (flood fill) yapar.
 *    Doldurma "aşındırılmış" maske üzerinde yürür: koyu piksellere r pikselden yakın olan her yer duvar sayılır.
 *    Böylece balon kenarındaki küçük kopukluklar kapanır ve ekran tonu (beyaz üstü nokta deseni) geçilmez.
 *    Doldurma sınıra ulaşmazsa kenarı kapalı bir balon bulunmuştur; balon iç alanı = doldurulan bölge.
 *    Sınıra taşarsa yazı balonsuzdur (sayfa boşluğu, çizim üstü yazı): "açık" yazı olarak işlenir.
 * 3. Aynı balonu dolduran satırlar tek balonda, açık satırlar yakınlıkla gruplanır.
 * 4. Silme: balon içi + içindeki "delikler" (harf çizgileri) zemin rengiyle boyanır; balon kenarı korunur.
 */
public final class BubbleDetector {

    /** Zemine benzerlik toleransı (parlaklık farkı). */
    public static final int TOL = 48;

    private BubbleDetector() { }

    public static int luma(int c) {
        return (((c >> 16) & 255) * 77 + ((c >> 8) & 255) * 150 + (c & 255) * 29) >> 8;
    }

    /** Büyüyebilen int kuyruğu (BFS hem kuyruk hem ziyaret listesi olarak kullanır). */
    static final class IntQueue {
        int[] a = new int[1 << 15];
        int n;

        void clear() { n = 0; }

        void add(int v) {
            if (n == a.length) a = Arrays.copyOf(a, n * 2);
            a[n++] = v;
        }
    }

    static final class LineInfo {
        TextLine line;
        int bgLuma = 255;
        int bg = 0xFFFFFFFF;
        int fg = 0xFF000000;
        int fill; // >0 kapalı balon kimliği, 0 açık
        int r = 3;
        byte[] mask; // tüm sayfa aşındırılmış maskesi (açık yazı yerleşimi için)
    }

    static final class FillStats {
        IRect box;
        long area;
        boolean touchLimit;
        boolean touchLeak;
        int seeds;
    }

    /** Aşındırma yarıçapı: harf boyunun ~%12'si, 2..5 piksel. */
    static int radiusFor(int size) {
        return Math.max(2, Math.min(5, Math.round(size * 0.12f)));
    }

    /**
     * @param px  ARGB pikseller (değiştirilmez)
     * @param rtl okuma sırası sağdan sola mı (balonların sırası için)
     */
    public static List<Bubble> detect(int[] px, int w, int h, List<TextLine> input, boolean rtl) {
        List<TextLine> lines = new ArrayList<>();
        for (TextLine tl : input) {
            if (tl == null || tl.box == null) continue;
            IRect c = tl.box.clamp(w, h);
            if (c.w() < 3 || c.h() < 3) continue;
            if (!c.equals(tl.box)) {
                TextLine k = new TextLine(c, tl.text, tl.block);
                k.vertical = tl.vertical;
                k.bgHint = tl.bgHint;
                tl = k;
            }
            lines.add(tl);
        }
        List<Bubble> out = new ArrayList<>();
        int n = lines.size();
        if (n == 0) return out;

        int[] labels = new int[w * h];
        IntQueue q = new IntQueue();
        LineInfo[] info = new LineInfo[n];
        Map<Integer, IRect> fillBoxes = new HashMap<>();

        for (int i = 0; i < n; i++) {
            LineInfo li = new LineInfo();
            li.line = lines.get(i);
            estimateColors(px, w, h, li);
            info[i] = li;
        }

        // Büyük satırlar önce: balonun ana gövdesini onlar daha güvenilir doldurur
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> Long.compare(lines.get(b).box.area(), lines.get(a).box.area()));

        int nextId = 1;
        Map<Integer, byte[]> masks = new HashMap<>();
        for (int oi = 0; oi < n; oi++) {
            LineInfo li = info[order[oi]];
            IRect box = li.line.box;
            int size = li.line.size();
            int r = radiusFor(size);
            li.r = r;
            IRect sb = box.expand(r + 1, r + 1).clamp(w, h);
            int found = 0;
            boolean openHit = false;
            scan:
            for (int y = sb.t; y < sb.b; y++) {
                int row = y * w;
                for (int x = sb.l; x < sb.r; x++) {
                    int p = row + x;
                    int lb = labels[p];
                    if (lb == 0 || Math.abs(luma(px[p]) - li.bgLuma) > TOL) continue;
                    if (lb > 0) { found = lb; break scan; }
                    openHit = true;
                }
            }
            if (found > 0) { li.fill = found; continue; }
            if (openHit) { li.fill = 0; continue; }

            byte[] ok = pageMask(masks, px, w, h, li.bgLuma, r);
            li.mask = ok;
            int id = nextId++;
            // Arama alanı önce yazı boyuna göre; balon bol boşluklu olabilir, sınıra çarparsa büyüt.
            // OCR kutusu balon kenarına taşarsa genişletilmiş tohumlar dışarı düşer: ikinci denemede yalnız kutunun içi.
            IRect[] seedBoxes = {sb, box.inset(1, 1)};
            int ex0 = Math.max(size * 8, (int) (1.2 * Math.max(box.w(), box.h())));
            FillStats fs = null;
            boolean leaked = true;
            seedLoop:
            for (int si = 0; si < seedBoxes.length; si++) {
                int ex = ex0;
                for (int attempt = 0; attempt < 3; attempt++) {
                    IRect lim = box.expand(ex, ex).clamp(w, h);
                    fs = fillMask(ok, w, h, labels, q, seedBoxes[si], lim, id);
                    if (fs.seeds < 4) break;
                    int edgeSides = (fs.box.l == 0 ? 1 : 0) + (fs.box.t == 0 ? 1 : 0)
                            + (fs.box.r == w ? 1 : 0) + (fs.box.b == h ? 1 : 0);
                    IRect grown = fs.box.expand(r, r).clamp(w, h);
                    boolean hardLeak = fs.touchLeak || edgeSides >= 2 || fs.area > (long) w * h * 6 / 10
                            || !grown.contains(box, Math.max(2, size / 3));
                    leaked = hardLeak || fs.touchLimit;
                    if (!leaked) {
                        fillBoxes.put(id, grown);
                        break seedLoop;
                    }
                    boolean whole = lim.l == 0 && lim.t == 0 && lim.r == w && lim.b == h;
                    if (hardLeak || whole) break;
                    // Sınıra çarptı: etiketleri geri al, alanı büyütüp tekrar dene
                    for (int k = 0; k < q.n; k++) labels[q.a[k]] = 0;
                    ex = (int) (ex * 2.5);
                }
                if (si + 1 < seedBoxes.length) {
                    for (int k = 0; k < q.n; k++) labels[q.a[k]] = 0;
                    q.clear();
                }
            }
            if (fs == null || fs.seeds < 4) {
                for (int k = 0; k < q.n; k++) labels[q.a[k]] = 0;
                li.fill = 0;
            } else if (leaked) {
                for (int k = 0; k < q.n; k++) labels[q.a[k]] = -id;
                li.fill = 0;
            } else {
                li.fill = id;
            }
        }

        // Gruplama
        UnionFind uf = new UnionFind(n);
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                LineInfo a = info[i], b = info[j];
                if (a.fill > 0 || b.fill > 0) {
                    if (a.fill == b.fill) uf.union(i, j);
                } else if (near(a.line, b.line, 0.9)
                        || (a.line.block == b.line.block && a.line.block >= 0 && near(a.line, b.line, 2.2))) {
                    uf.union(i, j);
                }
            }
        }

        Map<Integer, List<Integer>> groups = new HashMap<>();
        for (int i = 0; i < n; i++) {
            groups.computeIfAbsent(uf.find(i), k -> new ArrayList<>()).add(i);
        }

        for (List<Integer> g : groups.values()) {
            int fill = info[g.get(0)].fill;
            List<List<Integer>> clusters;
            if (fill > 0 && g.size() > 1) {
                // Birbirine değen iki balon tek doldurma olur: uzak satır kümelerini ayır
                UnionFind cu = new UnionFind(g.size());
                for (int i = 0; i < g.size(); i++) {
                    for (int j = i + 1; j < g.size(); j++) {
                        TextLine a = info[g.get(i)].line, b = info[g.get(j)].line;
                        if (near(a, b, 1.6) || (a.block == b.block && a.block >= 0 && near(a, b, 3.0))) {
                            cu.union(i, j);
                        }
                    }
                }
                Map<Integer, List<Integer>> cm = new HashMap<>();
                for (int i = 0; i < g.size(); i++) {
                    cm.computeIfAbsent(cu.find(i), k -> new ArrayList<>()).add(g.get(i));
                }
                clusters = new ArrayList<>(cm.values());
            } else {
                clusters = Collections.singletonList(g);
            }
            boolean split = clusters.size() > 1;
            for (List<Integer> c : clusters) {
                out.add(build(info, c, fill > 0 ? fillBoxes.get(fill) : null, split, w, h, masks, px));
            }
        }

        final int band = Math.max(1, h / 8);
        out.sort((a, b) -> {
            int ka = a.textBox.cy() / band, kb = b.textBox.cy() / band;
            if (ka != kb) return Integer.compare(ka, kb);
            return rtl ? Integer.compare(b.textBox.cx(), a.textBox.cx())
                    : Integer.compare(a.textBox.cx(), b.textBox.cx());
        });
        return out;
    }

    private static Bubble build(LineInfo[] info, List<Integer> idx, IRect fillBox, boolean split, int w, int h,
                                Map<Integer, byte[]> masks, int[] px) {
        Bubble b = new Bubble();
        IRect tb = null;
        int[] sizes = new int[idx.size()];
        int[] lumas = new int[idx.size()];
        int vert = 0;
        for (int k = 0; k < idx.size(); k++) {
            LineInfo li = info[idx.get(k)];
            b.lines.add(li.line);
            tb = tb == null ? new IRect(li.line.box) : tb.union(li.line.box);
            sizes[k] = li.line.size();
            lumas[k] = li.bgLuma;
            if (li.line.vertical) vert++;
        }
        Arrays.sort(sizes);
        b.lineSize = sizes[sizes.length / 2];
        b.vertical = vert * 2 > idx.size();
        int medL = median(lumas);
        // Ortanca zemine en yakın satırın renklerini al
        LineInfo best = info[idx.get(0)];
        for (int i : idx) {
            if (Math.abs(info[i].bgLuma - medL) < Math.abs(best.bgLuma - medL)) best = info[i];
        }
        b.bgLuma = best.bgLuma;
        b.bg = best.bg;
        b.fg = best.fg;
        b.fillR = best.r;
        b.textBox = tb;
        b.closed = fillBox != null;
        int s = Math.max(4, (int) b.lineSize);

        if (b.closed) {
            b.region = new IRect(fillBox);
            IRect rg = b.region;
            IRect safe = rg.inset((int) (rg.w() * 0.05), (int) (rg.h() * 0.05));
            IRect lay;
            if (!split) {
                IRect inner = rg.inset((int) (rg.w() * 0.15), (int) (rg.h() * 0.15));
                IRect grow = tb.expand((int) (tb.w() * 0.6) + s, (int) (tb.h() * 0.5) + s);
                IRect cand = inner.intersect(grow);
                lay = cand.isEmpty() ? new IRect(tb) : tb.union(cand);
            } else {
                lay = tb.expand((int) (tb.w() * 0.25) + s, (int) (tb.h() * 0.2) + s / 2);
            }
            lay = lay.intersect(safe);
            b.layout = lay.isEmpty() ? new IRect(tb) : lay;
        } else {
            b.region = tb.expand((int) (s * 0.3), (int) (s * 0.3)).clamp(w, h);
            IRect base = tb.expand((int) (tb.w() * 0.12) + s * 2 / 5, (int) (tb.h() * 0.10) + s * 3 / 10).clamp(w, h);
            // Yazının etrafı düz zeminse (ör. beyaz arka plandaki kenarsız balon) Türkçe metne yer aç
            byte[] m = pageMask(masks, px, w, h, b.bgLuma, b.fillR);
            IRect grown = growFree(m, w, h, base, tb, s);
            b.layout = grown;
            b.region = b.region.union(grown);
        }
        return b;
    }

    /**
     * Açık yazının yerleşim alanını, kenar şeritleri zemin rengindeyken (aşındırılmış maskede) dışa doğru büyütür.
     * Büyüme yazı boyutunun ~%45'i ve satır boyunun birkaç katıyla sınırlı.
     */
    static IRect growFree(byte[] ok, int w, int h, IRect base, IRect tb, int s) {
        IRect g = new IRect(base);
        int step = Math.max(2, s / 3);
        int maxX = (int) (tb.w() * 0.45) + s * 2, maxY = (int) (tb.h() * 0.6) + s * 2;
        boolean[] stop = new boolean[4];
        for (int it = 0; it < 40; it++) {
            boolean any = false;
            if (!stop[0] && base.l - (g.l - step) <= maxX && g.l - step >= 0 && freeStrip(ok, w, g.l - step, g.t, g.l, g.b)) { g.l -= step; any = true; } else stop[0] = true;
            if (!stop[1] && (g.r + step) - base.r <= maxX && g.r + step <= w && freeStrip(ok, w, g.r, g.t, g.r + step, g.b)) { g.r += step; any = true; } else stop[1] = true;
            if (!stop[2] && base.t - (g.t - step) <= maxY && g.t - step >= 0 && freeStrip(ok, w, g.l, g.t - step, g.r, g.t)) { g.t -= step; any = true; } else stop[2] = true;
            if (!stop[3] && (g.b + step) - base.b <= maxY && g.b + step <= h && freeStrip(ok, w, g.l, g.b, g.r, g.b + step)) { g.b += step; any = true; } else stop[3] = true;
            if (!any) break;
        }
        return g;
    }

    private static boolean freeStrip(byte[] ok, int w, int l, int t, int r, int b) {
        int tot = 0, good = 0;
        for (int y = t; y < b; y++) {
            int row = y * w;
            for (int x = l; x < r; x++) {
                tot++;
                if (ok[row + x] == 1) good++;
            }
        }
        return tot > 0 && good >= tot * 0.97;
    }

    /** Sayfanın tamamı için, zemin parlaklığı kovası başına bir kez hesaplanan aşındırılmış maske. */
    static byte[] pageMask(Map<Integer, byte[]> cache, int[] px, int w, int h, int bgL, int r) {
        int bucket = Math.max(0, Math.min(31, bgL >> 3));
        int key = bucket * 16 + r;
        byte[] m = cache.get(key);
        if (m == null) {
            if (cache.size() >= 6) cache.clear(); // bellek sınırı
            m = okMask(px, w, new IRect(0, 0, w, h), bucket * 8 + 4, r);
            cache.put(key, m);
        }
        return m;
    }

    /**
     * Kapalı balonun içinde, OCR satırlarının dışında kalan "mürekkep" (yazı rengindeki piksel) oranı.
     * Yüksekse OCR balondaki bazı kelimeleri kaçırmıştır; balon büyütülüp yeniden okunmalı.
     */
    public static double uncoveredInk(int[] px, int w, int h, Bubble b) {
        if (!b.closed || b.region == null) return 0;
        IRect in = b.region.clamp(w, h);
        int pad = Math.max(2, (int) (b.lineSize * 0.25));
        double cx = (in.l + in.r) / 2.0, cy = (in.t + in.b) / 2.0;
        double rx = Math.max(1, in.w() / 2.0 * 0.8), ry = Math.max(1, in.h() / 2.0 * 0.8);
        long ink = 0, outside = 0;
        for (int y = in.t; y < in.b; y++) {
            double ny = (y - cy) / ry;
            for (int x = in.l; x < in.r; x++) {
                double nx = (x - cx) / rx;
                if (nx * nx + ny * ny > 1.0) continue; // yalnız balonun iç elipsi (kenar ve dış köşeler sayılmaz)
                if (Math.abs(luma(px[y * w + x]) - b.bgLuma) <= TOL * 3 / 2) continue;
                ink++;
                boolean cov = false;
                for (TextLine t : b.lines) {
                    IRect bx = t.box;
                    if (x >= bx.l - pad && x < bx.r + pad && y >= bx.t - pad && y < bx.b + pad) { cov = true; break; }
                }
                if (!cov) outside++;
            }
        }
        return ink < 20 ? 0 : outside / (double) ink;
    }

    private static int median(int[] v) {
        int[] c = v.clone();
        Arrays.sort(c);
        return c[c.length / 2];
    }

    /** İki satır aynı yazı bloğuna ait olacak kadar yakın mı. k: harf boyu cinsinden izin verilen boşluk. */
    static boolean near(TextLine a, TextLine b, double k) {
        int sa = a.size(), sb = b.size();
        double avg = (sa + sb) / 2.0;
        if (Math.max(sa, sb) > 1.8 * Math.min(sa, sb)) return false;
        boolean vert = a.vertical && b.vertical;
        if (!vert) {
            int gap = Math.max(a.box.t, b.box.t) - Math.min(a.box.b, b.box.b);
            if (gap > k * avg) return false;
            int ov = Math.min(a.box.r, b.box.r) - Math.max(a.box.l, b.box.l);
            if (gap <= 0) return -ov <= avg * 1.2; // aynı sıradaki parçalar
            int minW = Math.min(a.box.w(), b.box.w());
            return ov >= 0.2 * minW || Math.abs(a.box.cx() - b.box.cx()) <= 0.5 * Math.max(a.box.w(), b.box.w());
        } else {
            int gap = Math.max(a.box.l, b.box.l) - Math.min(a.box.r, b.box.r);
            if (gap > k * avg) return false;
            int ov = Math.min(a.box.b, b.box.b) - Math.max(a.box.t, b.box.t);
            if (gap <= 0) return -ov <= avg * 1.2;
            int minH = Math.min(a.box.h(), b.box.h());
            return ov >= 0.2 * minH;
        }
    }

    /** Satır çevresindeki halkadan zemin, satır içindeki zıt piksellerden yazı rengini bulur. */
    static void estimateColors(int[] px, int w, int h, LineInfo li) {
        IRect box = li.line.box;
        int size = li.line.size();
        int pad = Math.max(2, size / 4);
        IRect ring = box.expand(pad, pad).clamp(w, h);
        int[] hist = new int[256];
        int cnt = 0;
        for (int x = ring.l; x < ring.r; x++) {
            hist[luma(px[ring.t * w + x])]++;
            hist[luma(px[(ring.b - 1) * w + x])]++;
            cnt += 2;
        }
        for (int y = ring.t + 1; y < ring.b - 1; y++) {
            hist[luma(px[y * w + ring.l])]++;
            hist[luma(px[y * w + ring.r - 1])]++;
            cnt += 2;
        }
        int bgL = 255;
        int acc = 0;
        for (int v = 0; v < 256; v++) {
            acc += hist[v];
            if (acc * 2 >= cnt) { bgL = v; break; }
        }
        if (li.line.bgHint >= 0) bgL = li.line.bgHint; // hâreli yazı: halka dokuya denk gelir, ipucu doğrudur
        long rs = 0, gs = 0, bs = 0;
        int nc = 0;
        for (int x = ring.l; x < ring.r; x++) {
            for (int yy : new int[]{ring.t, ring.b - 1}) {
                int c = px[yy * w + x];
                if (Math.abs(luma(c) - bgL) <= 16) {
                    rs += (c >> 16) & 255; gs += (c >> 8) & 255; bs += c & 255; nc++;
                }
            }
        }
        for (int y = ring.t + 1; y < ring.b - 1; y++) {
            for (int xx : new int[]{ring.l, ring.r - 1}) {
                int c = px[y * w + xx];
                if (Math.abs(luma(c) - bgL) <= 16) {
                    rs += (c >> 16) & 255; gs += (c >> 8) & 255; bs += c & 255; nc++;
                }
            }
        }
        int bg = nc == 0 || li.line.bgHint >= 0 ? (0xFF000000 | (bgL << 16) | (bgL << 8) | bgL)
                : (0xFF000000 | ((int) (rs / nc) << 16) | ((int) (gs / nc) << 8) | (int) (bs / nc));

        // Yazı rengi: zeminden en uzak %25'lik dilimin ortalaması
        int[] fh = new int[256];
        int fc = 0;
        for (int y = box.t; y < box.b; y++) {
            for (int x = box.l; x < box.r; x++) {
                int d = Math.abs(luma(px[y * w + x]) - bgL);
                if (d > TOL * 3 / 2) { fh[d]++; fc++; }
            }
        }
        int fg;
        if (fc < 6) {
            fg = bgL < 128 ? 0xFFFFFFFF : 0xFF000000;
        } else {
            int need = Math.max(1, fc / 4), got = 0, thr = 255;
            for (int d = 255; d >= 0; d--) {
                got += fh[d];
                if (got >= need) { thr = d; break; }
            }
            long fr = 0, fgg = 0, fb = 0;
            int m = 0;
            for (int y = box.t; y < box.b; y++) {
                for (int x = box.l; x < box.r; x++) {
                    int c = px[y * w + x];
                    if (Math.abs(luma(c) - bgL) >= thr) {
                        fr += (c >> 16) & 255; fgg += (c >> 8) & 255; fb += c & 255; m++;
                    }
                }
            }
            fg = m == 0 ? 0xFF000000
                    : (0xFF000000 | ((int) (fr / m) << 16) | ((int) (fgg / m) << 8) | (int) (fb / m));
            if (Math.abs(luma(fg) - bgL) < 90) fg = bgL < 128 ? 0xFFFFFFFF : 0xFF000000;
        }
        li.bgLuma = bgL;
        li.bg = bg;
        li.fg = fg;
    }

    /**
     * lim içindeki "aşındırılmış" doldurulabilir maske: zemine benzeyen VE r yarıçapında (kare) hiç
     * zemine benzemeyen piksel olmayan yerler 1. Kayan pencere sayımlarıyla O(alan).
     */
    static byte[] okMask(int[] px, int w, IRect lim, int bgL, int r) {
        int lw = lim.w(), lh = lim.h();
        byte[] bar = new byte[lw * lh];
        for (int y = 0; y < lh; y++) {
            int src = (lim.t + y) * w + lim.l, dst = y * lw;
            for (int x = 0; x < lw; x++) {
                if (Math.abs(luma(px[src + x]) - bgL) > TOL) bar[dst + x] = 1;
            }
        }
        // Yatay genişletme
        byte[] hb = new byte[lw * lh];
        int[] pre = new int[Math.max(lw, lh) + 1];
        for (int y = 0; y < lh; y++) {
            int o = y * lw;
            pre[0] = 0;
            for (int x = 0; x < lw; x++) pre[x + 1] = pre[x] + bar[o + x];
            for (int x = 0; x < lw; x++) {
                int a = Math.max(0, x - r), b = Math.min(lw, x + r + 1);
                if (pre[b] - pre[a] > 0) hb[o + x] = 1;
            }
        }
        // Dikey genişletme -> ok = genişletilmiş engelin tersi
        byte[] ok = bar; // yeniden kullan
        for (int x = 0; x < lw; x++) {
            pre[0] = 0;
            for (int y = 0; y < lh; y++) pre[y + 1] = pre[y] + hb[y * lw + x];
            for (int y = 0; y < lh; y++) {
                int a = Math.max(0, y - r), b = Math.min(lh, y + r + 1);
                ok[y * lw + x] = (byte) (pre[b] - pre[a] > 0 ? 0 : 1);
            }
        }
        return ok;
    }

    /** Tüm sayfa maskesiyle (indeks = piksel) lim içinde doldurma. */
    static FillStats fillMask(byte[] ok, int w, int h, int[] labels, IntQueue q, IRect seedBox, IRect lim, int id) {
        q.clear();
        IRect sb = seedBox.intersect(lim);
        for (int y = sb.t; y < sb.b; y++) {
            for (int x = sb.l; x < sb.r; x++) {
                int p = y * w + x;
                if (labels[p] == 0 && ok[p] == 1) {
                    labels[p] = id;
                    q.add(p);
                }
            }
        }
        FillStats fs = new FillStats();
        fs.seeds = q.n;
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = -1, maxY = -1;
        int hTop = lim.t > 0 ? lim.t : -1, hBot = lim.b < h ? lim.b - 1 : -1;
        int hLeft = lim.l > 0 ? lim.l : -1, hRight = lim.r < w ? lim.r - 1 : -1;
        int head = 0;
        while (head < q.n) {
            int p = q.a[head++];
            int x = p % w, y = p / w;
            if (x < minX) minX = x;
            if (x > maxX) maxX = x;
            if (y < minY) minY = y;
            if (y > maxY) maxY = y;
            if (x == hLeft || x == hRight || y == hTop || y == hBot) fs.touchLimit = true;
            if (x > lim.l) visit(ok, labels, q, p - 1, p - 1, id, fs);
            if (x < lim.r - 1) visit(ok, labels, q, p + 1, p + 1, id, fs);
            if (y > lim.t) visit(ok, labels, q, p - w, p - w, id, fs);
            if (y < lim.b - 1) visit(ok, labels, q, p + w, p + w, id, fs);
        }
        fs.area = q.n;
        fs.box = maxX < 0 ? new IRect(seedBox) : new IRect(minX, minY, maxX + 1, maxY + 1);
        return fs;
    }

    /** seedBox içindeki ok piksellerinden başlayıp lim içinde 4-komşu doldurma. Ziyaret edilenler q'da kalır. */
    static FillStats fill(byte[] ok, int w, int h, int[] labels, IntQueue q, IRect seedBox, IRect lim, int id) {
        q.clear();
        int lw = lim.w();
        IRect sb = seedBox.intersect(lim);
        for (int y = sb.t; y < sb.b; y++) {
            for (int x = sb.l; x < sb.r; x++) {
                int p = y * w + x;
                if (labels[p] == 0 && ok[(y - lim.t) * lw + (x - lim.l)] == 1) {
                    labels[p] = id;
                    q.add(p);
                }
            }
        }
        FillStats fs = new FillStats();
        fs.seeds = q.n;
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = -1, maxY = -1;
        int hTop = lim.t > 0 ? lim.t : -1, hBot = lim.b < h ? lim.b - 1 : -1;
        int hLeft = lim.l > 0 ? lim.l : -1, hRight = lim.r < w ? lim.r - 1 : -1;
        int head = 0;
        while (head < q.n) {
            int p = q.a[head++];
            int x = p % w, y = p / w;
            if (x < minX) minX = x;
            if (x > maxX) maxX = x;
            if (y < minY) minY = y;
            if (y > maxY) maxY = y;
            if (x == hLeft || x == hRight || y == hTop || y == hBot) fs.touchLimit = true;
            int m = (y - lim.t) * lw + (x - lim.l);
            if (x > lim.l) visit(ok, labels, q, p - 1, m - 1, id, fs);
            if (x < lim.r - 1) visit(ok, labels, q, p + 1, m + 1, id, fs);
            if (y > lim.t) visit(ok, labels, q, p - w, m - lw, id, fs);
            if (y < lim.b - 1) visit(ok, labels, q, p + w, m + lw, id, fs);
        }
        fs.area = q.n;
        fs.box = maxX < 0 ? new IRect(seedBox) : new IRect(minX, minY, maxX + 1, maxY + 1);
        return fs;
    }

    private static void visit(byte[] ok, int[] labels, IntQueue q, int np, int nm, int id, FillStats fs) {
        int lb = labels[np];
        if (lb == 0) {
            if (ok[nm] == 1) {
                labels[np] = id;
                q.add(np);
            }
        } else if (lb < 0) {
            fs.touchLeak = true;
        }
    }

    /**
     * Çevirisi basılacak balonların orijinal yazısını siler (px yerinde değişir).
     * Kapalı balonda: satır kutuları + balon içindeki kapalı "delikler" (harf parçaları) + zemine benzeyen
     * pikseller zemin rengine boyanır; balon kenarı (dışarıyla bağlantılı koyu çizgi) korunur.
     * Açık yazıda: yazı kutusu zemin rengiyle doldurulur.
     */
    public static void eraseAll(int[] px, int w, int h, List<Bubble> bubbles) {
        int[] labels = null;
        IntQueue q = new IntQueue();
        int id = 0;
        for (Bubble b : bubbles) {
            if (!b.drawable() || b.textBox == null) continue;
            id++;
            int s = Math.max(4, (int) b.lineSize);
            int pad = Math.max(2, (int) (s * 0.22));
            IRect e = b.textBox.expand(pad, pad).clamp(w, h);
            boolean closedOk = b.closed && b.region != null;
            if (closedOk) {
                if (labels == null) labels = new int[w * h];
                int r = Math.max(1, b.fillR);
                IRect lim = b.region.expand(r + 4, r + 4).clamp(w, h);
                IRect ee = e.intersect(lim);
                byte[] ok = okMask(px, w, lim, b.bgLuma, r);
                int lw = lim.w();
                // 1) Balon içini yeniden doldur
                q.clear();
                for (TextLine tl : b.lines) {
                    IRect sb = tl.box.expand(r + 1, r + 1).intersect(lim);
                    for (int y = sb.t; y < sb.b; y++) {
                        for (int x = sb.l; x < sb.r; x++) {
                            int p = y * w + x;
                            if (labels[p] != id && ok[(y - lim.t) * lw + (x - lim.l)] == 1) {
                                labels[p] = id;
                                q.add(p);
                            }
                        }
                    }
                }
                boolean leak = q.n == 0;
                int head = 0;
                while (head < q.n) {
                    int p = q.a[head++];
                    int x = p % w, y = p / w;
                    if ((x == lim.l && lim.l > 0) || (x == lim.r - 1 && lim.r < w)
                            || (y == lim.t && lim.t > 0) || (y == lim.b - 1 && lim.b < h)) leak = true;
                    int m = (y - lim.t) * lw + (x - lim.l);
                    if (x > lim.l) inner(ok, labels, q, p - 1, m - 1, id);
                    if (x < lim.r - 1) inner(ok, labels, q, p + 1, m + 1, id);
                    if (y > lim.t) inner(ok, labels, q, p - w, m - lw, id);
                    if (y < lim.b - 1) inner(ok, labels, q, p + w, m + lw, id);
                }
                if (!leak && !ee.isEmpty()) {
                    // 2) Dış bölge: lim kenarından balon içine girmeden ulaşılabilen pikseller (kenar çizgisi dahil)
                    int oid = -id;
                    q.clear();
                    for (int x = lim.l; x < lim.r; x++) {
                        outside(labels, q, lim.t * w + x, id, oid);
                        outside(labels, q, (lim.b - 1) * w + x, id, oid);
                    }
                    for (int y = lim.t; y < lim.b; y++) {
                        outside(labels, q, y * w + lim.l, id, oid);
                        outside(labels, q, y * w + lim.r - 1, id, oid);
                    }
                    head = 0;
                    while (head < q.n) {
                        int p = q.a[head++];
                        int x = p % w, y = p / w;
                        if (x > lim.l) outside(labels, q, p - 1, id, oid);
                        if (x < lim.r - 1) outside(labels, q, p + 1, id, oid);
                        if (y > lim.t) outside(labels, q, p - w, id, oid);
                        if (y < lim.b - 1) outside(labels, q, p + w, id, oid);
                    }
                    // 3) Boya: iç + delikler + satır kutuları + zemine benzeyenler
                    for (int y = ee.t; y < ee.b; y++) {
                        for (int x = ee.l; x < ee.r; x++) {
                            int p = y * w + x;
                            if (labels[p] != oid || inLines(b.lines, x, y)
                                    || Math.abs(luma(px[p]) - b.bgLuma) <= TOL) {
                                px[p] = b.bg;
                            }
                        }
                    }
                    continue;
                }
                // Kenar bulunamadı (çok kopuk): açık yazı gibi sil
            }
            for (int y = e.t; y < e.b; y++) {
                Arrays.fill(px, y * w + e.l, y * w + e.r, b.bg);
            }
        }
    }

    private static void inner(byte[] ok, int[] labels, IntQueue q, int np, int nm, int id) {
        if (labels[np] != id && ok[nm] == 1) {
            labels[np] = id;
            q.add(np);
        }
    }

    private static void outside(int[] labels, IntQueue q, int p, int id, int oid) {
        int lb = labels[p];
        if (lb != id && lb != oid) {
            labels[p] = oid;
            q.add(p);
        }
    }

    private static boolean inLines(List<TextLine> lines, int x, int y) {
        for (TextLine tl : lines) {
            IRect bx = tl.box;
            if (x >= bx.l - 1 && x <= bx.r && y >= bx.t - 1 && y <= bx.b) return true;
        }
        return false;
    }

    static final class UnionFind {
        final int[] p;

        UnionFind(int n) {
            p = new int[n];
            for (int i = 0; i < n; i++) p[i] = i;
        }

        int find(int x) {
            while (p[x] != x) {
                p[x] = p[p[x]];
                x = p[x];
            }
            return x;
        }

        void union(int a, int b) {
            int ra = find(a), rb = find(b);
            if (ra != rb) p[ra] = rb;
        }
    }
}
