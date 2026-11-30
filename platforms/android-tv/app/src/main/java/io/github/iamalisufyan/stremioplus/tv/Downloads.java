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
 * the folder the user chose, on the TV or on a USB drive. Downloads carry on after the app restarts.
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

    private Downloads(Context context) {
        this.context = context;
        this.stateFile = new File(context.getFilesDir(), "downloads.json");
        load();
        // Downloads that were running when the app stopped carry on.
        for (Item d : items.values()) if ("running".equals(d.status)) start(d);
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
            else if (p.startsWith("/__imdb/downloads/")) out = downloads(p.substring("/__imdb/downloads/".length()), u);
            else if (p.equals("/__imdb/local/for-download")) out = forDownload(u.getQueryParameter("id"));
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

    private Object downloads(String op, Uri u) throws Exception {
        String id = u.getQueryParameter("id");
        switch (op) {
            case "list": return list();
            case "status": return new JSONObject().put("player", new JSONObject().put("state", "none")).put("downloads", new JSONArray()).put("queued", 0);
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
                .put("items", arr).put("queue", new JSONArray()).put("started", new JSONObject());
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
        synchronized (this) { return json(d); }
    }

    private JSONObject pause(String id) throws Exception {
        Item d = find(id);
        synchronized (this) {
            if ("running".equals(d.status)) { d.run++; d.status = "paused"; }
        }
        hangUp(d);
        save();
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
        } catch (Exception e) {
            Log.w(TAG, "Couldn't read the downloads list", e);
        }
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
                out.write(new JSONObject().put("dir", dir).put("items", arr).toString().getBytes(StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(stateFile)) Log.w(TAG, "Couldn't save the downloads list");
        } catch (Exception e) {
            Log.w(TAG, "Couldn't save the downloads list", e);
        }
    }
}
