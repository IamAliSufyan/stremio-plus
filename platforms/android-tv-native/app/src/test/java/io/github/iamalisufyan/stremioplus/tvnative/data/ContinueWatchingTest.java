package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class ContinueWatchingTest {
    static LibraryItem item(String id, String mtime, double offset, boolean removed, boolean temp) throws Exception {
        return LibraryItem.parse(new JSONObject("{\"_id\":\"" + id + "\",\"type\":\"movie\",\"name\":\"" + id + "\",\"removed\":" + removed
            + ",\"temp\":" + temp + ",\"_mtime\":\"" + mtime + "\",\"state\":{\"timeOffset\":" + offset + ",\"duration\":5000000}}"));
    }

    @Test public void continueWatchingNewestFirst() throws Exception {
        List<LibraryItem> out = ContinueWatching.from(Arrays.asList(
            item("a", "2026-12-01T00:00:00Z", 10, false, false),
            item("b", "2026-12-03T00:00:00Z", 10, false, false),
            item("c", "2026-12-02T00:00:00Z", 10, true, true)), 20);
        assertEquals(3, out.size());
        assertEquals("b", out.get(0).id);
        assertEquals("c", out.get(1).id);
        assertEquals("a", out.get(2).id);
        assertEquals(2, ContinueWatching.from(out, 2).size());
    }

    @Test public void continueWatchingSkipsZeroProgressAndRemoved() throws Exception {
        List<LibraryItem> out = ContinueWatching.from(Arrays.asList(
            item("zero", "2026-12-01T00:00:00Z", 0, false, false),
            item("removed", "2026-12-01T00:00:00Z", 50, true, false),
            item("ok", "2026-12-01T00:00:00Z", 50, false, false)), 20);
        assertEquals(1, out.size());
        assertEquals("ok", out.get(0).id);
    }
}
