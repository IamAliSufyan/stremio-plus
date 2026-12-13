package io.github.iamalisufyan.stremioplus.tvnative.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Converts between this app's SharedPreferences map and the mod's synced settings JSON
 * (stored in Stremio's libraryItem datastore under ID, see web/features.js).
 */
public final class SettingsSync {
    private SettingsSync() {}

    public static final String ID = "stremioplus:settings";
    private static final String PREFIX = "data:application/json;base64,";

    private static final Set<String> THEMES = new HashSet<>(Arrays.asList(
        "stremio", "ocean", "forest", "teal", "sunset", "rose", "graphite", "oled"));
    private static final Set<String> WATCHED = new HashSet<>(Arrays.asList("all", "hide", "only"));
    private static final Set<String> SORTS = new HashSet<>(Arrays.asList(SourceTools.SORT_IDS));
    private static final Set<String> SYNC_PREFS = new HashSet<>(Arrays.asList(
        "homeRows", "discover.sort", "discover.watched", "sources.sort", "sources.filters",
        "player.night", "player.voice", "theme", "library.sort"));

    /** True for prefs keys that are synced; server address, auth key, download folder and speed settings are NOT. */
    public static boolean syncs(String prefKey) {
        if (prefKey == null) return false;
        if (prefKey.startsWith("feature.")) return prefKey.length() > 8 && !prefKey.startsWith("feature.speed:");
        return SYNC_PREFS.contains(prefKey);
    }

    /** What this device sends: everything to an account with no settings (theirs null), the first time only what it lacks, then only what changed here. */
    public static Map<String, Object> toSend(Map<String, Object> mine, Map<String, Object> theirs, boolean first, Set<String> changed) {
        Map<String, Object> out = new LinkedHashMap<>(mine);
        if (theirs == null) return out;
        if (first) out.keySet().removeAll(theirs.keySet()); else out.keySet().retainAll(changed);
        return out;
    }

    /** What this device takes over: the account's choices that differ, except those it is sending. */
    public static Map<String, Object> toTake(Map<String, Object> mine, Map<String, Object> theirs, Map<String, Object> send) {
        Map<String, Object> out = new LinkedHashMap<>(theirs);
        out.keySet().removeAll(send.keySet());
        out.entrySet().removeIf(e -> e.getValue().equals(mine.get(e.getKey())));
        return out;
    }

    /** base = the account's settings (or null): keys and parts this app doesn't know are kept as they are. */
    public static JSONObject toSettings(Map<String, ?> prefs, JSONObject base) {
        JSONObject out = new JSONObject();
        try {
            if (base != null) {
                for (Iterator<String> it = base.keys(); it.hasNext(); ) {
                    String k = it.next();
                    out.put(k, base.opt(k));
                }
            }
            if (prefs == null) return out;

            JSONObject features = parseObj(str(out, "imdbmod.features"));
            if (features == null) features = new JSONObject();
            boolean touchedFeatures = false;
            for (Map.Entry<String, ?> e : prefs.entrySet()) {
                String k = e.getKey();
                if (k != null && k.startsWith("feature.") && k.length() > 8 && !k.startsWith("feature.speed:")
                        && e.getValue() instanceof Boolean) {
                    features.put(k.substring(8), (Boolean) e.getValue());
                    touchedFeatures = true;
                }
            }
            if (touchedFeatures) out.put("imdbmod.features", features.toString());

            Object rows = prefs.get("homeRows");
            if (rows instanceof String) out.put("imdbmod.boardRows", webRows((String) rows, str(out, "imdbmod.boardRows")));

            Object dSort = prefs.get("discover.sort");
            if (dSort instanceof Boolean) out.put("imdbmod.sort", Boolean.TRUE.equals(dSort) ? "1" : "0");

            Object watched = prefs.get("discover.watched");
            if (watched instanceof String && WATCHED.contains(watched)) out.put("imdbmod.watchedFilter", watched);

            if (prefs.containsKey("sources.sort")) {
                Object sSort = prefs.get("sources.sort");
                if (sSort == null || "".equals(sSort)) out.put("imdbmod.sourceSort", "");
                else if (sSort instanceof String && SORTS.contains(sSort)) out.put("imdbmod.sourceSort", sSort);
            }

            Object sFilters = prefs.get("sources.filters");
            if (sFilters instanceof String) {
                JSONArray arr = new JSONArray();
                for (String f : ((String) sFilters).split("\n")) if (!f.isEmpty()) arr.put(f);
                out.put("imdbmod.sourceFilters", arr.toString());
            }

            Object night = prefs.get("player.night");
            if (night instanceof Boolean) out.put("imdbmod.nightMode", Boolean.TRUE.equals(night) ? "1" : "0");

            Object voice = prefs.get("player.voice");
            if (voice instanceof Boolean) out.put("imdbmod.dialogueBoost", Boolean.TRUE.equals(voice) ? "1" : "0");

            Object theme = prefs.get("theme");
            if (theme instanceof String && THEMES.contains(theme)) out.put("imdbmod.theme", theme);

            Object libSort = prefs.get("library.sort");
            if (libSort instanceof Boolean) {
                JSONObject lib = parseObj(str(out, "imdbmod.libraryFilter"));
                if (lib == null) lib = new JSONObject();
                lib.put("sort", (Boolean) libSort);
                out.put("imdbmod.libraryFilter", lib.toString());
            }
        } catch (Exception ignored) { }
        return out;
    }

    /** What to write in this app's prefs: Boolean or String values; only for keys present in settings. */
    public static Map<String, Object> toPrefs(JSONObject settings) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (settings == null) return out;

        JSONObject features = parseObj(str(settings, "imdbmod.features"));
        if (features != null) {
            for (Iterator<String> it = features.keys(); it.hasNext(); ) {
                String k = it.next();
                Object v = features.opt(k);
                if (!k.startsWith("speed:") && v instanceof Boolean) out.put("feature." + k, v);
            }
        }

        String rows = str(settings, "imdbmod.boardRows");
        if (parseObj(rows) != null) {
            RowPrefs p = RowPrefs.parse(rows);
            p.order.replaceAll(SettingsSync::liteRow);
            p.hidden.replaceAll(SettingsSync::liteRow);
            out.put("homeRows", p.toJson());
        }

        putBoolFlag(out, "discover.sort", str(settings, "imdbmod.sort"));

        String watched = str(settings, "imdbmod.watchedFilter");
        if (WATCHED.contains(watched)) out.put("discover.watched", watched);

        String sSort = str(settings, "imdbmod.sourceSort");
        if (sSort != null) {
            if (sSort.isEmpty()) {
                out.put("sources.sort", "");
            } else if (sSort.startsWith("[")) {
                try {
                    JSONArray a = new JSONArray(sSort);
                    String picked = "";
                    for (int i = 0; i < a.length(); i++) {
                        String id = a.optString(i, "");
                        if (SORTS.contains(id)) { picked = id; break; }
                    }
                    out.put("sources.sort", picked);
                } catch (Exception ignored) { }
            } else if (SORTS.contains(sSort)) {
                out.put("sources.sort", sSort);
            }
        }

        String sFilters = str(settings, "imdbmod.sourceFilters");
        if (sFilters != null) {
            try {
                JSONArray a = new JSONArray(sFilters);
                List<String> list = new ArrayList<>();
                for (int i = 0; i < a.length(); i++) {
                    Object item = a.opt(i);
                    if (item instanceof String && !((String) item).isEmpty()) list.add((String) item);
                }
                out.put("sources.filters", String.join("\n", list));
            } catch (Exception ignored) { }
        }

        putBoolFlag(out, "player.night", str(settings, "imdbmod.nightMode"));
        putBoolFlag(out, "player.voice", str(settings, "imdbmod.dialogueBoost"));

        String theme = str(settings, "imdbmod.theme");
        if (THEMES.contains(theme)) out.put("theme", theme);

        JSONObject lib = parseObj(str(settings, "imdbmod.libraryFilter"));
        if (lib != null && lib.opt("sort") instanceof Boolean) out.put("library.sort", lib.opt("sort"));

        return out;
    }

    /** The library item that holds the settings, in the shape of syncRecord in features.js; ctime null = now. */
    public static JSONObject record(JSONObject settings, long t, String ctime) {
        String now = (t > 0 ? Instant.ofEpochMilli(t) : Instant.now()).toString();
        try {
            JSONObject data = new JSONObject()
                .put("v", 1)
                .put("t", t)
                .put("settings", settings == null ? new JSONObject() : settings);
            String b64 = Base64.getEncoder().encodeToString(data.toString().getBytes(StandardCharsets.UTF_8));
            JSONObject state = new JSONObject()
                .put("lastWatched", JSONObject.NULL)
                .put("timeWatched", 0)
                .put("timeOffset", 0)
                .put("overallTimeWatched", 0)
                .put("timesWatched", 0)
                .put("flaggedWatched", 0)
                .put("duration", 0)
                .put("video_id", JSONObject.NULL)
                .put("watched", JSONObject.NULL)
                .put("noNotif", true);
            JSONObject hints = new JSONObject()
                .put("defaultVideoId", JSONObject.NULL)
                .put("featuredVideoId", JSONObject.NULL)
                .put("hasScheduledVideos", false);
            return new JSONObject()
                .put("_id", ID)
                .put("name", "Stremio Plus settings")
                .put("type", "other")
                .put("posterShape", "poster")
                .put("poster", PREFIX + b64)
                .put("removed", true)
                .put("temp", true)
                .put("_ctime", ctime != null ? ctime : now)
                .put("_mtime", now)
                .put("state", state)
                .put("behaviorHints", hints);
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** {v,t,settings} from such an item, or null when missing or broken. */
    public static JSONObject read(JSONObject item) {
        if (item == null) return null;
        String poster = str(item, "poster");
        if (poster == null) return null;
        int comma = poster.indexOf(',');
        if (comma < 0) return null;
        try {
            byte[] bytes = Base64.getDecoder().decode(poster.substring(comma + 1).trim());
            JSONObject data = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            if (data.optLong("t", 0) <= 0 || data.optJSONObject("settings") == null) return null;
            return data;
        } catch (Exception e) {
            return null;
        }
    }

    /** Stremio's own apps title a row "Popular - Movie"; here it is "Popular · Movies". */
    static String liteRow(String title) {
        int dash = title.lastIndexOf(" - ");
        if (dash < 0) return title;
        String type = title.substring(dash + 3);
        return title.substring(0, dash) + " · " + (type.equals("Movie") ? "Movies" : type);
    }

    /** This app's rows with the titles the account already uses; rows it has that this app doesn't know stay, at the end. */
    private static String webRows(String mine, String account) {
        RowPrefs p = RowPrefs.parse(mine), was = RowPrefs.parse(account == null ? "{}" : account);
        List<String> known = new ArrayList<>(was.order);
        known.addAll(was.hidden);
        p.order.replaceAll(t -> webRow(t, known));
        p.hidden.replaceAll(t -> webRow(t, known));
        if (!p.order.isEmpty()) for (String t : was.order) if (!p.order.contains(t)) p.order.add(t);
        return p.toJson();
    }

    private static String webRow(String title, List<String> known) {
        for (String k : known) if (liteRow(k).equals(title)) return k;
        int dot = title.lastIndexOf(" · ");
        if (dot < 0) return title;
        String type = title.substring(dot + 3);
        return title.substring(0, dot) + " - " + (type.equals("Movies") ? "Movie" : type);
    }

    private static void putBoolFlag(Map<String, Object> out, String key, String val) {
        if ("1".equals(val)) out.put(key, Boolean.TRUE);
        else if ("0".equals(val)) out.put(key, Boolean.FALSE);
    }

    private static String str(JSONObject o, String key) {
        if (o == null || !o.has(key) || o.isNull(key)) return null;
        Object v = o.opt(key);
        return v == null ? null : String.valueOf(v);
    }

    private static JSONObject parseObj(String json) {
        if (json == null || json.isEmpty()) return null;
        try { return new JSONObject(json); } catch (Exception e) { return null; }
    }
}
