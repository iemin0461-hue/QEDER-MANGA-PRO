package com.canlialtyazi.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Ekranın üstünde duran, sürüklenebilir Türkçe çeviri balonu.
 * Tüm metotlar ana (UI) iş parçacığından çağrılmalı.
 *
 * FLAG_SECURE: balon ekran yakalamada siyah görünür, böylece uygulama kendi
 * Türkçe yazısını tekrar OCR'layıp sonsuz döngüye girmez.
 */
final class OverlayManager {

    interface Callbacks {
        void onPauseToggle();
        void onClose();
    }

    private final Context ctx;
    private final WindowManager wm;
    private final Callbacks cb;

    private LinearLayout root;
    private TextView tvMain;
    private TextView tvOrig;
    private TextView tvDiag;
    private TextView btnPause;
    private WindowManager.LayoutParams lp;
    private boolean showOriginal;
    private boolean showDiag;

    OverlayManager(Context ctx, Callbacks cb) {
        this.ctx = ctx;
        this.cb = cb;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    @SuppressWarnings("deprecation")
    static int overlayType() {
        return Build.VERSION.SDK_INT >= 26
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    /** Gerçek ekran boyutu (piksel): {genişlik, yükseklik}. Servis bağlamından da çalışır. */
    @SuppressWarnings("deprecation")
    static int[] realScreenSize(Context c) {
        DisplayManager dm = (DisplayManager) c.getSystemService(Context.DISPLAY_SERVICE);
        Display d = dm.getDisplay(Display.DEFAULT_DISPLAY);
        DisplayMetrics m = new DisplayMetrics();
        d.getRealMetrics(m);
        return new int[]{m.widthPixels, m.heightPixels};
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                ctx.getResources().getDisplayMetrics());
    }

    void show(boolean secure, int textSp, int yPx, boolean showOrig, boolean diag) {
        if (root != null) return;
        this.showOriginal = showOrig;
        this.showDiag = diag;
        int[] scr = realScreenSize(ctx);

        root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setPadding(dp(12), dp(8), dp(6), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(205, 10, 10, 16));
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), Color.argb(120, 233, 30, 99));
        root.setBackground(bg);

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        tvMain = new TextView(ctx);
        tvMain.setTextColor(Color.WHITE);
        tvMain.setTypeface(Typeface.DEFAULT_BOLD);
        tvMain.setShadowLayer(4f, 0f, 1f, Color.BLACK);
        tvMain.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp);
        tvMain.setText("\u2026");
        tvOrig = new TextView(ctx);
        tvOrig.setTextColor(Color.argb(200, 200, 200, 210));
        tvOrig.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(10, textSp - 6));
        tvOrig.setVisibility(View.GONE);
        // Tanı satırı: hangi aşamanın çalışıp hangisinin takıldığını gösterir
        tvDiag = new TextView(ctx);
        tvDiag.setTextColor(Color.rgb(255, 214, 102));
        tvDiag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tvDiag.setTypeface(Typeface.MONOSPACE);
        tvDiag.setVisibility(diag ? View.VISIBLE : View.GONE);
        texts.addView(tvMain);
        texts.addView(tvOrig);
        texts.addView(tvDiag);
        root.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout btns = new LinearLayout(ctx);
        btns.setOrientation(LinearLayout.VERTICAL);
        btnPause = makeButton("\u23F8");
        btnPause.setOnClickListener(v -> cb.onPauseToggle());
        TextView btnClose = makeButton("\u2715");
        btnClose.setOnClickListener(v -> cb.onClose());
        btns.addView(btnPause);
        btns.addView(btnClose);
        root.addView(btns, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if (secure) flags |= WindowManager.LayoutParams.FLAG_SECURE;
        lp = new WindowManager.LayoutParams((int) (scr[0] * 0.94f),
                WindowManager.LayoutParams.WRAP_CONTENT, overlayType(), flags, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = Prefs.clamp(yPx, 0, Math.max(0, scr[1] - dp(80)));
        if (Build.VERSION.SDK_INT >= 30) {
            lp.setFitInsetsTypes(0); // y koordinatı ekranın en üstünden ölçülsün
        }
        installDrag(scr[1]);
        wm.addView(root, lp);
    }

    private TextView makeButton(String label) {
        TextView b = new TextView(ctx);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(10), dp(4), dp(10), dp(4));
        b.setMinWidth(dp(40));
        b.setMinHeight(dp(36));
        b.setClickable(true);
        return b;
    }

    /** Balonu yukarı/aşağı (ve biraz yana) sürükleme; bırakınca konum kaydedilir. */
    private void installDrag(final int screenH) {
        root.setOnTouchListener(new View.OnTouchListener() {
            float downX, downY;
            int startX, startY;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = lp.x;
                        startY = lp.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        lp.x = startX + (int) (e.getRawX() - downX);
                        lp.y = Prefs.clamp(startY + (int) (e.getRawY() - downY), 0,
                                Math.max(0, screenH - v.getHeight()));
                        try { wm.updateViewLayout(root, lp); } catch (Exception ignored) { }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        Prefs.putInt(ctx, Prefs.OVERLAY_Y, lp.y);
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    void setText(String main, String original) {
        if (root == null) return;
        root.setAlpha(1f);
        tvMain.setText(main);
        if (showOriginal && original != null && !original.isEmpty()) {
            tvOrig.setText(original);
            tvOrig.setVisibility(View.VISIBLE);
        } else {
            tvOrig.setVisibility(View.GONE);
        }
    }

    /** Altyazı yokken: balon küçülür ve soluklaşır ama kontroller erişilebilir kalır. */
    void setIdle() {
        if (root == null) return;
        tvMain.setText("\u2026");
        tvOrig.setVisibility(View.GONE);
        root.setAlpha(showDiag ? 0.9f : 0.55f);
    }

    void setPaused(boolean paused) {
        if (root == null) return;
        btnPause.setText(paused ? "\u25B6" : "\u23F8");
        if (paused) setText(ctx.getString(R.string.overlay_paused), null);
        else setIdle();
    }

    void setDiag(String line) {
        if (root == null || tvDiag == null) return;
        tvDiag.setText(line);
    }

    void applyStyle(int textSp, boolean showOrig, boolean diag) {
        if (root == null) return;
        this.showOriginal = showOrig;
        this.showDiag = diag;
        tvDiag.setVisibility(diag ? View.VISIBLE : View.GONE);
        tvMain.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSp);
        tvOrig.setTextSize(TypedValue.COMPLEX_UNIT_SP, Math.max(10, textSp - 6));
        if (!showOrig) tvOrig.setVisibility(View.GONE);
    }

    void remove() {
        if (root != null) {
            try { wm.removeView(root); } catch (Exception ignored) { }
            root = null;
        }
    }

    // ------------------------------------------------------------------
    // Tarama bölgesi önizlemesi: birkaç saniye kırmızı çerçeve gösterir.
    // ------------------------------------------------------------------

    private static final class RegionView extends View {
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint();
        private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float topFrac, heightFrac;
        private final String text;

        RegionView(Context c, int topPct, int heightPct, String text) {
            super(c);
            this.topFrac = topPct / 100f;
            this.heightFrac = heightPct / 100f;
            this.text = text;
            float d = c.getResources().getDisplayMetrics().density;
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(3 * d);
            stroke.setColor(Color.rgb(233, 30, 99));
            fill.setColor(Color.argb(60, 233, 30, 99));
            label.setColor(Color.WHITE);
            label.setTextSize(15 * d);
            label.setShadowLayer(4f, 0f, 0f, Color.BLACK);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float top = h * topFrac;
            float bottom = Math.min(h, top + h * heightFrac);
            canvas.drawRect(0, top, w, bottom, fill);
            canvas.drawRect(2, top, w - 2, bottom, stroke);
            canvas.drawText(text, 16, Math.max(label.getTextSize() + 4, top - 12), label);
        }
    }

    static void showRegionPreview(Context c, int topPct, int heightPct, long durationMs) {
        final WindowManager w = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        final RegionView v = new RegionView(c, topPct, heightPct, c.getString(R.string.region_label));
        int[] scr = realScreenSize(c);
        // Tam ekran boyutu: yüzdeler ekran yakalamadaki yüzdelerle birebir aynı yere denk gelsin
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                scr[0], scr[1],
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        // Android 12+: dokunmayı geçiren pencerelerde opaklık en fazla 0.8 olmalı
        p.alpha = 0.8f;
        p.gravity = Gravity.TOP | Gravity.START;
        p.x = 0;
        p.y = 0;
        if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            p.setFitInsetsTypes(0); // durum/gezinme çubuğunun altına da uzan
        }
        try {
            w.addView(v, p);
        } catch (Exception e) {
            return;
        }
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try { w.removeView(v); } catch (Exception ignored) { }
        }, durationMs);
    }
}
