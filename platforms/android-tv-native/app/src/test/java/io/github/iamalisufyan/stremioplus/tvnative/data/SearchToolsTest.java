package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class SearchToolsTest {
    private static MetaItem meta(String id, String type, String name, String year, String rating) throws Exception {
        JSONObject o = new JSONObject().put("id", id).put("type", type).put("name", name);
        if (year != null) o.put("releaseInfo", year);
        if (rating != null) o.put("imdbRating", rating);
        return MetaItem.parse(o);
    }

    @Test public void localMatchesFirstAndDeduplicatedWithRemote() throws Exception {
        MetaItem dl = meta("tt001", "movie", "Night of the Living Dead", "1968", "7.8");
        MetaItem lib = meta("tt002", "series", "Night Watch", "2004", "6.5");
        MetaItem dup = meta("tt001", "movie", "Night of the Living Dead", "1968", "7.8");
        MetaItem remote1 = meta("tt003", "movie", "Nightmare Alley", "1947", "7.7");

        List<MetaItem> local = SearchTools.matchLocal("night", Collections.singletonList(dl), null, Arrays.asList(dup, lib));
        assertEquals(2, local.size());
        assertEquals("tt001", local.get(0).id);
        assertEquals("tt002", local.get(1).id);

        HomeRows.Row r = new HomeRows.Row("Addon · Movies", Arrays.asList(dup, remote1), null);
        List<MetaItem> merged = SearchTools.merge(local, Collections.singletonList(r));
        assertEquals(3, merged.size());
        assertEquals("tt001", merged.get(0).id);
        assertEquals("tt002", merged.get(1).id);
        assertEquals("tt003", merged.get(2).id);
    }

    @Test public void filterByTypeKeepsMatchingItemsAndDropsEmptyHomeRows() throws Exception {
        MetaItem m1 = meta("tt010", "movie", "Nosferatu", "1922", "7.9");
        MetaItem s1 = meta("tt011", "series", "Metropolis Chronicles", "2020", "8.1");
        assertEquals(1, SearchTools.filterByType(Arrays.asList(m1, s1), "movie").size());
        assertEquals(1, SearchTools.filterByType(Arrays.asList(m1, s1), "series").size());
        assertEquals(2, SearchTools.filterByType(Arrays.asList(m1, s1), "all").size());

        HomeRows.Row r1 = new HomeRows.Row("Popular · Movies", Collections.singletonList(m1), null);
        HomeRows.Row r2 = new HomeRows.Row("Popular · Series", Collections.singletonList(s1), null);
        List<HomeRows.Row> onlyMovies = HomeRows.filterByType(Arrays.asList(r1, r2), "movie");
        assertEquals(1, onlyMovies.size());
        assertEquals("Popular · Movies", onlyMovies.get(0).title);
    }

    @Test public void recentSearchesDeduplicateAndCapAtEight() {
        List<String> recent = new ArrayList<>();
        for (int i = 1; i <= 10; i++) recent = SearchTools.addRecent(recent, "query " + i, 8);
        assertEquals(8, recent.size());
        assertEquals("query 10", recent.get(0));
        assertEquals("query 3", recent.get(7));

        recent = SearchTools.addRecent(recent, "QUERY 5", 8);
        assertEquals(8, recent.size());
        assertEquals("QUERY 5", recent.get(0));
    }

    @Test public void filterMultiSortOrdersByYearTitleAndRating() throws Exception {
        MetaItem a = meta("tt101", "movie", "Zeta", "1990", "7.0");
        MetaItem b = meta("tt102", "movie", "Alpha", "2020", "8.5");
        MetaItem c = meta("tt103", "movie", "Beta", "1950", "6.0");
        List<MetaItem> all = Arrays.asList(a, b, c);
        TitleInfo.remember(all);

        Filter f = new Filter();
        f.sort = Filter.SORT_YEAR;
        List<MetaItem> byYear = f.apply(all, null);
        assertEquals("tt102", byYear.get(0).id);
        assertEquals("tt101", byYear.get(1).id);
        assertEquals("tt103", byYear.get(2).id);

        f.sort = Filter.SORT_TITLE;
        List<MetaItem> byTitle = f.apply(all, null);
        assertEquals("tt102", byTitle.get(0).id);
        assertEquals("tt103", byTitle.get(1).id);
        assertEquals("tt101", byTitle.get(2).id);

        assertFalse(f.isDefault());
        f.reset();
        assertTrue(f.isDefault());
    }
}
