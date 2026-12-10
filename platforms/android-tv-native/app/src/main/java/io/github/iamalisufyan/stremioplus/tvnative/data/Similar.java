package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** "More like this", as the mod picks it: Cinemeta's top and best-rated lists for the title's first two genres. */
public final class Similar {
    private Similar() {}
    static final String CINEMETA = "https://v3-cinemeta.strem.io";
    static final int MAX = 20;

    public static List<String> urls(MetaItem me) {
        List<String> out = new ArrayList<>();
        List<String> g = TitleInfo.genres(me);
        for (int i = 0; i < Math.min(2, g.size()); i++) {
            for (String list : new String[]{"top", "imdbRating"}) {
                try { out.add(CINEMETA + "/catalog/" + me.type + "/" + list + "/genre=" + URLEncoder.encode(g.get(i), "UTF-8").replace("+", "%20") + ".json"); }
                catch (Exception ignored) { }
            }
        }
        return out;
    }

    /** Score = shared genres × 3 + rating − years apart / 15 (1 when a year is unknown); best 20. */
    public static List<MetaItem> pick(MetaItem me, List<List<MetaItem>> lists) {
        List<String> mine = TitleInfo.genres(me);
        int year = TitleInfo.year(me);
        Set<String> seen = new HashSet<>();
        List<MetaItem> picks = new ArrayList<>();
        List<Double> scores = new ArrayList<>();
        for (List<MetaItem> list : lists) for (MetaItem m : list) {
            if (m.id.equals(me.id) || !seen.add(m.id)) continue;
            int shared = 0;
            for (String g : TitleInfo.genres(m)) if (mine.contains(g)) shared++;
            int y = TitleInfo.year(m);
            double score = shared * 3 + TitleInfo.rating(m) - (year != 0 && y != 0 ? Math.abs(year - y) / 15.0 : 1);
            int at = 0;
            while (at < scores.size() && scores.get(at) >= score) at++;
            picks.add(at, m);
            scores.add(at, score);
        }
        return picks.size() > MAX ? new ArrayList<>(picks.subList(0, MAX)) : picks;
    }
}
