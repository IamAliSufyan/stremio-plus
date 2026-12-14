package io.github.iamalisufyan.stremioplus.tvnative.data;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** One source for a video, from a stream addon. */
public final class StreamItem {
    public final String name, title, url, infoHash, addonName;
    /** Sources of one release across episodes share it (Stremio's behaviorHints.bingeGroup), so Next episode keeps it. */
    public final String bingeGroup;
    public final int fileIdx;
    public final List<String> sources;
    public final Map<String, String> requestHeaders;

    private StreamItem(String name, String title, String url, String infoHash, int fileIdx,
                       List<String> sources, Map<String, String> headers, String addonName, String bingeGroup) {
        this.name = name; this.title = title; this.url = url; this.infoHash = infoHash; this.fileIdx = fileIdx;
        this.sources = sources; this.requestHeaders = headers; this.addonName = addonName;
        this.bingeGroup = bingeGroup;
    }

    /** A video file on the TV (a finished download). */
    public static StreamItem file(String url, String name) {
        return new StreamItem(name, null, url, null, -1, new ArrayList<>(), new HashMap<>(), "Downloads", null);
    }

    /** Plays here: a direct link or a torrent. Links to other apps and YouTube are left out. */
    public boolean playable() { return url != null || infoHash != null; }

    public static StreamItem parse(JSONObject o, String addonName) {
        String hash = MetaItem.str(o, "infoHash");
        Map<String, String> headers = new HashMap<>();
        JSONObject hints = o.optJSONObject("behaviorHints");
        JSONObject proxy = hints == null ? null : hints.optJSONObject("proxyHeaders");
        JSONObject request = proxy == null ? null : proxy.optJSONObject("request");
        if (request != null) for (Iterator<String> k = request.keys(); k.hasNext(); ) {
            String key = k.next();
            headers.put(key, request.optString(key));
        }
        String url = MetaItem.str(o, "url");
        if (url != null && !url.startsWith("http")) url = null;      // magnet: and others aren't played directly
        return new StreamItem(MetaItem.str(o, "name"), MetaItem.str(o, "title") != null ? MetaItem.str(o, "title") : MetaItem.str(o, "description"),
            url, hash == null ? null : hash.toLowerCase(), o.has("fileIdx") ? o.optInt("fileIdx", -1) : -1,
            new ArrayList<>(Addon.strings(o.optJSONArray("sources"))), headers, addonName,
            hints == null ? null : MetaItem.str(hints, "bingeGroup"));
    }
}
