package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Collections;

public class LibraryEditTest {
    static MetaItem meta() throws Exception {
        return MetaItem.parse(new JSONObject("{\"id\":\"tt1\",\"type\":\"movie\",\"name\":\"Nosferatu\",\"poster\":\"https://p.test/1.jpg\"}"));
    }

    @Test public void addingAWatchedTitleKeepsItsProgress() throws Exception {
        JSONObject watched = new JSONObject("{\"_id\":\"tt1\",\"type\":\"movie\",\"name\":\"Nosferatu\",\"removed\":true,\"temp\":true,"
            + "\"_mtime\":\"2026-01-01T00:00:00Z\",\"state\":{\"timeOffset\":5000,\"video_id\":\"tt1\"}}");
        JSONObject o = LibraryEdit.setAdded(watched, meta(), true, 1765300000000L);
        assertFalse(o.getBoolean("removed"));
        assertFalse(o.getBoolean("temp"));
        assertEquals(5000, o.getJSONObject("state").getLong("timeOffset"));
        assertEquals("2025-12-09T17:06:40Z", o.getString("_mtime"));
        assertTrue(watched.getBoolean("removed"));                 // the input is left as it was
    }

    @Test public void addingANewTitleMakesAStremioItem() throws Exception {
        JSONObject o = LibraryEdit.setAdded(null, meta(), true, 1765300000000L);
        assertEquals("tt1", o.getString("_id"));
        assertEquals("movie", o.getString("type"));
        assertEquals("https://p.test/1.jpg", o.getString("poster"));
        assertFalse(o.getBoolean("removed"));
        assertFalse(o.getBoolean("temp"));
        assertNotNull(o.getJSONObject("state"));
    }

    @Test public void removingMarksItRemoved() throws Exception {
        JSONObject added = LibraryEdit.setAdded(null, meta(), true, 1765300000000L);
        JSONObject o = LibraryEdit.setAdded(added, meta(), false, 1765300001000L);
        assertTrue(o.getBoolean("removed"));
        assertFalse(LibraryItem.parse(o).temp);
    }

    @Test public void markWatchedPreservesUnknownFields() throws Exception {
        JSONObject server = new JSONObject("{\"_id\":\"tt1\",\"type\":\"movie\",\"name\":\"Nosferatu\",\"removed\":false,\"temp\":false,"
            + "\"customTop\":\"keep-me\",\"_mtime\":\"2026-01-01T00:00:00Z\","
            + "\"state\":{\"timeOffset\":1200,\"timesWatched\":0,\"flaggedWatched\":0,\"customState\":42}}");
        JSONObject o = LibraryEdit.setWatched(server, meta(), true, 1765300000000L);
        JSONObject s = o.getJSONObject("state");
        assertEquals(1, s.getInt("timesWatched"));
        assertEquals(1, s.getInt("flaggedWatched"));
        assertEquals("2025-12-09T17:06:40Z", s.getString("lastWatched"));
        assertEquals("2025-12-09T17:06:40Z", o.getString("_mtime"));
        assertEquals("keep-me", o.getString("customTop"));
        assertEquals(42, s.getInt("customState"));
        assertEquals(1200, s.getLong("timeOffset"));
        assertTrue(LibraryItem.parse(o).watched);
        assertEquals(0, server.getJSONObject("state").getInt("timesWatched"));
    }

    @Test public void markUnwatchedClearsFlagsAndPreservesUnknownFields() throws Exception {
        JSONObject server = new JSONObject("{\"_id\":\"tt1\",\"type\":\"movie\",\"name\":\"Nosferatu\",\"removed\":false,\"temp\":false,"
            + "\"extra\":\"stay\",\"state\":{\"timeOffset\":900,\"timesWatched\":3,\"flaggedWatched\":1,\"video_id\":\"tt1\",\"extraS\":\"ok\"}}");
        JSONObject o = LibraryEdit.setWatched(server, meta(), false, 1765300001000L);
        JSONObject s = o.getJSONObject("state");
        assertEquals(0, s.getInt("timesWatched"));
        assertEquals(0, s.getInt("flaggedWatched"));
        assertEquals("stay", o.getString("extra"));
        assertEquals("ok", s.getString("extraS"));
        assertEquals(900, s.getLong("timeOffset"));
        assertEquals("2025-12-09T17:06:41Z", o.getString("_mtime"));
        assertFalse(LibraryItem.parse(o).watched);
    }

    @Test public void markWatchedOnNewTitleCreatesItem() throws Exception {
        JSONObject o = LibraryEdit.setWatched(null, meta(), true, 1765300000000L);
        assertEquals("tt1", o.getString("_id"));
        assertTrue(LibraryItem.parse(o).watched);
    }

    @Test public void clearProgressZeroesOffsetAndPreservesUnknownFields() throws Exception {
        JSONObject server = new JSONObject("{\"_id\":\"tt1\",\"type\":\"movie\",\"name\":\"Nosferatu\",\"removed\":false,\"temp\":false,"
            + "\"customTop\":true,\"state\":{\"timeOffset\":45000,\"duration\":90000,\"timesWatched\":1,\"flaggedWatched\":1,\"customState\":\"abc\"}}");
        JSONObject o = LibraryEdit.clearProgress(server, meta(), 1765300002000L);
        JSONObject s = o.getJSONObject("state");
        assertEquals(0, s.getLong("timeOffset"));
        assertEquals(90000, s.getLong("duration"));
        assertEquals(1, s.getInt("timesWatched"));
        assertEquals(1, s.getInt("flaggedWatched"));
        assertTrue(o.getBoolean("customTop"));
        assertEquals("abc", s.getString("customState"));
        assertEquals("2025-12-09T17:06:42Z", o.getString("_mtime"));
        assertTrue(ContinueWatching.from(Collections.singletonList(LibraryItem.parse(o)), 10).isEmpty());
        assertEquals(45000, server.getJSONObject("state").getLong("timeOffset"));
    }
}
