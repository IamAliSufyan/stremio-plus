package io.github.iamalisufyan.stremioplus.tvnative.data;

import io.github.iamalisufyan.stremioplus.tvnative.App;
import io.github.iamalisufyan.stremioplus.tvnative.net.Http;

import org.json.JSONObject;

import java.io.IOException;

/**
 * The Stremio sign-in. The TV shows a code; the user opens the link on a phone or computer and
 * signs in there; link.stremio.com then hands this app the account's key. The key stays in the
 * app's private storage and goes only to Stremio.
 */
public final class Account {
    private Account() {}
    static final String LINK_API = "https://link.stremio.com/api/v2/";
    private static final String KEY = "authKey";

    public static final class LinkCode {
        public final String code, link, qrUrl;
        LinkCode(String code, String link, String qrUrl) { this.code = code; this.link = link; this.qrUrl = qrUrl; }
    }

    public static String authKey() { return App.prefs().getString(KEY, null); }
    public static void save(String key) { App.prefs().edit().putString(KEY, key).apply(); }
    public static void signOut() { App.prefs().edit().remove(KEY).apply(); }

    public static LinkCode newCode() throws IOException {
        LinkCode c = parseCreate(Http.getJson(LINK_API + "create?type=Create", 10000));
        if (c == null) throw new IOException("No code");
        return c;
    }

    /** The key once the user has signed in on the other device, else null. */
    public static String check(String code) throws IOException {
        return parseRead(Http.getJson(LINK_API + "read?type=Read&code=" + Api.enc(code), 10000));
    }

    static LinkCode parseCreate(JSONObject res) {
        JSONObject r = res.optJSONObject("result");
        if (r == null) return null;
        String code = MetaItem.str(r, "code"), link = MetaItem.str(r, "link");
        if (code == null || link == null) return null;
        return new LinkCode(code, link.replaceFirst("^https?://", ""), MetaItem.str(r, "qrcode"));
    }

    static String parseRead(JSONObject res) {
        JSONObject r = res.optJSONObject("result");
        return r == null ? null : MetaItem.str(r, "authKey");
    }
}
