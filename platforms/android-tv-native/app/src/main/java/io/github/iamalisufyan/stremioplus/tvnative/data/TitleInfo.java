package io.github.iamalisufyan.stremioplus.tvnative.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rating, genres and year per title, as the mod keeps them (imdbmod.ratings / imdbmod.info):
 * library items and search answers carry none, so what catalogs and title pages said is kept,
 * and saved on the TV between runs.
 */
public final class TitleInfo {
    private TitleInfo() {}
    static final int MAX_SAVED = 20000;

    static final class Info {
        final double rating; final List<String> genres; final int year;
        Info(double rating, List<String> genres, int year) { this.rating = rating; this.genres = genres; this.year = year; }
    }

    private static final Map<String, Info> MAP = new ConcurrentHashMap<>();
    private static volatile boolean changed;

    public static void remember(List<MetaItem> items) { for (MetaItem m : items) remember(m); }

    public static void remember(MetaItem m) {
        double r = number(m.imdbRating);
        int y = year(m.releaseInfo);
        if (r <= 0 && y == 0 && m.genres.isEmpty()) return;
        Info old = MAP.get(m.id);
        Info now = new Info(r > 0 ? r : old != null ? old.rating : 0,
            !m.genres.isEmpty() ? new ArrayList<>(m.genres) : old != null ? old.genres : Collections.emptyList(),
            y != 0 ? y : old != null ? old.year : 0);
        if (old == null || old.rating != now.rating || old.year != now.year || !old.genres.equals(now.genres)) {
            MAP.put(m.id, now);
            changed = true;
        }
    }

    /** 0 when unknown. */
    public static double rating(MetaItem m) {
        double r = number(m.imdbRating);
        if (r > 0) return r;
        Info i = MAP.get(m.id);
        return i == null ? 0 : i.rating;
    }

    public static List<String> genres(MetaItem m) {
        if (!m.genres.isEmpty()) return m.genres;
        Info i = MAP.get(m.id);
        return i == null ? Collections.emptyList() : i.genres;
    }

    /** 0 when unknown. */
    public static int year(MetaItem m) {
        int y = year(m.releaseInfo);
        if (y != 0) return y;
        Info i = MAP.get(m.id);
        return i == null ? 0 : i.year;
    }

    /** An IMDb title whose rating or genres aren't known: worth one Cinemeta lookup. */
    public static boolean needsLookup(MetaItem m) {
        return m.imdb() && (rating(m) <= 0 || genres(m).isEmpty());
    }

    static int year(String releaseInfo) {
        if (releaseInfo == null) return 0;
        String s = releaseInfo.trim();
        int n = 0;
        while (n < s.length() && n < 4 && Character.isDigit(s.charAt(n))) n++;
        return n == 4 ? Integer.parseInt(s.substring(0, 4)) : 0;
    }

    static double number(String v) {
        if (v == null) return 0;
        try { return Double.parseDouble(v.trim()); } catch (NumberFormatException e) { return 0; }
    }

    // ---- Saving: {"tt…":[rating, [genres], year]} ----

    public static boolean changed() { return changed; }

    public static String toJson() {
        JSONObject o = new JSONObject();
        int skip = Math.max(0, MAP.size() - MAX_SAVED), n = 0;
        try {
            for (Map.Entry<String, Info> e : MAP.entrySet()) {
                if (n++ < skip) continue;
                Info i = e.getValue();
                o.put(e.getKey(), new JSONArray().put(i.rating).put(new JSONArray(i.genres)).put(i.year));
            }
        } catch (Exception ignored) { }
        changed = false;
        return o.toString();
    }

    public static void fromJson(String json) {
        try {
            JSONObject o = new JSONObject(json);
            for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                String id = it.next();
                JSONArray a = o.optJSONArray(id);
                if (a == null || MAP.containsKey(id)) continue;
                List<String> g = new ArrayList<>();
                JSONArray ga = a.optJSONArray(1);
                for (int i = 0; ga != null && i < ga.length(); i++) g.add(ga.optString(i));
                MAP.put(id, new Info(a.optDouble(0, 0), g, a.optInt(2, 0)));
            }
        } catch (Exception ignored) { }
    }
}
