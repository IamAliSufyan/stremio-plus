package io.github.iamalisufyan.stremioplus.tvnative.data;

/**
 * The player's sound extras on 16-bit samples, the same three the mod offers:
 * audio delay (silence added or sound dropped, so the sound moves against the picture),
 * night mode (loud parts brought down, quiet parts raised) and dialogue boost
 * (centre channel x2, the others x0.7; only when there is a centre channel, as in the mod).
 * Called from the player's audio thread; settings may change from the main thread.
 */
public final class SoundFx {
    private static final float NIGHT_TARGET = 0.3f * 32767, NIGHT_MAX_GAIN = 4f;

    private final int rate, channels;
    private final float attack, release;
    public volatile boolean night, voice;
    private int delayMsRequested, delayFrames, pending; // pending: + frames of silence to add, - frames to drop
    private float speed = 1f;
    private float env;

    public SoundFx(int sampleRate, int channels) {
        this.rate = sampleRate;
        this.channels = channels;
        attack = (float) (1 - Math.exp(-1.0 / (0.002 * sampleRate)));
        release = (float) (1 - Math.exp(-1.0 / (0.3 * sampleRate)));
    }

    public synchronized void setDelayMs(int ms) {
        delayMsRequested = ms;
        updateDelayFrames();
    }

    /** Scales delay frames so SonicAudioProcessor (downstream) preserves the wall-clock delay at any speed. */
    public synchronized void setSpeed(float s) {
        float clamped = s > 0.1f ? s : 1f;
        if (Math.abs(clamped - speed) < 0.001f) return;
        speed = clamped;
        updateDelayFrames();
    }

    private void updateDelayFrames() {
        int frames = (int) Math.round(delayMsRequested * rate * (double) speed / 1000.0);
        pending += frames - delayFrames;
        delayFrames = frames;
    }

    public synchronized int delayMs() { return delayMsRequested; }

    /** After a seek the player throws away what was queued, so the delay is applied again. */
    public synchronized void flush() { pending = delayFrames; env = 0; }

    /** 3.0, 5.0, 5.1, 7.1...: Android's order puts the centre third. Quad (4) and stereo have none. */
    public int channels() { return channels; }

    public boolean voiceApplies() { return channels == 3 || channels >= 5; }

    public int maxOutput(int frames) { return (frames + Math.max(0, pending)) * channels; }

    public short[] process(short[] in, int frames) {
        short[] out = new short[maxOutput(frames)];
        int n = processInto(in, frames, out);
        if (n == out.length) return out;
        short[] cut = new short[n];
        System.arraycopy(out, 0, cut, 0, n);
        return cut;
    }

    /** Writes the result into out (at least maxOutput(frames) long) and returns how many samples were written. */
    public synchronized int processInto(short[] in, int frames, short[] out) {
        int o = 0, from = 0;
        if (pending > 0) {
            int add = pending * channels;
            java.util.Arrays.fill(out, 0, add, (short) 0);
            o = add;
            pending = 0;
        } else if (pending < 0) {
            int drop = Math.min(frames, -pending);
            pending += drop;
            from = drop;
        }
        boolean boost = voice && voiceApplies(), level = night;
        for (int f = from; f < frames; f++) {
            int base = f * channels;
            float gain = 1f;
            if (level) {
                float peak = 0;
                for (int c = 0; c < channels; c++) peak = Math.max(peak, Math.abs(in[base + c]));
                env += (peak - env) * (peak > env ? attack : release);
                gain = env < 1 ? NIGHT_MAX_GAIN : Math.min(NIGHT_MAX_GAIN, NIGHT_TARGET / env);
            }
            for (int c = 0; c < channels; c++) {
                float v = in[base + c] * gain;
                if (boost) v *= c == 2 ? 2f : 0.7f;
                out[o++] = (short) Math.max(-32768, Math.min(32767, Math.round(v)));
            }
        }
        return o;
    }
}
