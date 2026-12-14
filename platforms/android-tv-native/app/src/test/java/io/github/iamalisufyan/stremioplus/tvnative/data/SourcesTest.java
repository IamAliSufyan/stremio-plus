package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class SourcesTest {
    static final String ADDONS = "{\"addons\":["
        + "{\"transportUrl\":\"https://slow.test/manifest.json\",\"manifest\":{\"id\":\"s\",\"name\":\"Slow\",\"resources\":[\"stream\"],\"types\":[\"movie\"],\"idPrefixes\":[\"tt\"]}},"
        + "{\"transportUrl\":\"https://meta.test/manifest.json\",\"manifest\":{\"id\":\"m\",\"name\":\"Meta\",\"resources\":[\"meta\"],\"types\":[\"movie\"]}},"
        + "{\"transportUrl\":\"https://fast.test/manifest.json\",\"manifest\":{\"id\":\"f\",\"name\":\"Fast\",\"resources\":[\"stream\"],\"types\":[\"movie\"]}},"
        + "{\"transportUrl\":\"https://down.test/manifest.json\",\"manifest\":{\"id\":\"d\",\"name\":\"Down\",\"resources\":[\"stream\"],\"types\":[\"movie\"]}}]}";

    static class FakeApi extends Api {
        final List<String> asked = new ArrayList<>();
        FakeApi() { super("k"); }
        @Override public List<StreamItem> streams(Addon a, String type, String id, int timeoutMs) throws IOException {
            synchronized (asked) { asked.add(a.name); }
            List<StreamItem> l = new ArrayList<>();
            try {
                if (a.name.equals("Slow")) {
                    Thread.sleep(200);
                    l.add(StreamItem.parse(new JSONObject("{\"name\":\"S1\",\"infoHash\":\"aa\"}"), a.name));
                    l.add(StreamItem.parse(new JSONObject("{\"name\":\"YT\",\"ytId\":\"x\"}"), a.name));
                }
                if (a.name.equals("Fast")) l.add(StreamItem.parse(new JSONObject("{\"name\":\"F1\",\"url\":\"https://f.test/v.mp4\"}"), a.name));
            } catch (Exception e) { throw new IOException(e); }
            if (a.name.equals("Down")) throw new IOException("down");
            return l;
        }
    }

    @Test public void sourcesKeepAddonOrderAndDropUnplayable() throws Exception {
        FakeApi api = new FakeApi();
        List<StreamItem> s = Sources.load(api, Addon.parseCollection(new JSONObject(ADDONS)), "movie", "tt1");
        assertEquals(2, s.size());
        assertEquals("S1", s.get(0).name);
        assertEquals("F1", s.get(1).name);
        assertFalse(api.asked.contains("Meta"));
    }

    @Test public void sourcesShowAsEachAddonAnswersInAddonOrder() throws Exception {
        List<String> updates = new ArrayList<>();
        List<Boolean> dones = new ArrayList<>();
        Sources.load(new FakeApi(), Addon.parseCollection(new JSONObject(ADDONS)), "movie", "tt1", (sofar, done) -> {
            StringBuilder b = new StringBuilder();
            for (StreamItem i : sofar) b.append(i.name).append(' ');
            updates.add(b.toString().trim());
            dones.add(done);
        });
        assertEquals("F1", updates.get(0));                       // Fast answers before Slow
        assertEquals("S1 F1", updates.get(updates.size() - 1));   // Slow's sources go first: addon order
        assertTrue(dones.get(dones.size() - 1));
        assertEquals(1, dones.stream().filter(d -> d).count());
    }

    static MetaItem series() throws Exception {
        return MetaItem.parse(new JSONObject("{\"id\":\"tt9\",\"type\":\"series\",\"name\":\"S\",\"videos\":["
            + "{\"id\":\"tt9:0:1\",\"season\":0,\"episode\":1},"
            + "{\"id\":\"tt9:1:2\",\"season\":1,\"episode\":2},"
            + "{\"id\":\"tt9:1:1\",\"season\":1,\"episode\":1},"
            + "{\"id\":\"tt9:2:1\",\"season\":2,\"episode\":1}]}"));
    }

    static LibraryItem lib(String videoId, double offset) throws Exception {
        return LibraryItem.parse(new JSONObject("{\"_id\":\"tt9\",\"type\":\"series\",\"state\":{\"video_id\":\"" + videoId + "\",\"timeOffset\":" + offset + "}}"));
    }

    @Test public void nextEpisodeResumesInProgress() throws Exception {
        assertEquals("tt9:1:2", Sources.nextEpisode(series(), lib("tt9:1:2", 5000)).id);
        assertEquals("tt9:2:1", Sources.nextEpisode(series(), lib("tt9:1:2", 0)).id);
        assertEquals("tt9:2:1", Sources.nextEpisode(series(), lib("tt9:2:1", 0)).id);   // last one: stay on it
    }

    @Test public void nextEpisodeSkipsSpecials() throws Exception {
        assertEquals("tt9:1:1", Sources.nextEpisode(series(), null).id);
        assertEquals(1, Sources.episodes(series()).get(0).season);
        assertEquals(0, Sources.episodes(series()).get(3).season);
    }
}
