package io.github.iamalisufyan.stremioplus.tvnative.data;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.util.List;

/**
 * Library edits in Stremio's own format: add/remove, mark watched/unwatched, and remove from Continue watching.
 * Every field the server sent that isn't part of the edit is kept untouched.
 */
public final class LibraryEdit {
    private LibraryEdit() {}

    /** item: the library item as read just now (null if the title was never watched or added). */
    public static JSONObject setAdded(JSONObject item, MetaItem meta, boolean added, long nowMs) {
        try {
            String now = Instant.ofEpochMilli(nowMs).toString();
            JSONObject o = item != null ? new JSONObject(item.toString()) : Progress.newItem(meta, now);
            o.put("removed", !added);
            o.put("temp", false);
            o.put("_mtime", now);
            return o;
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Marks a movie watched or not watched; only state.timesWatched, flaggedWatched, lastWatched and _mtime change. */
    public static JSONObject setWatched(JSONObject item, MetaItem meta, boolean watched, long nowMs) {
        try {
            String now = Instant.ofEpochMilli(nowMs).toString();
            JSONObject o = item != null ? new JSONObject(item.toString()) : Progress.newItem(meta, now);
            JSONObject s = o.optJSONObject("state");
            if (s == null) { s = Progress.emptyState(); o.put("state", s); }
            if (watched) {
                s.put("timesWatched", Math.max(1, s.optInt("timesWatched", 0)));
                s.put("flaggedWatched", 1);
                s.put("lastWatched", now);
            } else {
                s.put("timesWatched", 0);
                s.put("flaggedWatched", 0);
            }
            o.put("_mtime", now);
            return o;
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Removes a title from Continue watching by zeroing state.timeOffset; everything else stays as it was. */
    public static JSONObject clearProgress(JSONObject item, MetaItem meta, long nowMs) {
        try {
            String now = Instant.ofEpochMilli(nowMs).toString();
            JSONObject o = item != null ? new JSONObject(item.toString()) : Progress.newItem(meta, now);
            JSONObject s = o.optJSONObject("state");
            if (s == null) { s = Progress.emptyState(); o.put("state", s); }
            s.put("timeOffset", 0);
            o.put("_mtime", now);
            return o;
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Marks episodes as watched or not, as Stremio does (stremio-core library_item.rs): the bits, the date of the last one,
     * and Continue watching moves past episodes that are now watched. Null when the stored marks can't be read safely.
     */
    public static JSONObject markEpisodes(JSONObject item, MetaItem meta, List<String> ids, boolean watched, long nowMs) {
        try {
            String now = Instant.ofEpochMilli(nowMs).toString();
            JSONObject o = item != null ? new JSONObject(item.toString()) : Progress.newItem(meta, now);
            JSONObject s = o.optJSONObject("state");
            if (s == null) { s = Progress.emptyState(); o.put("state", s); }
            WatchedBits bits = WatchedBits.fromMeta(s.isNull("watched") ? null : s.optString("watched"), meta);
            if (!bits.isWritable()) return null;
            bits.setAll(ids, watched);
            String encoded = bits.encode();
            s.put("watched", encoded == null ? JSONObject.NULL : encoded);
            if (watched) {
                List<Video> list = Sources.episodes(meta);
                long last = s.isNull("lastWatched") ? Long.MIN_VALUE : millis(s.optString("lastWatched"), Long.MAX_VALUE);
                int at = -1;
                for (int i = 0; i < list.size(); i++) {
                    Video v = list.get(i);
                    if (v.id.equals(s.optString("video_id")) && ids.contains(v.id)) at = i;
                    if (v.id.equals(ids.get(ids.size() - 1)) && millis(v.released, Long.MIN_VALUE) > last) s.put("lastWatched", v.released);
                }
                if (at >= 0) movePast(s, list, at, bits, nowMs);
            }
            o.put("_mtime", now);
            return o;
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** To the next released episode that isn't watched; never from a season into the specials. Nothing left: no resume point. */
    private static void movePast(JSONObject s, List<Video> list, int at, WatchedBits bits, long nowMs) throws JSONException {
        for (int i = at + 1; i < list.size(); i++) {
            Video next = list.get(i);
            if (next.season == 0 && list.get(i - 1).season != 0 || millis(next.released, Long.MIN_VALUE) > nowMs) break;
            if (bits.isWatched(next.id)) continue;
            s.put("video_id", next.id);
            s.put("overallTimeWatched", s.optLong("overallTimeWatched", 0) + s.optLong("timeWatched", 0));
            s.put("timeWatched", 0);
            s.put("flaggedWatched", 0);
            s.put("timeOffset", 1);
            return;
        }
        s.put("timeOffset", 0);
    }

    private static long millis(String date, long otherwise) {
        try { return Instant.parse(date).toEpochMilli(); } catch (RuntimeException e) { return otherwise; }
    }
}
