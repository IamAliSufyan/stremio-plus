package io.github.iamalisufyan.stremioplus.tvnative.data;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/** One download: what it is, where it comes from, and how far it got. Saved between runs as JSON. */
public final class Download {
    public static final String QUEUED = "queued", RUNNING = "running", PAUSED = "paused", DONE = "done", FAILED = "failed";
    /** Its streaming server or its drive is away (both go when the TV sleeps): carries on once they are back. */
    public static final String WAITING = "waiting";

    public final String id, metaId, type, videoId, name, poster;
    /** For an episode, "S01E03"; null for a movie. */
    public final String label;
    public final Map<String, String> headers;
    /** For a torrent, the streaming server is told about it first (the URL may end in /-1 until the server picks the file). */
    public final String createUrl;
    public final JSONObject createBody;
    public String url, status = QUEUED, file, error;
    public long total, downloaded;
    // Not saved.
    public long speed, smoothSpeed;

    public Download(String id, String metaId, String type, String videoId, String name, String label, String poster,
                    String url, Map<String, String> headers, String createUrl, JSONObject createBody) {
        this.id = id; this.metaId = metaId; this.type = type; this.videoId = videoId; this.name = name; this.label = label;
        this.poster = poster; this.url = url; this.headers = headers == null ? new HashMap<>() : new HashMap<>(headers);
        this.createUrl = createUrl; this.createBody = createBody;
    }

    /** "Nosferatu", or "Show · S01E03". */
    public String title() { return label == null ? name : name + " · " + label; }

    public boolean active() { return QUEUED.equals(status) || RUNNING.equals(status); }

    /** Failed before any of the video arrived (the source refused it, for example). */
    public boolean neverStarted() { return FAILED.equals(status) && downloaded == 0; }

    public static String episodeLabel(int season, int episode) {
        return String.format(Locale.US, "S%02dE%02d", season, episode);
    }

    /** A file name the TV's storage accepts: the title, the episode, and the video's own extension. */
    public static String fileName(String name, String label, String contentType, String url) {
        String base = ((name == null ? "" : name) + (label == null ? "" : " " + label))
            .replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", " ").replaceAll("\\s+", " ").trim();
        if (base.isEmpty()) base = "Video";
        if (base.length() > 120) base = base.substring(0, 120).trim();
        return base + "." + extension(contentType, url);
    }

    /** From the server's content type, then the link's own name; mp4 when neither says. */
    public static String extension(String contentType, String url) {
        String t = contentType == null ? "" : contentType.toLowerCase(Locale.US);
        if (t.contains("matroska")) return "mkv";
        if (t.contains("webm")) return "webm";
        if (t.contains("msvideo") || t.contains("avi")) return "avi";
        if (t.contains("quicktime")) return "mov";
        if (t.contains("mp2t")) return "ts";
        if (t.contains("mp4")) return "mp4";
        if (url != null) {
            String path = url.replaceFirst("[?#].*$", "");
            int dot = path.lastIndexOf('.'), slash = path.lastIndexOf('/');
            if (dot > slash && dot >= 0) {
                String ext = path.substring(dot + 1).toLowerCase(Locale.US);
                if (ext.matches("mkv|mp4|m4v|webm|avi|mov|ts")) return ext;
            }
        }
        return "mp4";
    }

    /** "512 KB", "4.5 MB", "230 MB", "1.2 GB". */
    public static String bytes(long n) {
        double kb = n / 1024.0, mb = kb / 1024.0, gb = mb / 1024.0;
        if (gb >= 1) return String.format(Locale.US, "%.1f GB", gb);
        if (mb >= 100) return String.format(Locale.US, "%.0f MB", mb);
        if (mb >= 1) return String.format(Locale.US, "%.1f MB", mb);
        return String.format(Locale.US, "%.0f KB", kb);
    }

    /** How much of the file is good: the app can stop between two saves, and then the file is longer than what was noted. */
    public static long have(long noted, long fileLength) { return Math.max(0, Math.min(noted, fileLength)); }

    /** The streaming server this torrent goes through ("http://127.0.0.1:11470/"); null for a direct link. */
    public String server() { return createUrl == null ? null : createUrl.replaceFirst("^(https?://[^/]+/).*$", "$1"); }

    /** Where to carry on writing: only after a 206 (the rest of the file); a 200 is the whole file again. */
    public static long resumeFrom(int httpCode, long have) { return httpCode == 206 ? have : 0; }

    public JSONObject toJson() throws JSONException {
        JSONObject h = new JSONObject();
        for (Map.Entry<String, String> e : headers.entrySet()) h.put(e.getKey(), e.getValue());
        return new JSONObject().put("id", id).put("metaId", metaId).put("type", type).put("videoId", videoId)
            .put("name", name).putOpt("label", label).putOpt("poster", poster).put("url", url).put("headers", h)
            .putOpt("createUrl", createUrl).putOpt("createBody", createBody).put("status", status)
            .putOpt("file", file).putOpt("error", error).put("total", total).put("downloaded", downloaded);
    }

    public static Download fromJson(JSONObject o) {
        Map<String, String> h = new HashMap<>();
        JSONObject hj = o.optJSONObject("headers");
        if (hj != null) for (Iterator<String> k = hj.keys(); k.hasNext(); ) { String key = k.next(); h.put(key, hj.optString(key)); }
        Download d = new Download(o.optString("id"), o.optString("metaId"), o.optString("type"), o.optString("videoId"),
            o.optString("name"), MetaItem.str(o, "label"), MetaItem.str(o, "poster"), o.optString("url"), h,
            MetaItem.str(o, "createUrl"), o.optJSONObject("createBody"));
        String s = o.optString("status", QUEUED);
        d.status = RUNNING.equals(s) ? QUEUED : s;
        d.file = MetaItem.str(o, "file");
        d.error = MetaItem.str(o, "error");
        d.total = o.optLong("total");
        d.downloaded = o.optLong("downloaded");
        return d;
    }
}
