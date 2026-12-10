package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The Library page: one row per type (movies, series, then others), newest first. */
public final class LibraryRows {
    private LibraryRows() {}

    public static List<HomeRows.Row> from(List<LibraryItem> library) {
        List<LibraryItem> kept = new ArrayList<>();
        for (LibraryItem i : library) if (!i.removed) kept.add(i);
        kept.sort((a, b) -> Long.compare(b.mtime, a.mtime));
        Map<String, List<MetaItem>> byType = new LinkedHashMap<>();
        byType.put("movie", new ArrayList<>());
        byType.put("series", new ArrayList<>());
        for (LibraryItem i : kept) {
            List<MetaItem> list = byType.get(i.type);
            if (list == null) { list = new ArrayList<>(); byType.put(i.type, list); }
            list.add(ContinueWatching.asMeta(i));
        }
        List<HomeRows.Row> rows = new ArrayList<>();
        for (Map.Entry<String, List<MetaItem>> e : byType.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            String t = e.getKey().equals("movie") ? "Movies" : e.getKey().equals("series") ? "Series" : e.getKey();
            rows.add(new HomeRows.Row(t, e.getValue(), null));
        }
        return rows;
    }
}
