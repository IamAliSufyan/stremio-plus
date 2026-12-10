package io.github.iamalisufyan.stremioplus.tvnative.ui;

import static org.junit.Assert.*;

import org.junit.Test;

public class SeekSpeedTest {
    @Test public void seekSpeedAccelerates() {
        assertEquals(10000, SeekSpeed.stepMs(0));
        assertEquals(10000, SeekSpeed.stepMs(5));
        assertEquals(30000, SeekSpeed.stepMs(6));
        assertEquals(30000, SeekSpeed.stepMs(15));
        assertEquals(60000, SeekSpeed.stepMs(16));
    }
}
