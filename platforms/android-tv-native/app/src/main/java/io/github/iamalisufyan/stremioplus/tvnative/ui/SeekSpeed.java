package io.github.iamalisufyan.stremioplus.tvnative.ui;

/** How far Left/Right jump: 10 s a press; holding the button goes faster and faster. */
public final class SeekSpeed {
    private SeekSpeed() {}

    /** heldRepeats: how many key repeats so far while held (0 for a single press). */
    public static long stepMs(int heldRepeats) {
        if (heldRepeats <= 5) return 10000;
        if (heldRepeats <= 15) return 30000;
        return 60000;
    }
}
