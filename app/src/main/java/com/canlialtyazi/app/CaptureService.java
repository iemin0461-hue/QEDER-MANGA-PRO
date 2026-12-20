package com.canlialtyazi.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;

/**
 * Ön plan servisi: ekranı yakalar, alt şeritteki İngilizce altyazıyı okur,
 * Türkçeye çevirip balonda gösterir.
 *
 * Android 14+ kuralları uygulanmıştır:
 *  - getMediaProjection() öncesi startForeground(type=mediaProjection)
 *  - createVirtualDisplay() öncesi registerCallback()
 *  - VirtualDisplay bir kez oluşturulur, boyut değişince resize()+setSurface()
 */
public class CaptureService extends Service implements OverlayManager.Callbacks {

    private static final String TAG = "CanliAltyazi";
    public static final String ACTION_START = "com.canlialtyazi.app.START";
    public static final String ACTION_STOP = "com.canlialtyazi.app.STOP";
    public static final String ACTION_TOGGLE = "com.canlialtyazi.app.TOGGLE";
    public static final String EXTRA_CODE = "code";
    public static final String EXTRA_DATA = "data";

    private static final String CHANNEL_ID = "canli_altyazi";
    private static final int NOTIF_ID = 4242;
    private static final int MAX_SHORT_SIDE = 720;   // OCR için yeterli, pil dostu
    private static final long FORCE_OCR_MS = 2500;   // değişim olmasa da ara ara oku
    private static final int DIFF_THRESHOLD = 12;

    static volatile boolean running = false;

    private boolean started = false;
    private volatile boolean paused = false;
    private volatile boolean forceRetranslate = false;

    private Handler main;
    private HandlerThread thread;
    private Handler bg;

    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader reader;
    private int capW, capH, dpi;

    private OverlayManager overlay;
    private Pipeline pipeline;
    private SubtitleAssembler assembler;
    private final FrameDiff diff = new FrameDiff(48, 6);

    // Yalnızca bg iş parçacığında kullanılır
    private byte[] regionBytes;
    private Bitmap regionBmp;
    private long lastOcrAt = 0;
    private boolean lastFragEmpty = true;
    private int lastTop = -1, lastHeight = -1;
    private String lastShown = null;
    private long lastSnapAt = 0;
    private int blackFrames = 0;

    // Tanı satırı parçaları (bg yazar, ana iş parçacığı gösterir)
    private volatile String dFrame = "\u2014", dOcr = "\u2014", dModel, dTr = "\u2014";
    private String lastDiagLine = "";

    // Yalnızca ana iş parçacığında kullanılır
    private int appliedTextSp = -1;
    private boolean appliedShowOrig = false;
    private boolean appliedDiag = true;

    /** Son taranan bölge buraya kaydedilir; ayar ekranından görülebilir. */
    static final String SNAP_FILE = "son_tarama.png";

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : null;
        if (ACTION_STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (ACTION_TOGGLE.equals(action)) {
            if (started) onPauseToggle();
            return START_NOT_STICKY;
        }
        if (started) return START_NOT_STICKY;
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }

        // 1) Önce ön plan servisi (Android 14+ zorunlu sıra)
        startInForeground();

        // 2) Ekran yakalama izni
        int code = intent.getIntExtra(EXTRA_CODE, 0);
        Intent data = getDataExtra(intent);
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        try {
            projection = (data != null) ? mpm.getMediaProjection(code, data) : null;
        } catch (Exception e) {
            Log.w(TAG, "getMediaProjection", e);
            projection = null;
        }
        if (projection == null) {
            Toast.makeText(this, R.string.err_projection, Toast.LENGTH_LONG).show();
            stopSelf();
            return START_NOT_STICKY;
        }

        started = true;
        running = true;
        main = new Handler(Looper.getMainLooper());
        thread = new HandlerThread("altyazi-tarama");
        thread.start();
        bg = new Handler(thread.getLooper());

        // 3) Callback, sanal ekrandan ÖNCE
        projection.registerCallback(new ProjectionCallback(), main);
        try {
            setupCapture();
        } catch (Exception e) {
            Log.w(TAG, "setupCapture", e);
            Toast.makeText(this, R.string.err_projection, Toast.LENGTH_LONG).show();
            stopSelf();
            return START_NOT_STICKY;
        }

        // 4) Balon
        overlay = new OverlayManager(this, this);
        appliedTextSp = Prefs.textSp(this);
        appliedShowOrig = Prefs.showOriginal(this);
        appliedDiag = Prefs.diag(this);
        dModel = getString(R.string.diag_model_loading);
        try {
            overlay.show(Prefs.secureOverlay(this), appliedTextSp, defaultOverlayY(), appliedShowOrig, appliedDiag);
            overlay.setText(getString(R.string.overlay_starting), null);
        } catch (Exception e) {
            Log.w(TAG, "overlay", e);
            Toast.makeText(this, R.string.err_overlay, Toast.LENGTH_LONG).show();
            stopSelf();
            return START_NOT_STICKY;
        }

        // 5) OCR + çeviri
        pipeline = new Pipeline(Prefs.srcLang(this));
        assembler = new SubtitleAssembler(Prefs.sentenceMode(this), Prefs.clearAfterMs(this));
        final Pipeline pl = pipeline;
        pipeline.prepareModel(
                () -> {
                    dModel = getString(R.string.diag_model_ok);
                    // Modeli belleğe ısıt, sonra ekrandaki altyazıyı hemen çevir
                    if (bg != null) bg.post(() -> { pl.warmUp(); forceRetranslate = true; });
                    if (overlay != null && lastShown == null) overlay.setText(getString(R.string.overlay_ready), null);
                    postDiag();
                },
                err -> {
                    dModel = getString(R.string.diag_model_fail, err);
                    if (overlay != null) overlay.setText(getString(R.string.overlay_model_fail, err), null);
                    postDiag();
                });

        bg.postDelayed(tick, 400);
        return START_NOT_STICKY;
    }

    private int defaultOverlayY() {
        int saved = Prefs.overlayY(this);
        if (saved >= 0) return saved;
        int screenH = OverlayManager.realScreenSize(this)[1];
        float d = getResources().getDisplayMetrics().density;
        // Tarama bölgesinin hemen üstü: orijinal altyazının üstünü kapatmasın
        return Math.max(0, (int) (screenH * Prefs.topPct(this) / 100f - 150 * d));
    }

    @SuppressWarnings("deprecation")
    private Intent getDataExtra(Intent intent) {
        if (Build.VERSION.SDK_INT >= 33) return intent.getParcelableExtra(EXTRA_DATA, Intent.class);
        return intent.getParcelableExtra(EXTRA_DATA);
    }

    // ------------------------------------------------------------------ bildirim

    @SuppressWarnings("deprecation")
    private void startInForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID,
                    getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent stopPi = PendingIntent.getService(this, 1,
                new Intent(this, CaptureService.class).setAction(ACTION_STOP), piFlags);
        PendingIntent togglePi = PendingIntent.getService(this, 2,
                new Intent(this, CaptureService.class).setAction(ACTION_TOGGLE), piFlags);
        PendingIntent openPi = PendingIntent.getActivity(this, 3,
                new Intent(this, MainActivity.class), piFlags);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(getString(R.string.notif_title))
                .setContentText(getString(R.string.notif_text))
                .setContentIntent(openPi)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, getString(R.string.notif_pause), togglePi).build())
                .addAction(new Notification.Action.Builder(null, getString(R.string.notif_stop), stopPi).build());
        Notification n = b.build();

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    // ------------------------------------------------------------------ yakalama

    private void setupCapture() {
        int[] scr = OverlayManager.realScreenSize(this);
        dpi = getResources().getDisplayMetrics().densityDpi;
        computeCapSize(scr[0], scr[1]);
        reader = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 2);
        virtualDisplay = projection.createVirtualDisplay("CanliAltyazi", capW, capH, dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.getSurface(), null, bg);
    }

    private void computeCapSize(int w, int h) {
        float s = Math.min(1f, (float) MAX_SHORT_SIDE / Math.max(1, Math.min(w, h)));
        capW = Math.max(2, Math.round(w * s) & ~1);
        capH = Math.max(2, Math.round(h * s) & ~1);
    }

    /** Ekran döndüğünde ya da paylaşılan uygulama penceresi boyut değiştirdiğinde (bg iş parçacığı). */
    private void resizeCapture(int w, int h) {
        if (virtualDisplay == null || w <= 0 || h <= 0) return;
        int oldW = capW, oldH = capH;
        computeCapSize(w, h);
        if (capW == oldW && capH == oldH) return;
        ImageReader old = reader;
        ImageReader fresh = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 2);
        virtualDisplay.resize(capW, capH, dpi);
        virtualDisplay.setSurface(fresh.getSurface());
        reader = fresh;
        if (old != null) old.close();
        regionBmp = null;
        regionBytes = null;
        diff.reset();
        Log.i(TAG, "resize " + capW + "x" + capH);
    }

    private final class ProjectionCallback extends MediaProjection.Callback {
        @Override
        public void onStop() {
            // Kullanıcı sistemden paylaşımı durdurdu
            stopSelf();
        }

        @Override
        public void onCapturedContentResize(int width, int height) {
            if (bg != null) bg.post(() -> resizeCapture(width, height));
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Android 14+ onCapturedContentResize ile gelir; eski sürümlerde dönmeyi burada yakala
        if (Build.VERSION.SDK_INT < 34 && bg != null) {
            final int[] scr = OverlayManager.realScreenSize(this);
            bg.post(() -> resizeCapture(scr[0], scr[1]));
        }
    }

    /**
     * Tarama bölgesini sıkışık RGBA baytlarına kopyalar.
     * @return 1 = bölge değişti, 0 = aynı, -1 = kare yok
     */
    private int grabRegion(int topPct, int heightPct) {
        ImageReader r = reader;
        if (r == null) return -1;
        Image img = null;
        try {
            img = r.acquireLatestImage();
            if (img == null) return -1;
            Image.Plane plane = img.getPlanes()[0];
            ByteBuffer buf = plane.getBuffer();
            int pixelStride = plane.getPixelStride();
            int rowStride = plane.getRowStride();
            int w = img.getWidth(), h = img.getHeight();
            if (pixelStride != 4) return -1;

            int top = Prefs.clamp((int) (h * topPct / 100f), 0, h - 1);
            int rh = Prefs.clamp((int) (h * heightPct / 100f), 1, h - top);
            int rowBytes = w * 4;
            int need = rowBytes * rh;
            if (regionBytes == null || regionBytes.length != need) {
                regionBytes = new byte[need];
                diff.reset();
            }
            for (int y = 0; y < rh; y++) {
                buf.position((top + y) * rowStride);
                buf.get(regionBytes, y * rowBytes, rowBytes);
            }
            if (regionBmp == null || regionBmp.getWidth() != w || regionBmp.getHeight() != rh) {
                regionBmp = Bitmap.createBitmap(w, rh, Bitmap.Config.ARGB_8888);
            }
            regionBmp.copyPixelsFromBuffer(ByteBuffer.wrap(regionBytes, 0, need));
            int[] sig = diff.signature(regionBytes, w, rh);
            if (FrameDiff.isBlack(sig)) {
                blackFrames++;
                dFrame = getString(R.string.diag_frame_black);
            } else {
                blackFrames = 0;
                dFrame = getString(R.string.diag_frame_ok, w, rh);
            }
            return diff.changed(sig, DIFF_THRESHOLD) ? 1 : 0;
        } catch (Exception e) {
            Log.w(TAG, "grab", e);
            return -1;
        } finally {
            if (img != null) img.close();
        }
    }

    // ------------------------------------------------------------------ döngü

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            try {
                step();
            } catch (Throwable t) {
                Log.w(TAG, "step", t);
            } finally {
                if (running && bg != null) bg.postDelayed(this, Prefs.intervalMs(CaptureService.this));
            }
        }
    };

    private void step() throws Exception {
        syncStyle();
        if (paused || pipeline == null) return;

        int top = Prefs.topPct(this);
        int height = Prefs.heightPct(this);
        if (top != lastTop || height != lastHeight) {
            lastTop = top;
            lastHeight = height;
            diff.reset();
        }
        assembler.setSentenceMode(Prefs.sentenceMode(this));
        assembler.setClearAfterMs(Prefs.clearAfterMs(this));

        long now = SystemClock.uptimeMillis();
        int state = grabRegion(top, height);
        if (state < 0) return;

        // Görüntü simsiyahsa OCR'ın anlamı yok: kullanıcıya nedenini söyle
        if (blackFrames >= 3) {
            if (blackFrames == 3) {
                final String hint = getString(Prefs.secureOverlay(this) ? R.string.hint_black_secure : R.string.hint_black_drm);
                main.post(() -> { if (overlay != null && !paused) overlay.setText(hint, null); });
                lastShown = null;
            }
            saveSnapshot(now);
            postDiag();
            return;
        }

        String cur;
        if (state == 0 && now - lastOcrAt < FORCE_OCR_MS && !forceRetranslate) {
            // Bölge aynı: OCR yok. Altyazı daha önce kaybolduysa temizleme zamanlayıcısını ilerlet.
            if (!lastFragEmpty) return;
            cur = assembler.feed("", now);
        } else {
            lastOcrAt = now;
            saveSnapshot(now);
            long t0 = SystemClock.uptimeMillis();
            String frag;
            try {
                frag = TextUtil.clean(pipeline.recognize(regionBmp));
            } catch (Exception e) {
                dOcr = getString(R.string.diag_error, shortErr(e));
                postDiag();
                return;
            }
            long ocrMs = SystemClock.uptimeMillis() - t0;
            lastFragEmpty = !TextUtil.looksLikeText(frag);
            dOcr = lastFragEmpty ? getString(R.string.diag_ocr_none, ocrMs)
                    : getString(R.string.diag_ocr_text, ellipsize(frag, 22), ocrMs);
            cur = assembler.feed(frag, now);
        }
        if (cur == null && forceRetranslate && assembler.hasText()) {
            cur = assembler.current();
            lastShown = null;
        }
        forceRetranslate = false;
        postDiag();
        if (cur == null) return;

        if (cur.isEmpty()) {
            lastShown = null;
            main.post(() -> { if (overlay != null) overlay.setIdle(); });
            return;
        }
        if (cur.equals(lastShown)) return;

        String text = (Prefs.fixCase(this) && TextUtil.isMostlyUpper(cur))
                ? TextUtil.sentenceCase(cur, Prefs.srcLang(this)) : cur;
        String tr = null;
        if (pipeline.modelReady) {
            long t0 = SystemClock.uptimeMillis();
            try {
                tr = pipeline.translate(text);
                dTr = getString(R.string.diag_tr_ok, SystemClock.uptimeMillis() - t0);
            } catch (Exception e) {
                // v1.0.2 hatası: burada "gösterildi" işaretlenip bir daha denenmiyordu.
                // Artık işaretlenmiyor; sonraki taramada aynı metin yeniden denenir.
                dTr = getString(R.string.diag_error, shortErr(e));
                tr = null;
                forceRetranslate = true;   // bir sonraki taramada tekrar dene
            }
        } else {
            dTr = getString(R.string.diag_tr_wait);
        }
        postDiag();

        final String shownMain = tr != null ? tr : getString(R.string.overlay_model_wait, text);
        final String shownOrig = text;
        if (tr != null) lastShown = cur;   // yalnızca başarılı çeviri "gösterildi" sayılır
        main.post(() -> {
            if (overlay != null && !paused) overlay.setText(shownMain, shownOrig);
        });
    }

    private static String shortErr(Exception e) {
        Throwable t = e;
        if (t.getCause() != null) t = t.getCause();
        String m = t.getClass().getSimpleName();
        if (t.getMessage() != null) m += ": " + t.getMessage();
        return ellipsize(m, 40);
    }

    private static String ellipsize(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "\u2026";
    }

    /** Tanı satırını balona yazar (yalnızca değiştiyse). */
    private void postDiag() {
        if (main == null) return;
        final String line = getString(R.string.diag_line, dFrame, dOcr, dModel, dTr);
        if (line.equals(lastDiagLine)) return;
        lastDiagLine = line;
        main.post(() -> { if (overlay != null) overlay.setDiag(line); });
    }

    /** En fazla 3 sn'de bir, taranan bölgeyi PNG olarak kaydeder (ayar ekranında "Son tarama"). */
    private void saveSnapshot(long now) {
        if (regionBmp == null || now - lastSnapAt < 3000) return;
        lastSnapAt = now;
        File f = new File(getFilesDir(), SNAP_FILE);
        File tmp = new File(getFilesDir(), SNAP_FILE + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            regionBmp.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (Exception e) {
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(f);
    }

    /** Ayar ekranında yazı boyutu / orijinali göster değişirse balona uygula. */
    private void syncStyle() {
        final int sp = Prefs.textSp(this);
        final boolean orig = Prefs.showOriginal(this);
        final boolean dg = Prefs.diag(this);
        if (sp == appliedTextSp && orig == appliedShowOrig && dg == appliedDiag) return;
        main.post(() -> {
            appliedTextSp = sp;
            appliedShowOrig = orig;
            appliedDiag = dg;
            if (overlay != null) overlay.applyStyle(sp, orig, dg);
        });
    }

    // ------------------------------------------------------------------ balon düğmeleri

    @Override
    public void onPauseToggle() {
        paused = !paused;
        if (!paused) {
            lastShown = null;
            if (bg != null) bg.post(() -> { if (assembler != null) assembler.reset(); diff.reset(); });
        }
        if (main != null) main.post(() -> { if (overlay != null) overlay.setPaused(paused); });
    }

    @Override
    public void onClose() {
        stopSelf();
    }

    // ------------------------------------------------------------------ kapanış

    @Override
    public void onDestroy() {
        running = false;
        started = false;
        if (overlay != null) {
            overlay.remove();
            overlay = null;
        }
        final VirtualDisplay vd = virtualDisplay;
        final ImageReader rd = reader;
        final Pipeline pl = pipeline;
        virtualDisplay = null;
        reader = null;
        pipeline = null;
        if (bg != null) {
            bg.removeCallbacksAndMessages(null);
            // Kaynakları tarama iş parçacığında bırak: o an süren OCR ile çakışmasın
            bg.post(() -> {
                try { if (vd != null) vd.release(); } catch (Exception ignored) { }
                try { if (rd != null) rd.close(); } catch (Exception ignored) { }
                if (pl != null) pl.close();
            });
            thread.quitSafely();
            bg = null;
        }
        if (projection != null) {
            try { projection.stop(); } catch (Exception ignored) { }
            projection = null;
        }
        super.onDestroy();
    }
}
