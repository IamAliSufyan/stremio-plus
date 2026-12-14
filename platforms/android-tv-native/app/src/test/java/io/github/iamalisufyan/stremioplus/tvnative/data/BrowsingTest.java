package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

public class BrowsingTest {
    static MetaItem m(String id, String rating, String year, String... genres) throws Exception {
        JSONObject o = new JSONObject().put("id", id).put("type", "movie").put("name", id);
        if (rating != null) o.put("imdbRating", rating);
        if (year != null) o.put("releaseInfo", year);
        o.put("genres", new org.json.JSONArray(Arrays.asList(genres)));
        return MetaItem.parse(o);
    }
    static List<String> ids(List<MetaItem> l) { List<String> s = new ArrayList<>(); for (MetaItem x : l) s.add(x.id); return s; }

    // ---- What's kept per title ----

    @Test public void infoIsKeptAndSurvivesASaveAndLoad() throws Exception {
        TitleInfo.remember(Arrays.asList(m("tt1001", "7.4", "1994–2004", "Comedy", "Romance")));
        TitleInfo.fromJson(TitleInfo.toJson());
        MetaItem bare = MetaItem.parse(new JSONObject("{\"id\":\"tt1001\",\"type\":\"series\"}"));
        assertEquals(7.4, TitleInfo.rating(bare), 0.001);
        assertEquals(1994, TitleInfo.year(bare));
        assertEquals(Arrays.asList("Comedy", "Romance"), TitleInfo.genres(bare));
        assertEquals("★ 7.4", Ratings.of(bare));
    }

    @Test public void aLaterAnswerWithoutRatingKeepsTheKnownRating() throws Exception {
        TitleInfo.remember(Arrays.asList(m("tt1002", "8.1", "2001")));
        TitleInfo.remember(Arrays.asList(m("tt1002", null, "2001", "Drama")));   // a search answer: no rating
        MetaItem bare = MetaItem.parse(new JSONObject("{\"id\":\"tt1002\",\"type\":\"movie\"}"));
        assertEquals(8.1, TitleInfo.rating(bare), 0.001);
        assertEquals(Collections.singletonList("Drama"), TitleInfo.genres(bare));
    }

    @Test public void lookupOnlyForImdbTitlesMissingSomething() throws Exception {
        assertTrue(TitleInfo.needsLookup(m("tt1003", null, "2001", "Drama")));
        assertFalse(TitleInfo.needsLookup(m("tt1004", "6.0", "2001", "Drama")));
        assertFalse(TitleInfo.needsLookup(m("kitsu:1", null, null)));
    }

    // ---- Library and Discover filters ----

    @Test public void libraryFiltersByGenreDecadeAndRatingAndSortsByImdb() throws Exception {
        List<MetaItem> all = Arrays.asList(m("tt2001", "6.5", "1968", "Horror"), m("tt2002", "8.1", "1927", "Drama", "Sci-Fi"),
            m("tt2003", "7.2", "1922", "Horror"), m("tt2004", null, "1925", "Drama"));
        TitleInfo.remember(all);
        Filter f = new Filter();
        assertEquals(Arrays.asList("Drama", "Horror", "Sci-Fi"), Filter.genres(all));
        assertEquals(Arrays.asList(1960, 1920), Filter.decades(all));
        f.genre = "Horror";
        assertEquals(Arrays.asList("tt2001", "tt2003"), ids(f.apply(all, null)));
        f.genre = null; f.decade = 1920;
        assertEquals(Arrays.asList("tt2002", "tt2003", "tt2004"), ids(f.apply(all, null)));
        f.minRating = 7;
        assertEquals(Arrays.asList("tt2002", "tt2003"), ids(f.apply(all, null)));
        f.minRating = 0; f.byRating = true;                                   // unrated last, the rest best first
        assertEquals(Arrays.asList("tt2002", "tt2003", "tt2004"), ids(f.apply(all, null)));
    }

    @Test public void hideWatchedHasThreeModesLikeTheMod() throws Exception {
        List<MetaItem> all = Arrays.asList(m("tt3001", "6", "2001"), m("tt3002", "6", "2001"));
        Filter f = new Filter();
        HashSet<String> watched = new HashSet<>(Collections.singletonList("tt3002"));
        assertEquals(2, f.apply(all, watched).size());
        assertEquals("All titles", f.watchedLabel());
        f.nextWatched();
        assertEquals("Hiding watched", f.watchedLabel());
        assertEquals(Collections.singletonList("tt3001"), ids(f.apply(all, watched)));
        f.nextWatched();
        assertEquals("Only watched", f.watchedLabel());
        assertEquals(Collections.singletonList("tt3002"), ids(f.apply(all, watched)));
        f.nextWatched();
        assertEquals("All titles", f.watchedLabel());
    }

    @Test public void watchedMeansWatchedOnceOrMarkedWatched() throws Exception {
        assertTrue(LibraryItem.parse(new JSONObject("{\"_id\":\"tt1\",\"state\":{\"timesWatched\":1}}")).watched);
        assertTrue(LibraryItem.parse(new JSONObject("{\"_id\":\"tt1\",\"state\":{\"flaggedWatched\":1}}")).watched);
        assertFalse(LibraryItem.parse(new JSONObject("{\"_id\":\"tt1\",\"state\":{\"timeOffset\":5000}}")).watched);
    }

    // ---- More like this ----

    @Test public void moreLikeThisPrefersSharedGenresRatingAndNearbyYears() throws Exception {
        MetaItem me = m("tt4000", "7.8", "1968", "Horror", "Thriller");
        List<MetaItem> horror = Arrays.asList(m("tt4000", "7.8", "1968", "Horror"), m("tt4001", "7.0", "1970", "Horror", "Thriller"),
            m("tt4002", "8.5", "2019", "Horror"));
        List<MetaItem> thriller = Arrays.asList(m("tt4001", "7.0", "1970", "Horror", "Thriller"), m("tt4003", "6.0", "1971", "Thriller"));
        List<MetaItem> picks = Similar.pick(me, Arrays.asList(horror, thriller));
        assertEquals(Arrays.asList("tt4001", "tt4003", "tt4002"), ids(picks));   // itself left out, no duplicates; the mod's score
        assertEquals(4, Similar.urls(me).size());                               // top + rated lists for its first two genres
        assertTrue(Similar.urls(me).get(0).endsWith("/catalog/movie/top/genre=Horror.json"));
    }

    // ---- Home rows ----

    @Test public void homeRowsCanBeHiddenAndMovedAndKeepNewRowsAtTheEnd() {
        List<String> titles = Arrays.asList("Continue watching", "Popular · Movies", "Popular · Series");
        RowPrefs p = new RowPrefs();
        assertEquals(Arrays.asList(0, 1, 2), p.visible(titles));
        p.move(titles, 2, -1);
        assertEquals(Arrays.asList("Continue watching", "Popular · Series", "Popular · Movies"), p.all(titles));
        p.toggle("Continue watching");
        assertEquals(Arrays.asList(2, 1), p.visible(titles));
        RowPrefs back = RowPrefs.parse(p.toJson());
        List<String> more = Arrays.asList("Continue watching", "Popular · Movies", "Popular · Series", "Featured · Movies");
        assertEquals(Arrays.asList(2, 1, 3), back.visible(more));                  // a new row goes last
        assertTrue(RowPrefs.parse("garbage").order.isEmpty());
    }

    // ---- Discover's catalogs ----

    @Test public void discoverKnowsEachCatalogsGenresAndPages() throws Exception {
        JSONObject col = new JSONObject("{\"addons\":[{\"transportUrl\":\"https://v3-cinemeta.strem.io/manifest.json\",\"manifest\":{\"id\":\"c\",\"name\":\"Cinemeta\",\"types\":[\"movie\"],\"resources\":[\"catalog\"],"
            + "\"catalogs\":[{\"type\":\"movie\",\"id\":\"top\",\"name\":\"Popular\",\"extra\":[{\"name\":\"genre\",\"options\":[\"Action\",\"Sci-Fi\"]},{\"name\":\"skip\"}]},"
            + "{\"type\":\"movie\",\"id\":\"year\",\"name\":\"New\",\"extra\":[{\"name\":\"genre\",\"isRequired\":true,\"options\":[\"2026\",\"2025\"]}]},"
            + "{\"type\":\"movie\",\"id\":\"s\",\"name\":\"S\",\"extra\":[{\"name\":\"search\",\"isRequired\":true}]}]}}]}");
        Addon a = Addon.parseCollection(col).get(0);
        Addon.Catalog top = a.catalogs.get(0), year = a.catalogs.get(1), search = a.catalogs.get(2);
        assertTrue(top.discoverable);
        assertEquals(Arrays.asList("Action", "Sci-Fi"), top.genres);
        assertFalse(top.genreRequired);
        assertTrue(year.discoverable);
        assertTrue(year.genreRequired);
        assertFalse(search.discoverable);
        assertEquals("https://v3-cinemeta.strem.io/catalog/movie/top/genre=Sci-Fi&skip=100.json", Api.discoverUrl(a, top, "Sci-Fi", 100));
        assertEquals("https://v3-cinemeta.strem.io/catalog/movie/top.json", Api.discoverUrl(a, top, null, 0));
    }
}
