package com.qeder.baloncuk;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.TranslateRemoteModel;

import java.io.File;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** Ayarlar (kodla kurulan form). Her değişiklik anında kaydedilir. */
public final class SettingsActivity extends Activity {

    private Prefs prefs;
    private LinearLayout box;
    private Handler ui;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        ui = new Handler(Looper.getMainLooper());
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        box = Ui.col(this);
        int p = Ui.dp(this, 16);
        box.setPadding(p, Ui.dp(this, 32), p, Ui.dp(this, 40));
        sv.addView(box);
        setContentView(sv);
        Ui.onInsets(sv, (top, bottom) -> box.setPadding(p, top + Ui.dp(this, 16), p, bottom + Ui.dp(this, 40)));

        LinearLayout head = Ui.row(this);
        head.addView(Ui.chip(this, "←", v -> finish()));
        TextView t = Ui.text(this, "  Ayarlar", 24, Ui.ACCENT, true);
        head.addView(t);
        box.addView(head);

        section("Okuma");
        spinner("Okuma yönü", "read_mode", Prefs.MODE_AUTO,
                new String[]{"Otomatik (uzun şerit → dikey, Korece/Çince → soldan sağa, diğerleri manga)", "Sağdan sola (manga)",
                        "Soldan sağa (çizgi roman)", "Dikey kaydırma (webtoon)"},
                new String[]{Prefs.MODE_AUTO, Prefs.MODE_RTL, Prefs.MODE_LTR, Prefs.MODE_WEBTOON});
        spinner("Sayfa sığdırma", "fit", "screen", new String[]{"Ekrana sığdır", "Genişliğe sığdır"},
                new String[]{"screen", "width"});
        toggle("Çift sayfaları ikiye böl (yatay sayfalar)", "split_spreads", false,
                "Bir sonraki açılışta geçerli. Ortadan geçen balonlar bölünebilir.");
        toggle("Ses tuşlarıyla sayfa çevir", "volume_keys", true, null);
        toggle("Okurken ekran açık kalsın", "keep_screen", true, null);
        seek("Gece filtresi (mavi ışığı azaltır)", "night", 0, 0, 90, "%");

        section("Çeviri");
        spinner("Kaynak dil", "src_lang", "auto",
                new String[]{"Otomatik algıla", "İngilizce", "Japonca", "Korece", "Çince", "İspanyolca", "Fransızca",
                        "Portekizce", "Almanca", "İtalyanca", "Endonezce"},
                new String[]{"auto", "en", "ja", "ko", "zh", "es", "fr", "pt", "de", "it", "id"});
        seek("Önden çevrilecek sayfa sayısı", "prefetch", 2, 0, 6, "");
        toggle("Derin tarama (kaçan balonları bulup yeniden okur)", "deep_scan", true,
                "OCR'ın atladığı balonları resimden bulur ve büyüterek tekrar okur. Sayfa başına biraz daha yavaş.");
        toggle("Ses efekti sözlüğü (ドキドキ → güm güm, 쾅 → GÜM!)", "sfx", true, null);
        toggle("Scanlation / site filigranlarını çevirme", "skip_credits", true, "Discord, site adresi, ekip künyesi gibi yazılar olduğu gibi kalır.");
        toggle("Dil modellerini yalnız Wi-Fi'de indir", "wifi_only", false, "Her dil modeli ~30 MB, bir kez iner.");
        spinner("Çeviri motoru", "engine", "auto",
                new String[]{"Otomatik — cihaz içi model hazırsa internetsiz, değilse internetle (önerilen)",
                        "Yalnız cihaz içi (ML Kit) — model inene kadar bekler",
                        "Yalnız internet (MyMemory, ücretsiz, günlük kotalı)",
                        "Gemini — en doğal çeviri, kendi API anahtarınla"},
                new String[]{"auto", "mlkit", "online", "gemini"});
        edit("İnternet çevirisi için e-posta (isteğe bağlı)", "mm_email", "", false, false,
                "MyMemory'nin ücretsiz günlük kotası e-postasız ~5.000, e-postayla ~50.000 karakter. E-posta yalnız MyMemory'ye gider.");
        edit("Gemini API anahtarı (aistudio.google.com)", "gemini_key", "", true, false,
                "Yalnız bu telefonda saklanır. Hata olursa otomatik cihaz içi çeviriye döner.");
        edit("Gemini modeli", "gemini_model", "", false, false, "Boş bırakırsan: gemini-3.5-flash-lite");

        section("Görünüm");
        spinner("Çeviri yazı tipi", "font", "comic",
                new String[]{"Çizgi roman (Patrick Hand)", "Kalın çizgi roman (Bangers, BÜYÜK HARF)", "Sistem yazısı (kalın)"},
                new String[]{"comic", "bold", "system"});
        seek("Yazı boyutu", "font_scale", 100, 60, 160, "%");
        toggle("TÜRKÇE BÜYÜK HARF (çizgi roman tarzı)", "upper", false, null);

        section("İsim hafızası / sözlük");
        box.addView(note("Her satıra bir kural: kaynak = hedef. Çeviriden önce ve sonra uygulanır, isimlerin bozulmasını önler.\n"
                + "Örnek:\nSenpai = Senpai\nKim Dokja = Kim Dokja\nHunter Association = Avcılar Birliği"));
        edit(null, "glossary", "", false, true, null);

        section("Bakım");
        box.addView(Ui.button(this, "🧪 Çeviriyi dene (İngilizce → Türkçe)", v -> testTranslate()), full(8));
        box.addView(Ui.button(this, "📦 İndirilen dil modelleri", v -> showModels()), full(8));
        box.addView(Ui.button(this, "🧹 Çeviri önbelleğini temizle", v -> clearCache()), full(8));
        String ver = "?";
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            ver = pi.versionName;
        } catch (Exception ignored) { }
        TextView about = note("Baloncuk " + ver + " • OCR ve çeviri telefonun içinde (Google ML Kit). "
                + "Yazı tipleri: Patrick Hand ve Bangers (SIL Open Font License).");
        about.setPadding(0, Ui.dp(this, 20), 0, 0);
        box.addView(about);
    }

    private LinearLayout.LayoutParams full(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, Ui.dp(this, topDp), 0, 0);
        return lp;
    }

    private void section(String s) {
        TextView t = Ui.text(this, s, 16, Ui.ACCENT2, true);
        t.setPadding(0, Ui.dp(this, 24), 0, Ui.dp(this, 4));
        box.addView(t);
        box.addView(Ui.divider(this));
    }

    private TextView label(String s) {
        TextView t = Ui.text(this, s, 14, Ui.TEXT, false);
        t.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
        return t;
    }

    private TextView note(String s) {
        TextView t = Ui.text(this, s, 12, Ui.MUTED, false);
        t.setPadding(0, Ui.dp(this, 2), 0, 0);
        return t;
    }

    private void spinner(String title, String key, String def, String[] labels, String[] values) {
        box.addView(label(title));
        Spinner sp = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, labels) {
            @Override
            public View getView(int pos, View cv, ViewGroup parent) {
                View v = super.getView(pos, cv, parent);
                if (v instanceof TextView) ((TextView) v).setTextColor(Ui.TEXT);
                return v;
            }
        };
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(ad);
        sp.setBackground(Ui.round(Ui.CARD, Ui.dp(this, 8)));
        String cur = prefs.str(key, def);
        for (int i = 0; i < values.length; i++) if (values[i].equals(cur)) sp.setSelection(i);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                prefs.put(key, values[position]);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });
        box.addView(sp, full(0));
    }

    @SuppressWarnings("deprecation")
    private void toggle(String title, String key, boolean def, String hint) {
        Switch sw = new Switch(this);
        sw.setText(title);
        sw.setTextColor(Ui.TEXT);
        sw.setTextSize(14);
        sw.setChecked(prefs.bool(key, def));
        sw.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
        sw.setOnCheckedChangeListener((b, v) -> prefs.put(key, v));
        box.addView(sw, full(0));
        if (hint != null) box.addView(note(hint));
    }

    private void seek(String title, String key, int def, int min, int max, String unit) {
        TextView l = label(title + ": " + prefs.num(key, def) + unit);
        box.addView(l);
        SeekBar s = new SeekBar(this);
        s.setMax(max - min);
        s.setProgress(prefs.num(key, def) - min);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int v, boolean fromUser) {
                l.setText(title + ": " + (v + min) + unit);
                if (fromUser) prefs.put(key, v + min);
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) { }

            @Override
            public void onStopTrackingTouch(SeekBar sb) { }
        });
        box.addView(s, full(0));
    }

    private void edit(String title, String key, String def, boolean secret, boolean multi, String hint) {
        if (title != null) box.addView(label(title));
        EditText et = new EditText(this);
        et.setText(prefs.str(key, def));
        et.setTextColor(Ui.TEXT);
        et.setHintTextColor(Ui.MUTED);
        et.setTextSize(14);
        et.setBackground(Ui.round(Ui.CARD, Ui.dp(this, 8)));
        int p = Ui.dp(this, 10);
        et.setPadding(p, p, p, p);
        if (secret) et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        else if (multi) {
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            et.setMinLines(4);
            et.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
            et.setHint("Senpai = Senpai");
        } else et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) { }

            @Override
            public void afterTextChanged(Editable s) {
                prefs.put(key, s.toString());
            }
        });
        box.addView(et, full(0));
        if (hint != null) box.addView(note(hint));
    }

    // ---------------- Bakım ----------------

    private void testTranslate() {
        Toast.makeText(this, "Deneniyor… (ilk sefer model iner)", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            TranslatorEngine te = new TranslatorEngine(null);
            String msg;
            try {
                long t0 = System.currentTimeMillis();
                TranslatorEngine.Out r = te.test("en", "Hey! What are you doing here at this hour? You should get some sleep.", prefs);
                msg = "✓ " + (r.texts.isEmpty() ? "" : r.texts.get(0)) + "\n\n(" + (System.currentTimeMillis() - t0) + " ms, motor: " + r.engine + ")";
                if (te.lastGeminiError != null) msg += "\nGemini hatası: " + TranslatorEngine.shortMsg(te.lastGeminiError);
                if (te.lastError != null) msg += "\nNot: " + TranslatorEngine.shortMsg(te.lastError);
            } catch (Throwable t) {
                msg = "⚠ " + PageWorker.describe(t) + "\n\nİnternet bağlantısını ve 'yalnız Wi-Fi' ayarını kontrol et.";
            } finally {
                te.close();
            }
            final String m = msg;
            ui.post(() -> new AlertDialog.Builder(this).setTitle("Çeviri testi").setMessage(m).setPositiveButton("Tamam", null).show());
        }).start();
    }

    private void showModels() {
        new Thread(() -> {
            String msg;
            Set<TranslateRemoteModel> models = null;
            try {
                models = Tasks.await(RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel.class), 20, TimeUnit.SECONDS);
                StringBuilder sb = new StringBuilder();
                for (TranslateRemoteModel m : models) sb.append("• ").append(Ui.langName(m.getLanguage())).append('\n');
                msg = models.isEmpty() ? "Henüz indirilmiş dil modeli yok." : sb.toString();
            } catch (Throwable t) {
                msg = "⚠ " + PageWorker.describe(t);
            }
            final String m = msg;
            final Set<TranslateRemoteModel> fm = models;
            ui.post(() -> {
                AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("İndirilen dil modelleri").setMessage(m)
                        .setPositiveButton("Tamam", null);
                if (fm != null && !fm.isEmpty()) {
                    b.setNegativeButton("Türkçe ve İngilizce hariç sil", (d, w) -> deleteModels(fm));
                }
                b.show();
            });
        }).start();
    }

    private void deleteModels(Set<TranslateRemoteModel> models) {
        new Thread(() -> {
            int n = 0;
            for (TranslateRemoteModel m : models) {
                if ("tr".equals(m.getLanguage()) || "en".equals(m.getLanguage())) continue; // Türkçe hedef + İngilizce ara dil gerekli
                try {
                    Tasks.await(RemoteModelManager.getInstance().deleteDownloadedModel(m), 20, TimeUnit.SECONDS);
                    n++;
                } catch (Throwable ignored) { }
            }
            final int fn = n;
            ui.post(() -> Toast.makeText(this, fn + " model silindi", Toast.LENGTH_SHORT).show());
        }).start();
    }

    private void clearCache() {
        File d = new File(getFilesDir(), "results");
        long size = PageResult.dirSize(d);
        PageResult.deleteTree(d);
        File arc = new File(getCacheDir(), "arc");
        size += PageResult.dirSize(arc);
        PageResult.deleteTree(arc);
        Toast.makeText(this, String.format(Locale.ROOT, "%.1f MB temizlendi", size / 1048576.0), Toast.LENGTH_SHORT).show();
    }
}
