package io.github.iamalisufyan.stremioplus.tvnative.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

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
