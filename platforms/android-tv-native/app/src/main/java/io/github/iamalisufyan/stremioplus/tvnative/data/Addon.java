package io.github.iamalisufyan.stremioplus.tvnative.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** One addon from the user's Stremio account, as much of its manifest as this app needs. */
public final class Addon {
    public static final class Catalog {
        public final String type, id, name;
        /** The catalog can't be listed without a filter (genre, search…): not a Home row. */
        public final boolean needsExtra;
        /** The catalog takes a search, and nothing else is required. */
        public final boolean searchable;
        /** Can be listed in Discover: nothing but a genre is required. */
        public final boolean discoverable, genreRequired;
        /** The genres the catalog can be filtered by (its "genre" extra's options). */
        public final List<String> genres;
        Catalog(String type, String id, String name, boolean needsExtra, boolean searchable,
                boolean discoverable, boolean genreRequired, List<String> genres) {
            this.type = type; this.id = id; this.name = name; this.needsExtra = needsExtra; this.searchable = searchable;
            this.discoverable = discoverable; this.genreRequired = genreRequired; this.genres = genres;
        }
    }

    /** A resource the addon serves (meta, stream…), for some types and id prefixes. */
    private static final class Resource {
        final String name; final List<String> types, prefixes;
        Resource(String name, List<String> types, List<String> prefixes) { this.name = name; this.types = types; this.prefixes = prefixes; }
    }

    public final String transportUrl, name;
    public final List<Catalog> catalogs = new ArrayList<>();
    private final List<Resource> resources = new ArrayList<>();

    private Addon(String transportUrl, String name) { this.transportUrl = transportUrl; this.name = name; }

    /** The addon's address without "/manifest.json". */
    public String base() { return transportUrl.replaceFirst("/manifest\\.json$", ""); }

    public boolean servesStreams(String type, String id) { return serves("stream", type, id); }
    public boolean servesMeta(String type, String id) { return serves("meta", type, id); }
    public boolean servesSubtitles(String type, String id) { return serves("subtitles", type, id); }

    private boolean serves(String what, String type, String id) {
        for (Resource r : resources) {
            if (!r.name.equals(what) || !r.types.contains(type)) continue;
            if (r.prefixes == null) return true;
            for (String p : r.prefixes) if (id.startsWith(p)) return true;
        }
        return false;
    }

    /** The result of addonCollectionGet: {addons:[{transportUrl, manifest}]}. */
    public static List<Addon> parseCollection(JSONObject result) {
        List<Addon> list = new ArrayList<>();
        JSONArray addons = result.optJSONArray("addons");
        for (int i = 0; addons != null && i < addons.length(); i++) {
            JSONObject a = addons.optJSONObject(i);
            JSONObject m = a == null ? null : a.optJSONObject("manifest");
            if (m == null || a.optString("transportUrl").isEmpty()) continue;
            Addon addon = new Addon(a.optString("transportUrl"), orElse(MetaItem.str(m, "name"), m.optString("id")));
            List<String> types = strings(m.optJSONArray("types"));
            List<String> prefixes = m.has("idPrefixes") ? strings(m.optJSONArray("idPrefixes")) : null;
            JSONArray res = m.optJSONArray("resources");
            for (int r = 0; res != null && r < res.length(); r++) {
                Object o = res.opt(r);
                if (o instanceof String) addon.resources.add(new Resource((String) o, types, prefixes));
                else if (o instanceof JSONObject) {
                    JSONObject ro = (JSONObject) o;
                    addon.resources.add(new Resource(ro.optString("name"),
                        ro.has("types") ? strings(ro.optJSONArray("types")) : types,
                        ro.has("idPrefixes") ? strings(ro.optJSONArray("idPrefixes")) : prefixes));
                }
            }
            JSONArray cats = m.optJSONArray("catalogs");
            for (int c = 0; cats != null && c < cats.length(); c++) {
                JSONObject cat = cats.optJSONObject(c);
                if (cat == null) continue;
                boolean needs = false, search = false, needsOther = false, needsGenre = false, needsBeyondGenre = false;
                List<String> genres = new ArrayList<>();
                JSONArray extra = cat.optJSONArray("extra");
                for (int e = 0; extra != null && e < extra.length(); e++) {
                    JSONObject x = extra.optJSONObject(e);
                    if (x == null) continue;
                    String xn = x.optString("name");
                    boolean isSearch = "search".equals(xn), isGenre = "genre".equals(xn);
                    if (isSearch) search = true;
                    if (isGenre) genres.addAll(strings(x.optJSONArray("options")));
                    if (x.optBoolean("isRequired")) {
                        needs = true;
                        if (!isSearch) needsOther = true;
                        if (isGenre) needsGenre = true; else needsBeyondGenre = true;
                    }
                }
                if (genres.isEmpty()) genres.addAll(strings(cat.optJSONArray("genres")));
                for (String r : strings(cat.optJSONArray("extraRequired"))) {
                    needs = true;
                    if (!r.equals("search")) needsOther = true;
                    if (r.equals("genre")) needsGenre = true; else needsBeyondGenre = true;
                }
                if (strings(cat.optJSONArray("extraSupported")).contains("search")) search = true;
                addon.catalogs.add(new Catalog(cat.optString("type"), cat.optString("id"), orElse(MetaItem.str(cat, "name"), cat.optString("id")),
                    needs, search && !needsOther, !needsBeyondGenre && (!needsGenre || !genres.isEmpty()), needsGenre, genres));
            }
            list.add(addon);
        }
        return list;
    }

    /** Android's optString turns a JSON null into the text "null"; this doesn't. */
    private static String orElse(String v, String fallback) { return v != null ? v : fallback; }

    static List<String> strings(JSONArray a) {
        List<String> out = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) out.add(a.optString(i));
        return out;
    }
}
