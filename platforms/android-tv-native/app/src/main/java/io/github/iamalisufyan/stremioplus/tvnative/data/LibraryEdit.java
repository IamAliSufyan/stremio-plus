package io.github.iamalisufyan.stremioplus.tvnative.data;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;

/** Adding a title to the library or removing it, as Stremio does: only the flags change, progress stays. */
public final class LibraryEdit {
    private LibraryEdit() {}

    /** item: the library item as read just now (null if the title was never watched or added). */
    public static JSONObject setAdded(JSONObject item, MetaItem meta, boolean added, long nowMs) {
        try {
            String now = Instant.ofEpochMilli(nowMs).toString();
            JSONObject o = item != null ? new JSONObject(item.toString()) : Progress.newItem(meta, now);
            o.put("removed", !added);
            o.put("temp", false);
            o.put("_mtime", now);
            return o;
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
