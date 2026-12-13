package io.github.iamalisufyan.stremioplus.tvnative.data;

import io.github.iamalisufyan.stremioplus.tvnative.net.Http;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/** Stremio's account API and the addon protocol. Every call blocks: run it on App.io(). */
public class Api {
    static final String API = io.github.iamalisufyan.stremioplus.tvnative.BuildConfig.API;
    static final int TIMEOUT = 15000;
    private final String authKey;

    public Api(String authKey) { this.authKey = authKey; }

    private void requireAuth() throws IOException {
        if (authKey == null || authKey.isEmpty()) throw new IOException("Not signed in");
    }

    public static final class LoginResult {
        public final String authKey, email;
        public LoginResult(String authKey, String email) { this.authKey = authKey; this.email = email; }
    }

    /** Email/password sign-in through Stremio's own API (https in release). Password is never stored or logged. */
    public static LoginResult login(String email, String password) throws IOException {
        JSONObject body = obj("type", "Login", "email", email, "password", password, "facebook", false);
        JSONObject r = result(Http.postJson(API + "login", body, TIMEOUT));
        String key = MetaItem.str(r, "authKey");
        if (key == null || key.isEmpty()) throw new IOException("Stremio: no auth key");
        JSONObject user = r.optJSONObject("user");
        return new LoginResult(key, user == null ? null : MetaItem.str(user, "email"));
    }

    /** Account email for display in Settings only (never logged). */
    public String userEmail() throws IOException {
        requireAuth();
        JSONObject body = obj("type", "GetUser", "authKey", authKey);
        JSONObject r = result(Http.postJson(API + "getUser", body, TIMEOUT));
        return MetaItem.str(r, "email");
    }

    /** The account's addons as Stremio sends them, for Addon.parseCollection. */
    public JSONObject addons() throws IOException {
        requireAuth();
        JSONObject body = obj("type", "AddonCollectionGet", "authKey", authKey, "update", true);
        return result(Http.postJson(API + "addonCollectionGet", body, TIMEOUT));
    }

    public List<LibraryItem> library() throws IOException {
        requireAuth();
        JSONObject body = obj("authKey", authKey, "collection", "libraryItem", "ids", new JSONArray(), "all", true);
        JSONObject res = Http.postJson(API + "datastoreGet", body, TIMEOUT);
        JSONArray items = res.optJSONArray("result");
        List<LibraryItem> list = new ArrayList<>();
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o != null) list.add(LibraryItem.parse(o));
        }
        return list;
    }

    /** One library item, read fresh before changing it (null when it isn't in the library). */
    public JSONObject libraryItem(String id) throws IOException {
        requireAuth();
        JSONObject body = obj("authKey", authKey, "collection", "libraryItem", "ids", new JSONArray().put(id), "all", false);
        JSONArray items = Http.postJson(API + "datastoreGet", body, TIMEOUT).optJSONArray("result");
        return items == null || items.length() == 0 ? null : items.optJSONObject(0);
    }

    public void putLibraryItem(JSONObject item) throws IOException {
        requireAuth();
        JSONObject body = obj("authKey", authKey, "collection", "libraryItem", "changes", new JSONArray().put(item));
        result(Http.postJson(API + "datastorePut", body, TIMEOUT));
    }

    public List<MetaItem> catalog(Addon addon, Addon.Catalog c, int timeoutMs) throws IOException {
        return metas(catalogUrl(addon, c, null), timeoutMs);
    }

    public List<MetaItem> search(Addon addon, Addon.Catalog c, String query, int timeoutMs) throws IOException {
        return metas(catalogUrl(addon, c, query), timeoutMs);
    }

    /** A page of a catalog for Discover, optionally one genre. */
    public List<MetaItem> discover(Addon addon, Addon.Catalog c, String genre, int skip, int timeoutMs) throws IOException {
        return metas(discoverUrl(addon, c, genre, skip), timeoutMs);
    }

    static String discoverUrl(Addon addon, Addon.Catalog c, String genre, int skip) {
        StringBuilder extra = new StringBuilder();
        if (genre != null) extra.append("genre=").append(enc(genre));
        if (skip > 0) extra.append(extra.length() > 0 ? "&" : "").append("skip=").append(skip);
        return addon.base() + "/catalog/" + c.type + "/" + enc(c.id) + (extra.length() > 0 ? "/" + extra : "") + ".json";
    }

    /** Stremio's catalog address; a search goes in as the "search=" extra. */
    static String catalogUrl(Addon addon, Addon.Catalog c, String search) {
        return addon.base() + "/catalog/" + c.type + "/" + enc(c.id) + (search == null ? "" : "/search=" + enc(search)) + ".json";
    }

    /** The metas of any catalog address (More like this asks Cinemeta's genre lists). */
    public static List<MetaItem> metasAt(String url, int timeoutMs) throws IOException { return metas(url, timeoutMs); }

    private static List<MetaItem> metas(String url, int timeoutMs) throws IOException {
        JSONObject res = Http.getJson(url, timeoutMs);
        JSONArray metas = res.optJSONArray("metas");
        List<MetaItem> list = new ArrayList<>();
        for (int i = 0; metas != null && i < metas.length(); i++) {
            JSONObject o = metas.optJSONObject(i);
            if (o != null) list.add(MetaItem.parse(o));
        }
        return list;
    }

    public MetaItem meta(Addon addon, String type, String id) throws IOException {
        JSONObject m = Http.getJson(addon.base() + "/meta/" + type + "/" + enc(id) + ".json", TIMEOUT).optJSONObject("meta");
        if (m == null) throw new IOException("No meta for " + id);
        return MetaItem.parse(m);
    }

    public List<StreamItem> streams(Addon addon, String type, String videoId, int timeoutMs) throws IOException {
        JSONArray s = Http.getJson(addon.base() + "/stream/" + type + "/" + enc(videoId) + ".json", timeoutMs).optJSONArray("streams");
        List<StreamItem> list = new ArrayList<>();
        for (int i = 0; s != null && i < s.length(); i++) {
            JSONObject o = s.optJSONObject(i);
            if (o != null) list.add(StreamItem.parse(o, addon.name));
        }
        return list;
    }

    /** Subtitles for a video: [url, lang] pairs. */
    public List<String[]> subtitles(Addon addon, String type, String videoId, int timeoutMs) throws IOException {
        JSONArray s = Http.getJson(addon.base() + "/subtitles/" + type + "/" + enc(videoId) + ".json", timeoutMs).optJSONArray("subtitles");
        List<String[]> list = new ArrayList<>();
        for (int i = 0; s != null && i < s.length(); i++) {
            JSONObject o = s.optJSONObject(i);
            if (o != null && o.optString("url").startsWith("http")) list.add(new String[]{o.optString("url"), o.optString("lang")});
        }
        return list;
    }

    static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8").replace("+", "%20"); } catch (Exception e) { return s; }
    }

    private static JSONObject result(JSONObject res) throws IOException {
        if (res.has("error")) throw new IOException("Stremio: " + res.opt("error"));
        JSONObject r = res.optJSONObject("result");
        if (r == null) throw new IOException("Stremio: empty result");
        return r;
    }

    static JSONObject obj(Object... kv) {
        JSONObject o = new JSONObject();
        try { for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]); } catch (JSONException ignored) { }
        return o;
    }
}
