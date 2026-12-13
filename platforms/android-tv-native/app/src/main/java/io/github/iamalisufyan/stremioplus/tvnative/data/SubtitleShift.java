package io.github.iamalisufyan.stremioplus.tvnative.data;

/**
 * Presentation-time shift for Media3's TextRenderer.
 * Positive delay shows subtitles later (passes an earlier positionUs to TextRenderer);
 * negative delay shows subtitles earlier. Never moves positionUs backwards between seeks
 * so TextRenderer's cue index stays valid when delay is increased live.
 */
public final class SubtitleShift {
    public static final int STEP_MS = 250;
    public static final int MIN_MS = -10000, MAX_MS = 10000;

    private volatile int delayMs;
    private long lastPassedUs = Long.MIN_VALUE;

    public int delayMs() { return delayMs; }

    public int setDelayMs(int ms) {
        int clamped = Math.max(MIN_MS, Math.min(MAX_MS, ms));
        delayMs = clamped;
        return clamped;
    }

    public int step(int direction) {
        return setDelayMs(delayMs + (direction < 0 ? -STEP_MS : STEP_MS));
    }

    public long delayUs() { return delayMs * 1000L; }

    /** Clears monotonicity tracking on seek, enable, disable or reset. */
    public void reset() { lastPassedUs = Long.MIN_VALUE; }

    /** Position passed to TextRenderer.resetPosition (seek target). */
    public long shiftResetUs(long positionUs) {
        lastPassedUs = Long.MIN_VALUE;
        return Math.max(0L, positionUs - delayUs());
    }

    /** Monotonic non-decreasing shifted position for TextRenderer.render. */
    public long shiftRenderUs(long positionUs) {
        long target = Math.max(0L, positionUs - delayUs());
        if (lastPassedUs != Long.MIN_VALUE && target < lastPassedUs) return lastPassedUs;
        lastPassedUs = target;
        return target;
    }
}
