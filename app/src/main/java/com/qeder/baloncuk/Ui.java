package com.qeder.baloncuk;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Kod ile arayüz kurmak için küçük yardımcılar (XML yerleşimi yok, kimlik hatası riski yok). */
final class Ui {

    static final int BG = 0xFF12121A;
    static final int CARD = 0xFF1E1E2A;
    static final int CARD2 = 0xFF2A2A3A;
    static final int ACCENT = 0xFFFF7AA8;
    static final int ACCENT2 = 0xFF7AD7FF;
    static final int TEXT = 0xFFEDEDF5;
    static final int MUTED = 0xFF9A9AB0;

    private Ui() { }

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        return t;
    }

    static Button button(Context c, String s, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(TEXT);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setBackground(round(CARD2, dp(c, 10)));
        b.setMinHeight(dp(c, 44));
        b.setMinimumHeight(dp(c, 44));
        int p = dp(c, 10);
        b.setPadding(p, 0, p, 0);
        b.setOnClickListener(l);
        return b;
    }

    /** Küçük, yalnız simge/yazı içeren çubuk düğmesi. */
    static TextView chip(Context c, String s, View.OnClickListener l) {
        TextView t = text(c, s, 14, TEXT, false);
        t.setGravity(Gravity.CENTER);
        int p = dp(c, 8);
        t.setPadding(p, p, p, p);
        t.setBackground(round(0x33FFFFFF, dp(c, 10)));
        t.setOnClickListener(l);
        t.setClickable(true);
        return t;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    static LinearLayout.LayoutParams margins(Context c, int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        return p;
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(Color.argb(40, 255, 255, 255));
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 1))));
        return v;
    }

    interface InsetsListener {
        void on(int top, int bottom);
    }

    /**
     * Sistem çubuklarının (durum/gezinme) kapladığı alanı bildirir. Android 15'te uygulamalar
     * kenardan kenara çizildiği için düğmelerin çubukların altında kalmaması gerekir.
     */
    @SuppressWarnings("deprecation")
    static void onInsets(View root, InsetsListener l) {
        root.setOnApplyWindowInsetsListener((v, ins) -> {
            l.on(ins.getSystemWindowInsetTop(), ins.getSystemWindowInsetBottom());
            return ins;
        });
        root.requestApplyInsets();
    }

    static String langName(String tag) {
        if (tag == null) return "?";
        switch (tag) {
            case "en": return "İngilizce";
            case "ja": return "Japonca";
            case "ko": return "Korece";
            case "zh": return "Çince";
            case "es": return "İspanyolca";
            case "fr": return "Fransızca";
            case "pt": return "Portekizce";
            case "de": return "Almanca";
            case "it": return "İtalyanca";
            case "id": return "Endonezce";
            case "ms": return "Malayca";
            case "tl": return "Tagalog";
            case "ru": return "Rusça";
            case "tr": return "Türkçe";
            case "pl": return "Lehçe";
            case "nl": return "Felemenkçe";
            default: return tag;
        }
    }

    static String flag(String tag) {
        if (tag == null) return "🌐";
        switch (tag) {
            case "en": return "🇬🇧";
            case "ja": return "🇯🇵";
            case "ko": return "🇰🇷";
            case "zh": return "🇨🇳";
            case "es": return "🇪🇸";
            case "fr": return "🇫🇷";
            case "pt": return "🇧🇷";
            case "de": return "🇩🇪";
            case "it": return "🇮🇹";
            case "id": return "🇮🇩";
            case "tr": return "🇹🇷";
            default: return "🌐";
        }
    }
}
