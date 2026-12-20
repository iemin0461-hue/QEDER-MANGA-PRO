package com.canlialtyazi.app;

import android.graphics.Bitmap;
import android.graphics.Rect;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * OCR (ML Kit Latin, cihaz içi) + çeviri (ML Kit Translate, cihaz içi, internetsiz).
 * recognize() ve translate() arka plan iş parçacığından çağrılmalı (Tasks.await kullanır).
 */
final class Pipeline {

    private final TextRecognizer recognizer;
    private final Translator translator;
    final String src;
    volatile boolean modelReady = false;

    private final Map<String, String> cache = new LinkedHashMap<String, String>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > 300;
        }
    };

    Pipeline(String srcLang) {
        recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        src = resolveLang(srcLang);
        translator = Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(src)
                .setTargetLanguage(TranslateLanguage.TURKISH)
                .build());
    }

    static String resolveLang(String tag) {
        String s = TranslateLanguage.fromLanguageTag(tag == null ? "en" : tag);
        return s == null ? TranslateLanguage.ENGLISH : s;
    }

    /** Dil modelini (gerekirse) indirir. Dinleyiciler ana iş parçacığında çalışır. */
    void prepareModel(Runnable onReady, Consumer<String> onFail) {
        translator.downloadModelIfNeeded(new DownloadConditions.Builder().build())
                .addOnSuccessListener(v -> {
                    modelReady = true;
                    onReady.run();
                })
                .addOnFailureListener(e -> onFail.accept(String.valueOf(e.getMessage())));
    }

    /** Ayar ekranındaki "modeli indir" düğmesi için: geçici çevirmen açar, iş bitince kapatır. */
    static Task<Void> downloadModel(String srcLang) {
        final Translator t = Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(resolveLang(srcLang))
                .setTargetLanguage(TranslateLanguage.TURKISH)
                .build());
        Task<Void> task = t.downloadModelIfNeeded(new DownloadConditions.Builder().build());
        task.addOnCompleteListener(x -> {
            try { t.close(); } catch (Exception ignored) { }
        });
        return task;
    }

    /** Bitmap'teki altyazı satırlarını okur ve okuma sırasıyla birleştirir. */
    String recognize(Bitmap bmp) throws Exception {
        // İlk çağrı OCR modelini belleğe yükler, yavaş telefonda birkaç saniye sürebilir
        Text result = Tasks.await(recognizer.process(InputImage.fromBitmap(bmp, 0)), 15, TimeUnit.SECONDS);
        return joinLines(result);
    }

    /** ML Kit sonucunu saf Java LineJoiner'a aktarır (filtreleme + sıralama orada, testli). */
    static String joinLines(Text t) {
        List<LineJoiner.Item> items = new ArrayList<>();
        for (Text.TextBlock b : t.getTextBlocks()) {
            for (Text.Line l : b.getLines()) {
                Rect r = l.getBoundingBox();
                if (r == null || l.getText() == null) continue;
                items.add(new LineJoiner.Item(l.getText(), r.left, r.top, r.bottom));
            }
        }
        return LineJoiner.join(items);
    }

    /** Türkçeye çevirir. Model hazır değilse null döner. */
    String translate(String text) throws Exception {
        if (!modelReady || text == null || text.isEmpty()) return null;
        synchronized (cache) {
            String hit = cache.get(text);
            if (hit != null) return hit;
        }
        // v1.0.2 hatası: 5 sn çok kısaydı, ilk çeviri (model belleğe yüklenirken) zaman aşımına düşüyordu
        String out = Tasks.await(translator.translate(text), 30, TimeUnit.SECONDS);
        if (out != null) {
            synchronized (cache) { cache.put(text, out); }
        }
        return out;
    }

    /** Model indikten sonra bir kez çağrılır: ilk gerçek altyazıda bekleme olmasın (bg iş parçacığı). */
    void warmUp() {
        try { Tasks.await(translator.translate("Hello."), 60, TimeUnit.SECONDS); } catch (Exception ignored) { }
    }

    /**
     * Ayar ekranındaki "Çeviriyi dene" için: gerekirse modeli indirir ve tek cümle çevirir.
     * Ekran yakalama ve OCR'dan bağımsız olduğu için sorunun çeviride mi olduğunu ayırır.
     * Arka plan iş parçacığından çağrılmalı.
     */
    static String testTranslate(String srcLang, String text) throws Exception {
        Translator t = Translation.getClient(new TranslatorOptions.Builder()
                .setSourceLanguage(resolveLang(srcLang))
                .setTargetLanguage(TranslateLanguage.TURKISH)
                .build());
        try {
            Tasks.await(t.downloadModelIfNeeded(new DownloadConditions.Builder().build()), 300, TimeUnit.SECONDS);
            return Tasks.await(t.translate(text), 60, TimeUnit.SECONDS);
        } finally {
            try { t.close(); } catch (Exception ignored) { }
        }
    }

    void close() {
        try { recognizer.close(); } catch (Exception ignored) { }
        try { translator.close(); } catch (Exception ignored) { }
    }
}
