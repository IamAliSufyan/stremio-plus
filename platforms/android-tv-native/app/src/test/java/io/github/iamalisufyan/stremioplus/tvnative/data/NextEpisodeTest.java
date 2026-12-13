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
        StreamItem was = s("Sample Addon", "Sample Addon 1080p", "sample addon|1080p|WEB");
        List<StreamItem> list = Arrays.asList(s("Other", "Other 1080p", null), s("Sample Addon", "Sample Addon 4k", "sample addon|4k"),
            s("Sample Addon", "Sample Addon 1080p", "sample addon|1080p|WEB"));
        assertEquals("sample addon|1080p|WEB", Sources.sameKind(was, list).bingeGroup);
        // No matching group: the same addon and name, then the same addon, then the first.
        StreamItem plain = s("Sample Addon", "Sample Addon 4k", null);
        assertEquals("Sample Addon 4k", Sources.sameKind(plain, list).name);
        assertEquals("Sample Addon", Sources.sameKind(s("Sample Addon", "Sample Addon 720p", null), list).addonName);
        assertEquals("Other", Sources.sameKind(s("Gone", "X", null), list).addonName);
        assertNull(Sources.sameKind(was, java.util.Collections.emptyList()));
    }

    @Test public void initialSeasonMatchesNextEpisodeAndFormatsDates() throws Exception {
        MetaItem m = show();
        assertEquals(Arrays.asList(1, 2, 0), Sources.seasons(m));
        assertEquals(1, Sources.initialSeason(m, null));

        LibraryItem inS2 = LibraryItem.parse(new JSONObject()
            .put("_id", "tt9").put("type", "series").put("name", "Show")
            .put("state", new JSONObject().put("video_id", "tt9:2:1").put("timeOffset", 5000)));
        assertEquals(2, Sources.initialSeason(m, inS2));

        assertEquals("Dec 11, 2011", Sources.formatDate("2011-12-11T00:00:00.000Z"));
        assertEquals("Jan 5, 1922", Sources.formatDate("1922-01-05"));
        assertNull(Sources.formatDate(null));
        assertNull(Sources.formatDate(""));

        List<Video> s1 = Arrays.asList(
            new Video("tt9:1:1", "E1", 1, 1, null, null),
            new Video("tt9:1:2", "E2", 1, 2, null, null));
        assertEquals(1, Sources.firstUnwatched(s1, new java.util.HashSet<>(Arrays.asList("tt9:1:1"))));
        assertEquals(-1, Sources.firstUnwatched(s1, new java.util.HashSet<>(Arrays.asList("tt9:1:1", "tt9:1:2"))));
    }

    @Test public void metaParsesTrailersAndPeople() throws Exception {
        JSONObject o = new JSONObject()
            .put("id", "tt1").put("type", "movie").put("name", "Nosferatu")
            .put("trailers", new JSONArray().put(new JSONObject().put("source", "yt123").put("type", "Trailer")))
            .put("director", new JSONArray().put("F. W. Murnau"))
            .put("cast", new JSONArray().put("Max Schreck").put("Gustav von Wangenheim").put("F. W. Murnau"));
        MetaItem m = MetaItem.parse(o);
        assertEquals("yt123", m.trailerId());
        assertEquals(Arrays.asList("F. W. Murnau", "Max Schreck", "Gustav von Wangenheim"), m.people(8));
        assertEquals(2, m.people(2).size());
    }
}
