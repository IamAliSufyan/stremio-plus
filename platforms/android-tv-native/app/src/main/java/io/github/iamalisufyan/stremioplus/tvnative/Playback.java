package io.github.iamalisufyan.stremioplus.tvnative;

import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.StreamItem;

import java.util.List;

/** What the player is asked to play: kept in memory between the title page and the player. */
public final class Playback {
    public final MetaItem meta;
    public final String videoId;
    public final StreamItem stream;
    public final long resumeMs;
    /** Sources already loaded by the title page (or null when played directly from Downloads/Local). */
    public final List<StreamItem> sources;

    public Playback(MetaItem meta, String videoId, StreamItem stream, long resumeMs) {
        this(meta, videoId, stream, resumeMs, null);
    }

    public Playback(MetaItem meta, String videoId, StreamItem stream, long resumeMs, List<StreamItem> sources) {
        this.meta = meta; this.videoId = videoId; this.stream = stream; this.resumeMs = resumeMs; this.sources = sources;
    }

    public static volatile Playback current;
}
