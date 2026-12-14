package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

public class ParseTest {
    static final String COLLECTION = "{\"addons\":["
        + "{\"transportUrl\":\"https://v3-cinemeta.strem.io/manifest.json\",\"manifest\":{\"id\":\"com.linvo.cinemeta\",\"name\":\"Cinemeta\","
        + "\"resources\":[\"catalog\",{\"name\":\"meta\",\"types\":[\"movie\",\"series\"],\"idPrefixes\":[\"tt\"]}],\"types\":[\"movie\",\"series\"],"
        + "\"catalogs\":[{\"type\":\"movie\",\"id\":\"top\",\"name\":\"Popular\",\"extra\":[{\"name\":\"genre\"},{\"name\":\"skip\"}]},"
        + "{\"type\":\"movie\",\"id\":\"year\",\"name\":\"New\",\"extra\":[{\"name\":\"genre\",\"isRequired\":true}]}]}},"
        + "{\"transportUrl\":\"https://example.test/streams/manifest.json\",\"manifest\":{\"id\":\"x.streams\",\"name\":\"Streams\","
        + "\"resources\":[\"stream\"],\"types\":[\"movie\",\"series\"],\"idPrefixes\":[\"tt\"],\"catalogs\":[]}}]}";

    @Test public void parsesAddonCollection() throws Exception {
        List<Addon> addons = Addon.parseCollection(new JSONObject(COLLECTION));
        assertEquals(2, addons.size());
        Addon cinemeta = addons.get(0), streams = addons.get(1);
        assertEquals("https://v3-cinemeta.strem.io", cinemeta.base());
        assertEquals(2, cinemeta.catalogs.size());
        assertFalse(cinemeta.catalogs.get(0).needsExtra);
        assertTrue(cinemeta.catalogs.get(1).needsExtra);
        assertTrue(cinemeta.servesMeta("movie", "tt0063350"));
        assertFalse(cinemeta.servesStreams("movie", "tt0063350"));
        assertTrue(streams.servesStreams("movie", "tt0063350"));
        assertFalse(streams.servesStreams("movie", "kitsu:1"));
        assertFalse(streams.servesStreams("tv", "tt1"));
    }

    @Test public void parsesMetaWithVideos() throws Exception {
        MetaItem m = MetaItem.parse(new JSONObject("{\"id\":\"tt1\",\"type\":\"series\",\"name\":\"Show\",\"imdbRating\":\"8.1\","
            + "\"releaseInfo\":\"2001-2004\",\"videos\":[{\"id\":\"tt1:1:2\",\"title\":\"Two\",\"season\":1,\"episode\":2},"
            + "{\"id\":\"tt1:0:1\",\"name\":\"Special\",\"season\":0,\"episode\":1}]}"));
        assertEquals("Show", m.name);
        assertEquals("8.1", m.imdbRating);
        assertEquals(2, m.videos.size());
        assertEquals(1, m.videos.get(0).season);
        assertEquals(2, m.videos.get(0).episode);
        assertEquals("Special", m.videos.get(1).title);
        assertNull(m.poster);
    }

    @Test public void parsesTorrentStream() throws Exception {
        StreamItem s = StreamItem.parse(new JSONObject("{\"name\":\"T 1080p\",\"title\":\"File\\nð\u009f\u0091¤ 2\",\"infoHash\":\"ABC\",\"fileIdx\":3,"
            + "\"sources\":[\"tracker:udp://t.test:80\",\"dht:abc\"]}"), "T");
        assertEquals("abc", s.infoHash);
        assertEquals(3, s.fileIdx);
        assertEquals(2, s.sources.size());
        assertNull(s.url);
        assertTrue(s.playable());
    }

    @Test public void parsesUrlStreamHeaders() throws Exception {
        StreamItem s = StreamItem.parse(new JSONObject("{\"name\":\"D\",\"url\":\"https://cdn.test/v.mp4\","
            + "\"behaviorHints\":{\"proxyHeaders\":{\"request\":{\"Referer\":\"https://x.test\"}}}}"), "D");
        assertEquals("https://cdn.test/v.mp4", s.url);
        assertEquals(-1, s.fileIdx);
        assertEquals("https://x.test", s.requestHeaders.get("Referer"));
        assertFalse(StreamItem.parse(new JSONObject("{\"ytId\":\"x\"}"), "Y").playable());
    }

    @Test public void parsesLibraryItemMissingState() throws Exception {
        LibraryItem i = LibraryItem.parse(new JSONObject("{\"_id\":\"tt1\",\"type\":\"movie\",\"name\":\"M\",\"_mtime\":\"2026-12-01T10:00:00.000Z\"}"));
        assertEquals("tt1", i.id);
        assertEquals(0, i.timeOffset, 0);
        assertNull(i.videoId);
        assertFalse(i.removed);
        assertTrue(i.mtime > 0);
    }
}
