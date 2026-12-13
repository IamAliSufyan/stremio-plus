package io.github.iamalisufyan.stremioplus.tvnative;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;

import io.github.iamalisufyan.stremioplus.tvnative.data.SoundFx;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Runs SoundFx (audio delay, night mode, dialogue boost) inside the player's sound path.
 * Only 16-bit sound passes through it; sound the TV decodes itself (passthrough) skips it.
 */
final class PlayerSound extends BaseAudioProcessor {
    private volatile SoundFx fx, next;
    private volatile int delayMs;
    private volatile float speed = 1f;
    private volatile boolean night, voice;
    private short[] in = new short[0], out = new short[0];

    void setDelayMs(int ms) { delayMs = ms; SoundFx f = fx; if (f != null) f.setDelayMs(ms); }
    int delayMs() { return delayMs; }
    void setSpeed(float s) { speed = s > 0.1f ? s : 1f; SoundFx f = fx; if (f != null) f.setSpeed(speed); }
    void setNight(boolean on) { night = on; SoundFx f = fx; if (f != null) f.night = on; }
    void setVoice(boolean on) { voice = on; SoundFx f = fx; if (f != null) f.voice = on; }
    /** False until sound has started, and for sound without a centre channel or sound the TV decodes itself. */
    boolean voiceApplies() { SoundFx f = fx; return f != null && f.voiceApplies(); }
    boolean working() { return fx != null; }

    @Override protected AudioFormat onConfigure(AudioFormat format) {
        if (format.encoding != C.ENCODING_PCM_16BIT) { next = null; return AudioFormat.NOT_SET; }
        SoundFx f = new SoundFx(format.sampleRate, format.channelCount);
        f.night = night;
        f.voice = voice;
        f.setSpeed(speed);
        f.setDelayMs(delayMs);
        next = f;
        return format;
    }

    @Override protected void onFlush() {
        if (next != null) { fx = next; next = null; } else if (fx != null) fx.flush();
    }

    @Override protected void onReset() { fx = null; next = null; }

    @Override public void queueInput(ByteBuffer buf) {
        SoundFx f = fx;
        int bytes = buf.remaining();
        if (bytes == 0) return;                  // nothing to do (and the empty buffer may be the output buffer itself)
        if (f == null) {
            ByteBuffer o = replaceOutputBuffer(bytes);
            o.put(buf);
            o.flip();
            return;
        }
        int samples = bytes / 2, frames = samples / f.channels();
        if (in.length < samples) in = new short[samples];
        buf.order(ByteOrder.nativeOrder()).asShortBuffer().get(in, 0, samples);
        buf.position(buf.position() + bytes);
        int max = f.maxOutput(frames);
        if (out.length < max) out = new short[max];
        int n = f.processInto(in, frames, out);
        ByteBuffer o = replaceOutputBuffer(n * 2);
        o.asShortBuffer().put(out, 0, n);
        o.position(n * 2);
        o.flip();
    }
}
