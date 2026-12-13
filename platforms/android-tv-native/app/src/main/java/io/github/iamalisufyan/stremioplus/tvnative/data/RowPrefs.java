package io.github.iamalisufyan.stremioplus.tvnative.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Which Home rows show and in what order, by row title, as the mod keeps them ({order, hidden}). */
public final class RowPrefs {
    public final List<String> order = new ArrayList<>(), hidden = new ArrayList<>();

    /** Every row in the order shown, hidden ones included; rows not ordered yet go last, in their own order. */
    public List<String> all(List<String> titles) {
        List<String> out = new ArrayList<>();
        for (String t : order) if (titles.contains(t) && !out.contains(t)) out.add(t);
        for (String t : titles) if (!out.contains(t)) out.add(t);
        return out;
    }

    /** Indexes into titles of the rows to show, in order. */
    public List<Integer> visible(List<String> titles) {
        List<Integer> out = new ArrayList<>();
        for (String t : all(titles)) if (!hidden.contains(t)) out.add(titles.indexOf(t));
        return out;
    }

    public void move(List<String> titles, int at, int by) {
        List<String> now = all(titles);
        int to = at + by;
        if (at < 0 || to < 0 || at >= now.size() || to >= now.size()) return;
        now.add(to, now.remove(at));
        order.clear();
        order.addAll(now);
    }

    public void toggle(String title) { if (!hidden.remove(title)) hidden.add(title); }

    public void reset() { order.clear(); hidden.clear(); }

    /** Minimal Home: keeps continueTitle (if present) and the first two other rows in current order; hides the rest. */
    public void minimal(List<String> titles, String continueTitle) {
        List<String> now = all(titles);
        hidden.clear();
        int kept = 0;
        for (String t : now) {
            if (continueTitle != null && continueTitle.equals(t)) continue;
            if (kept < 2) { kept++; continue; }
            hidden.add(t);
        }
    }

    /** Custom display name if one was set locally, otherwise the original title. */
    public static String displayName(String original, Map<String, String> customNames) {
        if (original == null) return "";
        if (customNames == null) return original;
        String custom = customNames.get(original);
        return custom != null && !custom.trim().isEmpty() ? custom.trim() : original;
    }

    public static Map<String, String> parseNames(String json) {
        Map<String, String> out = new LinkedHashMap<>();
        if (json == null || json.isEmpty()) return out;
        try {
            JSONObject o = new JSONObject(json);
            for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                String k = it.next();
                String v = o.optString(k, "").trim();
                if (!v.isEmpty()) out.put(k, v);
            }
        } catch (Exception ignored) { }
        return out;
    }

    public static String namesToJson(Map<String, String> names) {
        JSONObject o = new JSONObject();
        if (names != null) {
            try {
                for (Map.Entry<String, String> e : names.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null && !e.getValue().trim().isEmpty()) {
                        o.put(e.getKey(), e.getValue().trim());
                    }
                }
            } catch (Exception ignored) { }
        }
        return o.toString();
    }

    public String toJson() {
        try { return new JSONObject().put("order", new JSONArray(order)).put("hidden", new JSONArray(hidden)).toString(); }
        catch (Exception e) { return "{}"; }
    }

    public static RowPrefs parse(String json) {
        RowPrefs p = new RowPrefs();
        try {
            JSONObject o = new JSONObject(json);
            JSONArray a = o.optJSONArray("order"), h = o.optJSONArray("hidden");
            for (int i = 0; a != null && i < a.length(); i++) p.order.add(a.optString(i));
            for (int i = 0; h != null && i < h.length(); i++) p.hidden.add(h.optString(i));
        } catch (Exception ignored) { }
        return p;
    }
}
