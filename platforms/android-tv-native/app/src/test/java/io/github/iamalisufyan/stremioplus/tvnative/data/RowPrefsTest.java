package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class RowPrefsTest {
    @Test public void minimalKeepsContinueWatchingAndFirstTwo() {
        List<String> titles = Arrays.asList(
            "Continue watching", "Popular · Movies", "Popular · Series", "Top · Movies", "Featured · Series");
        RowPrefs p = new RowPrefs();
        p.minimal(titles, "Continue watching");
        assertEquals(Arrays.asList(0, 1, 2), p.visible(titles));
        assertTrue(p.hidden.contains("Top · Movies"));
        assertTrue(p.hidden.contains("Featured · Series"));
    }

    @Test public void minimalWithoutContinueWatchingKeepsFirstTwo() {
        List<String> titles = Arrays.asList("Popular · Movies", "Popular · Series", "Top · Movies");
        RowPrefs p = new RowPrefs();
        p.minimal(titles, "Continue watching");
        assertEquals(Arrays.asList(0, 1), p.visible(titles));
    }

    @Test public void localRenamesRoundTripAndEmptyRestoresOriginal() {
        Map<String, String> names = new LinkedHashMap<>();
        names.put("Popular · Movies", "Movies");
        names.put("Popular · Series", "   ");
        Map<String, String> parsed = RowPrefs.parseNames(RowPrefs.namesToJson(names));
        assertEquals("Movies", RowPrefs.displayName("Popular · Movies", parsed));
        assertEquals("Popular · Series", RowPrefs.displayName("Popular · Series", parsed));
        assertEquals("Top · Movies", RowPrefs.displayName("Top · Movies", parsed));
    }
}
