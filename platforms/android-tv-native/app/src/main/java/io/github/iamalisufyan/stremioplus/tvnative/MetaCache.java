package io.github.iamalisufyan.stremioplus.tvnative;

import android.util.LruCache;

import io.github.iamalisufyan.stremioplus.tvnative.data.Addon;
import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Ratings;

import java.util.Collections;

/** Full details of titles (description, genres, logo) asked once from the user's meta addons and kept. */
public final class MetaCache {
    private MetaCache() {}
    private static final LruCache<String, MetaItem> CACHE = new LruCache<>(60);

    public static MetaItem cached(String type, String id) { return CACHE.get(type + "/" + id); }

    public static void clear() { CACHE.evictAll(); }

    /** Blocking: call off the UI thread. Null when no addon has it. */
    public static MetaItem get(String type, String id) {
        MetaItem m = cached(type, id);
        if (m != null) return m;
        for (Addon a : Store.addons) {
            if (!a.servesMeta(type, id)) continue;
            try {
                m = Store.api().meta(a, type, id);
                CACHE.put(type + "/" + id, m);
                Ratings.remember(Collections.singletonList(m));
                return m;
            } catch (Exception ignored) { }
        }
        return null;
    }
}
