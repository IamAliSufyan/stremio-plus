package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

public class ProgressTest {
    static final long NOW = 1765250000000L;   // 2025-12-09
    static final String ITEM = "{\"_id\":\"tt1\",\"name\":\"M\",\"type\":\"movie\",\"poster\":\"p\",\"posterShape\":\"poster\",\"removed\":false,\"temp\":false,"
        + "\"_ctime\":\"2024-08-17T20:17:03.464Z\",\"_mtime\":\"2024-08-18T22:46:37.499Z\",\"custom\":\"keep me\","
        + "\"state\":{\"lastWatched\":\"2024-08-18T22:04:49.175Z\",\"timeWatched\":1000,\"timeOffset\":5,\"overallTimeWatched\":7,"
        + "\"timesWatched\":0,\"flaggedWatched\":0,\"duration\":0,\"video_id\":\"tt1\",\"watched\":\"x:1:eJ\",\"noNotif\":false},"
        + "\"behaviorHints\":{\"defaultVideoId\":null,\"featuredVideoId\":null,\"hasScheduledVideos\":false}}";
    static MetaItem meta() { return new MetaItem("tt1", "movie", "M", "p", null, null, null, null, null, null); }

    @Test public void progressKeepsOtherFields() throws Exception {
        JSONObject out = Progress.apply(new JSONObject(ITEM), meta(), "tt1", 60000, 6000000, 30000, NOW);
        assertEquals("keep me", out.getString("custom"));
        assertEquals("2024-08-17T20:17:03.464Z", out.getString("_ctime"));
        JSONObject s = out.getJSONObject("state");
        assertEquals(60000, s.getLong("timeOffset"));
        assertEquals(6000000, s.getLong("duration"));
        assertEquals(31000, s.getLong("timeWatched"));
        assertEquals(30007, s.getLong("overallTimeWatched"));
        assertEquals("x:1:eJ", s.getString("watched"));
        assertEquals(java.time.Instant.ofEpochMilli(NOW).toString(), out.getString("_mtime"));
        assertEquals(out.getString("_mtime"), s.getString("lastWatched"));
        assertEquals(0, s.getInt("timesWatched"));
        assertFalse(out.getBoolean("removed"));
    }

    @Test public void progressMarksWatchedPast90Percent() throws Exception {
        JSONObject s = Progress.apply(new JSONObject(ITEM), meta(), "tt1", 5500000, 6000000, 1000, NOW).getJSONObject("state");
        assertEquals(1, s.getInt("timesWatched"));
        assertEquals(1, s.getInt("flaggedWatched"));
        assertEquals(0, s.getLong("timeOffset"));
    }

    @Test public void watchedCountsOnceWhileSavingPast90Percent() throws Exception {
        JSONObject first = Progress.apply(new JSONObject(ITEM), meta(), "tt1", 5500000, 6000000, 1000, NOW);
        JSONObject second = Progress.apply(first, meta(), "tt1", 5530000, 6000000, 30000, NOW + 30000);
        JSONObject third = Progress.apply(second, meta(), "tt1", 5560000, 6000000, 30000, NOW + 60000);
        assertEquals(1, third.getJSONObject("state").getInt("timesWatched"));
    }

    @Test public void newEpisodeStartsItsOwnWatchTime() throws Exception {
        JSONObject done = Progress.apply(new JSONObject(ITEM), meta(), "tt1", 5500000, 6000000, 1000, NOW);
        JSONObject s = Progress.apply(done, meta(), "tt1:1:2", 60000, 6000000, 30000, NOW + 30000).getJSONObject("state");
        assertEquals(30000, s.getLong("timeWatched"));
        assertEquals(0, s.getInt("flaggedWatched"));
        assertEquals(1, s.getInt("timesWatched"));
        assertEquals(60000, s.getLong("timeOffset"));
    }

    @Test public void progressCreatesNewItemWithRequiredFields() throws Exception {
        JSONObject out = Progress.apply(null, meta(), "tt1", 60000, 6000000, 1000, NOW);
        for (String k : new String[]{"_id", "name", "type", "poster", "posterShape", "removed", "temp", "_ctime", "_mtime", "state", "behaviorHints"})
            assertTrue(k, out.has(k));
        assertTrue(out.getBoolean("removed"));
        assertTrue(out.getBoolean("temp"));
        JSONObject s = out.getJSONObject("state");
        for (String k : new String[]{"lastWatched", "timeWatched", "timeOffset", "overallTimeWatched", "timesWatched", "flaggedWatched", "duration", "video_id", "watched", "noNotif"})
            assertTrue(k, s.has(k));
        assertEquals(60000, s.getLong("timeOffset"));
    }
}
