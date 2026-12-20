package com.qeder.baloncuk;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Sayfa kaynakları: klasör/resim listesi, ZIP/CBZ, PDF. Ayrıca SAF klasör listeleme. */
final class Sources {

    static final int T_FOLDER = 1, T_ZIP = 2, T_PDF = 3, T_IMAGES = 4;

    private Sources() { }

    /** Bir bölümü açmak için gereken bilgi (Intent'le taşınır). */
    static final class Spec {
        int type;
        String uri;        // ZIP/PDF/tek resim veya klasör belgesi
        String tree;       // klasör için ağaç URI'si
        String title;
        ArrayList<String> uris; // T_IMAGES

        String key() {
            String base = type + ":" + (type == T_IMAGES && uris != null && !uris.isEmpty() ? uris.get(0) + "#" + uris.size() : uri);
            return sha1(base).substring(0, 16);
        }
    }

    abstract static class Source implements Closeable {
        abstract int count();

        /** Resim baytları (PDF için null). */
        abstract byte[] read(int i) throws IOException;

        boolean pdf() { return false; }

        /** Resmin boyutu; yalnız başlığı okur (tüm dosyayı değil). Çözülemezse null. */
        int[] bounds(int i) throws IOException {
            try (InputStream in = stream(i)) {
                if (in == null) return null;
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeStream(in, null, o);
                return o.outWidth > 0 && o.outHeight > 0 ? new int[]{o.outWidth, o.outHeight} : null;
            }
        }

        /** Resim akışı (bounds için). */
        InputStream stream(int i) throws IOException {
            return new java.io.ByteArrayInputStream(read(i));
        }

        /** PDF sayfasının boyutu (nokta). */
        int[] pdfSize(int i) { return null; }

        Bitmap renderPdf(int i, int targetW) { return null; }

        @Override
        public void close() { }
    }

    static final class ImageListSource extends Source {
        final ContentResolver cr;
        final List<Uri> uris;

        ImageListSource(Context c, List<Uri> uris) {
            this.cr = c.getContentResolver();
            this.uris = uris;
        }

        @Override
        int count() { return uris.size(); }

        @Override
        byte[] read(int i) throws IOException {
            try (InputStream in = cr.openInputStream(uris.get(i))) {
                if (in == null) throw new IOException("Dosya açılamadı");
                return readAll(in);
            }
        }

        @Override
        InputStream stream(int i) throws IOException {
            return cr.openInputStream(uris.get(i));
        }
    }

    static final class ZipSource extends Source {
        final ZipFile zip;
        final List<ZipEntry> entries = new ArrayList<>();

        ZipSource(File f) throws IOException {
            ZipFile z = null;
            try {
                z = new ZipFile(f);
                listEntries(z);
            } catch (Exception e) {
                // Eski Windows/Japon arşivlerinde dosya adları UTF-8 değil
                if (z != null) {
                    try { z.close(); } catch (Exception ignored) { }
                }
                entries.clear();
                z = openWithCharset(f, "Shift_JIS");
                if (z == null) z = openWithCharset(f, "IBM437");
                if (z == null) throw new IOException("Arşiv okunamadı: " + e.getMessage());
                listEntries(z);
            }
            zip = z;
            entries.sort((a, b) -> NATURAL.compare(a.getName(), b.getName()));
        }

        private ZipFile openWithCharset(File f, String cs) {
            try {
                ZipFile z = new ZipFile(f, Charset.forName(cs));
                z.size();
                return z;
            } catch (Exception ignored) {
                return null;
            }
        }

        private void listEntries(ZipFile z) {
            Enumeration<? extends ZipEntry> en = z.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String n = e.getName();
                if (e.isDirectory() || n.contains("__MACOSX") || baseName(n).startsWith(".")) continue;
                if (isImageName(n)) entries.add(e);
            }
        }

        @Override
        int count() { return entries.size(); }

        @Override
        synchronized byte[] read(int i) throws IOException {
            try (InputStream in = zip.getInputStream(entries.get(i))) {
                return readAll(in);
            }
        }

        @Override
        synchronized int[] bounds(int i) throws IOException {
            return super.bounds(i);
        }

        @Override
        InputStream stream(int i) throws IOException {
            return zip.getInputStream(entries.get(i));
        }

        @Override
        public void close() {
            try { zip.close(); } catch (Exception ignored) { }
        }
    }

    static final class PdfSource extends Source {
        final ParcelFileDescriptor pfd;
        final PdfRenderer renderer;

        PdfSource(Context c, Uri uri) throws IOException {
            pfd = c.getContentResolver().openFileDescriptor(uri, "r");
            if (pfd == null) throw new IOException("PDF açılamadı");
            renderer = new PdfRenderer(pfd);
        }

        @Override
        int count() { return renderer.getPageCount(); }

        @Override
        byte[] read(int i) { return null; }

        @Override
        boolean pdf() { return true; }

        @Override
        synchronized int[] pdfSize(int i) {
            try (PdfRenderer.Page p = renderer.openPage(i)) {
                return new int[]{p.getWidth(), p.getHeight()};
            }
        }

        @Override
        synchronized Bitmap renderPdf(int i, int targetW) {
            try (PdfRenderer.Page p = renderer.openPage(i)) {
                float s = targetW / (float) Math.max(1, p.getWidth());
                int w = Math.max(1, Math.round(p.getWidth() * s));
                int h = Math.max(1, Math.round(p.getHeight() * s));
                Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                new Canvas(b).drawColor(Color.WHITE); // PDF sayfaları şeffaftır
                p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return b;
            }
        }

        @Override
        public synchronized void close() {
            try { renderer.close(); } catch (Exception ignored) { }
            try { pfd.close(); } catch (Exception ignored) { }
        }
    }

    // ---------------- Açma ----------------

    interface Progress {
        void on(String msg);
    }

    static Source open(Context c, Spec s, Progress pr) throws IOException {
        switch (s.type) {
            case T_ZIP:
                return new ZipSource(cacheArchive(c, Uri.parse(s.uri), pr));
            case T_PDF:
                return new PdfSource(c, Uri.parse(s.uri));
            case T_IMAGES: {
                List<Uri> l = new ArrayList<>();
                for (String u : s.uris) l.add(Uri.parse(u));
                return new ImageListSource(c, l);
            }
            case T_FOLDER: {
                Uri tree = Uri.parse(s.tree);
                Uri doc = Uri.parse(s.uri);
                String docId = DocumentsContract.getDocumentId(doc);
                List<Entry> es = list(c, tree, docId);
                List<Uri> imgs = new ArrayList<>();
                for (Entry e : es) if (!e.dir && isImageName(e.name)) imgs.add(e.uri);
                if (imgs.isEmpty()) throw new IOException("Bu klasörde resim yok");
                return new ImageListSource(c, imgs);
            }
            default:
                throw new IOException("Bilinmeyen kaynak");
        }
    }

    /** ZipFile rastgele erişim ister: içerik URI'sini önbelleğe bir kez kopyalar. */
    static File cacheArchive(Context c, Uri uri, Progress pr) throws IOException {
        File dir = new File(c.getCacheDir(), "arc");
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("Önbellek klasörü açılamadı");
        long size = querySize(c, uri);
        File f = new File(dir, sha1(uri.toString()).substring(0, 20) + ".zip");
        if (f.exists() && size > 0 && f.length() == size) {
            f.setLastModified(System.currentTimeMillis());
            return f;
        }
        File tmp = new File(dir, f.getName() + ".part");
        try (InputStream in = c.getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(tmp)) {
            if (in == null) throw new IOException("Arşiv açılamadı");
            byte[] buf = new byte[1 << 16];
            long done = 0, lastShown = 0;
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                done += n;
                if (pr != null && done - lastShown > (2 << 20)) {
                    lastShown = done;
                    pr.on("Arşiv hazırlanıyor… " + (done >> 20) + (size > 0 ? " / " + (size >> 20) : "") + " MB");
                }
            }
        }
        if (f.exists()) f.delete();
        if (!tmp.renameTo(f)) throw new IOException("Arşiv kaydedilemedi");
        trimArchiveCache(dir, f);
        return f;
    }

    /** En yeni 4 arşivi tut. */
    private static void trimArchiveCache(File dir, File keep) {
        File[] fs = dir.listFiles();
        if (fs == null || fs.length <= 4) return;
        List<File> l = new ArrayList<>();
        Collections.addAll(l, fs);
        l.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (int i = 4; i < l.size(); i++) if (!l.get(i).equals(keep)) l.get(i).delete();
    }

    static long querySize(Context c, Uri uri) {
        try (Cursor cur = c.getContentResolver().query(uri, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (cur != null && cur.moveToFirst() && !cur.isNull(0)) return cur.getLong(0);
        } catch (Exception ignored) { }
        return -1;
    }

    static String displayName(Context c, Uri uri) {
        try (Cursor cur = c.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst() && !cur.isNull(0)) return cur.getString(0);
        } catch (Exception ignored) { }
        String p = uri.getLastPathSegment();
        return p == null ? "Bölüm" : baseName(p);
    }

    // ---------------- SAF klasör listeleme ----------------

    static final class Entry {
        String name;
        String docId;
        Uri uri;
        String mime;
        boolean dir;
    }

    static List<Entry> list(Context c, Uri tree, String docId) {
        List<Entry> out = new ArrayList<>();
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId);
        String[] cols = {DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE};
        try (Cursor cur = c.getContentResolver().query(children, cols, null, null, null)) {
            if (cur != null) {
                while (cur.moveToNext()) {
                    Entry e = new Entry();
                    e.docId = cur.getString(0);
                    e.name = cur.getString(1);
                    e.mime = cur.getString(2);
                    if (e.name == null) e.name = "?";
                    if (e.name.startsWith(".")) continue;
                    e.dir = DocumentsContract.Document.MIME_TYPE_DIR.equals(e.mime);
                    e.uri = DocumentsContract.buildDocumentUriUsingTree(tree, e.docId);
                    out.add(e);
                }
            }
        } catch (Exception ignored) { }
        out.sort((a, b) -> {
            if (a.dir != b.dir) return a.dir ? -1 : 1;
            return NATURAL.compare(a.name, b.name);
        });
        return out;
    }

    // ---------------- Yardımcılar ----------------

    static boolean isImageName(String n) {
        String l = n.toLowerCase(Locale.ROOT);
        return l.endsWith(".jpg") || l.endsWith(".jpeg") || l.endsWith(".png") || l.endsWith(".webp")
                || l.endsWith(".gif") || l.endsWith(".bmp") || l.endsWith(".avif") || l.endsWith(".heic");
    }

    static boolean isZipName(String n) {
        String l = n.toLowerCase(Locale.ROOT);
        return l.endsWith(".cbz") || l.endsWith(".zip");
    }

    static boolean isPdfName(String n) {
        return n.toLowerCase(Locale.ROOT).endsWith(".pdf");
    }

    static String baseName(String p) {
        int i = Math.max(p.lastIndexOf('/'), p.lastIndexOf(':'));
        return i >= 0 ? p.substring(i + 1) : p;
    }

    static String stripExt(String n) {
        int i = n.lastIndexOf('.');
        return i > 0 ? n.substring(0, i) : n;
    }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream(1 << 18);
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return bo.toByteArray();
    }

    static String sha1(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format(Locale.ROOT, "%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode()) + "00000000000000000000";
        }
    }

    /** "sayfa2" < "sayfa10" sıralaması. */
    static final Comparator<String> NATURAL = (a, b) -> {
        String x = a.toLowerCase(Locale.ROOT), y = b.toLowerCase(Locale.ROOT);
        int i = 0, j = 0;
        while (i < x.length() && j < y.length()) {
            char cx = x.charAt(i), cy = y.charAt(j);
            if (Character.isDigit(cx) && Character.isDigit(cy)) {
                int si = i, sj = j;
                while (i < x.length() && Character.isDigit(x.charAt(i))) i++;
                while (j < y.length() && Character.isDigit(y.charAt(j))) j++;
                String nx = x.substring(si, i).replaceFirst("^0+(?=.)", "");
                String ny = y.substring(sj, j).replaceFirst("^0+(?=.)", "");
                if (nx.length() != ny.length()) return nx.length() - ny.length();
                int c = nx.compareTo(ny);
                if (c != 0) return c;
            } else {
                if (cx != cy) return cx - cy;
                i++;
                j++;
            }
        }
        return (x.length() - i) - (y.length() - j);
    };
}
