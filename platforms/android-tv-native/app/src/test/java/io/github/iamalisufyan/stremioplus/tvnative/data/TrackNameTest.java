package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TrackNameTest {
    @Test public void saysEachFactOnce() {
        assertEquals("English", TrackName.of("en", "English", 0, null));
        assertEquals("English SDH", TrackName.of("en", "English SDH", 0, null));
        assertEquals("English 5.1 AAC", TrackName.of("en", "English 5.1 AAC", 6, "AAC"));
        assertEquals("English · Commentary · Stereo · AAC", TrackName.of("en", "Commentary", 2, "AAC"));
    }

    @Test public void namesATrackWithoutDetails() {
        assertEquals("Track", TrackName.of(null, null, 0, null));
        assertEquals("Stereo · AAC", TrackName.of("und", null, 2, "AAC"));
    }
}
