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
}
