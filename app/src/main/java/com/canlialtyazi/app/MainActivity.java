package com.canlialtyazi.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.TranslateRemoteModel;

import java.io.File;

/** Ayar ve başlatma ekranı. AndroidX kullanılmaz: sade, küçük APK. */
public class MainActivity extends Activity {

    private static final int REQ_CAPTURE = 1001;
    private static final int REQ_NOTIF = 1002;

    private TextView tvStatus, tvModel, tvTop, tvHeight, tvInterval, tvSize;
    private boolean startAfterNotifPrompt = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvStatus = findViewById(R.id.tvStatus);
        tvModel = findViewById(R.id.tvModel);
        tvTop = findViewById(R.id.tvTop);
        tvHeight = findViewById(R.id.tvHeight);
        tvInterval = findViewById(R.id.tvInterval);
        tvSize = findViewById(R.id.tvSize);

        Button btnOverlay = findViewById(R.id.btnOverlay);
        btnOverlay.setOnClickListener(v -> openOverlaySettings());

        setupLanguageSpinner();

        Button btnModel = findViewById(R.id.btnModel);
        btnModel.setOnClickListener(v -> downloadModel());

        // Tarama bölgesi ve diğer kaydırıcılar (SeekBar.setMin API 26 olduğu için ofsetli)
        bindSeek(R.id.sbTop, Prefs.TOP_PCT, Prefs.topPct(this), 20, 92, 1);
        bindSeek(R.id.sbHeight, Prefs.HEIGHT_PCT, Prefs.heightPct(this), 4, 40, 1);
        bindSeek(R.id.sbInterval, Prefs.INTERVAL_MS, Prefs.intervalMs(this), 300, 2000, 50);
        bindSeek(R.id.sbSize, Prefs.TEXT_SP, Prefs.textSp(this), 12, 32, 1);

        Button btnPreview = findViewById(R.id.btnPreview);
        btnPreview.setOnClickListener(v -> previewRegion());

        bindCheck(R.id.cbSentence, Prefs.SENTENCE_MODE, Prefs.sentenceMode(this));
        bindCheck(R.id.cbOriginal, Prefs.SHOW_ORIGINAL, Prefs.showOriginal(this));
        bindCheck(R.id.cbCase, Prefs.FIX_CASE, Prefs.fixCase(this));
        bindCheck(R.id.cbSecure, Prefs.SECURE_OVERLAY, Prefs.secureOverlay(this));
        bindCheck(R.id.cbDiag, Prefs.DIAG, Prefs.diag(this));

        Button btnTestTr = findViewById(R.id.btnTestTr);
        btnTestTr.setOnClickListener(v -> testTranslation());
        Button btnLastScan = findViewById(R.id.btnLastScan);
        btnLastScan.setOnClickListener(v -> showLastScan());

        Button btnResetPos = findViewById(R.id.btnResetPos);
        btnResetPos.setOnClickListener(v -> {
            Prefs.putInt(this, Prefs.OVERLAY_Y, -1);
            Toast.makeText(this, R.string.toast_pos_reset, Toast.LENGTH_SHORT).show();
        });

        Button btnStart = findViewById(R.id.btnStart);
        btnStart.setOnClickListener(v -> tryStart());
        Button btnStop = findViewById(R.id.btnStop);
        btnStop.setOnClickListener(v -> {
            startService(new Intent(this, CaptureService.class).setAction(CaptureService.ACTION_STOP));
            tvStatus.postDelayed(this::refreshStatus, 400);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        refreshModelState();
    }

    // ------------------------------------------------------------------ ayarlar

    private void setupLanguageSpinner() {
        Spinner sp = findViewById(R.id.spSource);
        ArrayAdapter<CharSequence> ad = ArrayAdapter.createFromResource(this,
                R.array.src_lang_names, android.R.layout.simple_spinner_item);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(ad);
        String cur = Prefs.srcLang(this);
        for (int i = 0; i < Prefs.LANG_CODES.length; i++) {
            if (Prefs.LANG_CODES[i].equals(cur)) sp.setSelection(i);
        }
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (pos < 0 || pos >= Prefs.LANG_CODES.length) return;
                String code = Prefs.LANG_CODES[pos];
                if (!code.equals(Prefs.srcLang(MainActivity.this))) {
                    Prefs.putStr(MainActivity.this, Prefs.SRC_LANG, code);
                    refreshModelState();
                    if (CaptureService.running) {
                        Toast.makeText(MainActivity.this, R.string.toast_restart_needed, Toast.LENGTH_LONG).show();
                    }
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });
    }

    private void bindSeek(int id, final String key, int value, final int min, final int max, final int step) {
        SeekBar sb = findViewById(id);
        sb.setMax((max - min) / step);
        sb.setProgress(Prefs.clamp((value - min) / step, 0, (max - min) / step));
        updateSeekLabel(key, value);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                int v = min + progress * step;
                updateSeekLabel(key, v);
                if (fromUser) Prefs.putInt(MainActivity.this, key, v);
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) { }

            @Override
            public void onStopTrackingTouch(SeekBar s) { }
        });
    }

    private void updateSeekLabel(String key, int v) {
        switch (key) {
            case Prefs.TOP_PCT: tvTop.setText(getString(R.string.label_top, v)); break;
            case Prefs.HEIGHT_PCT: tvHeight.setText(getString(R.string.label_height, v)); break;
            case Prefs.INTERVAL_MS: tvInterval.setText(getString(R.string.label_interval, v)); break;
            case Prefs.TEXT_SP: tvSize.setText(getString(R.string.label_size, v)); break;
            default: break;
        }
    }

    private void bindCheck(int id, final String key, boolean value) {
        CheckBox cb = findViewById(id);
        cb.setChecked(value);
        cb.setOnCheckedChangeListener((b, checked) -> Prefs.putBool(this, key, checked));
    }

    // ------------------------------------------------------------------ izinler

    private boolean hasOverlayPermission() {
        return Settings.canDrawOverlays(this);
    }

    private void openOverlaySettings() {
        if (hasOverlayPermission()) {
            Toast.makeText(this, R.string.toast_overlay_ok, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
        }
    }

    private void previewRegion() {
        if (!hasOverlayPermission()) {
            Toast.makeText(this, R.string.toast_need_overlay, Toast.LENGTH_LONG).show();
            openOverlaySettings();
            return;
        }
        OverlayManager.showRegionPreview(getApplicationContext(), Prefs.topPct(this), Prefs.heightPct(this), 6000);
        Toast.makeText(this, R.string.toast_preview, Toast.LENGTH_LONG).show();
    }

    // ------------------------------------------------------------------ model

    private void refreshModelState() {
        final String lang = Pipeline.resolveLang(Prefs.srcLang(this));
        RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel.class)
                .addOnSuccessListener(models -> {
                    boolean tr = false, src = TranslateLanguage.ENGLISH.equals(lang);
                    for (TranslateRemoteModel m : models) {
                        if (TranslateLanguage.TURKISH.equals(m.getLanguage())) tr = true;
                        if (lang.equals(m.getLanguage())) src = true;
                    }
                    tvModel.setText(tr && src ? R.string.model_ready : R.string.model_missing);
                })
                .addOnFailureListener(e -> tvModel.setText(R.string.model_unknown));
    }

    private void downloadModel() {
        tvModel.setText(R.string.model_downloading);
        Pipeline.downloadModel(Prefs.srcLang(this))
                .addOnSuccessListener(v -> {
                    tvModel.setText(R.string.model_ready);
                    Toast.makeText(this, R.string.model_ready, Toast.LENGTH_SHORT).show();
                })
                .addOnFailureListener(e -> tvModel.setText(getString(R.string.model_fail, String.valueOf(e.getMessage()))));
    }

    // ------------------------------------------------------------------ sorun giderme

    /** Çeviriyi ekran yakalama/OCR olmadan dener: sorun çeviride mi, okumada mı ayırır. */
    private void testTranslation() {
        final TextView out = findViewById(R.id.tvTestResult);
        final EditText et = findViewById(R.id.etTest);
        final String text = et.getText().toString().trim();
        if (text.isEmpty()) return;
        final String lang = Prefs.srcLang(this);
        out.setText(R.string.test_running);
        new Thread(() -> {
            long t0 = SystemClock.uptimeMillis();
            String msg;
            try {
                String tr = Pipeline.testTranslate(lang, text);
                msg = getString(R.string.test_ok, SystemClock.uptimeMillis() - t0, tr);
            } catch (Exception e) {
                Throwable c = e.getCause() != null ? e.getCause() : e;
                msg = getString(R.string.test_fail, c.getClass().getSimpleName() + ": " + c.getMessage());
            }
            final String m = msg;
            runOnUiThread(() -> {
                out.setText(m);
                refreshModelState();
            });
        }, "ceviri-testi").start();
    }

    /** Servisin en son taradığı şeridi gösterir (yanlış bölge / siyah görüntü teşhisi). */
    private void showLastScan() {
        ImageView iv = findViewById(R.id.ivLastScan);
        TextView info = findViewById(R.id.tvLastScan);
        File f = new File(getFilesDir(), CaptureService.SNAP_FILE);
        Bitmap b = f.exists() ? BitmapFactory.decodeFile(f.getAbsolutePath()) : null;
        if (b == null) {
            iv.setVisibility(View.GONE);
            info.setText(R.string.last_scan_none);
            return;
        }
        iv.setImageBitmap(b);
        iv.setVisibility(View.VISIBLE);
        info.setText(R.string.last_scan_info);
    }

    // ------------------------------------------------------------------ başlat

    private void tryStart() {
        if (CaptureService.running) {
            Toast.makeText(this, R.string.toast_already, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!hasOverlayPermission()) {
            Toast.makeText(this, R.string.toast_need_overlay, Toast.LENGTH_LONG).show();
            openOverlaySettings();
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !startAfterNotifPrompt) {
            startAfterNotifPrompt = true;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
            return;
        }
        requestCapture();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIF) {
            // Bildirim izni verilmese de çalışır; sadece bildirim görünmez
            requestCapture();
        }
    }

    private void requestCapture() {
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        // Android 14+: her oturum için yeni izin isteği zorunlu (eski Intent tekrar kullanılamaz)
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_CAPTURE) return;
        if (resultCode != RESULT_OK || data == null) {
            Toast.makeText(this, R.string.toast_capture_denied, Toast.LENGTH_LONG).show();
            return;
        }
        Intent svc = new Intent(this, CaptureService.class)
                .setAction(CaptureService.ACTION_START)
                .putExtra(CaptureService.EXTRA_CODE, resultCode)
                .putExtra(CaptureService.EXTRA_DATA, data);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc);
        else startService(svc);
        Toast.makeText(this, R.string.toast_started, Toast.LENGTH_LONG).show();
        tvStatus.postDelayed(this::refreshStatus, 600);
    }

    private void refreshStatus() {
        tvStatus.setText(CaptureService.running ? R.string.status_running : R.string.status_stopped);
    }
}
