package com.qeder.baloncuk;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import com.qeder.baloncuk.core.Bubble;
import com.qeder.baloncuk.core.BubbleDetector;
import com.qeder.baloncuk.core.IRect;
import com.qeder.baloncuk.core.TextNormalizer;

/** Orijinal sayfadan yazıyı silip çeviriyi balona sığdırarak yeni sayfa çizer. */
final class Compositor {

    private final Typeface comic, bangers;

    Compositor(Context c) {
        Typeface a, b;
        try {
            a = Typeface.createFromAsset(c.getAssets(), "fonts/PatrickHand.ttf");
        } catch (Exception e) {
            a = Typeface.DEFAULT_BOLD;
        }
        try {
            b = Typeface.createFromAsset(c.getAssets(), "fonts/Bangers.ttf");
        } catch (Exception e) {
            b = Typeface.DEFAULT_BOLD;
        }
        comic = a;
        bangers = b;
    }

    Bitmap render(Bitmap src, PageResult r, Prefs p) {
        int w = src.getWidth(), h = src.getHeight();
        if (r == null || r.w != w || r.h != h || r.drawableCount() == 0) return src;
        int[] px = new int[w * h];
        src.getPixels(px, 0, w, 0, 0, w, h);
        BubbleDetector.eraseAll(px, w, h, r.bubbles);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(px, 0, w, 0, 0, w, h);
        Canvas cv = new Canvas(out);
        String font = p.font();
        float scale = p.fontScale() / 100f;
        boolean upper = p.upper();
        for (Bubble b : r.bubbles) {
            if (!b.drawable()) continue;
            Typeface tf;
            if ("bold".equals(font)) tf = bangers;
            else if ("system".equals(font)) tf = Typeface.DEFAULT_BOLD;
            else tf = b.sfx ? bangers : comic;
            String text = b.translated.trim();
            if (upper || "bold".equals(font)) text = TextNormalizer.upperTr(text);
            drawFitted(cv, text, b, tf, scale);
        }
        return out;
    }

    static StaticLayout make(String text, TextPaint tp, int width) {
        return StaticLayout.Builder.obtain(text, 0, text.length(), tp, Math.max(1, width))
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(0f, 0.92f)
                .setIncludePad(false)
                .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                .build();
    }

    /** Bir kelime satır sonunda ikiye bölündü mü (çok dar alanın işareti). */
    static boolean brokenWord(StaticLayout l, String text) {
        for (int i = 0; i < l.getLineCount() - 1; i++) {
            int end = l.getLineEnd(i);
            if (end > 0 && end < text.length()
                    && Character.isLetterOrDigit(text.charAt(end - 1)) && Character.isLetterOrDigit(text.charAt(end))) {
                return true;
            }
        }
        return false;
    }

    private void drawFitted(Canvas cv, String text, Bubble b, Typeface tf, float scale) {
        IRect L = b.layout;
        int lw = Math.max(8, L.w()), lh = Math.max(8, L.h());
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        tp.setTypeface(tf);
        float maxS = Math.min(b.lineSize * 1.15f * scale, lh * 0.9f);
        if (b.sfx) maxS = Math.min(b.lineSize * 1.5f * scale, lh * 0.95f);
        float minS = Math.max(9f, b.lineSize * 0.36f);
        if (minS > maxS) minS = maxS * 0.7f;
        float best = -1;
        StaticLayout bestL = null;
        float lo = minS, hi = maxS;
        for (int it = 0; it < 11; it++) {
            float s = (lo + hi) / 2f;
            tp.setTextSize(s);
            StaticLayout l = make(text, tp, lw);
            if (l.getHeight() <= lh && !brokenWord(l, text)) {
                best = s;
                bestL = l;
                lo = s;
            } else {
                hi = s;
            }
        }
        if (bestL == null) {
            // En küçük boyutta da sığmadı: küçük boyutla yaz, taşarsa balonun geri kalanına yay
            tp.setTextSize(minS);
            best = minS;
            bestL = make(text, tp, lw);
            if (brokenWord(bestL, text) && b.region != null && b.region.w() > lw) {
                int wider = Math.min(b.region.w() - 4, (int) (lw * 1.25f));
                bestL = make(text, tp, wider);
                lw = wider;
            }
        } else {
            tp.setTextSize(best);
            bestL = make(text, tp, lw);
        }
        float th = bestL.getHeight();
        float top = L.t + (lh - th) / 2f;
        float left = L.cx() - lw / 2f;
        cv.save();
        cv.translate(left, top);
        // Hale: zemin renginde kontur, çizim üstündeki yazıyı da okunur kılar
        tp.setStyle(Paint.Style.STROKE);
        tp.setStrokeJoin(Paint.Join.ROUND);
        tp.setStrokeWidth(Math.max(2f, best * (b.closed ? 0.12f : 0.2f)));
        tp.setColor(b.bg | 0xFF000000);
        bestL.draw(cv);
        tp.setStyle(Paint.Style.FILL);
        tp.setColor(textColor(b));
        bestL.draw(cv);
        cv.restore();
    }

    private static int textColor(Bubble b) {
        int fg = b.fg | 0xFF000000;
        int lf = BubbleDetector.luma(fg);
        if (Math.abs(lf - b.bgLuma) < 90) return b.bgLuma < 128 ? Color.WHITE : Color.BLACK;
        return fg;
    }
}
