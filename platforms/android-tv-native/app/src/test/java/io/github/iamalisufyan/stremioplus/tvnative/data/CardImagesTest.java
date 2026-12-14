package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

public class CardImagesTest {
    static MetaItem m(String json) throws Exception { return MetaItem.parse(new JSONObject(json)); }

    @Test public void catalogPicturesAreUsedAsGiven() throws Exception {
        MetaItem x = m("{\"id\":\"tt1\",\"type\":\"movie\",\"background\":\"https://b.test/1\",\"logo\":\"https://l.test/1\",\"genres\":[\"Drama\",\"Horror\",\"War\",\"Crime\"]}");
        assertEquals("https://b.test/1", x.wideImage());
        assertEquals("https://l.test/1", x.logoImage());
        assertEquals("Drama, Horror, War", x.genreLine());     // three at most, as Netflix shows them
    }

    @Test public void imdbTitlesWithoutPicturesGetStremiosImagesById() throws Exception {
        MetaItem x = m("{\"id\":\"tt0013442\",\"type\":\"movie\",\"poster\":\"https://p.test/1\"}");
        assertEquals("https://images.metahub.space/background/medium/tt0013442/img", x.wideImage());
        assertEquals("https://images.metahub.space/logo/medium/tt0013442/img", x.logoImage());
    }

    @Test public void otherIdsFallBackToThePosterAndNoLogo() throws Exception {
        MetaItem x = m("{\"id\":\"kitsu:1\",\"type\":\"series\",\"poster\":\"https://p.test/1\",\"genre\":[\"Anime\"]}");
        assertEquals("https://p.test/1", x.wideImage());
        assertNull(x.logoImage());
        assertEquals("Anime", x.genreLine());
        assertNull(m("{\"id\":\"x\",\"type\":\"movie\"}").genreLine());
    }
}
