package io.github.iamalisufyan.stremioplus.tvnative.data;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;

/**
 * Watch progress written back to the Stremio library, in Stremio's own format. Only the progress
 * fields change; everything else in the item is kept as it was.
 */
public final class Progress {
    private Progress() {}
    static final double WATCHED_AT = 0.9;

    /**
     * item: the library item as read just now (null if the title isn't in the library).
     * watchedMs: how much was watched since the last save.
     */
    public static JSONObject apply(JSONObject item, MetaItem meta, String videoId, long posMs, long durMs, long watchedMs, long nowMs) {
        try {
            String now = Instant.ofEpochMilli(nowMs).toString();
            JSONObject o = item != null ? new JSONObject(item.toString()) : newItem(meta, now);
            JSONObject s = o.optJSONObject("state");
            if (s == null) { s = emptyState(); o.put("state", s); }
            boolean done = durMs > 0 && posMs >= durMs * WATCHED_AT;
            boolean sameVideo = videoId.equals(s.optString("video_id", null));
            // Already counted: an earlier save of this watch passed 90% and reset the offset.
            boolean counted = sameVideo && s.optInt("flaggedWatched", 0) == 1 && s.optLong("timeOffset", 0) == 0;
            if (!sameVideo) { s.put("timeWatched", 0); s.put("flaggedWatched", 0); }
            s.put("timeOffset", done ? 0 : posMs);
            s.put("duration", durMs);
            s.put("video_id", videoId);
            s.put("lastWatched", now);
            s.put("timeWatched", s.optLong("timeWatched", 0) + watchedMs);
            s.put("overallTimeWatched", s.optLong("overallTimeWatched", 0) + watchedMs);
            if (done && !counted) {
                s.put("timesWatched", s.optInt("timesWatched", 0) + 1);
                s.put("flaggedWatched", 1);
            }
            o.put("_mtime", now);
            return o;
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A title watched without being added: Stremio keeps those as removed + temp. */
    static JSONObject newItem(MetaItem meta, String now) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("_id", meta.id);
        o.put("name", meta.name == null ? "" : meta.name);
        o.put("type", meta.type);
        o.put("poster", meta.poster == null ? JSONObject.NULL : meta.poster);
        o.put("posterShape", "poster");
        o.put("removed", true);
        o.put("temp", true);
        o.put("_ctime", now);
        o.put("_mtime", now);
        o.put("state", emptyState());
        o.put("behaviorHints", new JSONObject().put("defaultVideoId", JSONObject.NULL).put("featuredVideoId", JSONObject.NULL)
            .put("hasScheduledVideos", false));
        return o;
    }

    private static JSONObject emptyState() throws JSONException {
        return new JSONObject().put("lastWatched", JSONObject.NULL).put("timeWatched", 0).put("timeOffset", 0)
            .put("overallTimeWatched", 0).put("timesWatched", 0).put("flaggedWatched", 0).put("duration", 0)
            .put("video_id", JSONObject.NULL).put("watched", JSONObject.NULL).put("noNotif", false);
    }
}
