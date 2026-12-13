package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.junit.Test;

public class SubtitleShiftTest {
    @Test public void zeroDelayPassesPositionUnchanged() {
        SubtitleShift s = new SubtitleShift();
        assertEquals(0, s.delayMs());
        assertEquals(10_000_000L, s.shiftRenderUs(10_000_000L));
        assertEquals(11_000_000L, s.shiftRenderUs(11_000_000L));
    }

    @Test public void stepsBy250MsAndClamps() {
        SubtitleShift s = new SubtitleShift();
        assertEquals(250, s.step(1));
        assertEquals(500, s.step(1));
        assertEquals(250, s.step(-1));
        assertEquals(SubtitleShift.MAX_MS, s.setDelayMs(99999));
        assertEquals(SubtitleShift.MIN_MS, s.setDelayMs(-99999));
    }

    @Test public void positiveDelayDelaysSubtitlesAndNeverMovesBackwardsLive() {
        SubtitleShift s = new SubtitleShift();
        long base = 1_000_000_000_000L; // Media3 renderer clock offset
        assertEquals(base + 10_000_000L, s.shiftRenderUs(base + 10_000_000L));
        // User adds +1000 ms live: shifted position holds until video catches up by 1s.
        s.setDelayMs(1000);
        assertEquals(base + 10_000_000L, s.shiftRenderUs(base + 10_500_000L));
        assertEquals(base + 10_200_000L, s.shiftRenderUs(base + 11_200_000L));
    }

    @Test public void negativeDelayAdvancesImmediatelyAndResetJumpsExact() {
        SubtitleShift s = new SubtitleShift();
        long base = 1_000_000_000_000L;
        assertEquals(base + 10_000_000L, s.shiftRenderUs(base + 10_000_000L));
        s.setDelayMs(-500);
        assertEquals(base + 10_500_000L, s.shiftRenderUs(base + 10_000_000L));
        // Seeking (resetPosition) jumps cleanly even with positive delay.
        s.setDelayMs(1000);
        assertEquals(base + 4_000_000L, s.shiftResetUs(base + 5_000_000L));
        assertEquals(base + 4_250_000L, s.shiftRenderUs(base + 5_250_000L));
    }
}
