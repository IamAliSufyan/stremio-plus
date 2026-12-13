package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class WatchedBitsTest {
    @Test public void roundTripAndLsbOrder() {
        List<String> ids = Arrays.asList("tt9:1:1", "tt9:1:2", "tt9:1:3", "tt9:1:4", "tt9:2:1", "tt9:2:2", "tt9:2:3", "tt9:2:4", "tt9:2:5");
        WatchedBits w = WatchedBits.parse(null, ids);
        assertTrue(w.isWritable());
        w.setWatched("tt9:1:1", true);
        w.setWatched("tt9:1:3", true);
        w.setWatched("tt9:2:5", true);

        String encoded = w.encode();
        assertNotNull(encoded);
        assertTrue(encoded.startsWith("tt9:2:5:9:"));

        WatchedBits back = WatchedBits.parse(encoded, ids);
        assertTrue(back.isWritable());
        assertTrue(back.isWatched("tt9:1:1"));
        assertFalse(back.isWatched("tt9:1:2"));
        assertTrue(back.isWatched("tt9:1:3"));
        assertFalse(back.isWatched("tt9:1:4"));
        assertTrue(back.isWatched("tt9:2:5"));
    }

    @Test public void shiftsWhenVideosPrependedAppendedOrRemoved() {
        List<String> orig = Arrays.asList("tt9:1:1", "tt9:1:2", "tt9:1:3");
        WatchedBits w = WatchedBits.parse(null, orig);
        w.setWatched("tt9:1:2", true);
        w.setWatched("tt9:1:3", true);
        String encoded = w.encode();

        // Prepended a special at index 0
        List<String> prepended = Arrays.asList("tt9:0:1", "tt9:1:1", "tt9:1:2", "tt9:1:3");
        WatchedBits p = WatchedBits.parse(encoded, prepended);
        assertTrue(p.isWritable());
        assertFalse(p.isWatched("tt9:0:1"));
        assertFalse(p.isWatched("tt9:1:1"));
        assertTrue(p.isWatched("tt9:1:2"));
        assertTrue(p.isWatched("tt9:1:3"));

        // Appended a new episode at the end
        List<String> appended = Arrays.asList("tt9:1:1", "tt9:1:2", "tt9:1:3", "tt9:1:4");
        WatchedBits a = WatchedBits.parse(encoded, appended);
        assertTrue(a.isWritable());
        assertFalse(a.isWatched("tt9:1:1"));
        assertTrue(a.isWatched("tt9:1:2"));
        assertTrue(a.isWatched("tt9:1:3"));
        assertFalse(a.isWatched("tt9:1:4"));

        // Removed first episode
        List<String> trimmed = Arrays.asList("tt9:1:2", "tt9:1:3");
        WatchedBits t = WatchedBits.parse(encoded, trimmed);
        assertTrue(t.isWritable());
        assertTrue(t.isWatched("tt9:1:2"));
        assertTrue(t.isWatched("tt9:1:3"));
    }

    @Test public void unreadableOrUnanchoredNeverOverwrites() {
        List<String> ids = Arrays.asList("tt9:1:1", "tt9:1:2");

        WatchedBits badFormat = WatchedBits.parse("not-a-bitfield", ids);
        assertFalse(badFormat.isWritable());
        assertNull(badFormat.encode());

        WatchedBits badBase64 = WatchedBits.parse("tt9:1:2:2:!!!not-base64!!!", ids);
        assertFalse(badBase64.isWritable());
        assertNull(badBase64.encode());

        WatchedBits missingAnchor = WatchedBits.parse("tt9:9:9:2:eJwDAAAAAAE=", ids);
        assertFalse(missingAnchor.isWritable());
        assertNull(missingAnchor.encode());

        WatchedBits emptyMeta = WatchedBits.parse(null, Collections.emptyList());
        assertFalse(emptyMeta.isWritable());
        assertNull(emptyMeta.encode());
    }

    private static MetaItem show(Object[]... eps) {
        MetaItem m = new MetaItem("tt9", "series", "Nosferatu Series", null, null, null, null, null, null, null);
        for (Object[] e : eps) m.videos.add(new Video("tt9:" + e[0] + ":" + e[1], null, (int) e[0], (int) e[1], (String) e[2], null));
        return m;
    }

    private static final String OLD = "2020-01-01T00:00:00.000Z", FUTURE = "2099-01-01T00:00:00.000Z";

    /** An addon sends specials first and seasons mixed; Stremio sorts them, specials last. */
    private static MetaItem mixed() {
        return show(new Object[]{0, 1, OLD}, new Object[]{2, 1, OLD}, new Object[]{1, 2, OLD}, new Object[]{1, 1, OLD}, new Object[]{2, 2, FUTURE});
    }

    @Test public void usesStremiosOrderWithSpecialsLast() {
        WatchedBits w = WatchedBits.fromMeta(null, mixed());
        w.setWatched("tt9:1:2", true);
        assertTrue(w.encode().startsWith("tt9:1:2:2:"));
        assertEquals(Collections.singleton("tt9:1:2"),
            WatchedBits.parse(w.encode(), Arrays.asList("tt9:1:1", "tt9:1:2", "tt9:2:1", "tt9:2:2", "tt9:0:1")).watchedIds());
        w.setWatched("tt9:0:1", true);
        assertTrue(w.encode().startsWith("tt9:0:1:5:"));
    }

    @Test public void newSeasonBeforeSpecialsKeepsMarks() {
        WatchedBits w = WatchedBits.parse(null, Arrays.asList("tt9:1:1", "tt9:1:2", "tt9:0:1"));
        w.setWatched("tt9:1:1", true);
        WatchedBits later = WatchedBits.parse(w.encode(), Arrays.asList("tt9:1:1", "tt9:1:2", "tt9:2:1", "tt9:2:2", "tt9:0:1"));
        assertEquals(Collections.singleton("tt9:1:1"), later.watchedIds());
    }

    @Test public void neverWritesWhenNumbersAreMissing() {
        MetaItem m = mixed();
        m.videos.get(1).numbered = false;
        assertFalse(WatchedBits.fromMeta(null, m).isWritable());
        assertNull(LibraryEdit.markEpisodes(null, m, Arrays.asList("tt9:1:1"), true, 1700000000000L));
    }

    private static JSONObject item(String videoId) throws Exception {
        return new JSONObject().put("_id", "tt9").put("type", "series").put("name", "Nosferatu Series").put("customField", "keep-me")
            .put("state", new JSONObject().put("timeOffset", 12345).put("timeWatched", 500).put("overallTimeWatched", 100)
                .put("video_id", videoId).put("lastWatched", "2021-01-01T00:00:00Z").put("watched", JSONObject.NULL));
    }

    @Test public void markingMovesContinueWatchingOn() throws Exception {
        JSONObject out = LibraryEdit.markEpisodes(item("tt9:1:1"), mixed(), Arrays.asList("tt9:1:1", "tt9:1:2"), true, 1700000000000L);
        JSONObject s = out.getJSONObject("state");
        assertEquals("keep-me", out.getString("customField"));
        assertEquals("tt9:2:1", s.getString("video_id"));
        assertEquals(1, s.getInt("timeOffset"));
        assertEquals(600, s.getInt("overallTimeWatched"));
        assertEquals("2021-01-01T00:00:00Z", s.getString("lastWatched"));

        // The next one isn't out yet: nothing to resume.
        s = LibraryEdit.markEpisodes(out, mixed(), Arrays.asList("tt9:2:1"), true, 1700000000000L).getJSONObject("state");
        assertEquals(0, s.getInt("timeOffset"));
    }

    @Test public void markingAnotherEpisodeOrUnmarkingLeavesResumeAlone() throws Exception {
        JSONObject out = LibraryEdit.markEpisodes(item("tt9:2:1"), mixed(), Arrays.asList("tt9:1:1"), true, 1700000000000L);
        assertEquals("tt9:2:1", out.getJSONObject("state").getString("video_id"));
        assertEquals(12345, out.getJSONObject("state").getInt("timeOffset"));
        out = LibraryEdit.markEpisodes(out, mixed(), Arrays.asList("tt9:1:1"), false, 1700000000000L);
        assertTrue(out.getJSONObject("state").isNull("watched"));
        assertEquals(12345, out.getJSONObject("state").getInt("timeOffset"));
    }
}
