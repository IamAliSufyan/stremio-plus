package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.junit.Test;

public class SoundFxTest {
    static short[] tone(int frames, int ch, double amp) {
        short[] s = new short[frames * ch];
        for (int f = 0; f < frames; f++) for (int c = 0; c < ch; c++) s[f * ch + c] = (short) Math.round(amp * 32767 * Math.sin(f * 0.13));
        return s;
    }
    static double peak(short[] s, int from) { int p = 0; for (int i = from; i < s.length; i++) p = Math.max(p, Math.abs(s[i])); return p / 32767.0; }

    @Test public void passesThroughWhenOff() {
        SoundFx fx = new SoundFx(48000, 2);
        short[] in = tone(480, 2, 0.5);
        assertArrayEquals(in, fx.process(in, 480));
    }

    @Test public void delayInsertsSilenceThenDropsWhenLowered() {
        SoundFx fx = new SoundFx(48000, 2);
        fx.setDelayMs(10);                               // 480 frames of silence first
        short[] out = fx.process(tone(100, 2, 0.5), 100);
        assertEquals((480 + 100) * 2, out.length);
        assertEquals(0, out[0]);
        fx.setDelayMs(0);                                // back: the next 480 frames are dropped
        assertEquals(0, fx.process(tone(300, 2, 0.5), 300).length);
        assertEquals(20 * 2, fx.process(tone(200, 2, 0.5), 200).length);
        assertEquals(50 * 2, fx.process(tone(50, 2, 0.5), 50).length);
    }

    @Test public void negativeDelayDropsAndFlushReapplies() {
        SoundFx fx = new SoundFx(48000, 1);
        fx.setDelayMs(-5);                               // 240 frames dropped
        assertEquals(60, fx.process(tone(300, 1, 0.5), 300).length);
        fx.flush();                                      // after a seek the delay is applied again
        assertEquals(10, fx.process(tone(250, 1, 0.5), 250).length);
        assertEquals(-5, fx.delayMs());
    }

    @Test public void dialogueBoostRaisesCentreOnlyWithACentre() {
        SoundFx six = new SoundFx(48000, 6);
        six.voice = true;
        short[] in = new short[6];
        for (int c = 0; c < 6; c++) in[c] = 1000;
        short[] out = six.process(in, 1);
        assertEquals(2000, out[2]);                     // FL FR FC LFE BL BR: centre x2
        assertEquals(700, out[0]);
        assertEquals(700, out[5]);
        SoundFx two = new SoundFx(48000, 2);
        two.voice = true;
        short[] st = {1000, 1000};
        assertArrayEquals(st, two.process(st, 1));      // stereo: no centre, left alone (as in the mod)
        assertFalse(two.voiceApplies());
        assertTrue(six.voiceApplies());
    }

    @Test public void nightModeEvensOutLoudAndQuiet() {
        SoundFx fx = new SoundFx(48000, 2);
        fx.night = true;
        short[] loud = fx.process(tone(48000, 2, 0.9), 48000);
        double loudOut = peak(loud, loud.length / 2);
        short[] quiet = fx.process(tone(96000, 2, 0.02), 96000);
        double quietOut = peak(quiet, quiet.length / 2);    // after the slow release has caught up
        assertTrue("loud brought down: " + loudOut, loudOut < 0.45);
        assertTrue("quiet raised: " + quietOut, quietOut > 0.06);
        assertTrue("gap shrinks from 45x to under 8x", loudOut / quietOut < 8);
    }

    @Test public void delayScalesWithPlaybackSpeed() {
        SoundFx fx = new SoundFx(48000, 2);
        fx.setSpeed(2f);
        fx.setDelayMs(10);                               // 960 PCM frames -> 10 ms wall-clock at 2x
        short[] out = fx.process(tone(100, 2, 0.5), 100);
        assertEquals((960 + 100) * 2, out.length);
        assertEquals(10, fx.delayMs());
    }
}
