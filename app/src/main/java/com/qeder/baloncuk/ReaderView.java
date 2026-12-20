package com.qeder.baloncuk;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.OverScroller;

/**
 * Okuma yüzeyi: sayfa sayfa (sağdan sola / soldan sağa, kaydırmalı geçiş, yakınlaştırma)
 * veya dikey kesintisiz webtoon modu. Bitmap'leri Provider'dan ister, kendisi yüklemez.
 */
public final class ReaderView extends View {

    public static final int RTL = 0, LTR = 1, WEBTOON = 2;

    public interface Provider {
        int count();

        float aspect(int i);

        /** Hazır bitmap veya null (null ise sağlayıcı yüklemeyi başlatır). */
        Bitmap bitmap(int i);
    }

    public interface Listener {
        void onPageChanged(int index);

        /** px/py sayfa içinde 0..1 (sayfa dışıysa -1); zone: -1 sol, 0 orta, 1 sağ şerit. */
        void onTap(int page, float px, float py, int zone);

        void onRegion(int page, RectF norm);

        void onHold(boolean down);

        void drawOverlay(Canvas c, int page, RectF dst);
    }

    private Provider provider;
    private Listener listener;
    private int mode = RTL;
    private boolean fitWidth;
    private int current;

    // Sayfa modu
    private float zoom = 1f, offX, offY, flipDx;
    // Webtoon modu
    private float wZoom = 1f, wScroll, wPanX;
    private float[] tops;
    private int topsW = -1;

    private final OverScroller scroller;
    private ValueAnimator anim;
    private final ScaleGestureDetector sgd;
    private final GestureDetector gd;
    private boolean holding, selecting;
    private RectF selRect;
    private float selX0, selY0;
    private int night;

    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint phPaint = new Paint();
    private final Paint txtPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint nightPaint = new Paint();
    private final Paint selPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selFill = new Paint();
    private final float[] sz = new float[2];
    private final RectF tmp = new RectF();
    private final float density;

    public ReaderView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        scroller = new OverScroller(c);
        phPaint.setColor(0xFF1C1C24);
        txtPaint.setColor(0xFF8888A0);
        txtPaint.setTextSize(16 * density);
        txtPaint.setTextAlign(Paint.Align.CENTER);
        nightPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.MULTIPLY));
        selPaint.setStyle(Paint.Style.STROKE);
        selPaint.setStrokeWidth(2.5f * density);
        selPaint.setColor(Ui.ACCENT);
        selFill.setColor(0x33FF7AA8);
        setBackgroundColor(Color.BLACK);
        sgd = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                applyScale(d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        gd = new GestureDetector(c, new Gestures());
        gd.setIsLongpressEnabled(true);
    }

    // ---------------- Dış API ----------------

    void setProvider(Provider p) {
        provider = p;
        tops = null;
        current = Math.max(0, Math.min(current, count() - 1));
        resetPage();
        invalidate();
    }

    void setListener(Listener l) { listener = l; }

    int count() { return provider == null ? 0 : provider.count(); }

    int getCurrent() { return current; }

    int getMode() { return mode; }

    void setMode(int m, boolean fitW) {
        mode = m;
        fitWidth = fitW;
        cancelMotion();
        tops = null;
        if (mode == WEBTOON) {
            ensureTops();
            wZoom = 1f;
            wPanX = 0;
            wScroll = tops == null ? 0 : tops[current];
            clampW();
        } else {
            resetPage();
        }
        invalidate();
    }

    void setNight(int strength) {
        night = Math.max(0, Math.min(100, strength));
        int g = 255 - Math.round(night * 0.55f), b = 255 - Math.round(night * 1.5f);
        nightPaint.setColor(Color.rgb(255 - Math.round(night * 0.25f), Math.max(0, g), Math.max(0, b)));
        invalidate();
    }

    void setPage(int i) {
        int n = count();
        if (n == 0) return;
        i = Math.max(0, Math.min(n - 1, i));
        cancelMotion();
        current = i;
        if (mode == WEBTOON) {
            ensureTops();
            if (tops != null) wScroll = tops[i] * wZoom;
            clampW();
        } else {
            resetPage();
        }
        invalidate();
        if (listener != null) listener.onPageChanged(current);
    }

    /** delta=+1 sonraki, -1 önceki (okuma sırasına göre). */
    void turn(int delta) {
        if (mode == WEBTOON) {
            cancelMotion();
            int vh = getHeight();
            scroller.startScroll(0, Math.round(wScroll), 0, Math.round(delta * vh * 0.85f), 320);
            postInvalidateOnAnimation();
            return;
        }
        if (zoom > 1.02f) {
            zoom = 1f;
            clampOffsets();
        }
        int target = current + delta;
        if (target < 0 || target >= count()) return;
        boolean targetIsLeft = (mode == RTL) == (delta > 0);
        settleFlip(targetIsLeft ? 1 : -1);
    }

    void startSelect() {
        selecting = true;
        selRect = null;
        invalidate();
    }

    void cancelSelect() {
        selecting = false;
        selRect = null;
        invalidate();
    }

    boolean isSelecting() { return selecting; }

    // ---------------- Geometri ----------------

    private void baseSize(int i, float[] out) {
        float a = provider == null || i < 0 || i >= count() ? 1.4f : provider.aspect(i);
        float vw = getWidth(), vh = getHeight();
        if (fitWidth || vw * a <= vh) {
            out[0] = vw;
            out[1] = vw * a;
        } else {
            out[1] = vh;
            out[0] = vh / a;
        }
    }

    private void resetPage() {
        zoom = 1f;
        flipDx = 0;
        if (getWidth() == 0 || count() == 0) return;
        baseSize(current, sz);
        offX = (getWidth() - sz[0]) / 2f;
        offY = sz[1] <= getHeight() ? (getHeight() - sz[1]) / 2f : 0;
    }

    private void clampOffsets() {
        if (count() == 0) return;
        baseSize(current, sz);
        float vw = getWidth(), vh = getHeight();
        float cw = sz[0] * zoom, ch = sz[1] * zoom;
        offX = cw <= vw ? (vw - cw) / 2f : Math.max(vw - cw, Math.min(0, offX));
        offY = ch <= vh ? (vh - ch) / 2f : Math.max(vh - ch, Math.min(0, offY));
    }

    private void currentRect(RectF r) {
        baseSize(current, sz);
        r.set(offX + flipDx, offY, offX + flipDx + sz[0] * zoom, offY + sz[1] * zoom);
    }

    private void neighborRect(int i, float shift, RectF r) {
        baseSize(i, sz);
        float l = (getWidth() - sz[0]) / 2f + shift;
        float t = sz[1] <= getHeight() ? (getHeight() - sz[1]) / 2f : 0;
        r.set(l, t, l + sz[0], t + sz[1]);
    }

    private int leftNeighbor() { return mode == RTL ? current + 1 : current - 1; }

    private int rightNeighbor() { return mode == RTL ? current - 1 : current + 1; }

    private boolean valid(int i) { return i >= 0 && i < count(); }

    private void ensureTops() {
        int n = count();
        int vw = getWidth();
        if (n == 0 || vw == 0) return;
        if (tops != null && tops.length == n + 1 && topsW == vw) return;
        tops = new float[n + 1];
        for (int i = 0; i < n; i++) tops[i + 1] = tops[i] + vw * provider.aspect(i);
        topsW = vw;
    }

    private float maxScroll() {
        if (tops == null) return 0;
        return Math.max(0, tops[tops.length - 1] * wZoom - getHeight());
    }

    private void clampW() {
        wScroll = Math.max(0, Math.min(maxScroll(), wScroll));
        float maxPan = Math.max(0, getWidth() * wZoom - getWidth());
        wPanX = Math.max(0, Math.min(maxPan, wPanX));
    }

    /** Webtoon'da içerik y (ölçeksiz) -> sayfa. */
    private int pageAtContentY(float y) {
        if (tops == null) return 0;
        int lo = 0, hi = tops.length - 2;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (tops[mid] <= y) lo = mid;
            else hi = mid - 1;
        }
        return Math.max(0, lo);
    }

    private void updateWebtoonCurrent() {
        if (tops == null) return;
        int p = pageAtContentY((wScroll + getHeight() * 0.5f) / wZoom);
        if (p != current) {
            current = p;
            if (listener != null) listener.onPageChanged(current);
        }
    }

    private void webtoonRect(int i, RectF r) {
        float vw = getWidth();
        r.set(-wPanX, tops[i] * wZoom - wScroll, -wPanX + vw * wZoom, tops[i + 1] * wZoom - wScroll);
    }

    // ---------------- Çizim ----------------

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        tops = null;
        if (mode == WEBTOON) {
            ensureTops();
            if (tops != null) wScroll = tops[Math.min(current, tops.length - 2)] * wZoom;
            clampW();
        } else {
            resetPage();
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (count() == 0) return;
        if (mode == WEBTOON) {
            ensureTops();
            if (tops == null) return;
            int first = pageAtContentY(wScroll / wZoom);
            for (int i = first; i < count(); i++) {
                webtoonRect(i, tmp);
                if (tmp.top > getHeight()) break;
                drawPage(c, i, tmp);
            }
        } else {
            currentRect(tmp);
            drawPage(c, current, tmp);
            if (flipDx > 0 && valid(leftNeighbor())) {
                neighborRect(leftNeighbor(), flipDx - getWidth(), tmp);
                drawPage(c, leftNeighbor(), tmp);
            } else if (flipDx < 0 && valid(rightNeighbor())) {
                neighborRect(rightNeighbor(), flipDx + getWidth(), tmp);
                drawPage(c, rightNeighbor(), tmp);
            }
        }
        if (night > 0) c.drawRect(0, 0, getWidth(), getHeight(), nightPaint);
        if (selecting) {
            if (selRect != null) {
                c.drawRect(selRect, selFill);
                c.drawRect(selRect, selPaint);
            } else {
                c.drawText("Çevirmek istediğin alanı parmağınla çiz", getWidth() / 2f, 64 * density, txtPaint);
            }
        }
    }

    private void drawPage(Canvas c, int i, RectF dst) {
        Bitmap b = provider.bitmap(i);
        if (b == null || b.isRecycled()) {
            c.drawRect(dst, phPaint);
            float cy = Math.max(dst.top, 0) + Math.min(dst.height(), getHeight()) / 2f;
            c.drawText("Sayfa " + (i + 1) + " yükleniyor…", dst.centerX(), cy, txtPaint);
            return;
        }
        c.drawBitmap(b, null, dst, bmpPaint);
        if (listener != null) listener.drawOverlay(c, i, dst);
    }

    // ---------------- Hareket ----------------

    private void cancelMotion() {
        scroller.forceFinished(true);
        if (anim != null) {
            anim.cancel();
            anim = null;
        }
        flipDx = 0;
    }

    @Override
    public void computeScroll() {
        if (scroller.computeScrollOffset()) {
            if (mode == WEBTOON) {
                wScroll = scroller.getCurrY();
                clampW();
                updateWebtoonCurrent();
            } else {
                offX = scroller.getCurrX();
                offY = scroller.getCurrY();
                clampOffsets();
            }
            postInvalidateOnAnimation();
        }
    }

    private void applyScale(float f, float fx, float fy) {
        if (selecting || count() == 0) return;
        if (mode == WEBTOON) {
            float nz = Math.max(1f, Math.min(3f, wZoom * f));
            float k = nz / wZoom;
            wScroll = (wScroll + fy) * k - fy;
            wPanX = (wPanX + fx) * k - fx;
            wZoom = nz;
            clampW();
        } else {
            float nz = Math.max(1f, Math.min(5f, zoom * f));
            float k = nz / zoom;
            offX = fx - (fx - offX) * k;
            offY = fy - (fy - offY) * k;
            zoom = nz;
            flipDx = 0;
            clampOffsets();
        }
        invalidate();
    }

    private void animateZoom(float target, float fx, float fy) {
        final float start = mode == WEBTOON ? wZoom : zoom;
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(220);
        anim.setInterpolator(new DecelerateInterpolator());
        final float[] last = {start};
        anim.addUpdateListener(a -> {
            float z = start + (target - start) * (float) a.getAnimatedValue();
            applyScale(z / last[0], fx, fy);
            last[0] = mode == WEBTOON ? wZoom : zoom;
        });
        anim.start();
    }

    /** dir: +1 soldaki komşuya, -1 sağdakine, 0 eşiğe göre karar ver. */
    private void settleFlip(int dir) {
        float vw = getWidth();
        if (dir == 0) dir = flipDx > vw * 0.22f ? 1 : flipDx < -vw * 0.22f ? -1 : 0;
        int target = dir > 0 ? leftNeighbor() : dir < 0 ? rightNeighbor() : current;
        if (!valid(target)) {
            dir = 0;
            target = current;
        }
        final int fDir = dir, fTarget = target;
        final float from = flipDx, to = dir > 0 ? vw : dir < 0 ? -vw : 0;
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(from, to);
        anim.setDuration(Math.max(90, (long) (230 * Math.abs(to - from) / Math.max(1f, vw))));
        anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> {
            flipDx = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            boolean cancelled;

            @Override
            public void onAnimationCancel(android.animation.Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                if (cancelled) return;
                if (fDir != 0) {
                    current = fTarget;
                    resetPage();
                    if (listener != null) listener.onPageChanged(current);
                } else {
                    flipDx = 0;
                }
                invalidate();
            }
        });
        anim.start();
    }

    private final class Gestures extends GestureDetector.SimpleOnGestureListener {
        @Override
        public boolean onDown(MotionEvent e) {
            scroller.forceFinished(true);
            return true;
        }

        @Override
        public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
            if (selecting || sgd.isInProgress() || count() == 0) return true;
            if (anim != null && anim.isRunning()) return true;
            if (mode == WEBTOON) {
                wScroll += dy;
                wPanX += dx;
                clampW();
                updateWebtoonCurrent();
            } else if (zoom > 1.02f) {
                offX -= dx;
                offY -= dy;
                clampOffsets();
            } else {
                float vw = getWidth();
                flipDx -= dx;
                if (flipDx > 0 && !valid(leftNeighbor())) flipDx = Math.min(flipDx, vw * 0.12f);
                if (flipDx < 0 && !valid(rightNeighbor())) flipDx = Math.max(flipDx, -vw * 0.12f);
                baseSize(current, sz);
                if (sz[1] > getHeight()) {
                    offY -= dy;
                    clampOffsets();
                }
            }
            invalidate();
            return true;
        }

        @Override
        public boolean onFling(MotionEvent e1, MotionEvent e2, float vx, float vy) {
            if (selecting || count() == 0) return true;
            if (mode == WEBTOON) {
                scroller.fling(0, Math.round(wScroll), 0, Math.round(-vy), 0, 0, 0, Math.round(maxScroll()));
                postInvalidateOnAnimation();
            } else if (zoom <= 1.02f) {
                if (Math.abs(vx) > Math.abs(vy) && Math.abs(vx) > 600 * density) settleFlip(vx > 0 ? 1 : -1);
            } else {
                baseSize(current, sz);
                float cw = sz[0] * zoom, ch = sz[1] * zoom;
                scroller.fling(Math.round(offX), Math.round(offY), Math.round(vx), Math.round(vy),
                        Math.round(Math.min(0, getWidth() - cw)), 0, Math.round(Math.min(0, getHeight() - ch)), 0);
                postInvalidateOnAnimation();
            }
            return true;
        }

        @Override
        public boolean onSingleTapConfirmed(MotionEvent e) {
            if (selecting || listener == null || count() == 0) return true;
            float x = e.getX(), y = e.getY();
            int zone = x < getWidth() * 0.28f ? -1 : x > getWidth() * 0.72f ? 1 : 0;
            int page = current;
            if (mode == WEBTOON) {
                ensureTops();
                page = pageAtContentY((wScroll + y) / wZoom);
                webtoonRect(page, tmp);
            } else {
                currentRect(tmp);
            }
            float px = -1, py = -1;
            if (tmp.contains(x, y)) {
                px = (x - tmp.left) / tmp.width();
                py = (y - tmp.top) / tmp.height();
            }
            listener.onTap(page, px, py, zone);
            return true;
        }

        @Override
        public boolean onDoubleTap(MotionEvent e) {
            if (selecting || count() == 0) return true;
            if (mode == WEBTOON) animateZoom(wZoom > 1.05f ? 1f : 2f, e.getX(), e.getY());
            else animateZoom(zoom > 1.05f ? 1f : 2.5f, e.getX(), e.getY());
            return true;
        }

        @Override
        public void onLongPress(MotionEvent e) {
            if (selecting || sgd.isInProgress()) return;
            holding = true;
            if (listener != null) listener.onHold(true);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (selecting) {
            handleSelect(ev);
            return true;
        }
        sgd.onTouchEvent(ev);
        gd.onTouchEvent(ev);
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            if (holding) {
                holding = false;
                if (listener != null) listener.onHold(false);
            }
            if (mode != WEBTOON && flipDx != 0 && (anim == null || !anim.isRunning())) settleFlip(0);
        }
        return true;
    }

    private void handleSelect(MotionEvent ev) {
        float x = ev.getX(), y = ev.getY();
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                selX0 = x;
                selY0 = y;
                selRect = new RectF(x, y, x, y);
                break;
            case MotionEvent.ACTION_MOVE:
                if (selRect != null) selRect.set(Math.min(selX0, x), Math.min(selY0, y), Math.max(selX0, x), Math.max(selY0, y));
                break;
            case MotionEvent.ACTION_UP:
                RectF s = selRect;
                selecting = false;
                selRect = null;
                if (s != null && s.width() > 24 * density && s.height() > 16 * density && listener != null && count() > 0) {
                    int page = current;
                    if (mode == WEBTOON) {
                        ensureTops();
                        page = pageAtContentY((wScroll + s.centerY()) / wZoom);
                        webtoonRect(page, tmp);
                    } else {
                        currentRect(tmp);
                    }
                    RectF n = new RectF((s.left - tmp.left) / tmp.width(), (s.top - tmp.top) / tmp.height(),
                            (s.right - tmp.left) / tmp.width(), (s.bottom - tmp.top) / tmp.height());
                    n.left = clamp01(n.left);
                    n.top = clamp01(n.top);
                    n.right = clamp01(n.right);
                    n.bottom = clamp01(n.bottom);
                    if (n.width() > 0.01f && n.height() > 0.005f) listener.onRegion(page, n);
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                selecting = false;
                selRect = null;
                break;
            default:
                break;
        }
        invalidate();
    }

    private static float clamp01(float v) { return Math.max(0f, Math.min(1f, v)); }
}
