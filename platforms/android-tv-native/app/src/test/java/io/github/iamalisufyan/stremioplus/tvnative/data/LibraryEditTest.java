package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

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
}
