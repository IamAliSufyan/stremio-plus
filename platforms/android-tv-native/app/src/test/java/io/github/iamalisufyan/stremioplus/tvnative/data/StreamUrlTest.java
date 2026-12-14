package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

public class StreamUrlTest {
    @Test public void torrentUrlAndCreateBody() throws Exception {
        StreamItem s = StreamItem.parse(new JSONObject("{\"infoHash\":\"ABC\",\"fileIdx\":2,\"sources\":[\"tracker:udp://t.test:80\",\"dht:abc\"]}"), "T");
        StreamUrl.Playable p = StreamUrl.of(s, "http://127.0.0.1:11470/");
        assertEquals("http://127.0.0.1:11470/abc/2", p.url);
        assertEquals("http://127.0.0.1:11470/abc/create", p.createUrl);
        JSONObject b = p.createBody;
        assertEquals("abc", b.getJSONObject("torrent").getString("infoHash"));
        assertEquals(2, b.getJSONObject("peerSearch").getJSONArray("sources").length());
        assertEquals(40, b.getJSONObject("peerSearch").getInt("min"));
        assertEquals(150, b.getJSONObject("peerSearch").getInt("max"));
        assertTrue(b.has("guessFileIdx"));
        StreamItem noIdx = StreamItem.parse(new JSONObject("{\"infoHash\":\"abc\"}"), "T");
        assertEquals("http://127.0.0.1:11470/abc/-1", StreamUrl.of(noIdx, "http://127.0.0.1:11470").url);
        assertEquals("http://127.0.0.1:11470/abc/5", StreamUrl.withFileIdx(StreamUrl.of(noIdx, "http://127.0.0.1:11470"), 5).url);
    }

    @Test public void torrentWithoutSourcesStillFindsPeers() throws Exception {
        // Sources with no peer list must still let the server look for peers (DHT), like Stremio's own apps.
        StreamItem s = StreamItem.parse(new JSONObject("{\"infoHash\":\"abc\",\"fileIdx\":0}"), "T");
        org.json.JSONArray src = StreamUrl.of(s, "http://127.0.0.1:11470/").createBody.getJSONObject("peerSearch").getJSONArray("sources");
        assertEquals(1, src.length());
        assertEquals("dht:abc", src.getString(0));
    }

    @Test public void urlStreamKeepsHeaders() throws Exception {
        StreamItem s = StreamItem.parse(new JSONObject("{\"url\":\"https://cdn.test/v.mp4\",\"behaviorHints\":{\"proxyHeaders\":{\"request\":{\"Referer\":\"https://x.test\"}}}}"), "D");
        StreamUrl.Playable p = StreamUrl.of(s, "http://127.0.0.1:11470/");
        assertEquals("https://cdn.test/v.mp4", p.url);
        assertNull(p.createUrl);
        assertEquals("https://x.test", p.headers.get("Referer"));
    }
}
