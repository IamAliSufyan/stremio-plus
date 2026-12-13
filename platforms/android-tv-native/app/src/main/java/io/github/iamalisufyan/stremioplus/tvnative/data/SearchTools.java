package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Pure search helpers: instant local matching, deduplicated merging, type filtering, recent queries, and popular picks. */
public final class SearchTools {
    private SearchTools() {}

    /** Case-insensitive local matches across downloads, local files, and library, deduplicated by type:id. */
    public static List<MetaItem> matchLocal(String query, List<MetaItem> downloads, List<MetaItem> localFiles, List<MetaItem> library) {
        List<MetaItem> out = new ArrayList<>();
        if (query == null) return out;
        String q = query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return out;
        Set<String> seen = new HashSet<>();
        addMatches(q, downloads, seen, out);
        addMatches(q, localFiles, seen, out);
        addMatches(q, library, seen, out);
        return out;
    }

    private static void addMatches(String q, List<MetaItem> source, Set<String> seen, List<MetaItem> out) {
        if (source == null) return;
        for (MetaItem m : source) {
            if (m == null || m.name == null) continue;
            if (!m.name.toLowerCase(Locale.ROOT).contains(q)) continue;
            if (seen.add(key(m))) out.add(m);
        }
    }

    /** Local matches first, followed by interleaved addon results without duplicates. */
    public static List<MetaItem> merge(List<MetaItem> local, List<HomeRows.Row> remote) {
        List<MetaItem> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (local != null) {
            for (MetaItem m : local) {
                if (m != null && seen.add(key(m))) out.add(m);
            }
        }
        if (remote != null) {
            for (int i = 0, added = 1; added > 0; i++) {
                added = 0;
                for (HomeRows.Row r : remote) {
                    if (i >= r.items.size()) continue;
                    added++;
                    MetaItem m = r.items.get(i);
                    if (m != null && seen.add(key(m))) out.add(m);
                }
            }
        }
        return out;
    }

    /** Filters items by type ("movie" or "series"); null or "all" keeps everything. */
    public static List<MetaItem> filterByType(List<MetaItem> items, String type) {
        if (items == null) return new ArrayList<>();
        if (type == null || type.isEmpty() || "all".equals(type)) return new ArrayList<>(items);
        List<MetaItem> out = new ArrayList<>();
        for (MetaItem m : items) if (type.equals(m.type)) out.add(m);
        return out;
    }

    /** Prepends query to the recent list (case-insensitive dedup, capped at max). Queries shorter than 2 chars are ignored. */
    public static List<String> addRecent(List<String> existing, String query, int max) {
        List<String> out = new ArrayList<>();
        String q = query == null ? "" : query.trim();
        if (q.length() >= 2 && max > 0) out.add(q);
        if (existing != null) {
            for (String s : existing) {
                if (out.size() >= max) break;
                if (s == null) continue;
                String t = s.trim();
                if (t.isEmpty()) continue;
                if (q.length() >= 2 && t.equalsIgnoreCase(q)) continue;
                out.add(t);
            }
        }
        return out;
    }

    /** Extracts up to max unique titles from already-loaded Home catalog rows (skipping Continue watching). */
    public static List<MetaItem> popularFromRows(List<HomeRows.Row> rows, int max) {
        List<MetaItem> out = new ArrayList<>();
        if (rows == null || max <= 0) return out;
        Set<String> seen = new HashSet<>();
        for (int i = 0, added = 1; added > 0 && out.size() < max; i++) {
            added = 0;
            for (HomeRows.Row r : rows) {
                if (r.landscape || "Continue watching".equals(r.title) || i >= r.items.size()) continue;
                added++;
                MetaItem m = r.items.get(i);
                if (m != null && seen.add(key(m))) {
                    out.add(m);
                    if (out.size() >= max) break;
                }
            }
        }
        return out;
    }

    private static String key(MetaItem m) { return (m.type == null ? "" : m.type) + ":" + (m.id == null ? "" : m.id); }
}
