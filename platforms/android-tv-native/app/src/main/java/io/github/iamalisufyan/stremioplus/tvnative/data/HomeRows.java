package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Home's rows from the user's addons: every listable catalog, fetched at the same time. */
public final class HomeRows {
    private HomeRows() {}
    static final int CATALOG_TIMEOUT = 8000;

    public static final class Row {
        public final String title;
        public final List<MetaItem> items;
        /** Watch progress 0..1 per item, for Continue watching only (else null). */
        public final List<Float> progress;
        /** Optional 1-line subtitle under each card (Continue watching: "S1 E3 · 12 min left"). */
        public final List<String> subtitles;
        /** Optional per-card image URL override (Continue watching episode stills / wide backdrops). */
        public final List<String> thumbs;
        /** True for 16:9 landscape rows (Continue watching). */
        public final boolean landscape;

        public Row(String title, List<MetaItem> items, List<Float> progress) {
            this(title, items, progress, null, null, false);
        }

        public Row(String title, List<MetaItem> items, List<Float> progress, List<String> subtitles, List<String> thumbs, boolean landscape) {
            this.title = title; this.items = items; this.progress = progress;
            this.subtitles = subtitles; this.thumbs = thumbs; this.landscape = landscape;
        }

        public int indexOf(String id) {
            for (int i = 0; i < items.size(); i++) if (items.get(i).id.equals(id)) return i;
            return -1;
        }
    }

    /** Filters rows in memory by type ("movie" or "series"); null/"all" keeps everything. Empty rows are dropped. */
    public static List<Row> filterByType(List<Row> rows, String type) {
        if (type == null || type.isEmpty() || "all".equals(type)) return new ArrayList<>(rows);
        List<Row> out = new ArrayList<>();
        for (Row r : rows) {
            List<MetaItem> items = new ArrayList<>();
            List<Float> prog = r.progress != null ? new ArrayList<>() : null;
            List<String> subs = r.subtitles != null ? new ArrayList<>() : null;
            List<String> th = r.thumbs != null ? new ArrayList<>() : null;
            for (int i = 0; i < r.items.size(); i++) {
                MetaItem m = r.items.get(i);
                if (!type.equals(m.type)) continue;
                items.add(m);
                if (prog != null && i < r.progress.size()) prog.add(r.progress.get(i));
                if (subs != null && i < r.subtitles.size()) subs.add(r.subtitles.get(i));
                if (th != null && i < r.thumbs.size()) th.add(r.thumbs.get(i));
            }
            if (!items.isEmpty()) out.add(new Row(r.title, items, prog, subs, th, r.landscape));
        }
        return out;
    }

    /** Rows in addon order, then each addon's catalog order. Failed, slow and empty catalogs are left out. */
    public static List<Row> load(Api api, List<Addon> addons) {
        return fetch(api, addons, null);
    }

    /** One row per catalog that takes a search, same order and rules as Home; null when no addon could be reached. */
    public static List<Row> search(Api api, List<Addon> addons, String query) {
        return fetch(api, addons, query);
    }

    private static List<Row> fetch(Api api, List<Addon> addons, String query) {
        List<Addon.Catalog> cats = new ArrayList<>();
        List<Addon> owners = new ArrayList<>();
        for (Addon a : addons) for (Addon.Catalog c : a.catalogs) {
            if (query == null ? c.needsExtra : !c.searchable) continue;
            cats.add(c);
            owners.add(a);
        }
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, Math.min(4, cats.size())));
        try {
            List<Future<List<MetaItem>>> jobs = new ArrayList<>();
            for (int i = 0; i < cats.size(); i++) {
                Addon a = owners.get(i);
                Addon.Catalog c = cats.get(i);
                jobs.add(pool.submit(() -> query == null ? api.catalog(a, c, CATALOG_TIMEOUT) : api.search(a, c, query, CATALOG_TIMEOUT)));
            }
            List<Row> rows = new ArrayList<>();
            boolean answered = jobs.isEmpty();
            for (int i = 0; i < jobs.size(); i++) {
                List<MetaItem> items;
                try { items = jobs.get(i).get(CATALOG_TIMEOUT + 2000, TimeUnit.MILLISECONDS); } catch (Exception e) { continue; }
                answered = true;
                if (items == null || items.isEmpty()) continue;
                Ratings.remember(items);
                rows.add(new Row(query == null ? title(cats.get(i), owners.get(i)) : searchTitle(cats.get(i), owners.get(i)), items, null));
            }
            return answered || query == null ? rows : null;
        } finally {
            pool.shutdownNow();
        }
    }

    static String title(Addon.Catalog c, Addon a) {
        return c.name + " · " + typeName(c.type);
    }

    /** Search rows are named after the addon, as in Stremio: a catalog's own name ("Popular") means nothing there. */
    static String searchTitle(Addon.Catalog c, Addon a) {
        return a.name + " · " + typeName(c.type);
    }

    static String typeName(String type) {
        return type.equals("movie") ? "Movies" : type.equals("series") ? "Series" : type;
    }
}
