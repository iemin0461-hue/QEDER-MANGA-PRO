package com.qeder.baloncuk;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Kütüphane: son okunanlar + seçilen klasörün içinde gezinme + dosya açma. */
public final class MainActivity extends Activity {

    private static final int REQ_TREE = 1, REQ_FILES = 2;

    private Prefs prefs;
    private Library lib;
    private Handler ui;
    private LinearLayout recentsBox;
    private TextView pathTv, libTitle;
    private final List<Row> rows = new ArrayList<>();
    private RowAdapter adapter;
    private Uri tree;
    private final List<Frame> stack = new ArrayList<>();
    private int listToken;

    static final class Frame {
        String docId, name;
        List<Sources.Spec> specs = new ArrayList<>(); // bu klasördeki açılabilir öğeler (bölümler)
        int enteredIndex = -1;                         // üst klasördeki sırası
    }

    static final class Row {
        static final int READ = 0, UP = 1, DIR = 2, ARCHIVE = 3, PDF = 4, INFO = 5;
        int kind;
        String label, sub;
        Sources.Entry e;
        int specIndex = -1;
        ArrayList<String> images;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        lib = new Library(this);
        ui = new Handler(Looper.getMainLooper());
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);

        ListView list = new ListView(this);
        list.setBackgroundColor(Ui.BG);
        list.setDivider(new android.graphics.drawable.ColorDrawable(0));
        list.setDividerHeight(Ui.dp(this, 6));
        list.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), Ui.dp(this, 24));
        list.setClipToPadding(false);
        list.addHeaderView(header(), null, false);
        adapter = new RowAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> {
            int i = pos - list.getHeaderViewsCount();
            if (i >= 0 && i < rows.size()) onRow(rows.get(i));
        });
        setContentView(list);
        Ui.onInsets(list, (top, bottom) -> list.setPadding(Ui.dp(this, 14), top, Ui.dp(this, 14), bottom + Ui.dp(this, 28)));

        String t = prefs.str("tree", null);
        if (t != null) {
            tree = Uri.parse(t);
            Frame f = new Frame();
            try {
                f.docId = DocumentsContract.getTreeDocumentId(tree);
            } catch (Exception e) {
                tree = null;
            }
            if (tree != null) {
                f.name = prefs.str("tree_name", "Kütüphane");
                stack.add(f);
            }
        }
    }

    private View header() {
        LinearLayout h = Ui.col(this);
        h.setPadding(Ui.dp(this, 4), Ui.dp(this, 18), Ui.dp(this, 4), Ui.dp(this, 8));
        TextView title = Ui.text(this, "Baloncuk", 30, Ui.ACCENT, true);
        h.addView(title);
        h.addView(Ui.text(this, "Manga • manhwa • manhua okuyucu — dil ve balon algılama, Türkçe çeviri", 13, Ui.MUTED, false));

        LinearLayout btns = Ui.row(this);
        btns.setPadding(0, Ui.dp(this, 16), 0, 0);
        View a = Ui.button(this, "📁 Klasör seç", v -> pickTree());
        View f = Ui.button(this, "📄 Dosya aç", v -> pickFiles());
        View s = Ui.button(this, "⚙", v -> startActivity(new Intent(this, SettingsActivity.class)));
        LinearLayout.LayoutParams l1 = Ui.weight(1);
        l1.setMargins(0, 0, Ui.dp(this, 6), 0);
        LinearLayout.LayoutParams l2 = Ui.weight(1);
        l2.setMargins(0, 0, Ui.dp(this, 6), 0);
        btns.addView(a, l1);
        btns.addView(f, l2);
        btns.addView(s, Ui.weight(0.35f));
        h.addView(btns);

        TextView rt = Ui.text(this, "Kaldığın yerden devam et", 15, Ui.TEXT, true);
        rt.setPadding(0, Ui.dp(this, 22), 0, Ui.dp(this, 6));
        h.addView(rt);
        recentsBox = Ui.col(this);
        h.addView(recentsBox);

        libTitle = Ui.text(this, "Kütüphane", 15, Ui.TEXT, true);
        libTitle.setPadding(0, Ui.dp(this, 22), 0, 0);
        h.addView(libTitle);
        pathTv = Ui.text(this, "", 12, Ui.MUTED, false);
        pathTv.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 8));
        h.addView(pathTv);
        return h;
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshRecents();
        refreshList();
    }

    // ---------------- Son okunanlar ----------------

    private void refreshRecents() {
        recentsBox.removeAllViews();
        List<Library.Item> items = lib.recents();
        if (items.isEmpty()) {
            TextView t = Ui.text(this, "Henüz bir şey okumadın. Bir klasör seç (içinde bölüm klasörleri veya CBZ/ZIP/PDF olsun) ya da tek dosya aç.\n\n"
                    + "İpuçları: Balona dokun → orijinal + çeviri kartı. Ekrana basılı tut → orijinali gör. "
                    + "✂ Bölge ile kaçan yazıları elle çevir. 🗺 Harita algılanan balonları gösterir.", 13, Ui.MUTED, false);
            t.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
            t.setBackground(Ui.round(Ui.CARD, Ui.dp(this, 12)));
            recentsBox.addView(t);
            return;
        }
        int shown = 0;
        for (Library.Item it : items) {
            if (shown++ >= 6) break;
            LinearLayout r = Ui.row(this);
            r.setBackground(Ui.round(Ui.CARD, Ui.dp(this, 12)));
            int p = Ui.dp(this, 12);
            r.setPadding(p, p, p, p);
            LinearLayout c = Ui.col(this);
            TextView tt = Ui.text(this, it.spec.title, 15, Ui.TEXT, true);
            tt.setSingleLine(true);
            tt.setEllipsize(TextUtils.TruncateAt.END);
            c.addView(tt);
            int pct = it.total > 0 ? Math.round(100f * (it.page + 1) / it.total) : 0;
            c.addView(Ui.text(this, "Sayfa " + (it.page + 1) + " / " + it.total + "  •  %" + pct
                    + (it.lang != null ? "  •  " + Ui.flag(it.lang) + " " + Ui.langName(it.lang) : ""), 12, Ui.MUTED, false));
            r.addView(c, Ui.weight(1));
            r.addView(Ui.text(this, "▶", 18, Ui.ACCENT, true));
            r.setOnClickListener(v -> {
                Library.siblings = new ArrayList<>();
                Library.siblingIndex = -1;
                open(it.spec, true);
            });
            r.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this)
                        .setMessage("\"" + it.spec.title + "\" listeden kaldırılsın mı?")
                        .setPositiveButton("Kaldır", (d, w) -> {
                            lib.remove(it.spec.key());
                            refreshRecents();
                        })
                        .setNegativeButton("Vazgeç", null)
                        .show();
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, 0, 0, Ui.dp(this, 8));
            recentsBox.addView(r, lp);
        }
    }

    // ---------------- Klasör gezinme ----------------

    private void refreshList() {
        if (tree == null || stack.isEmpty()) {
            libTitle.setVisibility(View.GONE);
            pathTv.setVisibility(View.GONE);
            rows.clear();
            adapter.notifyDataSetChanged();
            return;
        }
        libTitle.setVisibility(View.VISIBLE);
        pathTv.setVisibility(View.VISIBLE);
        StringBuilder sb = new StringBuilder();
        for (Frame f : stack) sb.append(sb.length() == 0 ? "" : " › ").append(f.name);
        pathTv.setText(sb.toString());
        final Frame top = stack.get(stack.size() - 1);
        final Uri t = tree;
        final int token = ++listToken;
        final boolean hasParent = stack.size() > 1;
        rows.clear();
        Row loadingRow = new Row();
        loadingRow.kind = Row.INFO;
        loadingRow.label = "Yükleniyor…";
        rows.add(loadingRow);
        adapter.notifyDataSetChanged();
        new Thread(() -> {
            List<Sources.Entry> es = Sources.list(this, t, top.docId);
            List<Row> out = new ArrayList<>();
            List<Sources.Spec> specs = new ArrayList<>();
            ArrayList<String> images = new ArrayList<>();
            for (Sources.Entry e : es) if (!e.dir && Sources.isImageName(e.name)) images.add(e.uri.toString());
            if (hasParent) {
                Row up = new Row();
                up.kind = Row.UP;
                up.label = "⬆  Üst klasör";
                out.add(up);
            }
            if (!images.isEmpty()) {
                Row r = new Row();
                r.kind = Row.READ;
                r.label = "📖  Bu klasördeki " + images.size() + " resmi oku";
                r.sub = top.name;
                r.images = images;
                out.add(r);
            }
            for (Sources.Entry e : es) {
                Row r = new Row();
                r.e = e;
                Sources.Spec s = new Sources.Spec();
                s.tree = t.toString();
                s.uri = e.uri.toString();
                s.title = e.dir ? e.name : Sources.stripExt(e.name);
                if (e.dir) {
                    r.kind = Row.DIR;
                    r.label = "📁  " + e.name;
                    s.type = Sources.T_FOLDER;
                } else if (Sources.isZipName(e.name)) {
                    r.kind = Row.ARCHIVE;
                    r.label = "🗜  " + e.name;
                    s.type = Sources.T_ZIP;
                } else if (Sources.isPdfName(e.name)) {
                    r.kind = Row.PDF;
                    r.label = "📕  " + e.name;
                    s.type = Sources.T_PDF;
                } else {
                    continue;
                }
                r.specIndex = specs.size();
                specs.add(s);
                out.add(r);
            }
            if (out.isEmpty() || (out.size() == 1 && out.get(0).kind == Row.UP)) {
                Row r = new Row();
                r.kind = Row.INFO;
                r.label = "Bu klasörde okunabilir bir şey yok (resim, CBZ, ZIP, PDF veya alt klasör).";
                out.add(r);
            }
            ui.post(() -> {
                if (token != listToken) return;
                top.specs = specs;
                rows.clear();
                rows.addAll(out);
                adapter.notifyDataSetChanged();
            });
        }, "baloncuk-list").start();
    }

    private void onRow(Row r) {
        Frame top = stack.isEmpty() ? null : stack.get(stack.size() - 1);
        switch (r.kind) {
            case Row.UP:
                stack.remove(stack.size() - 1);
                refreshList();
                break;
            case Row.DIR: {
                Frame f = new Frame();
                f.docId = r.e.docId;
                f.name = r.e.name;
                f.enteredIndex = r.specIndex;
                stack.add(f);
                refreshList();
                break;
            }
            case Row.READ: {
                // Bölüm klasörü: sonraki bölüm = üst klasördeki bir sonraki öğe
                Sources.Spec s = new Sources.Spec();
                if (top != null && stack.size() > 1) {
                    Frame parent = stack.get(stack.size() - 2);
                    s.type = Sources.T_FOLDER;
                    s.tree = tree.toString();
                    s.uri = DocumentsContract.buildDocumentUriUsingTree(tree, top.docId).toString();
                    s.title = top.name;
                    if (top.enteredIndex >= 0 && top.enteredIndex < parent.specs.size()
                            && parent.specs.get(top.enteredIndex).key().equals(s.key())) {
                        Library.siblings = new ArrayList<>(parent.specs);
                        Library.siblingIndex = top.enteredIndex;
                    } else {
                        Library.siblings = new ArrayList<>();
                        Library.siblingIndex = -1;
                    }
                } else {
                    s.type = Sources.T_IMAGES;
                    s.uris = r.images;
                    s.title = top == null ? "Resimler" : top.name;
                    Library.siblings = new ArrayList<>();
                    Library.siblingIndex = -1;
                }
                open(s, true);
                break;
            }
            case Row.ARCHIVE:
            case Row.PDF:
                if (top != null) {
                    Library.siblings = new ArrayList<>(top.specs);
                    Library.siblingIndex = r.specIndex;
                    open(top.specs.get(r.specIndex), true);
                }
                break;
            default:
                break;
        }
    }

    private void open(Sources.Spec s, boolean persist) {
        Intent it = new Intent(this, ReaderActivity.class);
        Library.put(it, s);
        it.putExtra("persist", persist);
        startActivity(it);
    }

    @Override
    public void onBackPressed() {
        if (stack.size() > 1) {
            stack.remove(stack.size() - 1);
            refreshList();
            return;
        }
        super.onBackPressed();
    }

    // ---------------- Seçiciler ----------------

    private void pickTree() {
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(it, REQ_TREE);
        } catch (Exception e) {
            Toast.makeText(this, "Klasör seçici açılamadı", Toast.LENGTH_LONG).show();
        }
    }

    private void pickFiles() {
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        it.addCategory(Intent.CATEGORY_OPENABLE);
        it.setType("*/*");
        it.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/zip", "application/x-cbz",
                "application/vnd.comicbook+zip", "application/x-zip-compressed", "application/pdf", "image/*",
                "application/octet-stream"});
        it.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(it, REQ_FILES);
        } catch (Exception e) {
            Toast.makeText(this, "Dosya seçici açılamadı", Toast.LENGTH_LONG).show();
        }
    }

    private void keep(Uri u) {
        try {
            getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) { }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;
        if (req == REQ_TREE && data.getData() != null) {
            Uri u = data.getData();
            keep(u);
            tree = u;
            prefs.put("tree", u.toString());
            stack.clear();
            Frame f = new Frame();
            f.docId = DocumentsContract.getTreeDocumentId(u);
            String name = f.docId;
            int i = name.lastIndexOf(':');
            if (i >= 0) name = name.substring(i + 1);
            int j = name.lastIndexOf('/');
            if (j >= 0) name = name.substring(j + 1);
            f.name = name.isEmpty() ? "Kütüphane" : name;
            prefs.put("tree_name", f.name);
            stack.add(f);
            refreshList();
        } else if (req == REQ_FILES) {
            List<Uri> uris = new ArrayList<>();
            ClipData cd = data.getClipData();
            if (cd != null) for (int i = 0; i < cd.getItemCount(); i++) uris.add(cd.getItemAt(i).getUri());
            else if (data.getData() != null) uris.add(data.getData());
            if (uris.isEmpty()) return;
            for (Uri u : uris) keep(u);
            openPicked(uris);
        }
    }

    private void openPicked(List<Uri> uris) {
        Library.siblings = new ArrayList<>();
        Library.siblingIndex = -1;
        if (uris.size() == 1) {
            Uri u = uris.get(0);
            String name = Sources.displayName(this, u);
            Sources.Spec s = new Sources.Spec();
            s.uri = u.toString();
            s.title = Sources.stripExt(name);
            String mime = getContentResolver().getType(u);
            if (Sources.isPdfName(name) || (mime != null && mime.contains("pdf"))) s.type = Sources.T_PDF;
            else if (Sources.isImageName(name) || (mime != null && mime.startsWith("image/"))) {
                s.type = Sources.T_IMAGES;
                s.uris = new ArrayList<>();
                s.uris.add(u.toString());
            } else s.type = Sources.T_ZIP;
            open(s, true);
            return;
        }
        // Birden çok resim: adlarına göre sırala
        List<String[]> named = new ArrayList<>();
        for (Uri u : uris) {
            String n = Sources.displayName(this, u);
            if (Sources.isImageName(n)) named.add(new String[]{n, u.toString()});
        }
        if (named.isEmpty()) {
            Toast.makeText(this, "Birden çok seçimde yalnız resimler desteklenir", Toast.LENGTH_LONG).show();
            return;
        }
        named.sort((a, b) -> Sources.NATURAL.compare(a[0], b[0]));
        Sources.Spec s = new Sources.Spec();
        s.type = Sources.T_IMAGES;
        s.uris = new ArrayList<>();
        for (String[] p : named) s.uris.add(p[1]);
        s.title = Sources.stripExt(named.get(0)[0]) + " (+" + (named.size() - 1) + ")";
        open(s, true);
    }

    // ---------------- Liste bağdaştırıcısı ----------------

    private final class RowAdapter extends BaseAdapter {
        @Override
        public int getCount() { return rows.size(); }

        @Override
        public Object getItem(int i) { return rows.get(i); }

        @Override
        public long getItemId(int i) { return i; }

        @Override
        public boolean isEnabled(int i) { return rows.get(i).kind != Row.INFO; }

        @Override
        public View getView(int i, View cv, ViewGroup parent) {
            Row r = rows.get(i);
            LinearLayout box;
            TextView t, s;
            if (cv instanceof LinearLayout && cv.getTag() instanceof TextView[]) {
                box = (LinearLayout) cv;
                TextView[] ts = (TextView[]) cv.getTag();
                t = ts[0];
                s = ts[1];
            } else {
                box = Ui.col(MainActivity.this);
                int p = Ui.dp(MainActivity.this, 12);
                box.setPadding(p, p, p, p);
                t = Ui.text(MainActivity.this, "", 15, Ui.TEXT, false);
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                s = Ui.text(MainActivity.this, "", 12, Ui.MUTED, false);
                box.addView(t);
                box.addView(s);
                box.setTag(new TextView[]{t, s});
                box.setLayoutParams(new ListView.LayoutParams(-1, -2));
            }
            t.setText(r.label);
            t.setTextColor(r.kind == Row.READ ? Ui.ACCENT : r.kind == Row.INFO ? Ui.MUTED : Ui.TEXT);
            t.setGravity(Gravity.START);
            s.setVisibility(r.sub == null ? View.GONE : View.VISIBLE);
            s.setText(r.sub == null ? "" : r.sub);
            box.setBackground(Ui.round(r.kind == Row.INFO ? 0 : Ui.CARD, Ui.dp(MainActivity.this, 10)));
            return box;
        }
    }
}
