package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.junit.Test;

public class LocalVideoTest {
    private static void is(String file, String folder, String title, String year, String label) {
        LocalVideo v = LocalVideo.parse(file, folder);
        assertEquals(file, title, v.title);
        assertEquals(file, year, v.year);
        assertEquals(file, label, v.label());
    }

    @Test public void titlesYearsAndEpisodes() {
        is("Nosferatu.1922.1080p.BluRay.x264.mkv", "Movies", "Nosferatu", "1922", null);
        is("Night of the Living Dead (1968).mp4", null, "Night of the Living Dead", "1968", null);
        is("Test Show S01E04.mp4", "Movies", "Test Show", null, "S01E04");
        is("test_show_2x05_720p.mkv", null, "test show", null, "S02E05");
        is("Test 2049 (2017).mkv", null, "Test 2049", "2017", null);
        is("My holiday.mov", "Camera", "My holiday", null, null);
        is("1922.mkv", null, "1922", null, null);                // a title that is a year
    }

    @Test public void aBareEpisodeTakesTheFoldersName() {
        is("S01E02.mkv", "Test Show (2020)", "Test Show", "2020", "S01E02");
        is("S01E02.mkv", null, "", null, "S01E02");
    }

    @Test public void onlyVideos() {
        assertTrue(LocalVideo.isVideo("a.MKV"));
        assertTrue(LocalVideo.isVideo("a.b.mp4"));
        assertFalse(LocalVideo.isVideo(".a.mp4"));
        assertFalse(LocalVideo.isVideo("a.srt"));
        assertFalse(LocalVideo.isVideo("mp4"));
        assertFalse(LocalVideo.isVideo(null));
    }
}
