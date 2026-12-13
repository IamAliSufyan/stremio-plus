package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

public class PlayerToolsTest {
    @Test public void remainingTimeFormatsWithLeadingMinus() {
        assertEquals("-1:42:10", PlayerTools.remaining(10_000L, (1 * 3600 + 42 * 60 + 20) * 1000L));
        assertEquals("-4:05", PlayerTools.remaining(60_000L, 305_000L));
        assertEquals("-0:00", PlayerTools.remaining(90_000L, 60_000L));
        assertEquals("", PlayerTools.remaining(10_000L, 0));
    }

    @Test public void seekDeltaFormatsBackAndForward() {
        assertEquals("« 10 s", PlayerTools.seekDelta(-10_000L));
        assertEquals("30 s »", PlayerTools.seekDelta(30_000L));
        assertEquals("« 1 m 30 s", PlayerTools.seekDelta(-90_000L));
        assertEquals("2 m »", PlayerTools.seekDelta(120_000L));
    }

    @Test public void aspectSizeComputesFitFillAnd16x9() {
        // 2.39:1 cinemascope video in 1920x1080 TV screen
        int[] fit = PlayerTools.aspectSize(1920, 1080, 1920, 800, 1f, PlayerTools.ASPECT_FIT);
        assertEquals(1920, fit[0]);
        assertEquals(800, fit[1]);

        int[] fill = PlayerTools.aspectSize(1920, 1080, 1920, 800, 1f, PlayerTools.ASPECT_FILL);
        assertEquals(2592, fill[0]);
        assertEquals(1080, fill[1]);

        int[] stretch = PlayerTools.aspectSize(1920, 1080, 1920, 800, 1f, PlayerTools.ASPECT_16_9);
        assertEquals(1920, stretch[0]);
        assertEquals(1080, stretch[1]);

        // 4:3 classic film (Nosferatu) in 1920x1080
        int[] fit43 = PlayerTools.aspectSize(1920, 1080, 1440, 1080, 1f, PlayerTools.ASPECT_FIT);
        assertEquals(1440, fit43[0]);
        assertEquals(1080, fit43[1]);
    }

    @Test public void subtitleAppearanceStepsAndToggles() {
        assertEquals("medium", PlayerTools.SUB_SIZES[PlayerTools.subSizeIndex("unknown")]);
        assertEquals("large", PlayerTools.stepSubSize("medium", 1));
        assertEquals("small", PlayerTools.stepSubSize("large", 1));
        assertEquals("large", PlayerTools.stepSubSize("small", -1));
        assertEquals("Small", PlayerTools.subSizeLabel("small"));
        assertTrue(PlayerTools.subSizeSp("large") > PlayerTools.subSizeSp("medium"));
        assertTrue(PlayerTools.subSizeSp("medium") > PlayerTools.subSizeSp("small"));

        assertFalse(PlayerTools.subBgOn("none"));
        assertTrue(PlayerTools.subBgOn(PlayerTools.toggleSubBg("none")));
        assertEquals("Translucent", PlayerTools.subBgLabel("box"));
        assertEquals("None", PlayerTools.subBgLabel("none"));
    }

    @Test public void seasonEpisodesFiltersToCurrentSeasonInOrder() throws Exception {
        JSONObject j = new JSONObject()
            .put("id", "tt0000001")
            .put("type", "series")
            .put("name", "Public Domain Serial")
            .put("videos", new JSONArray()
                .put(new JSONObject().put("id", "tt0000001:1:1").put("season", 1).put("episode", 1).put("title", "Chapter 1"))
                .put(new JSONObject().put("id", "tt0000001:2:2").put("season", 2).put("episode", 2).put("title", "Return"))
                .put(new JSONObject().put("id", "tt0000001:2:1").put("season", 2).put("episode", 1).put("title", "Start")));
        MetaItem meta = MetaItem.parse(j);
        assertEquals(2, PlayerTools.currentSeason(meta, "tt0000001:2:2"));
        List<Video> eps = PlayerTools.seasonEpisodes(meta, "tt0000001:2:2");
        assertEquals(2, eps.size());
        assertEquals(1, eps.get(0).episode);
        assertEquals(2, eps.get(1).episode);
    }

    @Test public void iso3MapsTwoLetterCodes() {
        assertEquals("eng", PlayerTools.iso3("en"));
        assertEquals("spa", PlayerTools.iso3("es"));
        assertEquals("eng", PlayerTools.iso3("eng"));
        assertEquals("", PlayerTools.iso3(""));
    }
}
