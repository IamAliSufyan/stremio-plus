package io.github.iamalisufyan.stremioplus.tvnative;

import androidx.annotation.Nullable;
import androidx.media3.common.Format;
import androidx.media3.common.Timeline;
import androidx.media3.common.util.Clock;
import androidx.media3.exoplayer.ExoPlaybackException;
import androidx.media3.exoplayer.MediaClock;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.RendererCapabilities;
import androidx.media3.exoplayer.RendererConfiguration;
import androidx.media3.exoplayer.analytics.PlayerId;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.SampleStream;
import androidx.media3.exoplayer.text.TextRenderer;

import io.github.iamalisufyan.stremioplus.tvnative.data.SubtitleShift;

import java.io.IOException;

/**
 * Wraps Media3's TextRenderer to shift subtitle presentation time by a user-chosen delay.
 * Works for both sidecar (SRT/VTT) and embedded text subtitles because TextRenderer evaluates
 * all cue timestamps against the positionUs passed to render() and resetPosition().
 */
final class DelayedTextRenderer implements Renderer {
    private final TextRenderer inner;
    private final SubtitleShift shift = new SubtitleShift();

    DelayedTextRenderer(TextRenderer inner) { this.inner = inner; }

    int delayMs() { return shift.delayMs(); }
    int setDelayMs(int ms) { return shift.setDelayMs(ms); }
    int stepDelay(int direction) { return shift.step(direction); }

    @Override public String getName() { return inner.getName(); }
    @Override public int getTrackType() { return inner.getTrackType(); }
    @Override public RendererCapabilities getCapabilities() { return inner.getCapabilities(); }
    @Override public void init(int index, PlayerId playerId, Clock clock) { inner.init(index, playerId, clock); }
    @Override @Nullable public MediaClock getMediaClock() { return inner.getMediaClock(); }
    @Override public int getState() { return inner.getState(); }

    @Override public void enable(RendererConfiguration configuration, Format[] formats, SampleStream stream,
            long positionUs, boolean joining, boolean mayRenderStartOfStream, long startPositionUs,
            long offsetUs, MediaSource.MediaPeriodId mediaPeriodId) throws ExoPlaybackException {
        shift.reset();
        inner.enable(configuration, formats, stream, positionUs, joining, mayRenderStartOfStream,
            startPositionUs, offsetUs, mediaPeriodId);
    }

    @Override public void start() throws ExoPlaybackException { inner.start(); }

    @Override public void replaceStream(Format[] formats, SampleStream stream, long startPositionUs,
            long offsetUs, MediaSource.MediaPeriodId mediaPeriodId) throws ExoPlaybackException {
        shift.reset();
        inner.replaceStream(formats, stream, startPositionUs, offsetUs, mediaPeriodId);
    }

    @Override @Nullable public SampleStream getStream() { return inner.getStream(); }
    @Override public boolean hasReadStreamToEnd() { return inner.hasReadStreamToEnd(); }
    @Override public long getReadingPositionUs() { return inner.getReadingPositionUs(); }
    @Override public void setCurrentStreamFinal() { inner.setCurrentStreamFinal(); }
    @Override public boolean isCurrentStreamFinal() { return inner.isCurrentStreamFinal(); }
    @Override public void maybeThrowStreamError() throws IOException { inner.maybeThrowStreamError(); }

    @Override public void resetPosition(long positionUs) throws ExoPlaybackException {
        inner.resetPosition(shift.shiftResetUs(positionUs));
    }

    @Override public void setPlaybackSpeed(float currentPlaybackSpeed, float targetPlaybackSpeed) throws ExoPlaybackException {
        inner.setPlaybackSpeed(currentPlaybackSpeed, targetPlaybackSpeed);
    }

    @Override public void enableMayRenderStartOfStream() { inner.enableMayRenderStartOfStream(); }

    @Override public void setTimeline(Timeline timeline) { inner.setTimeline(timeline); }

    @Override public long getDurationToProgressUs(long positionUs, long elapsedRealtimeUs) {
        return inner.getDurationToProgressUs(shift.shiftRenderUs(positionUs), elapsedRealtimeUs);
    }

    @Override public void render(long positionUs, long elapsedRealtimeUs) throws ExoPlaybackException {
        inner.render(shift.shiftRenderUs(positionUs), elapsedRealtimeUs);
    }

    @Override public boolean isReady() { return inner.isReady(); }
    @Override public boolean isEnded() { return inner.isEnded(); }
    @Override public void stop() { inner.stop(); }
    @Override public void disable() { shift.reset(); inner.disable(); }
    @Override public void reset() { shift.reset(); inner.reset(); }
    @Override public void release() { shift.reset(); inner.release(); }
    @Override public void handleMessage(int messageType, @Nullable Object message) throws ExoPlaybackException {
        inner.handleMessage(messageType, message);
    }
}
