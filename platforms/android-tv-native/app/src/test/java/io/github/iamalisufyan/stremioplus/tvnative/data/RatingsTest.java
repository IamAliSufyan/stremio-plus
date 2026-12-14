package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;

public class RatingsTest {
    static MetaItem m(String json) throws Exception { return MetaItem.parse(new JSONObject(json)); }

    @Test public void labelHasOneDecimalAsTheModShowsIt() {
        assertEquals("★ 7.8", Ratings.label("7.8"));
        assertEquals("★ 8.0", Ratings.label("8"));
        assertNull(Ratings.label(null));
        assertNull(Ratings.label(""));
        assertNull(Ratings.label("n/a"));
        assertNull(Ratings.label("0"));
    }

    @Test public void libraryPostersUseRatingsSeenInCatalogs() throws Exception {
        Ratings.remember(Arrays.asList(m("{\"id\":\"tt5\",\"type\":\"movie\",\"imdbRating\":\"7.9\"}")));
        assertEquals("★ 7.9", Ratings.of(m("{\"id\":\"tt5\",\"type\":\"movie\"}")));
        assertEquals("★ 6.1", Ratings.of(m("{\"id\":\"tt6\",\"type\":\"movie\",\"imdbRating\":\"6.1\"}")));
        assertNull(Ratings.of(m("{\"id\":\"tt7\",\"type\":\"movie\"}")));
    }
}
