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
        public Row(String title, List<MetaItem> items, List<Float> progress) { this.title = title; this.items = items; this.progress = progress; }
        public int indexOf(String id) {
            for (int i = 0; i < items.size(); i++) if (items.get(i).id.equals(id)) return i;
            return -1;
        }
    }

    /** Rows in addon order, then each addon's catalog order. Failed, slow and empty catalogs are left out. */
    public static List<Row> load(Api api, List<Addon> addons) {
        return fetch(api, addons, null);
    }

    /** One row per catalog that takes a search, same order and rules as Home. */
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
            for (int i = 0; i < jobs.size(); i++) {
                List<MetaItem> items;
                try { items = jobs.get(i).get(CATALOG_TIMEOUT + 2000, TimeUnit.MILLISECONDS); } catch (Exception e) { continue; }
                if (items == null || items.isEmpty()) continue;
                Ratings.remember(items);
                rows.add(new Row(query == null ? title(cats.get(i), owners.get(i)) : searchTitle(cats.get(i), owners.get(i)), items, null));
            }
            return rows;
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
