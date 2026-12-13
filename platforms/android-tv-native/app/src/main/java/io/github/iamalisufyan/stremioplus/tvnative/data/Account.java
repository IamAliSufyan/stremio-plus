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
        /** Real epoch ms when the code expires, or 0 if the link service did not send an expiry. */
        public final long expiresAtMs;
        LinkCode(String code, String link, String qrUrl, long expiresAtMs) {
            this.code = code; this.link = link; this.qrUrl = qrUrl; this.expiresAtMs = expiresAtMs;
        }
    }

    /** Signed-in email kept in memory only for Settings display; never persisted or logged. */
    private static volatile String cachedEmail;

    public static String authKey() { return App.prefs().getString(KEY, null); }
    public static void save(String key) { App.prefs().edit().putString(KEY, key).apply(); }
    public static void signOut() { cachedEmail = null; App.prefs().edit().remove(KEY).apply(); }
    public static String cachedEmail() { return cachedEmail; }
    public static void setCachedEmail(String email) { cachedEmail = email; }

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
        return parseCreate(res, System.currentTimeMillis());
    }

    static LinkCode parseCreate(JSONObject res, long nowMs) {
        JSONObject r = res.optJSONObject("result");
        if (r == null) return null;
        String code = MetaItem.str(r, "code"), link = MetaItem.str(r, "link");
        if (code == null || link == null) return null;
        return new LinkCode(code, link.replaceFirst("^https?://", ""), MetaItem.str(r, "qrcode"), parseExpiry(r, nowMs));
    }

    /** Parses a real expiry from the link service if one is present; returns 0 otherwise (never invents one). */
    static long parseExpiry(JSONObject r, long nowMs) {
        if (r == null) return 0;
        for (String k : new String[]{"expiresAt", "expires", "validUntil"}) {
            if (!r.has(k) || r.isNull(k)) continue;
            Object v = r.opt(k);
            if (v instanceof Number) {
                long n = ((Number) v).longValue();
                if (n <= 0) continue;
                return n < 1_000_000_000_000L ? n * 1000L : n;
            }
            if (v instanceof String) {
                try { return java.time.Instant.parse((String) v).toEpochMilli(); } catch (Exception ignored) { }
            }
        }
        long ttl = r.optLong("ttl", 0);
        if (ttl > 0) return nowMs + (ttl < 86400 ? ttl * 1000L : ttl);
        return 0;
    }

    static String parseRead(JSONObject res) {
        JSONObject r = res.optJSONObject("result");
        return r == null ? null : MetaItem.str(r, "authKey");
    }
}
