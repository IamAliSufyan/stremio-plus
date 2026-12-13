package io.github.iamalisufyan.stremioplus.tvnative;

import android.content.Context;
import android.os.Environment;
import android.util.Log;

import io.github.iamalisufyan.stremioplus.tvnative.data.Download;
import io.github.iamalisufyan.stremioplus.tvnative.data.DownloadTools;
import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Server;
import io.github.iamalisufyan.stremioplus.tvnative.data.StreamItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.StreamUrl;
import io.github.iamalisufyan.stremioplus.tvnative.net.Http;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.RandomAccessFile;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Downloads videos into the chosen folder (the app's own unless the person picked one), one at a time, oldest first. A direct link is read as it
 * is; a torrent is read through the streaming server, as the player does. Each download picks up where it
 * stopped (HTTP range), tries again a few times when the connection drops, and carries on after the app restarts.
 * While one runs, DownloadService keeps the app alive with its screen closed. When the TV sleeps, the streaming
 * server (and a USB drive) can go away: the download then waits, and carries on once they are back (wake).
 */
public final class Downloads {
    private static final String TAG = "LiteDownloads";
    /** Room always left free: a TV with full storage stops working well. */
    private static final long KEEP_FREE = 300L * 1024 * 1024;
    private static final int RETRIES = 5;
    private static Downloads instance;

    public static synchronized Downloads get() {
        if (instance == null) instance = new Downloads(App.get());
        return instance;
    }

    private final Context context;
    private final File stateFile;
    private final List<Download> items = new ArrayList<>();          // newest first, as the page shows them
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private Download current;
    private int generation;                    // bumped to stop the running transfer (pause, delete)
    private volatile HttpURLConnection connection;
    private boolean notifyPending;

    private Downloads(Context c) {
        context = c;
        stateFile = new File(c.getFilesDir(), "downloads.json");
        try {
            JSONArray a = new JSONArray(new String(Files.readAllBytes(stateFile.toPath()), "UTF-8"));
            for (int i = 0; i < a.length(); i++) items.add(Download.fromJson(a.getJSONObject(i)));
        } catch (Exception ignored) { }
        next();                                // one that was running when the app stopped starts again
    }

    /** The chosen folder, while its drive is there; else the app's own. */
    public File folder() {
        String chosen = Folders.download();
        if (chosen != null && new File(chosen).isDirectory() && new File(chosen).canWrite()) return new File(chosen);
        return ownFolder();
    }

    /** No permission needed; removed with the app. */
    private File ownFolder() {
        File f = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES);
        return f != null ? f : new File(context.getFilesDir(), "Movies");
    }

    /** Space a download may still take (some is always left free). */
    long room() {
        File f = folder();
        //noinspection ResultOfMethodCallIgnored
        f.mkdirs();
        return Math.max(0, f.getUsableSpace() - KEEP_FREE);
    }

    /** Usable space on the active download drive in bytes; call off the main thread. */
    public long freeSpaceBytes() {
        File f = folder();
        //noinspection ResultOfMethodCallIgnored
        f.mkdirs();
        return Math.max(0, f.getUsableSpace());
    }

    /** Short name of the active download folder for headers. */
    public String folderLabel() {
        String chosen = Folders.download();
        if (chosen != null && folder().getPath().equals(chosen)) return Folders.label(chosen);
        return "Internal storage";
    }

    public synchronized List<Download> list() { return new ArrayList<>(items); }

    public synchronized List<Download> finished() {
        List<Download> out = new ArrayList<>();
        for (Download d : items) if (Download.DONE.equals(d.status) && d.file != null && new File(d.file).exists()) out.add(d);
        return out;
    }

    /** The download of this video, if there is one (so a second press doesn't start it again). One that never got going doesn't count: another source can be picked. */
    public synchronized Download of(String videoId) {
        for (Download d : items) if (d.videoId.equals(videoId) && !d.neverStarted()) return d;
        return null;
    }

    public synchronized boolean busy() {
        for (Download d : items) if (d.active()) return true;
        return false;
    }

    public synchronized Download add(MetaItem meta, String videoId, String label, StreamItem s) {
        StreamUrl.Playable p = StreamUrl.of(s, Server.address());
        Download d = new Download(UUID.randomUUID().toString(), meta.id, meta.type, videoId, meta.name, label,
            meta.poster, p.url, p.headers, p.createUrl, p.createBody);
        items.removeIf(old -> old.videoId.equals(videoId) && old.neverStarted());       // this source takes its place
        items.add(0, d);
        save();
        next();
        changed();
        return d;
    }

    public synchronized void pause(Download d) {
        if (!d.active()) return;
        d.status = Download.PAUSED;
        d.speed = 0;
        d.smoothSpeed = 0;
        stop(d);
        save();
        next();
        changed();
    }

    public synchronized void pauseAll() {
        boolean any = false;
        for (Download d : items) {
            if (!d.active()) continue;
            d.status = Download.PAUSED;
            d.speed = 0;
            d.smoothSpeed = 0;
            stop(d);
            any = true;
        }
        if (any) { save(); changed(); }
    }

    public synchronized void resume(Download d) {
        if (!Download.PAUSED.equals(d.status) && !Download.FAILED.equals(d.status) && !Download.WAITING.equals(d.status)) return;
        d.status = Download.QUEUED;
        d.error = null;
        save();
        next();
        changed();
    }

    public synchronized void resumeAll() {
        boolean any = false;
        for (Download d : items) {
            if (!Download.PAUSED.equals(d.status) && !Download.FAILED.equals(d.status) && !Download.WAITING.equals(d.status)) continue;
            d.status = Download.QUEUED;
            d.error = null;
            any = true;
        }
        if (any) { save(); next(); changed(); }
    }

    /** Removes every finished download from the list, optionally deleting its video file on disk. */
    public synchronized void clearCompleted(boolean deleteFiles) {
        boolean any = false;
        for (int i = items.size() - 1; i >= 0; i--) {
            Download d = items.get(i);
            if (!Download.DONE.equals(d.status)) continue;
            items.remove(i);
            if (deleteFiles && d.file != null) //noinspection ResultOfMethodCallIgnored
                new File(d.file).delete();
            any = true;
        }
        if (any) { save(); changed(); }
    }

    /**
     * Deletes a finished download once the player reports that videoId was watched to the end,
     * if "Remove download after watching" is turned on in Settings.
     */
    public synchronized void removeIfWatched(String videoId) {
        if (!Store.removeWatched() || videoId == null || videoId.isEmpty()) return;
        for (Download d : new ArrayList<>(items)) {
            if (videoId.equals(d.videoId) && Download.DONE.equals(d.status)) {
                remove(d);
            }
        }
    }

    /** Starts the waiting downloads whose server and drive are there again. Called off the UI thread when a screen of the app opens. */
    void wake() {
        for (Download d : list()) {
            if (!Download.WAITING.equals(d.status) || driveGone(d)) continue;
            if (d.createUrl == null || Server.check(d.server(), 3000)) resume(d);
        }
    }

    private static boolean driveGone(Download d) { return d.file != null && !new File(d.file).getParentFile().isDirectory(); }

    /** Takes it off the list and deletes its file. */
    public synchronized void remove(Download d) {
        items.remove(d);
        stop(d);
        if (d.file != null) //noinspection ResultOfMethodCallIgnored
            new File(d.file).delete();
        save();
        next();
        changed();
    }

    /** Called on the main thread, at most twice a second, while anything changes. */
    public void listen(Runnable r) { listeners.add(r); }
    public void unlisten(Runnable r) { listeners.remove(r); }

    /** A finished download as a source the player can open. */
    public static StreamItem source(Download d) { return StreamItem.file(new File(d.file).toURI().toString(), d.title()); }

    // ---- Running ------------------------------------------------------------------------------

    private void stop(Download d) {
        if (current != d) return;
        current = null;
        generation++;
        HttpURLConnection c = connection;
        if (c != null) App.slow().execute(c::disconnect);      // never on the main thread: it can wait on the network
    }

    private synchronized void next() {
        if (current != null) return;
        for (int i = items.size() - 1; i >= 0; i--) {
            Download d = items.get(i);
            if (!Download.QUEUED.equals(d.status)) continue;
            current = d;
            d.status = Download.RUNNING;
            final int gen = ++generation;
            Thread t = new Thread(() -> run(d, gen), "download");
            t.setPriority(Thread.MIN_PRIORITY);                 // the TV is weak: playback and the UI come first
            t.start();
            DownloadService.start(context);
            break;
        }
    }

    private static final class Failure extends Exception { Failure(String m) { super(m); } }
    private static final class DriveGone extends IOException { DriveGone() { super("drive not connected"); } }

    private void run(Download d, int gen) {
        long had = d.downloaded;
        for (int tries = 0; ; tries++) {
            try {
                if (transfer(d, gen)) end(d, gen, Download.DONE, null);
                return;
            } catch (Failure f) {
                end(d, gen, Download.FAILED, f.getMessage());
                return;
            } catch (Exception e) {
                if (gen != generation) return;
                if (d.downloaded > had) { had = d.downloaded; tries = 0; }       // it was moving: a new drop, not the same one again
                Log.i(TAG, "Transfer stopped, try " + (tries + 1) + ": " + e);
                if (tries >= 1 && d.createUrl != null && !(e instanceof DriveGone) && !Server.check(d.server(), 3000)) {
                    end(d, gen, Download.WAITING, "Waiting for the streaming server. Press OK to start it.");
                    return;
                }
                if (tries >= RETRIES && e instanceof DriveGone) {
                    end(d, gen, Download.WAITING, "Waiting for the drive this video is saved on.");
                    return;
                }
                if (tries >= RETRIES) {
                    end(d, gen, Download.FAILED, d.createUrl != null && d.downloaded == 0
                        ? "The streaming server didn't send this video. Resume to try again."
                        : "The connection was lost. Resume to try again.");
                    return;
                }
                d.speed = 0;
                d.smoothSpeed = 0;
                changed();
                try { Thread.sleep(3000L * (tries + 1)); } catch (InterruptedException ie) { return; }
            }
        }
    }

    /** Reads the video into its file; false when it was paused or deleted meanwhile. */
    private boolean transfer(Download d, int gen) throws Exception {
        // Its folder can go away (a USB drive taken out, or the TV asleep): never start over somewhere else.
        if (driveGone(d)) throw new DriveGone();
        if (d.createUrl != null) {
            // Tell the server about the torrent; when the source didn't name a file, the server picks it.
            JSONObject res = Http.postJson(d.createUrl, d.createBody, 60000);
            if (d.url.endsWith("/-1")) d.url = d.url.replaceFirst("/-1$", "/" + Math.max(0, res.optInt("guessedFileIdx", 0)));
        }
        long have = d.file == null ? 0 : Download.have(d.downloaded, new File(d.file).length());
        HttpURLConnection c = (HttpURLConnection) new URL(d.url).openConnection();
        c.setConnectTimeout(30000);
        c.setReadTimeout(60000);                                 // a torrent can be slow to find peers
        for (Map.Entry<String, String> h : d.headers.entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
        if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
        connection = c;
        try {
            if (gen != generation) return false;
            int code = c.getResponseCode();
            if (code == 416 && d.total > 0 && have >= d.total) return true;
            if (code >= 500) throw new IOException("HTTP " + code);
            if (code == 404 || code == 410) throw new Failure("The source no longer has this video. Try another source.");
            if (code >= 400) throw new Failure("The source refused the download (error " + code + "). Try another source.");
            long from = Download.resumeFrom(code, have);
            long length = c.getContentLengthLong();
            File dir = d.file != null ? new File(d.file).getParentFile() : folder();
            synchronized (this) {
                if (gen != generation) return false;
                if (d.file == null) {
                    //noinspection ResultOfMethodCallIgnored
                    dir.mkdirs();
                    d.file = unique(dir, Download.fileName(d.name, d.label, c.getContentType(), d.url)).getPath();
                }
                d.downloaded = from;
                if (length > 0) d.total = from + length;
                save();
            }
            long need = d.total > 0 ? d.total - from : 0;
            long free = dir.getUsableSpace();
            if (free - need < KEEP_FREE)
                throw new Failure("Not enough room: this video needs " + Download.bytes(need) + ", " + Download.bytes(Math.max(0, free - KEEP_FREE)) + " is free.");
            byte[] buf = new byte[64 * 1024];
            long tickAt = System.currentTimeMillis(), tickBytes = from, savedAt = tickAt;
            try (InputStream in = c.getInputStream(); RandomAccessFile out = new RandomAccessFile(d.file, "rw")) {
                out.setLength(from);                             // drops anything written after the last save
                out.seek(from);
                for (int n; gen == generation && (n = in.read(buf)) > 0; ) {
                    out.write(buf, 0, n);
                    d.downloaded += n;
                    long now = System.currentTimeMillis();
                    if (now - tickAt >= 1000) {
                        d.speed = (d.downloaded - tickBytes) * 1000 / (now - tickAt);
                        d.smoothSpeed = DownloadTools.smoothSpeed(d.smoothSpeed, d.speed);
                        tickAt = now; tickBytes = d.downloaded;
                        changed();
                    }
                    if (now - savedAt >= 10000) { savedAt = now; synchronized (this) { save(); } }
                }
            }
            if (gen != generation) return false;
            if (d.total > 0 && d.downloaded < d.total) throw new IOException("Ended early at " + d.downloaded + " of " + d.total);
            if (d.total <= 0) d.total = d.downloaded;
            return true;
        } finally {
            connection = null;
            c.disconnect();
        }
    }

    private synchronized void end(Download d, int gen, String status, String error) {
        if (gen != generation) return;
        d.status = status;
        d.error = error;
        d.speed = 0;
        d.smoothSpeed = 0;
        current = null;
        save();
        next();
        changed();
    }

    private static File unique(File dir, String name) {
        File f = new File(dir, name);
        int dot = name.lastIndexOf('.');
        for (int i = 2; f.exists(); i++) f = new File(dir, name.substring(0, dot) + " (" + i + ")" + name.substring(dot));
        return f;
    }

    // ---- State --------------------------------------------------------------------------------

    private void save() {
        try {
            JSONArray a = new JSONArray();
            for (Download d : items) a.put(d.toJson());
            File tmp = new File(stateFile.getPath() + ".tmp");
            Files.write(tmp.toPath(), a.toString().getBytes("UTF-8"));
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(stateFile);
        } catch (Exception e) {
            Log.w(TAG, "Couldn't save downloads", e);
        }
    }

    private void changed() {
        synchronized (this) {
            if (notifyPending) return;
            notifyPending = true;
        }
        App.mainDelayed(() -> {
            synchronized (this) { notifyPending = false; }
            for (Runnable r : listeners) r.run();
            DownloadService.update(context);
        }, 500);
    }

    /** One line for the notification: "Downloading Nosferatu · 45%". */
    synchronized String summary() {
        Download d = current;
        if (d == null) return null;
        int queued = 0;
        for (Download x : items) if (Download.QUEUED.equals(x.status)) queued++;
        String pct = d.total > 0 ? " · " + (d.downloaded * 100 / d.total) + "%" : "";
        return "Downloading " + d.title() + pct + (queued > 0 ? " (" + queued + " more waiting)" : "");
    }
}
