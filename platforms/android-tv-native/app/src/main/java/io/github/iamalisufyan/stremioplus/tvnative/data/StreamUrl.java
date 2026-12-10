package io.github.iamalisufyan.stremioplus.tvnative.data;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/** Turns a source into something the player can open: a direct link, or a torrent through the streaming server. */
public final class StreamUrl {
    private StreamUrl() {}

    public static final class Playable {
        public final String url;
        public final Map<String, String> headers;
        /** For torrents: the server is told about the torrent first (POST), as Stremio's own apps do. */
        public final String createUrl;
        public final JSONObject createBody;
        Playable(String url, Map<String, String> headers, String createUrl, JSONObject createBody) {
            this.url = url; this.headers = headers; this.createUrl = createUrl; this.createBody = createBody;
        }
    }

    public static Playable of(StreamItem s, String server) {
        if (s.infoHash == null) return new Playable(s.url, new HashMap<>(s.requestHeaders), null, null);
        String base = server.endsWith("/") ? server : server + "/";
        JSONObject body = new JSONObject();
        try {
            body.put("torrent", new JSONObject().put("infoHash", s.infoHash));
            JSONArray sources = new JSONArray(s.sources);
            if (!s.sources.contains("dht:" + s.infoHash)) sources.put("dht:" + s.infoHash);   // always look for peers, as Stremio does
            body.put("peerSearch", new JSONObject().put("sources", sources).put("min", 40).put("max", 150));
            body.put("guessFileIdx", new JSONObject());
        } catch (JSONException ignored) { }
        return new Playable(base + s.infoHash + "/" + s.fileIdx, new HashMap<>(), base + s.infoHash + "/create", body);
    }

    /** A torrent whose file wasn't named: the file the server picked (guessedFileIdx). */
    public static Playable withFileIdx(Playable p, int fileIdx) {
        return new Playable(p.url.replaceFirst("/-?\\d+$", "/" + fileIdx), p.headers, p.createUrl, p.createBody);
    }
}
