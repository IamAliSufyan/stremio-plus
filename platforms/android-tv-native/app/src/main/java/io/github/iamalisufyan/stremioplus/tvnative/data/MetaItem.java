package io.github.iamalisufyan.stremioplus.tvnative.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** A title from a catalog or a meta request. */
public final class MetaItem {
    public final String id, type, name, poster, background, logo, description, releaseInfo, imdbRating, runtime;
    public final List<Video> videos = new ArrayList<>();
    public final List<String> genres = new ArrayList<>();
    private static final String METAHUB = "https://images.metahub.space/";

    public MetaItem(String id, String type, String name, String poster, String background, String logo,
                    String description, String releaseInfo, String imdbRating, String runtime) {
        this.id = id; this.type = type; this.name = name; this.poster = poster; this.background = background; this.logo = logo;
        this.description = description; this.releaseInfo = releaseInfo; this.imdbRating = imdbRating; this.runtime = runtime;
    }

    public static MetaItem parse(JSONObject o) {
        MetaItem m = new MetaItem(o.optString("id"), o.optString("type"), o.optString("name"),
            str(o, "poster"), str(o, "background"), str(o, "logo"), str(o, "description"),
            str(o, "releaseInfo"), str(o, "imdbRating"), str(o, "runtime"));
        JSONArray g = o.optJSONArray("genres");
        if (g == null) g = o.optJSONArray("genre");
        for (int i = 0; g != null && i < g.length(); i++) { String x = g.optString(i, "").trim(); if (!x.isEmpty()) m.genres.add(x); }
        JSONArray v = o.optJSONArray("videos");
        for (int i = 0; v != null && i < v.length(); i++) {
            JSONObject x = v.optJSONObject(i);
            if (x == null) continue;
            String title = str(x, "title");
            if (title == null) title = str(x, "name");
            Video video = new Video(x.optString("id"), title, x.optInt("season", 0), x.optInt("episode", x.optInt("number", 0)),
                str(x, "released"), str(x, "thumbnail"));
            video.overview = str(x, "overview");
            if (video.overview == null) video.overview = str(x, "description");
            m.videos.add(video);
        }
        return m;
    }

    /** The wide (16:9) picture for a card: the addon's, else Stremio's by IMDb id, else the poster. */
    public String wideImage() {
        if (background != null) return background;
        return imdb() ? METAHUB + "background/medium/" + id + "/img" : poster;
    }

    /** The title's logo: the addon's, else Stremio's by IMDb id (which may not exist), else none. */
    public String logoImage() {
        if (logo != null) return logo;
        return imdb() ? METAHUB + "logo/medium/" + id + "/img" : null;
    }

    /** Up to three genres, as Netflix lists them, or null. */
    public String genreLine() {
        return genres.isEmpty() ? null : String.join(", ", genres.subList(0, Math.min(3, genres.size())));
    }

    public boolean imdb() { return id != null && id.matches("tt\\d+"); }

    /** A string field, or null when it's missing or empty. */
    static String str(JSONObject o, String key) {
        Object v = o.opt(key);
        if (v == null || v == JSONObject.NULL) return null;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }
}
