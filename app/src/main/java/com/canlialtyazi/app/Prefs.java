package com.canlialtyazi.app;

import android.content.Context;
import android.content.SharedPreferences;

/** Uygulama ayarları. Servis her taramada okur, böylece ayar değişikliği anında uygulanır. */
final class Prefs {

    static final String TOP_PCT = "top_pct";
    static final String HEIGHT_PCT = "height_pct";
    static final String INTERVAL_MS = "interval_ms";
    static final String TEXT_SP = "text_sp";
    static final String SRC_LANG = "src_lang";
    static final String SENTENCE_MODE = "sentence_mode";
    static final String SHOW_ORIGINAL = "show_original";
    static final String FIX_CASE = "fix_case";
    static final String SECURE_OVERLAY = "secure_overlay";
    static final String OVERLAY_Y = "overlay_y";
    static final String CLEAR_AFTER_MS = "clear_after_ms";
    static final String DIAG = "diag";

    /** Kaynak dil kodları (ML Kit Latin OCR ile okunabilen diller). */
    static final String[] LANG_CODES = {"en", "es", "fr", "de", "pt", "it"};

    private Prefs() { }

    static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("ayarlar", Context.MODE_PRIVATE);
    }

    // Varsayılanlar: ekran görüntülerindeki Hanimax oynatıcısına göre (altyazı şeridi ~%72-78)
    static int topPct(Context c) { return clamp(sp(c).getInt(TOP_PCT, 68), 0, 95); }
    static int heightPct(Context c) { return clamp(sp(c).getInt(HEIGHT_PCT, 12), 3, 60); }
    static int intervalMs(Context c) { return clamp(sp(c).getInt(INTERVAL_MS, 700), 250, 3000); }
    static int textSp(Context c) { return clamp(sp(c).getInt(TEXT_SP, 18), 10, 40); }
    static String srcLang(Context c) { return sp(c).getString(SRC_LANG, "en"); }
    static boolean sentenceMode(Context c) { return sp(c).getBoolean(SENTENCE_MODE, true); }
    static boolean showOriginal(Context c) { return sp(c).getBoolean(SHOW_ORIGINAL, false); }
    static boolean fixCase(Context c) { return sp(c).getBoolean(FIX_CASE, true); }
    static boolean secureOverlay(Context c) { return sp(c).getBoolean(SECURE_OVERLAY, true); }
    static int overlayY(Context c) { return sp(c).getInt(OVERLAY_Y, -1); }
    /** Balonun altında aşama aşama durum satırı (kare / OCR / model / çeviri). */
    static boolean diag(Context c) { return sp(c).getBoolean(DIAG, true); }
    static int clearAfterMs(Context c) { return clamp(sp(c).getInt(CLEAR_AFTER_MS, 3500), 1000, 15000); }

    static void putInt(Context c, String key, int v) { sp(c).edit().putInt(key, v).apply(); }
    static void putBool(Context c, String key, boolean v) { sp(c).edit().putBoolean(key, v).apply(); }
    static void putStr(Context c, String key, String v) { sp(c).edit().putString(key, v).apply(); }

    static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
