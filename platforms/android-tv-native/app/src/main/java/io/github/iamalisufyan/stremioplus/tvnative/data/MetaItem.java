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
    public final List<String> trailers = new ArrayList<>();
    public final List<String> cast = new ArrayList<>();
    public final List<String> director = new ArrayList<>();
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
        addStrings(o, "director", m.director);
        addStrings(o, "cast", m.cast);
        JSONArray tr = o.optJSONArray("trailers");
        for (int i = 0; tr != null && i < tr.length(); i++) {
            JSONObject x = tr.optJSONObject(i);
            String yt = x == null ? null : str(x, "source");
            if (yt != null && !m.trailers.contains(yt)) m.trailers.add(yt);
        }
        JSONArray ts = o.optJSONArray("trailerStreams");
        for (int i = 0; ts != null && i < ts.length(); i++) {
            JSONObject x = ts.optJSONObject(i);
            String yt = x == null ? null : str(x, "ytId");
            if (yt != null && !m.trailers.contains(yt)) m.trailers.add(yt);
        }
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
            video.rating = str(x, "rating");
            video.numbered = x.optInt("season", -1) >= 0 && x.optInt("episode", -1) >= 0;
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

    /** First YouTube trailer ID from Cinemeta/addon meta, or null when none. */
    public String trailerId() { return trailers.isEmpty() ? null : trailers.get(0); }

    /** Up to max unique people (directors first, then cast), for clickable search chips. */
    public List<String> people(int max) {
        List<String> out = new ArrayList<>();
        for (String d : director) { if (out.size() >= max) break; if (!out.contains(d)) out.add(d); }
        for (String c : cast) { if (out.size() >= max) break; if (!out.contains(c)) out.add(c); }
        return out;
    }

    private static void addStrings(JSONObject o, String key, List<String> out) {
        JSONArray a = o.optJSONArray(key);
        if (a != null) {
            for (int i = 0; i < a.length(); i++) {
                String x = a.optString(i, "").trim();
                if (!x.isEmpty() && !out.contains(x)) out.add(x);
            }
            return;
        }
        String single = str(o, key);
        if (single != null) {
            for (String part : single.split(",")) {
                String x = part.trim();
                if (!x.isEmpty() && !out.contains(x)) out.add(x);
            }
        }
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
