package io.github.iamalisufyan.stremioplus.tvnative.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;

import io.github.iamalisufyan.stremioplus.tvnative.App;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A small image loader for a TV with little memory: pictures are decoded at the size they're
 * shown (never full size), in 16-bit colour, kept in a 12 MB memory cache and a disk cache.
 */
public final class Images {
    private Images() {}
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    /** The big picture and logo at the top of a screen: their own thread, so a row of cards can't hold them up. */
    private static final ExecutorService FIRST = Executors.newSingleThreadExecutor();
    private static final LruCache<String, Bitmap> MEMORY = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap b) { return b.getByteCount(); }
    };
    /** Pictures that didn't load this session (a title without a logo, say): not asked for again. */
    private static final java.util.Set<String> FAILED = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());
    private static final long DISK_MAX = 30L * 1024 * 1024;

    /** Pictures are kept on disk at most this wide: the widest place one is shown (half the screen). */
    private static final int KEEP_WIDTH = 960;

    public interface Done { void done(boolean ok); }

    /** Shows url in view, decoded about targetWidth pixels wide. A later call for the same view wins. */
    public static void load(ImageView view, String url, int targetWidth) { load(view, url, targetWidth, null); }

    /** Same, and tells done (on the UI thread) whether the picture came, if the view still shows url. */
    public static void load(ImageView view, String url, int targetWidth, Done done) { load(view, url, targetWidth, done, false); }

    /** first: the picture the screen is about (the hero's), loaded ahead of the cards. */
    public static void load(ImageView view, String url, int targetWidth, Done done, boolean first) {
        if (url == null || FAILED.contains(url)) { view.setTag(null); view.setImageDrawable(null); if (done != null) done.done(false); return; }
        String key = url + "@" + targetWidth;
        view.setTag(key);
        Bitmap cached = MEMORY.get(key);
        if (cached != null) { view.setImageBitmap(cached); if (done != null) done.done(true); return; }
        view.setImageDrawable(null);
        (first ? FIRST : POOL).execute(() -> {
            if (!key.equals(view.getTag())) return;            // scrolled away before its turn
            Bitmap b = fetch(url, targetWidth);
            if (b != null) MEMORY.put(key, b); else FAILED.add(url);
            App.main(() -> {
                if (!key.equals(view.getTag())) return;
                if (b != null) view.setImageBitmap(b);
                if (done != null) done.done(b != null);
            });
        });
    }

    private static Bitmap fetch(String url, int targetWidth) {
        try {
            File dir = new File(App.get().getCacheDir(), "img");
            if (!dir.exists() && !dir.mkdirs()) return null;
            File f = new File(dir, Integer.toHexString(url.hashCode()) + "_" + url.length());
            if (!f.exists()) {
                download(url, f);
                shrink(f);
                trim(dir);
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            int sample = 1;
            while (o.outWidth / (sample * 2) >= targetWidth) sample *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
            if (b != null && b.getWidth() > targetWidth * 1.3) {
                Bitmap s = Bitmap.createScaledBitmap(b, targetWidth, Math.max(1, b.getHeight() * targetWidth / b.getWidth()), true);
                if (s != b) b.recycle();
                b = s;
            }
            return b;
        } catch (Exception | OutOfMemoryError e) {
            android.util.Log.w("LiteImages", "Couldn't load " + url, e);
            return null;
        }
    }

    private static void download(String url, File to) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setInstanceFollowRedirects(true);
        File tmp = new File(to.getPath() + ".part");
        if (c.getResponseCode() >= 300) { c.disconnect(); throw new Exception("HTTP " + c.getResponseCode()); }
        try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        } finally {
            c.disconnect();
        }
        if (!tmp.renameTo(to)) throw new Exception("rename");
    }

    /**
     * Big pictures (a background is 1920x1080, ~670 KB) are kept at most KEEP_WIDTH wide, so the
     * cache holds many more and later loads decode far less. Logos keep their transparency (WebP).
     */
    private static void shrink(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= KEEP_WIDTH) return;
        int sample = 1;
        while (o.outWidth / (sample * 2) >= KEEP_WIDTH) sample *= 2;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = sample;
        Bitmap b = BitmapFactory.decodeFile(f.getPath(), d);
        if (b == null) return;
        if (b.getWidth() > KEEP_WIDTH) {
            Bitmap s = Bitmap.createScaledBitmap(b, KEEP_WIDTH, Math.max(1, b.getHeight() * KEEP_WIDTH / b.getWidth()), true);
            if (s != b) b.recycle();
            b = s;
        }
        File tmp = new File(f.getPath() + ".small");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            boolean alpha = b.hasAlpha();
            b.compress(alpha ? Bitmap.CompressFormat.WEBP : Bitmap.CompressFormat.JPEG, alpha ? 85 : 82, out);
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        } finally {
            b.recycle();
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(f);
    }

    /** Keeps the disk cache under 30 MB, oldest files first. */
    private static synchronized void trim(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return;
        long total = 0;
        for (File f : files) total += f.length();
        if (total <= DISK_MAX) return;
        java.util.Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (File f : files) {
            if (total <= DISK_MAX * 3 / 4) break;
            total -= f.length();
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }
}
