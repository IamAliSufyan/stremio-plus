package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class SeasonPlanTest {
    static final long NOW = 1765300000000L;      // 2025-12-09

    static StreamItem src(String name, int seeds, String size, String group) throws Exception {
        JSONObject o = new JSONObject().put("name", name).put("title", "👤 " + seeds + (size == null ? "" : " 💾 " + size)).put("url", "http://t.test/" + name);
        if (group != null) o.put("behaviorHints", new JSONObject().put("bingeGroup", group));
        return StreamItem.parse(o, "Addon");
    }

    static Video ep(int season, int n, String released) { return new Video("s:" + season + ":" + n, "E" + n, season, n, released, null); }

    @Test public void onlyThisSeasonsReleasedEpisodesInOrder() {
        MetaItem m = new MetaItem("s", "series", "Show", null, null, null, null, null, null, null);
        m.videos.addAll(Arrays.asList(ep(1, 3, "2099-01-01"), ep(1, 2, null), ep(2, 1, "2020-01-01"), ep(1, 1, "2020-01-01T00:00:00.000Z"), ep(1, 4, "nonsense")));
        List<Integer> got = new ArrayList<>();
        for (Video v : SeasonPlan.released(m, 1, NOW)) got.add(v.episode);
        assertEquals(Arrays.asList(1, 2, 4), got);
    }

    @Test public void mostSeedersFirstThenTheSameRelease() throws Exception {
        List<Video> eps = Arrays.asList(ep(1, 1, null), ep(1, 2, null));
        SeasonPlan p = SeasonPlan.make(eps, Arrays.asList(
            Arrays.asList(src("a", 5, "1 GB", "x"), src("b", 50, "2 GB", "y")),
            Arrays.asList(src("c", 99, "3 GB", "x"), src("d", 1, "1.5 GB", "y"))), null, null, id -> false);
        assertEquals("b", p.picks.get(0).source.name);
        assertEquals("d", p.picks.get(1).source.name);          // fewer seeders, same release as the first episode
        assertEquals(3.5, p.totalGb(), 0.01);
        assertEquals(0, p.unknownSizes());
    }

    @Test public void theChosenSortAndFiltersApply() throws Exception {
        List<StreamItem> found = Arrays.asList(src("720p", 90, "1 GB", null), src("1080p", 10, "2 GB", null), src("2160p", 5, "9 GB", null));
        List<Video> eps = Collections.singletonList(ep(1, 1, null));
        assertEquals("2160p", SeasonPlan.make(eps, Collections.singletonList(found), "quality", null, null).picks.get(0).source.name);
        assertEquals("720p", SeasonPlan.make(eps, Collections.singletonList(found), "size-asc", null, null).picks.get(0).source.name);
        assertEquals("1080p", SeasonPlan.make(eps, Collections.singletonList(found), null, Collections.singleton("1080p"), null).picks.get(0).source.name);
    }

    @Test public void countsWhatIsThereAndWhatHasNoSource() throws Exception {
        List<Video> eps = Arrays.asList(ep(1, 1, null), ep(1, 2, null), ep(1, 3, null), ep(1, 4, null));
        SeasonPlan p = SeasonPlan.make(eps, Arrays.asList(null, new ArrayList<>(), Collections.singletonList(src("a", 1, null, null))),
            "", Collections.emptySet(), "s:1:1"::equals);
        assertEquals(1, p.have.size());
        assertEquals(2, p.missing.size());                      // nothing found, and the list ended early
        assertEquals(1, p.picks.size());
        assertEquals(1, p.unknownSizes());
        assertEquals(0, p.totalGb(), 0);
    }
}
