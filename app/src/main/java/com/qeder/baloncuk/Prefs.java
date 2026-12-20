package com.qeder.baloncuk;

import android.content.Context;
import android.content.SharedPreferences;

/** Uygulama ayarları (tek yer). */
final class Prefs {

    static final String MODE_AUTO = "auto", MODE_RTL = "rtl", MODE_LTR = "ltr", MODE_WEBTOON = "webtoon";

    private final SharedPreferences sp;

    Prefs(Context c) {
        sp = c.getApplicationContext().getSharedPreferences("baloncuk", Context.MODE_PRIVATE);
    }

    SharedPreferences raw() { return sp; }

    String str(String k, String d) { return sp.getString(k, d); }

    boolean bool(String k, boolean d) { return sp.getBoolean(k, d); }

    int num(String k, int d) { return sp.getInt(k, d); }

    void put(String k, String v) { sp.edit().putString(k, v).apply(); }

    void put(String k, boolean v) { sp.edit().putBoolean(k, v).apply(); }

    void put(String k, int v) { sp.edit().putInt(k, v).apply(); }

    // ---- Okuma ----
    String readMode() { return str("read_mode", MODE_AUTO); }

    boolean fitWidth() { return "width".equals(str("fit", "screen")); }

    boolean splitSpreads() { return bool("split_spreads", false); }

    boolean volumeKeys() { return bool("volume_keys", true); }

    boolean keepScreen() { return bool("keep_screen", true); }

    int night() { return num("night", 0); }

    // ---- Çeviri ----
    boolean translateOn() { return bool("translate_on", true); }

    String srcLang() { return str("src_lang", "auto"); }

    int prefetch() { return num("prefetch", 2); }

    boolean sfx() { return bool("sfx", true); }

    boolean skipCredits() { return bool("skip_credits", true); }

    /** auto | mlkit | online | gemini */
    String engine() { return str("engine", "auto"); }

    boolean deepScan() { return bool("deep_scan", true); }

    String geminiKey() { return str("gemini_key", "").trim(); }

    String geminiModel() {
        String m = str("gemini_model", "").trim();
        return m.isEmpty() ? "gemini-3.5-flash-lite" : m;
    }

    boolean wifiOnly() { return bool("wifi_only", false); }

    String glossary() { return str("glossary", ""); }

    // ---- Görünüm ----
    String font() { return str("font", "comic"); }

    int fontScale() { return num("font_scale", 100); }

    boolean upper() { return bool("upper", false); }

    boolean showMap() { return bool("show_map", false); }

    /** Çeviri sonucunu etkileyen ayarların imzası (değişirse kayıtlı çeviriler geçersiz). */
    String translationSig() {
        // "ocr4": dikey CJK okuma ve dil algılama değişti, eski sayfa sonuçları yeniden işlensin
        String s = "ocr4|" + engine() + "|" + ("gemini".equals(engine()) ? geminiModel() : "") + "|" + srcLang() + "|" + sfx()
                + "|" + deepScan()
                + "|" + skipCredits() + "|" + upper() + "|" + glossary().hashCode();
        return Integer.toHexString(s.hashCode());
    }

    /** Yalnız çizimi etkileyen ayarların imzası. */
    String drawSig() {
        return font() + "|" + fontScale() + "|" + upper();
    }
}
