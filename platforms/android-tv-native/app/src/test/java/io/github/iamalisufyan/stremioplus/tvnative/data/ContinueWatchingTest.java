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

    @Test public void subtitleShowsSeriesEpisodeAndMinutesLeft() throws Exception {
        LibraryItem ep = LibraryItem.parse(new JSONObject("{\"_id\":\"tt0001\",\"type\":\"series\",\"name\":\"Sample Show\","
            + "\"state\":{\"video_id\":\"tt0001:1:3\",\"timeOffset\":1080000,\"duration\":1800000}}"));
        assertEquals("S1 E3 · 12 min left", ContinueWatching.subtitle(ep));
    }

    @Test public void subtitleShowsMovieMinutesLeftAndNullWhenDurationUnknown() throws Exception {
        LibraryItem movie = LibraryItem.parse(new JSONObject("{\"_id\":\"tt0002\",\"type\":\"movie\",\"name\":\"Nosferatu\","
            + "\"state\":{\"timeOffset\":720000,\"duration\":3600000}}"));
        assertEquals("48 min left", ContinueWatching.subtitle(movie));

        LibraryItem unknown = LibraryItem.parse(new JSONObject("{\"_id\":\"tt0003\",\"type\":\"movie\",\"name\":\"Carmencita\","
            + "\"state\":{\"timeOffset\":60000,\"duration\":0}}"));
        assertNull(ContinueWatching.subtitle(unknown));
    }

    @Test public void cardImagePrefersEpisodeStillThenBackgroundThenPoster() throws Exception {
        LibraryItem ep = LibraryItem.parse(new JSONObject("{\"_id\":\"tt0001\",\"type\":\"series\",\"name\":\"Sample Show\","
            + "\"poster\":\"https://example.test/poster.jpg\",\"state\":{\"video_id\":\"tt0001:1:3\",\"timeOffset\":1000,\"duration\":60000}}"));
        MetaItem metaWithStill = MetaItem.parse(new JSONObject("{\"id\":\"tt0001\",\"type\":\"series\",\"name\":\"Sample Show\","
            + "\"background\":\"https://example.test/bg.jpg\",\"videos\":[{\"id\":\"tt0001:1:3\",\"season\":1,\"episode\":3,\"thumbnail\":\"https://example.test/still.jpg\"}]}"));
        assertEquals("https://example.test/still.jpg", ContinueWatching.cardImage(ep, metaWithStill));

        MetaItem metaBgOnly = MetaItem.parse(new JSONObject("{\"id\":\"tt0001\",\"type\":\"series\",\"name\":\"Sample Show\","
            + "\"background\":\"https://example.test/bg.jpg\"}"));
        assertEquals("https://example.test/bg.jpg", ContinueWatching.cardImage(ep, metaBgOnly));

        LibraryItem nonImdb = LibraryItem.parse(new JSONObject("{\"_id\":\"custom:1\",\"type\":\"movie\",\"name\":\"Local Film\","
            + "\"poster\":\"https://example.test/p.jpg\",\"state\":{\"timeOffset\":1000,\"duration\":60000}}"));
        assertEquals("https://example.test/p.jpg", ContinueWatching.cardImage(nonImdb, null));
    }
}
