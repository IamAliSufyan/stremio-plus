package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.util.ArrayList;
import java.util.List;

/** Titles started and not finished: some progress, still in the library (or watched without adding). */
public final class ContinueWatching {
    private ContinueWatching() {}

    public static List<LibraryItem> from(List<LibraryItem> library, int max) {
        List<LibraryItem> out = new ArrayList<>();
        for (LibraryItem i : library) {
            if (i.timeOffset <= 0) continue;
            if (i.removed && !i.temp) continue;
            out.add(i);
        }
        out.sort((a, b) -> Long.compare(b.mtime, a.mtime));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    /** The library item as a poster for a Home row. */
    public static MetaItem asMeta(LibraryItem i) {
        return new MetaItem(i.id, i.type, i.name, i.poster, null, null, null, null, null, null);
    }

    /** "S1 E3 · 12 min left" or "48 min left", or null when the length is unknown. */
    public static String subtitle(LibraryItem i) {
        if (i == null || i.duration <= 0) return null;
        long leftMs = Math.max(0L, Math.round(i.duration - i.timeOffset));
        long mins = Math.max(1L, (leftMs + 30000L) / 60000L);
        String left = mins + " min left";
        String ep = episodeLabel(i.type, i.videoId);
        return ep != null ? ep + " · " + left : left;
    }

    /** "S1 E3" when videoId is a series episode id like "tt123:1:3", else null. */
    public static String episodeLabel(String type, String videoId) {
        if (!"series".equals(type) || videoId == null) return null;
        String[] parts = videoId.split(":");
        if (parts.length < 3) return null;
        try {
            int s = Integer.parseInt(parts[parts.length - 2]);
            int e = Integer.parseInt(parts[parts.length - 1]);
            if (s > 0 && e > 0) return "S" + s + " E" + e;
        } catch (NumberFormatException ignored) { }
        return null;
    }

    /** Best 16:9 image for a Continue Watching card: episode still (if cached), else background, else poster. */
    public static String cardImage(LibraryItem item, MetaItem cachedMeta) {
        if (cachedMeta != null && item.videoId != null) {
            for (Video v : cachedMeta.videos) {
                if (item.videoId.equals(v.id) && v.thumbnail != null && !v.thumbnail.isEmpty()) return v.thumbnail;
            }
        }
        if (cachedMeta != null && cachedMeta.wideImage() != null) return cachedMeta.wideImage();
        return asMeta(item).wideImage();
    }
}
