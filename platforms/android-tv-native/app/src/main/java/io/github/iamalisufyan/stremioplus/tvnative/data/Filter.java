package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** The mod's filters: genre, decade and rating (Library), watched (Discover), Sort by IMDb (both). */
public final class Filter {
    public static final String ALL = "all", HIDE = "hide", ONLY = "only";
    public String genre;
    /** 1960 for the 1960s; 0 for any. */
    public int decade;
    public double minRating;
    public boolean byRating;
    public String watched = ALL;

    public List<MetaItem> apply(List<MetaItem> items, Set<String> watchedIds) {
        List<MetaItem> out = new ArrayList<>();
        for (MetaItem m : items) {
            if (genre != null && !TitleInfo.genres(m).contains(genre)) continue;
            if (decade != 0 && TitleInfo.year(m) / 10 * 10 != decade) continue;
            if (minRating > 0 && TitleInfo.rating(m) < minRating) continue;
            if (watchedIds != null && !ALL.equals(watched) && watchedIds.contains(m.id) == HIDE.equals(watched)) continue;
            out.add(m);
        }
        if (byRating) Collections.sort(out, (a, b) -> Double.compare(TitleInfo.rating(b), TitleInfo.rating(a)));   // stable; unrated (0) last
        return out;
    }

    public boolean isDefault() { return genre == null && decade == 0 && minRating == 0 && !byRating && ALL.equals(watched); }

    public void nextWatched() { watched = ALL.equals(watched) ? HIDE : HIDE.equals(watched) ? ONLY : ALL; }

    public String watchedLabel() { return HIDE.equals(watched) ? "Hiding watched" : ONLY.equals(watched) ? "Only watched" : "All titles"; }

    public static List<String> genres(List<MetaItem> items) {
        TreeSet<String> s = new TreeSet<>();
        for (MetaItem m : items) s.addAll(TitleInfo.genres(m));
        return new ArrayList<>(s);
    }

    /** Newest first. */
    public static List<Integer> decades(List<MetaItem> items) {
        TreeSet<Integer> s = new TreeSet<>(Collections.reverseOrder());
        for (MetaItem m : items) { int y = TitleInfo.year(m); if (y > 0) s.add(y / 10 * 10); }
        return new ArrayList<>(s);
    }
}
