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
    /** Decoding: only two at a time, the TV has few slow cores. */
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    /** Downloads mostly wait on the network, so more of them run at once and never hold up pictures already on disk. */
    private static final ExecutorService NET = Executors.newFixedThreadPool(6);
    /** The big picture and logo at the top of a screen: their own thread, so a row of cards can't hold them up. */
    private static final ExecutorService FIRST = Executors.newSingleThreadExecutor();
    private static final LruCache<String, Bitmap> MEMORY = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap b) { return b.getByteCount(); }
    };
    /** Pictures the server doesn't have (a title without a logo, say): not asked for again this session. */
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
        int width = io.github.iamalisufyan.stremioplus.tvnative.Store.highResOn() ? targetWidth : Math.max(120, Math.min(targetWidth, 420));
        String key = url + "@" + width;
        if (key.equals(view.getTag()) && view.getDrawable() != null) { if (done != null) done.done(true); return; }
        view.setTag(key);
        Bitmap cached = MEMORY.get(key);
        if (cached != null) { view.setImageBitmap(cached); if (done != null) done.done(true); return; }
        view.setImageDrawable(null);
        (first ? FIRST : POOL).execute(() -> {
            if (!key.equals(view.getTag())) return;            // scrolled away before its turn
            File f = file(url);
            if (first || f.exists()) { show(view, key, url, f, width, done); return; }
            NET.execute(() -> {
                if (!key.equals(view.getTag())) return;
                get(url, f);
                POOL.execute(() -> { if (key.equals(view.getTag())) show(view, key, url, f, width, done); });
            });
        });
    }

    /** Picture disk cache size in bytes; call off the main thread. */
    public static long cacheSizeBytes() {
        File dir = new File(App.get().getCacheDir(), "img");
        File[] files = dir.listFiles();
        if (files == null) return 0;
        long total = 0;
        for (File f : files) if (f.isFile()) total += f.length();
        return total;
    }

    /** Clears only the picture memory and disk caches; never touches sign-in, settings or downloads. */
    public static void clearCache() {
        MEMORY.evictAll();
        FAILED.clear();
        File dir = new File(App.get().getCacheDir(), "img");
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) if (f.isFile()) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    /** Decodes f (downloading it first if it isn't there) and puts it in view, if the view still wants it. */
    private static void show(ImageView view, String key, String url, File f, int targetWidth, Done done) {
        Bitmap b = get(url, f) ? decode(url, f, targetWidth) : null;
        if (b != null) MEMORY.put(key, b);
        App.main(() -> {
            if (!key.equals(view.getTag())) return;
            if (b != null) view.setImageBitmap(b);
            if (done != null) done.done(b != null);
        });
    }

    private static File file(String url) {
        return new File(new File(App.get().getCacheDir(), "img"), Integer.toHexString(url.hashCode()) + "_" + url.length());
    }

    /** One lock per few pictures: the same picture asked for by two views is downloaded once. */
    private static final Object[] LOCKS = new Object[32];
    static { for (int i = 0; i < LOCKS.length; i++) LOCKS[i] = new Object(); }

    /** Makes sure the picture is on disk. A dropped connection can be tried again later; a missing picture can't. */
    private static boolean get(String url, File f) {
        if (f.exists()) return true;
        if (FAILED.contains(url)) return false;
        synchronized (LOCKS[(url.hashCode() & 0x7fffffff) % LOCKS.length]) {
            if (f.exists()) return true;
            try {
                File dir = f.getParentFile();
                if (!dir.exists() && !dir.mkdirs() && !dir.exists()) return false;
                download(url, f);
                shrink(f);
                trim(dir);
                return true;
            } catch (Missing e) {
                FAILED.add(url);
            } catch (Exception | OutOfMemoryError e) {
                android.util.Log.w("LiteImages", "Couldn't download " + url, e);
            }
            return f.exists();
        }
    }

    /** The server answered that it has no such picture. */
    private static final class Missing extends Exception { Missing(int code) { super("HTTP " + code); } }

    private static Bitmap decode(String url, File f, int targetWidth) {
        try {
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
            if (b == null && f.exists()) FAILED.add(url);                  // not a picture Android can read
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
        int code = c.getResponseCode();
        if (code >= 300) {
            c.disconnect();
            if (code < 500 && code != 429 && code != 408) throw new Missing(code);
            throw new Exception("HTTP " + code);
        }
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
