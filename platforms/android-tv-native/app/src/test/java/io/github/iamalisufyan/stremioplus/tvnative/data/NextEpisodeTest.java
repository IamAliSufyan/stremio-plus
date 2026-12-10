package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class NextEpisodeTest {
    static MetaItem show() throws Exception {
        JSONArray v = new JSONArray();
        int[][] eps = {{1, 2}, {1, 1}, {2, 1}, {0, 1}};
        for (int[] e : eps) v.put(new JSONObject().put("id", "tt9:" + e[0] + ":" + e[1]).put("season", e[0]).put("episode", e[1]));
        return MetaItem.parse(new JSONObject().put("id", "tt9").put("type", "series").put("name", "Show").put("videos", v));
    }
    static StreamItem s(String addon, String name, String binge) throws Exception {
        JSONObject o = new JSONObject().put("name", name).put("infoHash", "h" + name);
        if (binge != null) o.put("behaviorHints", new JSONObject().put("bingeGroup", binge));
        return StreamItem.parse(o, addon);
    }

    @Test public void episodeAfterSkipsIntoNextSeasonButNotSpecials() throws Exception {
        MetaItem m = show();
        assertEquals("tt9:1:2", Sources.after(m, "tt9:1:1").id);
        assertEquals("tt9:2:1", Sources.after(m, "tt9:1:2").id);
        assertNull(Sources.after(m, "tt9:2:1"));          // the last regular episode: specials aren't "next"
        assertNull(Sources.after(m, "tt9:0:1"));
        assertNull(Sources.after(m, "nope"));
    }

    @Test public void nextSourceKeepsTheSameRelease() throws Exception {
        StreamItem was = s("Torrentio", "Torrentio 1080p", "torrentio|1080p|WEB");
        List<StreamItem> list = Arrays.asList(s("Other", "Other 1080p", null), s("Torrentio", "Torrentio 4k", "torrentio|4k"),
            s("Torrentio", "Torrentio 1080p", "torrentio|1080p|WEB"));
        assertEquals("torrentio|1080p|WEB", Sources.sameKind(was, list).bingeGroup);
        // No matching group: the same addon and name, then the same addon, then the first.
        StreamItem plain = s("Torrentio", "Torrentio 4k", null);
        assertEquals("Torrentio 4k", Sources.sameKind(plain, list).name);
        assertEquals("Torrentio", Sources.sameKind(s("Torrentio", "Torrentio 720p", null), list).addonName);
        assertEquals("Other", Sources.sameKind(s("Gone", "X", null), list).addonName);
        assertNull(Sources.sameKind(was, java.util.Collections.emptyList()));
    }
}
