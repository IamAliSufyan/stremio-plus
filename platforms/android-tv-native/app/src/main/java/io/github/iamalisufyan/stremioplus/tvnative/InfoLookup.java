package io.github.iamalisufyan.stremioplus.tvnative;

import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.TitleInfo;
import io.github.iamalisufyan.stremioplus.tvnative.net.Http;

import org.json.JSONObject;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Rating, genres and year for titles that came without them (library items, search answers),
 * looked up on Cinemeta as the mod does: two at a time, once per title per run.
 */
public final class InfoLookup {
    private InfoLookup() {}
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final Set<String> ASKED = ConcurrentHashMap.newKeySet();

    /** Looks up to max of items; onNew runs on the UI thread (at most every 0.5 s) as answers come. */
    public static void missing(List<MetaItem> items, int max, Runnable onNew) {
        int n = 0;
        for (MetaItem m : items) {
            if (n >= max) break;
            if (!TitleInfo.needsLookup(m) || !("movie".equals(m.type) || "series".equals(m.type)) || !ASKED.add(m.id)) continue;
            n++;
            POOL.execute(() -> {
                try {
                    JSONObject meta = Http.getJson("https://v3-cinemeta.strem.io/meta/" + m.type + "/" + m.id + ".json", 8000).optJSONObject("meta");
                    if (meta == null) return;
                    TitleInfo.remember(MetaItem.parse(meta));
                    if (onNew != null) { App.cancel(onNew); App.mainDelayed(onNew, 500); }
                } catch (Exception ignored) { }
            });
        }
    }
}
