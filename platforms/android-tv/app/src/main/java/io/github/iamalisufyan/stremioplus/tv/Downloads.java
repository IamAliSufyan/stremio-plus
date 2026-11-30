package io.github.iamalisufyan.stremioplus.tv;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.Settings;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Downloads on the TV. Answers the same /__imdb/downloads/... operations as the Mac helper
 * (helper/server.js), so the shared web/downloads.js works as it is; shell.js passes the page's
 * requests here through the JavaScript bridge. The Mac uses the download manager inside Stremio's
 * streaming server, but on the TV that server belongs to Stremio's own app: so each download here
 * reads the stream link Stremio gives (for a torrent, that same server) and writes the file into
 * the folder the user chose, on the TV or on a USB drive. Downloads carry on after the app restarts,
 * and while any are running DownloadService keeps the app alive after its screen is closed.
 */
final class Downloads {
    private static final String TAG = "StremioPlusDownloads";
    private static final Pattern TORRENT = Pattern.compile("^/([0-9a-fA-F]{40})/(-1|\\d+)");
    // Room always left on a drive: a TV's own storage is small, and a full one stops the TV working well.
    private static final long KEEP_FREE = 200L * 1024 * 1024;
    private static Downloads instance;

    static synchronized Downloads get(Context context) {
        if (instance == null) instance = new Downloads(context.getApplicationContext());
        return instance;
    }

    private static final class Item {
        String id, url, name, file, status, error;
        long total, downloaded, speed;
        volatile int run;                 // bumped by start, pause and remove: a thread from an older run stops
        volatile HttpURLConnection connection;
        Thread thread;
    }

    private final Context context;
    private final File stateFile;
    private final Map<String, Item> items = new LinkedHashMap<>();
    private String dir = "";

    // "Download season": every episode is queued here and they download one at a time, in order,
    // like the Mac helper's queue. state: queued, started, done or skipped.
    private static final class Episode { String url, title, state, downloadId; }
    private static final class Group { String id, name, poster; boolean paused; final List<Episode> episodes = new ArrayList<>(); }
    private final List<Group> queue = new ArrayList<>();

    // The Library's Local files: folders the user added (the downloads folder is always shown).
    private final List<String> localFolders = new ArrayList<>();
    private final Map<String, File> localFiles = new LinkedHashMap<>();   // id -> file, from the last scan

    private Downloads(Context context) {
        this.context = context;
        this.stateFile = new File(context.getFilesDir(), "downloads.json");
        load();
        // Downloads that were running when the app stopped carry on, and so does a season queue.
        for (Item d : items.values()) if ("running".equals(d.status)) start(d);
        runQueue();
        changed();
    }

    // ---- Requests from the page ------------------------------------------------------------

    /** Handles one request; returns {"status": http status, "body": json}. */
    String handle(String method, String path, String body) {
        int status = 200;
        Object out;
        try {
            Uri u = Uri.parse("https://local" + path);
            String p = u.getPath() == null ? "" : u.getPath();
            if (p.equals("/__imdb/settings")) out = settings();
            else if (p.startsWith("/__imdb/downloads/")) out = downloads(p.substring("/__imdb/downloads/".length()), u, body);
            else if (p.equals("/__imdb/local/for-download")) out = forDownload(u.getQueryParameter("id"));
            else if (p.startsWith("/__imdb/local/")) out = local(p.substring("/__imdb/local/".length()), u);
            else throw new Failure(404, "Not available on Android TV yet.");
        } catch (Failure f) {
            status = f.status;
            out = error(f.getMessage(), f.status == 409);
        } catch (Exception e) {
            Log.w(TAG, "Request failed: " + path, e);
            status = 500;
            out = error("Something went wrong.", false);
        }
        try {
            return new JSONObject().put("status", status).put("body", out).toString();
        } catch (JSONException e) {
            return "{\"status\":500,\"body\":{}}";
        }
    }

    private static final class Failure extends Exception {
        final int status;
        Failure(int status, String message) { super(message); this.status = status; }
    }

    private static JSONObject error(String message, boolean needsFolder) {
        try {
            JSONObject o = new JSONObject().put("error", message);
            if (needsFolder) o.put("needsFolder", true);
            return o;
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private Object downloads(String op, Uri u, String body) throws Exception {
        String id = u.getQueryParameter("id");
        switch (op) {
            case "list": return list();
            case "status": return new JSONObject().put("player", new JSONObject().put("state", "none")).put("downloads", new JSONArray()).put("queued", queuedCount());
            case "season": return season(body);
            case "queue-pause": case "queue-resume": case "queue-cancel": case "queue-remove":
                return queueOp(op, u.getQueryParameter("group"), u.getQueryParameter("index"));
            case "player": return new JSONObject().put("success", true);   // only the Mac's menu bar icon uses it
            case "add": return add(u.getQueryParameter("url"));
            case "pause": return pause(id);
            case "resume": return resume(id);
            case "remove": return remove(id);
            case "drives": return drives();
            case "folders": return folders(u.getQueryParameter("path"));
            case "mkdir": return mkdir(u.getQueryParameter("path"), u.getQueryParameter("name"));
            case "set-folder": return setFolder(u.getQueryParameter("path"));
            case "grant-access": return grantAccess();
            default: throw new Failure(404, "Not available on Android TV.");
        }
    }

    private JSONObject settings() throws JSONException {
        return new JSONObject().put("version", PagePatcher.VERSION)
                .put("downloadsDir", dir).put("downloadsDirLabel", label(dir));
    }

    private synchronized JSONObject list() throws JSONException {
        JSONArray arr = new JSONArray();
        for (Item d : items.values()) {
            JSONObject o = json(d);
            if ("finished".equals(d.status)) o.put("missing", d.file == null || !new File(d.file).exists());
            arr.put(o);
        }
        return new JSONObject().put("chosen", !dir.isEmpty()).put("dir", dir).put("dirLabel", label(dir))
                .put("items", arr).put("queue", queueSummary()).put("started", queueTitles());
    }

    private static JSONObject json(Item d) throws JSONException {
        double progress = d.total > 0 ? Math.min(100.0, d.downloaded * 100.0 / d.total) : 0;
        return new JSONObject().put("id", d.id).put("url", d.url).put("name", d.name == null ? "" : d.name)
                .put("fileName", d.file == null ? "" : new File(d.file).getName()).put("status", d.status)
                .put("progress", progress).put("downloaded", d.downloaded).put("total", d.total)
                .put("speed", "running".equals(d.status) ? d.speed : 0).put("error", d.error == null ? "" : d.error);
    }

    private JSONObject add(String url) throws Exception {
        if (url == null || !url.matches("^https?://.*")) throw new Failure(400, "This stream can't be downloaded.");
        if (dir.isEmpty()) throw new Failure(409, "Choose a folder for your downloads first.");
        if (!new File(dir).isDirectory()) throw new Failure(409, "The download folder isn't there any more (was the USB drive removed?). Choose a folder again.");
        Item d = new Item();
        d.id = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        d.url = url;
        d.status = "running";
        synchronized (this) { items.put(d.id, d); }
        save();
        start(d);
        changed();
        synchronized (this) { return json(d); }
    }

    private JSONObject pause(String id) throws Exception {
        Item d = find(id);
        synchronized (this) {
            if ("running".equals(d.status)) { d.run++; d.status = "paused"; }
        }
        hangUp(d);
        save();
        changed();
        return new JSONObject().put("success", true);
    }

    private JSONObject resume(String id) throws Exception {
        Item d = find(id);
        synchronized (this) {
            if ("running".equals(d.status) || "finished".equals(d.status)) return new JSONObject().put("success", true);
            d.status = "running";
            d.error = null;
        }
        save();
        start(d);
        changed();
        return new JSONObject().put("success", true);
    }

    /** Stops the download (if it's running), deletes its file and forgets it. */
    private JSONObject remove(String id) throws Exception {
        Item d = find(id);
        synchronized (this) {
            d.run++;
            items.remove(d.id);
        }
        hangUp(d);
        save();
        if (d.file != null) {
            File f = new File(d.file);
            // The download's thread may still be writing for a moment.
            new Thread(() -> { SystemClock.sleep(500); if (f.exists() && !f.delete()) Log.w(TAG, "Couldn't delete " + f); }, "delete-download").start();
        }
        runQueue();
        changed();
        return new JSONObject().put("success", true);
    }

    private synchronized Item find(String id) throws Failure {
        Item d = id == null ? null : items.get(id);
        if (d == null) throw new Failure(404, "That download isn't in the list any more.");
        return d;
    }

    private JSONObject forDownload(String id) throws Exception {
        Item d = find(id);
        if (d.file == null || !new File(d.file).exists()) throw new Failure(404, "Couldn't find the file: it was moved or deleted.");
        return new JSONObject().put("url", Uri.fromFile(new File(d.file)).toString()).put("name", new File(d.file).getName());
    }

    // ---- The Library's Local files ------------------------------------------------------------
    // Videos in the downloads folder and the folders the user added, played from the file itself.

    private static final Pattern VIDEO = Pattern.compile("(?i).*\\.(mp4|m4v|mkv|webm|mov|avi|wmv|flv|ts|m2ts|mpg|mpeg|ogv|3gp)$");
    private static final int MAX_LOCAL_FILES = 5000;

    private Object local(String op, Uri u) throws Exception {
        switch (op) {
            case "list": return localList();
            case "add-folder": {
                String path = u.getQueryParameter("path");
                if (driveOf(path) == null || !new File(path).isDirectory()) throw new Failure(400, "That folder isn't there any more.");
                synchronized (this) { localFolders.remove(path); localFolders.add(path); }
                save();
                return new JSONObject().put("success", true);
            }
            case "remove-folder": {
                synchronized (this) { localFolders.remove(u.getQueryParameter("path")); }
                save();
                return new JSONObject().put("success", true);
            }
            case "delete": return deleteLocal(u.getQueryParameter("id"));
            default: throw new Failure(404, "Not available on Android TV.");
        }
    }

    private JSONObject localList() throws Exception {
        List<String[]> folders = new ArrayList<>();        // path, "downloads" or ""
        java.util.Set<String> unfinished = new java.util.HashSet<>();
        synchronized (this) {
            if (!dir.isEmpty()) folders.add(new String[] { dir, "downloads" });
            for (String f : localFolders) if (!f.equals(dir)) folders.add(new String[] { f, "" });
            for (Item d : items.values()) if (!"finished".equals(d.status) && d.file != null) unfinished.add(d.file);
        }
        JSONArray folderArr = new JSONArray(), files = new JSONArray();
        Map<String, File> found = new LinkedHashMap<>();
        for (String[] folder : folders) {
            File root = new File(folder[0]);
            boolean missing = !root.isDirectory();
            folderArr.put(new JSONObject().put("path", folder[0]).put("downloads", !folder[1].isEmpty())
                    .put("name", root.getName().isEmpty() ? label(folder[0]) : root.getName()).put("missing", missing));
            if (missing) continue;
            List<File> videos = new ArrayList<>();
            scan(root, 0, videos);
            for (File f : videos) {
                if (unfinished.contains(f.getPath())) continue;          // still downloading
                String id = localId(f.getPath());
                if (found.containsKey(id)) continue;                     // reached from two folders
                found.put(id, f);
                String parent = f.getParent() == null ? "" : f.getParent();
                String sub = parent.length() > root.getPath().length() ? parent.substring(root.getPath().length() + 1) : "";
                files.put(new JSONObject().put("id", id).put("name", f.getName()).put("folder", folder[0]).put("sub", sub)
                        .put("size", f.length()).put("mtime", f.lastModified()).put("url", Uri.fromFile(f).toString()));
            }
        }
        synchronized (this) { localFiles.clear(); localFiles.putAll(found); }
        return new JSONObject().put("folders", folderArr).put("files", files);
    }

    /** Video files in a folder and its subfolders (4 levels), hidden ones skipped. */
    private static void scan(File folder, int depth, List<File> out) {
        File[] list = folder.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (out.size() >= MAX_LOCAL_FILES) return;
            if (f.getName().startsWith(".")) continue;
            if (f.isDirectory()) { if (depth < 4) scan(f, depth + 1, out); }
            else if (VIDEO.matcher(f.getName()).matches() && f.length() > 0) out.add(f);
        }
    }

    private static String localId(String path) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-1").digest(path.getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 8; i++) b.append(String.format("%02x", h[i]));
            return b.toString();
        } catch (Exception e) {
            return Integer.toHexString(path.hashCode());
        }
    }

    /** Deletes a video for good (Android has no Trash; the page asks first), and its finished download. */
    private JSONObject deleteLocal(String id) throws Exception {
        File f;
        synchronized (this) { f = id == null ? null : localFiles.get(id); }
        if (f == null) { localList(); synchronized (this) { f = id == null ? null : localFiles.get(id); } }
        if (f == null || !f.exists()) throw new Failure(404, "This video was already moved or deleted.");
        if (!f.delete()) throw new Failure(500, "Couldn't delete the video.");
        synchronized (this) {
            localFiles.remove(id);
            String path = f.getPath();
            items.values().removeIf(d -> "finished".equals(d.status) && path.equals(d.file));
        }
        save();
        return new JSONObject().put("success", true);
    }

    // ---- Season queue --------------------------------------------------------------------------

    private JSONObject season(String body) throws Exception {
        if (dir.isEmpty()) throw new Failure(409, "Choose a folder for your downloads first.");
        JSONObject b = new JSONObject(body == null || body.isEmpty() ? "{}" : body);
        JSONArray eps = b.optJSONArray("episodes");
        Group g = new Group();
        for (int i = 0; eps != null && i < eps.length(); i++) {
            JSONObject e = eps.optJSONObject(i);
            if (e == null || !e.optString("url").matches("^https?://.*")) continue;
            Episode ep = new Episode();
            ep.url = e.optString("url");
            ep.title = clip(e.optString("title", "Episode"));
            ep.state = "queued";
            g.episodes.add(ep);
        }
        if (g.episodes.isEmpty()) throw new Failure(400, "No episodes to download.");
        g.id = Long.toString(System.currentTimeMillis(), 36);
        g.name = clip(b.optString("name", "Season"));
        String poster = b.optString("poster", "");
        g.poster = poster.matches("^https?://.*") ? poster : "";
        synchronized (this) { queue.add(g); }
        save();
        runQueue();
        changed();
        return new JSONObject().put("queued", g.episodes.size());
    }

    private static String clip(String s) { return s.length() > 200 ? s.substring(0, 200) : s; }

    private JSONObject queueOp(String op, String groupId, String index) throws Exception {
        synchronized (this) {
            Group g = null;
            for (Group x : queue) if (x.id.equals(groupId)) g = x;
            if (g == null) throw new Failure(404, "That season is no longer queued.");
            if (op.equals("queue-pause")) g.paused = true;
            if (op.equals("queue-resume")) g.paused = false;
            // Cancel: drop the episodes still waiting; the one downloading now keeps its own row.
            if (op.equals("queue-cancel")) for (Episode e : g.episodes) if ("queued".equals(e.state)) e.state = "skipped";
            if (op.equals("queue-remove")) {
                try {
                    Episode e = g.episodes.get(Integer.parseInt(index));
                    if ("queued".equals(e.state)) e.state = "skipped";
                } catch (Exception ignored) { }
            }
        }
        save();
        runQueue();
        changed();
        return new JSONObject().put("success", true);
    }

    /** Starts the next queued episode when no episode the queue started is still running or paused. */
    private synchronized void runQueue() {
        if (queue.isEmpty() || dir.isEmpty()) return;
        boolean active = false;
        for (Group g : queue) {
            for (Episode e : g.episodes) {
                if (!"started".equals(e.state)) continue;
                Item d = items.get(e.downloadId);
                if (d != null && ("running".equals(d.status) || "paused".equals(d.status))) active = true;
                else e.state = "done";
            }
        }
        if (!active) {
            for (Group g : queue) {
                if (g.paused) continue;
                Episode next = null;
                for (Episode e : g.episodes) if ("queued".equals(e.state)) { next = e; break; }
                if (next == null) continue;
                Item existing = null;
                for (Item d : items.values()) if (d.url.equals(next.url) && !"error".equals(d.status)) existing = d;
                try {
                    if (existing == null) existing = items.get(add(next.url).getString("id"));
                    next.state = "started";
                    next.downloadId = existing.id;
                } catch (Exception err) {
                    Log.w(TAG, "Season queue: " + next.title, err);
                    next.state = "skipped";
                }
                break;
            }
        }
        // Seasons with nothing left to download leave the list.
        for (int i = queue.size() - 1; i >= 0; i--) {
            boolean left = false;
            for (Episode e : queue.get(i).episodes) if ("queued".equals(e.state) || "started".equals(e.state)) left = true;
            if (!left) queue.remove(i);
        }
        save();
    }

    private synchronized int queuedCount() {
        int n = 0;
        for (Group g : queue) if (!g.paused) for (Episode e : g.episodes) if ("queued".equals(e.state)) n++;
        return n;
    }

    private synchronized JSONArray queueSummary() throws JSONException {
        JSONArray arr = new JSONArray();
        for (Group g : queue) {
            JSONArray waiting = new JSONArray();
            int done = 0;
            for (int i = 0; i < g.episodes.size(); i++) {
                Episode e = g.episodes.get(i);
                if ("done".equals(e.state)) done++;
                if ("queued".equals(e.state)) waiting.put(new JSONObject().put("i", i).put("title", e.title).put("state", e.state));
            }
            arr.put(new JSONObject().put("id", g.id).put("name", g.name).put("poster", g.poster).put("paused", g.paused)
                    .put("total", g.episodes.size()).put("done", done).put("queued", waiting));
        }
        return arr;
    }

    /** Titles of the downloads the queue started (the page doesn't know their ids). */
    private synchronized JSONObject queueTitles() throws JSONException {
        JSONObject o = new JSONObject();
        for (Group g : queue) for (Episode e : g.episodes) {
            if (e.downloadId != null) o.put(e.downloadId, new JSONObject().put("title", e.title).put("poster", g.poster));
        }
        return o;
    }

    // ---- Running after the app is closed ----------------------------------------------------

    /** True while something is downloading or a season is waiting for its next episode. */
    synchronized boolean busy() {
        for (Item d : items.values()) if ("running".equals(d.status)) return true;
        return queuedCount() > 0;
    }

    /** One line for the notification: "Sintel.mp4 · 45%" or "3 downloads · 45%". */
    synchronized String summary() {
        int n = 0;
        long done = 0, total = 0;
        String name = "";
        for (Item d : items.values()) {
            if (!"running".equals(d.status)) continue;
            n++;
            done += d.downloaded;
            total += d.total;
            name = d.name != null ? d.name : "Video";
        }
        String pct = total > 0 ? " · " + (done * 100 / total) + "%" : "";
        int waiting = queuedCount();
        String more = waiting > 0 ? " · " + waiting + (waiting == 1 ? " episode" : " episodes") + " waiting" : "";
        if (n == 0) return waiting > 0 ? "Waiting to start the next episode" + more : "Done";
        return (n == 1 ? name : n + " downloads") + pct + more;
    }

    /** Starts the service that keeps downloads going after the app's screen closes. */
    private void changed() {
        if (busy()) DownloadService.start(context);
    }

    // ---- Downloading -------------------------------------------------------------------------

    private void start(Item d) {
        int run;
        Thread previous, thread;
        synchronized (this) {
            run = ++d.run;
            previous = d.thread;
            thread = new Thread(() -> {
                // One thread per file: wait until an older run (paused a moment ago) has let go of it.
                if (previous != null) try { previous.join(15000); } catch (InterruptedException ignored) { }
                if (d.run == run) run(d, run);
            }, "download-" + d.id);
            d.thread = thread;
        }
        thread.start();
    }

    /** Stops a running download's network read right away (pause and remove). */
    private static void hangUp(Item d) {
        HttpURLConnection c = d.connection;
        if (c != null) new Thread(c::disconnect, "hang-up").start();
    }

    private void run(Item d, int run) {
        try {
            long have = d.file != null && new File(d.file).exists() ? new File(d.file).length() : 0;
            HttpURLConnection c = (HttpURLConnection) new URL(d.url).openConnection();
            d.connection = c;
            c.setConnectTimeout(15000);
            c.setReadTimeout(120000);              // a torrent can wait a while for its next piece
            if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
            int code = c.getResponseCode();
            if (d.file == null) {
                // Named once connected: by then Stremio's server knows the torrent's files.
                String name = fileName(d.url);
                File target = unique(new File(dir), name);
                synchronized (this) { d.name = name; d.file = target.getPath(); }
                save();
            }
            File f = new File(d.file);
            File parent = f.getParentFile();
            if (parent == null || !parent.isDirectory()) throw new IOException("The download folder isn't there any more (was the USB drive removed?).");
            if (code == 416 && have > 0) { finish(d, have); return; }   // already complete
            if (code != 200 && code != 206) throw new IOException("The server answered " + code + ".");
            boolean append = code == 206 && have > 0;
            if (!append) have = 0;
            long length = c.getContentLengthLong();
            synchronized (this) {
                d.downloaded = have;
                if (length >= 0) d.total = have + length;
            }
            if (length > 0 && parent.getUsableSpace() - length < KEEP_FREE) throw new IOException(noRoom(parent, length));
            long lastSave = SystemClock.uptimeMillis(), lastTick = lastSave, lastBytes = have;
            try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(f, append)) {
                byte[] buf = new byte[256 * 1024];
                for (int n; d.run == run && (n = in.read(buf)) > 0; ) {
                    if (d.run != run) break;
                    out.write(buf, 0, n);
                    have += n;
                    long now = SystemClock.uptimeMillis();
                    synchronized (this) {
                        d.downloaded = have;
                        if (now - lastTick >= 1000) {
                            d.speed = (have - lastBytes) * 1000 / (now - lastTick);
                            lastTick = now;
                            lastBytes = have;
                        }
                    }
                    if (now - lastSave > 5000) {
                        if (parent.getUsableSpace() < KEEP_FREE) throw new IOException(noRoom(parent, 0));
                        save();
                        lastSave = now;
                    }
                }
            } finally {
                d.connection = null;
                c.disconnect();
            }
            if (d.run != run) { save(); return; }
            if (d.total > 0 && have < d.total) throw new IOException("The connection ended early.");
            finish(d, have);
        } catch (Exception e) {
            if (d.run != run) { save(); return; }
            Log.w(TAG, "Download " + d.id + " failed", e);
            synchronized (this) {
                d.status = "error";
                d.error = e instanceof IOException && e.getMessage() != null && !e.getMessage().contains("://") ? e.getMessage() : "The download stopped.";
                d.speed = 0;
            }
            save();
            runQueue();
            changed();
        }
    }

    private String noRoom(File folder, long needed) {
        Drive drive = driveOf(folder.getPath());
        String where = drive == null ? "this drive" : drive.name.equals("This TV") ? "this TV" : drive.name;
        return needed > 0 ? "Not enough room on " + where + " for this video (" + (needed / 1048576) + " MB). Change the download folder to a USB drive."
                : "Stopped: " + where + " is almost full.";
    }

    private void finish(Item d, long size) {
        synchronized (this) {
            d.status = "finished";
            d.downloaded = size;
            d.total = size;
            d.speed = 0;
        }
        save();
        runQueue();
        changed();
    }

    /** The video's file name: for a torrent, from Stremio's server; otherwise from the link. */
    private static String fileName(String url) {
        Uri u = Uri.parse(url);
        String path = u.getPath() == null ? "" : u.getPath();
        Matcher m = TORRENT.matcher(path);
        if (m.find()) {
            try {
                String base = u.getScheme() + "://" + u.getEncodedAuthority() + "/" + m.group(1);
                JSONArray files = new JSONObject(get(base + "/stats.json")).optJSONArray("files");
                int idx = Integer.parseInt(m.group(2));
                JSONObject file = null;
                // -1 is what Stremio's player links use: the torrent's largest file.
                if (files != null && idx < 0) {
                    for (int i = 0; i < files.length(); i++) {
                        JSONObject f = files.optJSONObject(i);
                        if (f != null && (file == null || f.optLong("length") > file.optLong("length"))) file = f;
                    }
                } else if (files != null) file = files.optJSONObject(idx);
                if (file != null && !file.optString("name").isEmpty()) return safe(file.optString("name"));
            } catch (Exception e) {
                Log.w(TAG, "No file name from the streaming server", e);
            }
        }
        String last = u.getLastPathSegment();
        if (last != null && last.matches(".*\\.[A-Za-z0-9]{2,4}$")) {
            try { return safe(URLDecoder.decode(last, "UTF-8")); } catch (Exception ignored) { return safe(last); }
        }
        return "Video.mp4";
    }

    private static String safe(String name) {
        String s = name.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1f]", "_").trim();
        return s.isEmpty() || s.startsWith(".") ? "Video" + s : s;
    }

    /** "Name.mp4", or "Name (2).mp4" if that's taken. */
    private static File unique(File dir, String name) {
        File f = new File(dir, name);
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name, ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 2; f.exists(); i++) f = new File(dir, stem + " (" + i + ")" + ext);
        return f;
    }

    private static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(10000);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }

    // ---- The download folder: drives, folders, access -------------------------------------
    // Android TV has no system folder picker, so the page shows its own; these are its data.
    // Saving outside the app's own folders needs "All files access", which the user turns on
    // once in the TV's settings.

    private static final class Drive {
        final File root; final String name; final boolean removable;
        Drive(File root, String name, boolean removable) { this.root = root; this.name = name; this.removable = removable; }
    }

    private List<Drive> driveList() {
        List<Drive> out = new ArrayList<>();
        StorageManager sm = context.getSystemService(StorageManager.class);
        if (sm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            for (StorageVolume v : sm.getStorageVolumes()) {
                File root = v.getDirectory();
                if (root == null || !Environment.MEDIA_MOUNTED.equals(v.getState())) continue;
                String name = v.isPrimary() ? "This TV" : v.getDescription(context);
                out.add(new Drive(root, name == null || name.isEmpty() ? "USB drive" : name, v.isRemovable()));
            }
        } else {
            out.add(new Drive(Environment.getExternalStorageDirectory(), "This TV", false));
        }
        return out;
    }

    private Drive driveOf(String path) {
        if (path == null || path.isEmpty()) return null;
        for (Drive d : driveList()) {
            String root = d.root.getPath();
            if (path.equals(root) || path.startsWith(root + "/")) return d;
        }
        return null;
    }

    /** "USB drive › Movies › Stremio Plus" for a path on a drive. */
    private String label(String path) {
        Drive d = driveOf(path);
        if (d == null) return path == null ? "" : path;
        String rest = path.substring(d.root.getPath().length()).replaceAll("^/+", "");
        return rest.isEmpty() ? d.name : d.name + " › " + rest.replace("/", " › ");
    }

    private static boolean hasAccess() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager();
    }

    private JSONObject drives() throws JSONException {
        JSONArray arr = new JSONArray();
        for (Drive d : driveList()) {
            arr.put(new JSONObject().put("path", d.root.getPath()).put("name", d.name).put("removable", d.removable)
                    .put("free", d.root.getUsableSpace()).put("total", d.root.getTotalSpace()));
        }
        return new JSONObject().put("access", hasAccess()).put("drives", arr).put("current", dir);
    }

    private JSONObject folders(String path) throws Exception {
        Drive drive = driveOf(path);
        File f = path == null ? null : new File(path);
        if (drive == null || !f.isDirectory()) throw new Failure(404, "That folder isn't there any more.");
        String[] names = f.list((parent, name) -> !name.startsWith(".") && new File(parent, name).isDirectory());
        if (names == null) names = new String[0];
        Arrays.sort(names, String.CASE_INSENSITIVE_ORDER);
        boolean root = f.getPath().equals(drive.root.getPath());
        return new JSONObject().put("path", f.getPath()).put("label", label(f.getPath()))
                .put("parent", root ? JSONObject.NULL : f.getParent()).put("folders", new JSONArray(Arrays.asList(names)))
                .put("writable", f.canWrite()).put("free", drive.root.getUsableSpace());
    }

    private JSONObject mkdir(String path, String name) throws Exception {
        if (driveOf(path) == null || name == null || name.trim().isEmpty()) throw new Failure(400, "Choose a name for the new folder.");
        File f = new File(path, safe(name));
        if (!f.isDirectory() && !f.mkdir()) throw new Failure(400, "Couldn't make a folder here.");
        return new JSONObject().put("path", f.getPath());
    }

    private JSONObject setFolder(String path) throws Exception {
        if (driveOf(path) == null || !new File(path).isDirectory()) throw new Failure(400, "That folder isn't there any more.");
        File probe = new File(path, ".stremio-plus-write-test");
        try {
            if (!probe.createNewFile() && !probe.exists()) throw new IOException();
            if (!probe.delete()) Log.w(TAG, "Couldn't remove " + probe);
        } catch (IOException e) {
            throw new Failure(400, "Stremio Plus can't save in this folder. Choose another one.");
        }
        int unfinished = 0;
        synchronized (this) {
            dir = path;
            for (Item d : items.values()) if ("running".equals(d.status) || "paused".equals(d.status)) unfinished++;
        }
        save();
        return new JSONObject().put("dir", path).put("label", label(path)).put("unfinished", unfinished);
    }

    private JSONObject grantAccess() throws JSONException {
        Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + context.getPackageName()))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(i);
            return new JSONObject().put("opened", true);
        } catch (Exception e) {
            return new JSONObject().put("opened", false);
        }
    }

    // ---- Saved state ------------------------------------------------------------------------

    private synchronized void load() {
        try {
            if (!stateFile.exists()) return;
            byte[] bytes = java.nio.file.Files.readAllBytes(stateFile.toPath());
            JSONObject o = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            dir = o.optString("dir", "");
            JSONArray arr = o.optJSONArray("items");
            for (int i = 0; arr != null && i < arr.length(); i++) {
                JSONObject j = arr.getJSONObject(i);
                Item d = new Item();
                d.id = j.getString("id");
                d.url = j.getString("url");
                d.name = j.isNull("name") ? null : j.optString("name");
                d.file = j.isNull("file") ? null : j.optString("file");
                d.status = j.optString("status", "paused");
                d.error = j.isNull("error") ? null : j.optString("error");
                d.total = j.optLong("total");
                d.downloaded = d.file != null && new File(d.file).exists() ? new File(d.file).length() : 0;
                if ("finished".equals(d.status)) d.downloaded = d.total;
                items.put(d.id, d);
            }
            JSONArray lf = o.optJSONArray("localFolders");
            for (int i = 0; lf != null && i < lf.length(); i++) localFolders.add(lf.getString(i));
            JSONArray q = o.optJSONArray("queue");
            for (int i = 0; q != null && i < q.length(); i++) {
                JSONObject j = q.getJSONObject(i);
                Group g = new Group();
                g.id = j.getString("id");
                g.name = j.optString("name");
                g.poster = j.optString("poster");
                g.paused = j.optBoolean("paused");
                JSONArray eps = j.optJSONArray("episodes");
                for (int k = 0; eps != null && k < eps.length(); k++) {
                    JSONObject e = eps.getJSONObject(k);
                    Episode ep = new Episode();
                    ep.url = e.getString("url");
                    ep.title = e.optString("title");
                    ep.state = e.optString("state", "queued");
                    ep.downloadId = e.isNull("downloadId") ? null : e.optString("downloadId", null);
                    g.episodes.add(ep);
                }
                queue.add(g);
            }
        } catch (Exception e) {
            Log.w(TAG, "Couldn't read the downloads list", e);
        }
    }

    private JSONArray queueJson() throws JSONException {
        JSONArray arr = new JSONArray();
        for (Group g : queue) {
            JSONArray eps = new JSONArray();
            for (Episode e : g.episodes) {
                eps.put(new JSONObject().put("url", e.url).put("title", e.title).put("state", e.state)
                        .put("downloadId", e.downloadId == null ? JSONObject.NULL : e.downloadId));
            }
            arr.put(new JSONObject().put("id", g.id).put("name", g.name).put("poster", g.poster).put("paused", g.paused).put("episodes", eps));
        }
        return arr;
    }

    private synchronized void save() {
        try {
            JSONArray arr = new JSONArray();
            for (Item d : items.values()) {
                arr.put(new JSONObject().put("id", d.id).put("url", d.url).put("name", d.name == null ? JSONObject.NULL : d.name)
                        .put("file", d.file == null ? JSONObject.NULL : d.file).put("status", d.status)
                        .put("error", d.error == null ? JSONObject.NULL : d.error).put("total", d.total));
            }
            File tmp = new File(stateFile.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(new JSONObject().put("dir", dir).put("items", arr).put("queue", queueJson())
                        .put("localFolders", new JSONArray(localFolders)).toString().getBytes(StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(stateFile)) Log.w(TAG, "Couldn't save the downloads list");
        } catch (Exception e) {
            Log.w(TAG, "Couldn't save the downloads list", e);
        }
    }
}
