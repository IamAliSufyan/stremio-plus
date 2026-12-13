package io.github.iamalisufyan.stremioplus.tvnative.ui;

/** How far Left/Right jump: 10 s a press; holding the button goes faster and faster. */
public final class SeekSpeed {
    private SeekSpeed() {}

    /** heldRepeats: how many key repeats so far while held (0 for a single press). */
    public static long stepMs(int heldRepeats) { return stepMs(heldRepeats, 10); }

    /** Scales the skip step from Settings (10, 15, or 30 s) as the button is held down. */
    public static long stepMs(int heldRepeats, int baseSeconds) {
        long base = (baseSeconds == 15 || baseSeconds == 30 ? baseSeconds : 10) * 1000L;
        if (heldRepeats <= 5) return base;
        if (heldRepeats <= 15) return base * 3L;
        return base * 6L;
    }
}
