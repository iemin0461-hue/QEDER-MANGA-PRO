package com.qeder.baloncuk;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.qeder.baloncuk.core.Bubble;
import com.qeder.baloncuk.core.IRect;
import com.qeder.baloncuk.core.TextLine;

import java.io.OutputStream;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Okuyucu ekranı: sayfa gösterimi, arka planda çeviri, balon kartı, bölge çevirisi, dışa aktarma. */
public final class ReaderActivity extends Activity implements ReaderView.Listener, ReaderView.Provider, PageWorker.Host {

    private static final int REQ_SAVE_PAGE = 11, REQ_CBZ = 12;

    private Prefs prefs;
    private Library lib;
    private Handler ui;
    private Sources.Spec spec;
    private boolean persist;
    private volatile Chapter chapter;
    private PageWorker worker;
    private LruCache<String, Bitmap> cache;
    private ExecutorService decodeExec;
    private final Set<Integer> decoding = Collections.synchronizedSet(new HashSet<>());
    private final Set<Integer> inFlightT = Collections.synchronizedSet(new HashSet<>());
    private final Set<Integer> failedT = Collections.synchronizedSet(new HashSet<>());
    private volatile boolean holdOriginal;
    private volatile int currentPage;
    private volatile boolean rtl = true;
    private String script, lang;
    private String drawSig, transSig;
    private boolean destroyed;
    private TextToSpeech tts;

    // Arayüz
    private ReaderView view;
    private LinearLayout topBar, bottomBar, card;
    private TextView titleTv, langTv, statusTv, pageTv, nextChip, loadingTv, pill;
    private String statusText = "";
    private View loading;
    private SeekBar seek;
    private TextView translateChip, mapChip;
    private int cardPage = -1;
    private Bubble cardBubble;
    private final Paint mapPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mapText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Runnable clearStatus = () -> {
        statusText = "";
        if (statusTv != null) statusTv.setText("");
        updatePill();
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        lib = new Library(this);
        ui = new Handler(Looper.getMainLooper());
        drawSig = prefs.drawSig();
        transSig = prefs.translationSig();
        int maxKb = (int) Math.min(Integer.MAX_VALUE, Runtime.getRuntime().maxMemory() / 1024 / 4);
        cache = new LruCache<String, Bitmap>(Math.max(32 * 1024, maxKb)) {
            @Override
            protected int sizeOf(String k, Bitmap v) {
                return v.getByteCount() / 1024;
            }
        };
        decodeExec = Executors.newFixedThreadPool(2);
        mapPaint.setStyle(Paint.Style.STROKE);
        mapPaint.setStrokeWidth(3f);
        mapText.setColor(0xFFFF3366);
        mapText.setTextSize(14 * getResources().getDisplayMetrics().density);
        mapText.setFakeBoldText(true);

        spec = Library.from(getIntent());
        persist = getIntent().getBooleanExtra("persist", false);
        if (spec == null) spec = specFromView(getIntent());
        buildUi();
        applyWindowPrefs();
        if (spec == null) {
            showError("Açılacak dosya bulunamadı");
            return;
        }
        titleTv.setText(spec.title);
        loadChapter();
    }

    /** Dosya yöneticisinden "Birlikte aç" ile gelen CBZ/ZIP/PDF/resim. */
    private Sources.Spec specFromView(Intent it) {
        Uri u = it.getData();
        if (u == null) return null;
        String mime = it.getType();
        if (mime == null) mime = getContentResolver().getType(u);
        String name = Sources.displayName(this, u);
        Sources.Spec s = new Sources.Spec();
        s.title = Sources.stripExt(name);
        s.uri = u.toString();
        String m = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        if (m.contains("pdf") || Sources.isPdfName(name)) s.type = Sources.T_PDF;
        else if (m.startsWith("image/") || Sources.isImageName(name)) {
            s.type = Sources.T_IMAGES;
            s.uris = new java.util.ArrayList<>();
            s.uris.add(u.toString());
        } else s.type = Sources.T_ZIP;
        return s;
    }

    // ---------------- Arayüz ----------------

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        view = new ReaderView(this);
        view.setListener(this);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));

        int p = Ui.dp(this, 10);
        // Üst çubuk
        topBar = Ui.col(this);
        topBar.setBackgroundColor(0xE6101018);
        topBar.setPadding(p, Ui.dp(this, 26), p, p);
        LinearLayout r1 = Ui.row(this);
        TextView back = Ui.chip(this, "←", v -> finish());
        r1.addView(back);
        titleTv = Ui.text(this, "", 16, Ui.TEXT, true);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setPadding(p, 0, p, 0);
        r1.addView(titleTv, Ui.weight(1));
        langTv = Ui.chip(this, "🌐 Algılanıyor", v -> showLangMenu(v));
        r1.addView(langTv);
        topBar.addView(r1);
        statusTv = Ui.text(this, "", 12, Ui.ACCENT2, false);
        statusTv.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), 0, 0);
        statusTv.setSingleLine(true);
        statusTv.setEllipsize(TextUtils.TruncateAt.END);
        topBar.addView(statusTv);
        root.addView(topBar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
        statusTv.setOnClickListener(v -> showDiagnostics());

        // Çubuklar gizliyken de görünen durum hapı (hata ve ilerleme kaybolmasın)
        pill = Ui.text(this, "", 12, Ui.TEXT, false);
        pill.setMaxLines(3);
        pill.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        pill.setVisibility(View.GONE);
        pill.setOnClickListener(v -> showDiagnostics());
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        plp.setMargins(Ui.dp(this, 16), Ui.dp(this, 30), Ui.dp(this, 16), 0);
        root.addView(pill, plp);

        // Alt çubuk
        bottomBar = Ui.col(this);
        bottomBar.setBackgroundColor(0xE6101018);
        bottomBar.setPadding(p, p, p, Ui.dp(this, 18));
        LinearLayout sr = Ui.row(this);
        seek = new SeekBar(this);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int v, boolean fromUser) {
                if (fromUser) pageTv.setText((v + 1) + " / " + view.count());
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) { }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                view.setPage(s.getProgress());
            }
        });
        sr.addView(seek, Ui.weight(1));
        pageTv = Ui.text(this, "", 13, Ui.TEXT, false);
        pageTv.setPadding(p, 0, 0, 0);
        sr.addView(pageTv);
        bottomBar.addView(sr);
        LinearLayout br = Ui.row(this);
        br.setPadding(0, Ui.dp(this, 8), 0, 0);
        translateChip = Ui.chip(this, "", v -> toggleTranslate());
        mapChip = Ui.chip(this, "", v -> toggleMap());
        TextView region = Ui.chip(this, "✂ Bölge", v -> startRegion());
        TextView modeChip = Ui.chip(this, "📖 Mod", this::showModeMenu);
        TextView menu = Ui.chip(this, "⋮", this::showMainMenu);
        TextView[] chips = {translateChip, region, mapChip, modeChip, menu};
        for (int i = 0; i < chips.length; i++) {
            LinearLayout.LayoutParams lp = Ui.weight(i == chips.length - 1 ? 0.6f : 1f);
            lp.setMargins(Ui.dp(this, 3), 0, Ui.dp(this, 3), 0);
            br.addView(chips[i], lp);
        }
        bottomBar.addView(br);
        nextChip = Ui.chip(this, "Sonraki bölüm ▶", v -> openNext());
        nextChip.setBackground(Ui.round(Ui.ACCENT, Ui.dp(this, 10)));
        nextChip.setTextColor(0xFF1A0010);
        nextChip.setVisibility(View.GONE);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-1, -2);
        nlp.setMargins(0, Ui.dp(this, 8), 0, 0);
        bottomBar.addView(nextChip, nlp);
        root.addView(bottomBar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        // Balon kartı
        card = Ui.col(this);
        card.setBackground(Ui.round(0xF21E1E2A, Ui.dp(this, 16)));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        card.setVisibility(View.GONE);
        card.setClickable(true);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        clp.setMargins(Ui.dp(this, 10), 0, Ui.dp(this, 10), Ui.dp(this, 24));
        root.addView(card, clp);

        // Yükleniyor
        LinearLayout ld = Ui.col(this);
        ld.setGravity(Gravity.CENTER);
        ProgressBar pb = new ProgressBar(this);
        ld.addView(pb);
        loadingTv = Ui.text(this, "Açılıyor…", 14, Ui.TEXT, false);
        loadingTv.setGravity(Gravity.CENTER);
        loadingTv.setPadding(p * 2, p, p * 2, 0);
        ld.addView(loadingTv);
        loading = ld;
        root.addView(ld, new FrameLayout.LayoutParams(-1, -1));

        setContentView(root);
        updateChips();
        final int base = Ui.dp(this, 10);
        Ui.onInsets(root, (top, bottom) -> {
            topBar.setPadding(base, Math.max(top, Ui.dp(this, 16)) + Ui.dp(this, 4), base, base);
            bottomBar.setPadding(base, base, base, bottom + Ui.dp(this, 12));
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) card.getLayoutParams();
            lp.bottomMargin = bottom + Ui.dp(this, 20);
            card.setLayoutParams(lp);
            FrameLayout.LayoutParams pl = (FrameLayout.LayoutParams) pill.getLayoutParams();
            pl.topMargin = Math.max(top, Ui.dp(this, 12)) + Ui.dp(this, 8);
            pill.setLayoutParams(pl);
        });
    }

    private void updateChips() {
        translateChip.setText(prefs.translateOn() ? "🌐 Çeviri" : "🌐 Orijinal");
        translateChip.setBackground(Ui.round(prefs.translateOn() ? 0x66FF7AA8 : 0x33FFFFFF, Ui.dp(this, 10)));
        mapChip.setText("🗺 Harita");
        mapChip.setBackground(Ui.round(prefs.showMap() ? 0x667AD7FF : 0x33FFFFFF, Ui.dp(this, 10)));
    }

    @SuppressWarnings("deprecation")
    private void setBars(boolean show) {
        topBar.setVisibility(show ? View.VISIBLE : View.GONE);
        bottomBar.setVisibility(show ? View.VISIBLE : View.GONE);
        View d = getWindow().getDecorView();
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
        if (!show) {
            flags |= View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        }
        d.setSystemUiVisibility(flags);
        updatePill();
    }

    private void updatePill() {
        if (pill == null) return;
        boolean show = !barsVisible() && statusText != null && !statusText.isEmpty();
        pill.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        pill.setText(statusText);
        boolean err = statusText.startsWith("⚠");
        pill.setBackground(Ui.round(err ? 0xEEB3261E : 0xCC101018, Ui.dp(this, 14)));
    }

    private boolean barsVisible() {
        return topBar.getVisibility() == View.VISIBLE;
    }

    private void applyWindowPrefs() {
        if (prefs.keepScreen()) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view.setNight(prefs.night());
    }

    private void showError(String msg) {
        loading.setVisibility(View.VISIBLE);
        loadingTv.setText("⚠ " + msg + "\n\nGeri dönmek için ← düğmesine dokun.");
        setBars(true);
    }

    // ---------------- Bölüm yükleme ----------------

    private void loadChapter() {
        loading.setVisibility(View.VISIBLE);
        setBars(true);
        final Sources.Spec s = spec;
        final boolean split = prefs.splitSpreads();
        final String mode = prefs.readMode();
        final boolean rtlGuess = !Prefs.MODE_LTR.equals(mode);
        new Thread(() -> {
            try {
                Chapter ch = Chapter.build(this, s, split, rtlGuess, msg -> ui.post(() -> loadingTv.setText(msg)));
                ui.post(() -> {
                    if (destroyed) {
                        ch.close();
                        return;
                    }
                    onChapterReady(ch);
                });
            } catch (Throwable t) {
                ui.post(() -> showError("Açılamadı: " + PageWorker.describe(t)));
            }
        }, "baloncuk-open").start();
    }

    private void onChapterReady(Chapter ch) {
        chapter = ch;
        loading.setVisibility(View.GONE);
        worker = new PageWorker(this, this, prefs, ch.count());
        // Dil hafızası: bu bölüm daha önce açıldıysa veya önceki bölümden geldiyse yoklama yapma
        String[] known = lib.loadLang(ch.key);
        String exS = getIntent().getStringExtra("script"), exL = getIntent().getStringExtra("lang");
        if (known == null && exS != null) known = new String[]{exS, exL};
        if (known != null && "auto".equals(prefs.srcLang())) {
            worker.ocr.setKnownLanguage(known[0], known[1]);
            script = known[0];
            lang = known[1];
        }
        updateLangBadge();
        applyMode();
        view.setProvider(this);
        int start = 0;
        Library.Item it = lib.find(ch.key);
        if (it != null && it.total == ch.count()) start = it.page;
        seek.setMax(Math.max(0, ch.count() - 1));
        view.setPage(start);
        if (persist) lib.touch(spec, start, ch.count(), lang);
        ui.postDelayed(() -> {
            if (!destroyed && card.getVisibility() != View.VISIBLE) setBars(false);
        }, 1800);
    }

    private void applyMode() {
        String m = prefs.readMode();
        int vm;
        if (Prefs.MODE_RTL.equals(m)) vm = ReaderView.RTL;
        else if (Prefs.MODE_LTR.equals(m)) vm = ReaderView.LTR;
        else if (Prefs.MODE_WEBTOON.equals(m)) vm = ReaderView.WEBTOON;
        else {
            // Otomatik: uzun şerit -> webtoon; Korece (manhwa) -> soldan sağa; diğerleri manga (sağdan sola).
            // Çince çoğunlukla Japon mangasının çevirisidir (dikey yazı): sağdan sola kalır.
            if (chapter != null && chapter.hasSlices) vm = ReaderView.WEBTOON;
            else if ("ko".equals(lang)) vm = ReaderView.LTR;
            else vm = ReaderView.RTL;
        }
        rtl = vm != ReaderView.LTR;
        view.setMode(vm, prefs.fitWidth());
    }

    private void updateLangBadge() {
        String forced = prefs.srcLang();
        if (!"auto".equals(forced)) langTv.setText(Ui.flag(forced) + " " + Ui.langName(forced) + " (sabit)");
        else if (lang == null) langTv.setText("🌐 Algılanıyor");
        else langTv.setText(Ui.flag(lang) + " " + Ui.langName(lang));
    }

    // ---------------- Provider ----------------

    @Override
    public int count() {
        Chapter c = chapter;
        return c == null ? 0 : c.count();
    }

    @Override
    public float aspect(int i) {
        return chapter.get(i).aspect();
    }

    @Override
    public Bitmap bitmap(int i) {
        if (prefs.translateOn() && !holdOriginal) {
            Bitmap t = cache.get("t" + i);
            if (t != null) return t;
            if (worker != null && !failedT.contains(i) && inFlightT.add(i)) worker.request(i);
        }
        Bitmap o = cache.get("o" + i);
        if (o == null) requestDecode(i);
        return o;
    }

    private void requestDecode(int i) {
        final Chapter ch = chapter;
        if (ch == null || i < 0 || i >= ch.count() || !decoding.add(i)) return;
        decodeExec.execute(() -> {
            try {
                if (cache.get("o" + i) == null) cache.put("o" + i, ch.decode(i));
                ui.post(() -> view.invalidate());
            } catch (Throwable t) {
                ui.post(() -> setStatus("⚠ " + PageWorker.describe(t)));
            } finally {
                decoding.remove(i);
            }
        });
    }

    // ---------------- PageWorker.Host ----------------

    @Override
    public Chapter chapter() { return chapter; }

    @Override
    public int currentPage() { return currentPage; }

    @Override
    public boolean rtl() { return rtl; }

    @Override
    public Bitmap original(int i) throws Exception {
        Bitmap o = cache.get("o" + i);
        if (o != null && !o.isRecycled()) return o;
        o = chapter.decode(i);
        cache.put("o" + i, o);
        return o;
    }

    @Override
    public void onResult(int i, PageResult r, Bitmap composited) {
        cache.put("t" + i, composited);
        ui.post(() -> {
            if (destroyed) return;
            inFlightT.remove(i);
            failedT.remove(i);
            if (i == currentPage) {
                int n = r.drawableCount();
                if (worker != null && worker.pendingCount() > 0) setStatus("✓ " + n + " balon • kuyrukta " + worker.pendingCount() + " sayfa");
                else setStatus(n == 0 ? "Bu sayfada çevrilecek yazı yok" : "✓ " + n + " balon çevrildi");
            }
            view.invalidate();
        });
    }

    @Override
    public void onStatus(String s) {
        ui.post(() -> setStatus(s));
    }

    @Override
    public void onLanguage(String sc, String lg, boolean fresh) {
        ui.post(() -> {
            if (destroyed || chapter == null) return;
            boolean changed = lg != null && !lg.equals(lang);
            script = sc;
            lang = lg;
            updateLangBadge();
            lib.saveLang(chapter.key, sc, lg);
            if (persist) lib.touch(spec, currentPage, chapter.count(), lg);
            if (fresh && changed) {
                Toast.makeText(this, "Dil algılandı: " + Ui.langName(lg) + " → Türkçe", Toast.LENGTH_SHORT).show();
                if (Prefs.MODE_AUTO.equals(prefs.readMode()) && view.getMode() == ReaderView.RTL && "ko".equals(lg)) {
                    int cur = view.getCurrent();
                    applyMode();
                    view.setPage(cur);
                }
            }
        });
    }

    @Override
    public void onError(int i, String msg) {
        ui.post(() -> {
            inFlightT.remove(i);
            failedT.add(i);
            setStatus("⚠ Sayfa " + (i + 1) + ": " + msg + " — yeniden denemek için ⋮ → Bu sayfayı yeniden çevir");
        });
    }

    @Override
    public void onModelReady(String lg) {
        ui.post(() -> {
            if (destroyed) return;
            setStatus("✓ Cihaz içi çeviri modeli hazır (" + Ui.langName(lg) + " → Türkçe), artık internetsiz çevirir");
            if (!failedT.isEmpty()) {
                failedT.clear();
                onPageChanged(view.getCurrent());
                view.invalidate();
            }
        });
    }

    @Override
    public void onModelError(String lg, String err) {
        ui.post(() -> {
            if (destroyed) return;
            boolean usesOnline = "auto".equals(prefs.engine());
            setStatus("⚠ Cihaz içi model inmedi: " + err + (usesOnline ? " — internet çevirisi kullanılıyor" : ""));
        });
    }

    private void setStatus(String s) {
        statusText = s == null ? "" : s;
        statusTv.setText(statusText);
        ui.removeCallbacks(clearStatus);
        if (statusText.startsWith("✓") || statusText.startsWith("Bu sayfada") || statusText.startsWith("Orijinal")) {
            ui.postDelayed(clearStatus, 5000);
        }
        updatePill();
    }

    // ---------------- ReaderView.Listener ----------------

    @Override
    public void onPageChanged(int index) {
        currentPage = index;
        Chapter ch = chapter;
        if (ch == null) return;
        seek.setProgress(index);
        pageTv.setText((index + 1) + " / " + ch.count());
        if (persist) lib.touch(spec, index, ch.count(), lang);
        // Önden hazırlık
        requestDecode(index + 1);
        requestDecode(index - 1);
        if (prefs.translateOn() && worker != null) {
            for (int k = 0; k <= prefs.prefetch(); k++) {
                int j = index + k;
                if (j < ch.count() && cache.get("t" + j) == null && !failedT.contains(j) && inFlightT.add(j)) worker.request(j);
            }
        }
        boolean last = index == ch.count() - 1;
        boolean hasNext = hasNextChapter();
        nextChip.setVisibility(last && hasNext ? View.VISIBLE : View.GONE);
        if (last && hasNext && !barsVisible()) setBars(true);
        if (card.getVisibility() == View.VISIBLE && cardPage != index && view.getMode() != ReaderView.WEBTOON) hideCard();
    }

    @Override
    public void onTap(int page, float px, float py, int zone) {
        if (card.getVisibility() == View.VISIBLE) {
            hideCard();
            return;
        }
        if (px >= 0 && worker != null && chapter != null) {
            PageResult r = worker.result(page);
            if (r != null) {
                Bubble b = r.hit(px * r.w, py * r.h);
                if (b != null && (prefs.translateOn() || prefs.showMap())) {
                    showCard(page, b);
                    return;
                }
            }
        }
        if (view.getMode() == ReaderView.WEBTOON || zone == 0) {
            setBars(!barsVisible());
            return;
        }
        boolean nextSide = (zone < 0) == rtl;
        view.turn(nextSide ? 1 : -1);
    }

    @Override
    public void onRegion(int page, RectF n) {
        final Chapter ch = chapter;
        if (ch == null || worker == null) return;
        Chapter.VPage vp = ch.get(page);
        final IRect rect = new IRect(Math.round(n.left * vp.outW), Math.round(n.top * vp.outH),
                Math.round(n.right * vp.outW), Math.round(n.bottom * vp.outH));
        setStatus("Seçilen bölge okunuyor…");
        new Thread(() -> {
            try {
                int added = worker.translateRegion(page, rect);
                ui.post(() -> {
                    if (added == 0) setStatus("Bu bölgede yazı bulunamadı");
                    else {
                        setStatus("✓ Bölge çevrildi");
                        PageResult r = worker.result(page);
                        if (r != null) {
                            for (Bubble b : r.bubbles) if (b.manual && b.textBox.intersects(rect)) { showCard(page, b); break; }
                        }
                    }
                });
            } catch (Throwable t) {
                ui.post(() -> setStatus("⚠ Bölge: " + PageWorker.describe(t)));
            }
        }, "baloncuk-region").start();
    }

    @Override
    public void onHold(boolean down) {
        holdOriginal = down;
        if (down && prefs.translateOn()) setStatus("Orijinal gösteriliyor (bırakınca çeviriye döner)");
        else if (!down) setStatus("");
        view.invalidate();
    }

    @Override
    public void drawOverlay(Canvas c, int page, RectF dst) {
        if (worker == null) return;
        boolean map = prefs.showMap();
        boolean sel = card.getVisibility() == View.VISIBLE && cardPage == page && cardBubble != null;
        if (!map && !sel) return;
        PageResult r = worker.result(page);
        if (r == null) return;
        float sx = dst.width() / r.w, sy = dst.height() / r.h;
        int k = 0;
        for (Bubble b : r.bubbles) {
            k++;
            boolean isSel = sel && b == cardBubble;
            if (!map && !isSel) continue;
            IRect g = map ? b.region : b.layout.union(b.textBox);
            mapPaint.setColor(isSel ? 0xFFFF7AA8 : b.credit ? 0xFF888888 : b.closed ? 0xFF22CC66 : 0xFFFFA500);
            mapPaint.setStrokeWidth(isSel ? 5f : 3f);
            c.drawRect(dst.left + g.l * sx, dst.top + g.t * sy, dst.left + g.r * sx, dst.top + g.b * sy, mapPaint);
            if (map) {
                // OCR'ın okuduğu satırlar (ince mavi): balon kaçtıysa sebep OCR mı algılama mı görünsün
                mapPaint.setColor(0xFF33AAFF);
                mapPaint.setStrokeWidth(1.5f);
                for (TextLine t : b.lines) {
                    c.drawRect(dst.left + t.box.l * sx, dst.top + t.box.t * sy, dst.left + t.box.r * sx, dst.top + t.box.b * sy, mapPaint);
                }
                String label = "#" + k + (b.sfx ? " SFX" : b.credit ? " filigran" : b.skip ? " atla" : "");
                c.drawText(label, dst.left + g.l * sx + 4, dst.top + g.t * sy + mapText.getTextSize(), mapText);
            }
        }
    }

    // ---------------- Balon kartı ----------------

    private void showCard(int page, Bubble b) {
        cardPage = page;
        cardBubble = b;
        card.removeAllViews();
        PageResult pr = worker == null ? null : worker.result(page);
        String head = "Balon • " + Ui.flag(b.lang) + " " + Ui.langName(b.lang)
                + (pr != null && pr.engine != null && !b.sfx && !b.edited ? " • " + pr.engine : "")
                + (b.sfx ? " • ses efekti" : "") + (b.credit ? " • filigran (çevrilmedi)" : "")
                + (b.closed ? "" : " • balonsuz yazı") + (b.edited ? " • elle düzeltildi" : "");
        card.addView(Ui.text(this, head, 12, Ui.MUTED, false));
        ScrollView sv = new ScrollView(this);
        LinearLayout inner = Ui.col(this);
        TextView orig = Ui.text(this, b.original == null || b.original.isEmpty() ? "(okunamadı)" : b.original, 14, Ui.MUTED, false);
        orig.setTextIsSelectable(true);
        orig.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        inner.addView(orig);
        TextView trv = Ui.text(this, b.translated == null ? "(çeviri yok)" : b.translated, 18, Ui.TEXT, true);
        trv.setTextIsSelectable(true);
        inner.addView(trv);
        sv.addView(inner);
        card.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout r1 = Ui.row(this);
        r1.setPadding(0, Ui.dp(this, 10), 0, 0);
        TextView copy = Ui.chip(this, "📋 Kopyala", v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("balon", b.original + "\n—\n" + (b.translated == null ? "" : b.translated)));
            Toast.makeText(this, "Kopyalandı", Toast.LENGTH_SHORT).show();
        });
        TextView speak = Ui.chip(this, "🔊 Oku", v -> speak(b.translated));
        TextView edit = Ui.chip(this, "✏️ Düzelt", v -> editBubble(page, b));
        TextView hide = Ui.chip(this, b.skip ? "👁 Göster" : "🙈 Gizle", v -> {
            b.skip = !b.skip;
            recompose(page);
            hideCard();
        });
        TextView gl = Ui.chip(this, "📖 Sözlük", v -> addGlossary(b));
        TextView reread = Ui.chip(this, "🔄 Yeniden oku", v -> rereadBubble(page, b));
        TextView[] cs = {copy, speak, edit, hide, gl};
        for (TextView t : cs) {
            LinearLayout.LayoutParams lp = Ui.weight(1);
            lp.setMargins(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
            t.setTextSize(12);
            r1.addView(t, lp);
        }
        card.addView(r1);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.setMargins(Ui.dp(this, 2), Ui.dp(this, 8), Ui.dp(this, 2), 0);
        reread.setTextSize(13);
        card.addView(reread, rlp);
        card.setVisibility(View.VISIBLE);
        view.invalidate();
    }

    private void hideCard() {
        card.setVisibility(View.GONE);
        cardBubble = null;
        cardPage = -1;
        view.invalidate();
    }

    private void recompose(int page) {
        if (worker == null) return;
        new Thread(() -> {
            try {
                worker.recompose(page);
            } catch (Throwable t) {
                ui.post(() -> setStatus("⚠ " + PageWorker.describe(t)));
            }
        }).start();
    }

    /** Kelime eksik/yanlış okunduysa: balonu büyütüp yeniden okut ve çevir. */
    private void rereadBubble(int page, Bubble b) {
        if (worker == null) return;
        hideCard();
        setStatus("Balon büyütülüp yeniden okunuyor…");
        new Thread(() -> {
            try {
                boolean ok = worker.rereadBubble(page, b);
                ui.post(() -> {
                    if (!ok) setStatus("⚠ Bu balonda yazı okunamadı — ✂ Bölge ile alanı elle çizmeyi dene");
                    else {
                        setStatus("✓ Balon yeniden okundu");
                        showCard(page, b);
                    }
                });
            } catch (Throwable t) {
                ui.post(() -> setStatus("⚠ Yeniden okuma: " + PageWorker.describe(t)));
            }
        }, "baloncuk-reread").start();
    }

    private void editBubble(int page, Bubble b) {
        EditText et = new EditText(this);
        et.setText(b.translated == null ? "" : b.translated);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        et.setMinLines(2);
        new AlertDialog.Builder(this)
                .setTitle("Çeviriyi düzelt")
                .setMessage(b.original)
                .setView(et)
                .setPositiveButton("Kaydet", (d, w) -> {
                    b.translated = et.getText().toString().trim();
                    b.edited = true;
                    b.skip = false;
                    recompose(page);
                    hideCard();
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    private void addGlossary(Bubble b) {
        EditText et = new EditText(this);
        String first = b.original == null ? "" : b.original.trim();
        if (first.length() > 24) first = first.substring(0, 24);
        et.setText(first + " = ");
        et.setSelection(et.getText().length());
        new AlertDialog.Builder(this)
                .setTitle("İsim hafızası / sözlük")
                .setMessage("Biçim: kaynak = hedef\nÖr: Senpai = Senpai, Oppa = Oppa, Kim Dokja = Kim Dokja.\nKaydedince bölüm yeni sözlükle yeniden çevrilir.")
                .setView(et)
                .setPositiveButton("Ekle", (d, w) -> {
                    String line = et.getText().toString().trim();
                    if (!line.contains("=")) return;
                    String g = prefs.glossary().trim();
                    prefs.put("glossary", g.isEmpty() ? line : g + "\n" + line);
                    hideCard();
                    onPrefsMaybeChanged();
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    private void speak(String text) {
        if (text == null || text.isEmpty()) return;
        if (tts == null) {
            tts = new TextToSpeech(this, st -> {
                if (st == TextToSpeech.SUCCESS && tts != null) {
                    tts.setLanguage(new Locale("tr", "TR"));
                    tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "balon");
                }
            });
        } else {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "balon");
        }
    }

    // ---------------- Menüler ----------------

    private void toggleTranslate() {
        prefs.put("translate_on", !prefs.translateOn());
        failedT.clear();
        updateChips();
        hideCard();
        if (prefs.translateOn()) onPageChanged(view.getCurrent());
        view.invalidate();
    }

    private void toggleMap() {
        prefs.put("show_map", !prefs.showMap());
        updateChips();
        view.invalidate();
        if (prefs.showMap()) {
            Toast.makeText(this, "Yeşil: balon • Turuncu: balonsuz yazı • Gri: filigran • Mavi ince: OCR'ın okuduğu satır", Toast.LENGTH_LONG).show();
        }
    }

    private void startRegion() {
        hideCard();
        setBars(false);
        view.startSelect();
        Toast.makeText(this, "Çevirmek istediğin alanı parmağınla çiz", Toast.LENGTH_SHORT).show();
    }

    private void showLangMenu(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, 1, 0, "🔄 Otomatik algıla (baştan)");
        pm.getMenu().add(0, 2, 0, "🇨🇳 Çince");
        pm.getMenu().add(0, 3, 0, "🇯🇵 Japonca");
        pm.getMenu().add(0, 4, 0, "🇰🇷 Korece");
        pm.getMenu().add(0, 5, 0, "🇬🇧 İngilizce");
        pm.getMenu().add(0, 6, 0, "Diğer dil… (Ayarlar)");
        pm.setOnMenuItemClickListener(it -> {
            switch (it.getItemId()) {
                case 1: redetect(); break;
                case 2: forceChapterLanguage("zh"); break;
                case 3: forceChapterLanguage("ja"); break;
                case 4: forceChapterLanguage("ko"); break;
                case 5: forceChapterLanguage("en"); break;
                default: startActivity(new Intent(this, SettingsActivity.class)); break;
            }
            return true;
        });
        pm.show();
    }

    /** Otomatik algılama yanılırsa: bu bölümün dilini elle seç ve baştan çevir. */
    private void forceChapterLanguage(String lg) {
        if (worker == null || chapter == null) return;
        if (!"auto".equals(prefs.srcLang())) {
            prefs.put("src_lang", "auto"); // bölüm seçimi geçerli olsun diye genel sabit dili kaldır
            transSig = prefs.translationSig();
            worker.onPrefsChanged();
        }
        String sc = com.qeder.baloncuk.core.ScriptDetector.scriptForLang(lg);
        worker.forceLanguage(sc, lg);
        lib.saveLang(chapter.key, sc, lg);
        script = sc;
        lang = lg;
        updateLangBadge();
        clearTranslated();
        onPageChanged(view.getCurrent());
        if (persist) lib.touch(spec, view.getCurrent(), chapter.count(), lg);
        setStatus("Dil " + Ui.langName(lg) + " yapıldı, sayfalar yeniden çevriliyor…");
        int cur = view.getCurrent();
        applyMode();
        view.setPage(cur);
    }

    private void showModeMenu(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, 1, 0, "Otomatik");
        pm.getMenu().add(0, 2, 0, "Sağdan sola (manga)");
        pm.getMenu().add(0, 3, 0, "Soldan sağa (çizgi roman)");
        pm.getMenu().add(0, 4, 0, "Dikey kaydırma (webtoon)");
        pm.getMenu().add(0, 5, 0, prefs.fitWidth() ? "Ekrana sığdır" : "Genişliğe sığdır");
        pm.getMenu().add(0, 6, 0, "Gece filtresi: " + (prefs.night() > 0 ? "kapat" : "aç"));
        pm.setOnMenuItemClickListener(it -> {
            int id = it.getItemId();
            int cur = view.getCurrent();
            if (id == 1) prefs.put("read_mode", Prefs.MODE_AUTO);
            else if (id == 2) prefs.put("read_mode", Prefs.MODE_RTL);
            else if (id == 3) prefs.put("read_mode", Prefs.MODE_LTR);
            else if (id == 4) prefs.put("read_mode", Prefs.MODE_WEBTOON);
            else if (id == 5) prefs.put("fit", prefs.fitWidth() ? "screen" : "width");
            else if (id == 6) {
                prefs.put("night", prefs.night() > 0 ? 0 : 45);
                view.setNight(prefs.night());
                return true;
            }
            applyMode();
            view.setPage(cur);
            return true;
        });
        pm.show();
    }

    private void showMainMenu(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, 1, 0, "Tüm bölümü arka planda çevir");
        pm.getMenu().add(0, 2, 0, "Bu sayfayı yeniden çevir");
        pm.getMenu().add(0, 3, 0, "Dili yeniden algıla");
        pm.getMenu().add(0, 4, 0, "Sayfayı resim olarak kaydet");
        pm.getMenu().add(0, 5, 0, "Çevrilmiş bölümü CBZ olarak dışa aktar");
        if (hasNextChapter()) pm.getMenu().add(0, 6, 0, "Sonraki bölüm");
        pm.getMenu().add(0, 8, 0, "🩺 Tanı (çeviri neden çalışmıyor?)");
        pm.getMenu().add(0, 7, 0, "Ayarlar");
        pm.setOnMenuItemClickListener(it -> {
            switch (it.getItemId()) {
                case 1: translateAll(); break;
                case 2: retranslate(view.getCurrent()); break;
                case 3: redetect(); break;
                case 4: createDoc(REQ_SAVE_PAGE, "image/jpeg", safeName(spec.title) + "_s" + (view.getCurrent() + 1) + ".jpg"); break;
                case 5: createDoc(REQ_CBZ, "application/zip", safeName(spec.title) + "_TR.cbz"); break;
                case 6: openNext(); break;
                case 7: startActivity(new Intent(this, SettingsActivity.class)); break;
                case 8: showDiagnostics(); break;
                default: break;
            }
            return true;
        });
        pm.show();
    }

    private static String safeName(String s) {
        String r = s == null ? "bolum" : s.replaceAll("[^\\p{L}\\p{N} ._-]", "").trim();
        return r.isEmpty() ? "bolum" : r;
    }

    private void translateAll() {
        if (worker == null || chapter == null) return;
        if (!prefs.translateOn()) toggleTranslate();
        failedT.clear();
        for (int i = 0; i < chapter.count(); i++) {
            inFlightT.add(i);
            worker.request(i);
        }
        setStatus("Tüm bölüm kuyrukta (" + chapter.count() + " sayfa). Okumaya devam edebilirsin.");
    }

    private void retranslate(int page) {
        if (worker == null) return;
        worker.forget(page);
        cache.remove("t" + page);
        failedT.remove(page);
        inFlightT.add(page);
        worker.request(page);
        view.invalidate();
    }

    private void redetect() {
        if (worker == null || chapter == null) return;
        worker.redetectLanguage();
        lib.clearLang(chapter.key);
        lang = null;
        script = null;
        updateLangBadge();
        clearTranslated();
        onPageChanged(view.getCurrent());
        setStatus("Dil yeniden algılanıyor…");
    }

    private void clearTranslated() {
        for (int i = 0; i < count(); i++) cache.remove("t" + i);
        inFlightT.clear();
        failedT.clear();
        view.invalidate();
    }

    // ---------------- Tanı ----------------

    private void showDiagnostics() {
        if (worker == null || chapter == null) return;
        final int page = view.getCurrent();
        final String lastStatus = statusText;
        new Thread(() -> {
            StringBuilder sb = new StringBuilder();
            String ver = "?";
            try {
                ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            } catch (Exception ignored) { }
            sb.append("Baloncuk ").append(ver).append(" • sayfa ").append(page + 1).append("/").append(chapter.count()).append('\n');
            String forced = prefs.srcLang();
            sb.append("Kaynak dil: ").append("auto".equals(forced) ? "otomatik" : Ui.langName(forced) + " (sabit)");
            String ls = worker.ocr.lockedScript(), ll = worker.ocr.lockedLang();
            sb.append(" • algılanan: ").append(ll == null ? "henüz yok" : Ui.langName(ll) + " [" + ls + "]").append('\n');
            String eng = prefs.engine();
            sb.append("Çeviri motoru ayarı: ").append("auto".equals(eng) ? "Otomatik" : "mlkit".equals(eng) ? "Cihaz içi"
                    : "online".equals(eng) ? "İnternet" : "Gemini").append('\n');
            String src = TranslatorEngine.mlkitLang(ll == null ? ("auto".equals(forced) ? "en" : forced) : ll);
            boolean ready = worker.tr.isReady(src);
            sb.append("Cihaz içi model (").append(Ui.langName(src)).append(" → Türkçe): ")
                    .append(ready ? "✓ indirildi" : worker.tr.isDownloading(src)
                            ? "iniyor… " + worker.tr.downloadSeconds(src) + " sn" : "yok").append('\n');
            if (worker.tr.lastModelError != null) sb.append("Model hatası: ").append(worker.tr.lastModelError).append('\n');
            if (worker.tr.lastError != null) sb.append("Son çeviri sorunu: ").append(worker.tr.lastError).append('\n');
            if (worker.tr.lastGeminiError != null) sb.append("Gemini: ").append(worker.tr.lastGeminiError).append('\n');
            if (worker.lastError != null) sb.append("Son hata: ").append(worker.lastError).append('\n');
            PageResult r = worker.result(page);
            if (r == null) {
                sb.append("\nBu sayfa henüz işlenmedi").append(failedT.contains(page) ? " (hata verdi)" : inFlightT.contains(page) ? " (kuyrukta)" : "").append('\n');
            } else {
                int closed = 0, open = 0, tr = 0, sfx = 0, credit = 0, skip = 0;
                for (Bubble b : r.bubbles) {
                    if (b.closed) closed++; else open++;
                    if (b.sfx) sfx++;
                    if (b.credit) credit++;
                    if (b.skip) skip++;
                    if (b.drawable()) tr++;
                }
                sb.append("\nOCR: ").append(r.ocrLines).append(" satır");
                if (prefs.deepScan()) sb.append(" + derin tarama ").append(r.deepLines).append(" satır (").append(r.deepCandidates).append(" aday)");
                sb.append('\n');
                sb.append("Balon: ").append(r.bubbles.size()).append(" (kapalı ").append(closed).append(", balonsuz ").append(open)
                        .append(")\nÇizilen çeviri: ").append(tr).append(" • efekt ").append(sfx).append(" • filigran ")
                        .append(credit).append(" • atlanan ").append(skip).append('\n');
                sb.append("Bu sayfada motor: ").append(r.engine == null ? "-" : r.engine)
                        .append(" • süre ").append(String.format(Locale.ROOT, "%.1f", r.ms / 1000.0)).append(" sn\n");
            }
            if (lastStatus != null && !lastStatus.isEmpty()) sb.append("Durum: ").append(lastStatus).append('\n');
            final String text = sb.toString();
            ui.post(() -> {
                if (destroyed) return;
                TextView tv = Ui.text(this, text, 13, 0xFF222222, false);
                tv.setTextIsSelectable(true);
                tv.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), 0);
                ScrollView sv = new ScrollView(this);
                sv.addView(tv);
                new AlertDialog.Builder(this)
                        .setTitle("🩺 Tanı")
                        .setView(sv)
                        .setPositiveButton("Yeniden çevir", (d, w) -> retranslate(page))
                        .setNeutralButton("Kopyala", (d, w) -> {
                            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("tani", text));
                            Toast.makeText(this, "Kopyalandı — bana yapıştırabilirsin", Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton("Kapat", null)
                        .show();
            });
        }, "baloncuk-diag").start();
    }

    // ---------------- Bölüm geçişi ----------------

    private boolean hasNextChapter() {
        int i = Library.siblingIndex;
        return i >= 0 && i + 1 < Library.siblings.size() && spec != null
                && Library.siblings.get(i).key().equals(spec.key());
    }

    private void openNext() {
        if (!hasNextChapter()) return;
        Library.siblingIndex++;
        Sources.Spec n = Library.siblings.get(Library.siblingIndex);
        Intent it = new Intent(this, ReaderActivity.class);
        Library.put(it, n);
        it.putExtra("persist", persist);
        if (script != null) {
            it.putExtra("script", script);
            it.putExtra("lang", lang);
        }
        startActivity(it);
        finish();
    }

    // ---------------- Dışa aktarma ----------------

    private void createDoc(int req, String mime, String name) {
        Intent it = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        it.addCategory(Intent.CATEGORY_OPENABLE);
        it.setType(mime);
        it.putExtra(Intent.EXTRA_TITLE, name);
        try {
            startActivityForResult(it, req);
        } catch (Exception e) {
            Toast.makeText(this, "Dosya kaydetme ekranı açılamadı", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null || chapter == null) return;
        Uri out = data.getData();
        if (req == REQ_SAVE_PAGE) savePage(out, view.getCurrent());
        else if (req == REQ_CBZ) exportCbz(out);
    }

    private void savePage(Uri out, int page) {
        setStatus("Sayfa kaydediliyor…");
        new Thread(() -> {
            try {
                Bitmap b = prefs.translateOn() ? worker.renderSync(page) : original(page);
                try (OutputStream os = getContentResolver().openOutputStream(out)) {
                    if (os == null) throw new Exception("Dosya açılamadı");
                    b.compress(Bitmap.CompressFormat.JPEG, 92, os);
                }
                ui.post(() -> setStatus("✓ Sayfa kaydedildi"));
            } catch (Throwable t) {
                ui.post(() -> setStatus("⚠ Kaydedilemedi: " + PageWorker.describe(t)));
            }
        }).start();
    }

    private void exportCbz(Uri out) {
        final Chapter ch = chapter;
        final int n = ch.count();
        final boolean[] cancel = {false};
        LinearLayout box = Ui.col(this);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 20), 0);
        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(n);
        box.addView(pb, new LinearLayout.LayoutParams(-1, -2));
        TextView tv = Ui.text(this, "Hazırlanıyor…", 14, 0xFF333333, false);
        box.addView(tv);
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("CBZ dışa aktarılıyor")
                .setView(box)
                .setCancelable(false)
                .setNegativeButton("İptal", (d, w) -> cancel[0] = true)
                .show();
        worker.setPaused(true);
        new Thread(() -> {
            String err = null;
            try (OutputStream os = getContentResolver().openOutputStream(out);
                 ZipOutputStream zo = new ZipOutputStream(os)) {
                for (int i = 0; i < n && !cancel[0]; i++) {
                    final int k = i;
                    ui.post(() -> {
                        pb.setProgress(k);
                        tv.setText("Sayfa " + (k + 1) + " / " + n + (prefs.translateOn() ? " (çevriliyor)" : ""));
                    });
                    Bitmap b = prefs.translateOn() ? worker.renderSync(i) : original(i);
                    zo.putNextEntry(new ZipEntry(String.format(Locale.ROOT, "%04d.jpg", i + 1)));
                    b.compress(Bitmap.CompressFormat.JPEG, 90, zo);
                    zo.closeEntry();
                }
            } catch (Throwable t) {
                err = PageWorker.describe(t);
            }
            final String e = err;
            ui.post(() -> {
                worker.setPaused(false);
                try { dlg.dismiss(); } catch (Exception ignored) { }
                if (e != null) setStatus("⚠ Dışa aktarma: " + e);
                else if (cancel[0]) setStatus("Dışa aktarma iptal edildi");
                else Toast.makeText(this, "✓ CBZ kaydedildi (" + n + " sayfa)", Toast.LENGTH_LONG).show();
                view.invalidate();
            });
        }, "baloncuk-export").start();
    }

    // ---------------- Yaşam döngüsü ----------------

    private void onPrefsMaybeChanged() {
        if (worker == null) return;
        String ts = prefs.translationSig(), ds = prefs.drawSig();
        boolean tChanged = !ts.equals(transSig), dChanged = !ds.equals(drawSig);
        transSig = ts;
        drawSig = ds;
        if (tChanged) {
            worker.onPrefsChanged();
            if (!"auto".equals(prefs.srcLang())) {
                lang = prefs.srcLang();
            }
            updateLangBadge();
        }
        if (tChanged || dChanged) {
            clearTranslated();
            onPageChanged(view.getCurrent());
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (chapter == null) return;
        applyWindowPrefs();
        updateChips();
        int cur = view.getCurrent();
        applyMode();
        view.setPage(cur);
        onPrefsMaybeChanged();
    }

    @Override
    public void onBackPressed() {
        if (card.getVisibility() == View.VISIBLE) {
            hideCard();
            return;
        }
        if (view.isSelecting()) {
            view.cancelSelect();
            return;
        }
        super.onBackPressed();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (prefs.volumeKeys() && chapter != null) {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                view.turn(1);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                view.turn(-1);
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (prefs.volumeKeys() && chapter != null
                && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) return true;
        return super.onKeyUp(keyCode, event);
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        if (worker != null) worker.shutdown();
        decodeExec.shutdownNow();
        if (tts != null) {
            try { tts.shutdown(); } catch (Exception ignored) { }
        }
        final Chapter ch = chapter;
        chapter = null;
        if (ch != null) {
            // Arka plan işleri bitsin diye biraz bekleyip kapat
            new Handler(Looper.getMainLooper()).postDelayed(ch::close, 3000);
        }
        cache.evictAll();
        super.onDestroy();
    }
}
