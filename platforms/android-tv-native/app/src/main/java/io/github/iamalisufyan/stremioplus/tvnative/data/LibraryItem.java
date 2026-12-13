package io.github.iamalisufyan.stremioplus.tvnative.data;

import org.json.JSONObject;

import java.time.Instant;

/** A title in the user's Stremio library (also titles only watched, kept as "temp"). */
public final class LibraryItem {
    public final JSONObject raw;
    public final String id, type, name, poster, videoId, watchedBits;
    public final boolean removed, temp;
    /** Watched at least once, or marked watched: Stremio's tick on the poster. */
    public final boolean watched;
    public final long mtime;
    /** Milliseconds, as Stremio stores them. */
    public final double timeOffset, duration;

    private LibraryItem(JSONObject raw, String id, String type, String name, String poster, String videoId, String watchedBits,
                        boolean removed, boolean temp, long mtime, double timeOffset, double duration, boolean watched) {
        this.watched = watched;
        this.raw = raw; this.id = id; this.type = type; this.name = name; this.poster = poster; this.videoId = videoId;
        this.watchedBits = watchedBits;
        this.removed = removed; this.temp = temp; this.mtime = mtime; this.timeOffset = timeOffset; this.duration = duration;
    }

    public static LibraryItem parse(JSONObject o) {
        JSONObject s = o.optJSONObject("state");
        if (s == null) s = new JSONObject();
        return new LibraryItem(o, o.optString("_id"), o.optString("type"), o.optString("name"), MetaItem.str(o, "poster"),
            MetaItem.str(s, "video_id"), MetaItem.str(s, "watched"), o.optBoolean("removed"), o.optBoolean("temp"), time(o.opt("_mtime")),
            s.optDouble("timeOffset", 0), s.optDouble("duration", 0),
            s.optInt("timesWatched", 0) > 0 || s.optInt("flaggedWatched", 0) > 0);
    }

    static long time(Object v) {
        if (v instanceof Number) return ((Number) v).longValue();
        if (v instanceof String) try { return Instant.parse((String) v).toEpochMilli(); } catch (Exception ignored) { }
        return 0;
    }

    /** A copy of the library with this item replaced (or added); the old list is left as it was. */
    public static java.util.List<LibraryItem> replace(java.util.List<LibraryItem> library, LibraryItem item) {
        java.util.List<LibraryItem> out = new java.util.ArrayList<>(library);
        for (int i = 0; i < out.size(); i++) if (out.get(i).id.equals(item.id)) { out.set(i, item); return out; }
        out.add(item);
        return out;
    }
}
