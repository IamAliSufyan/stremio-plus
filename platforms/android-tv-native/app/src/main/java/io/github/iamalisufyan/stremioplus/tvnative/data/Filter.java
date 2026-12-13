package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** The mod's filters: genre, decade and rating (Library), watched (Discover), Sort by IMDb (both). */
public final class Filter {
    public static final String ALL = "all", HIDE = "hide", ONLY = "only";
    public static final String SORT_RECENT = "recent", SORT_RATING = "rating", SORT_YEAR = "year", SORT_TITLE = "title";
    public String genre;
    /** 1960 for the 1960s; 0 for any. */
    public int decade;
    public double minRating;
    public boolean byRating;
    public String sort = SORT_RECENT;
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
        String mode = byRating ? SORT_RATING : (sort == null ? SORT_RECENT : sort);
        if (SORT_RATING.equals(mode)) {
            Collections.sort(out, (a, b) -> Double.compare(TitleInfo.rating(b), TitleInfo.rating(a)));   // stable; unrated (0) last
        } else if (SORT_YEAR.equals(mode)) {
            Collections.sort(out, (a, b) -> Integer.compare(TitleInfo.year(b), TitleInfo.year(a)));
        } else if (SORT_TITLE.equals(mode)) {
            Collections.sort(out, (a, b) -> {
                String na = a.name == null ? "" : a.name, nb = b.name == null ? "" : b.name;
                return na.compareToIgnoreCase(nb);
            });
        }
        return out;
    }

    public boolean isDefault() {
        return genre == null && decade == 0 && minRating == 0 && !byRating
            && (sort == null || SORT_RECENT.equals(sort)) && ALL.equals(watched);
    }

    public void reset() {
        genre = null;
        decade = 0;
        minRating = 0;
        byRating = false;
        sort = SORT_RECENT;
        watched = ALL;
    }

    public String sortLabel() {
        String mode = byRating ? SORT_RATING : (sort == null ? SORT_RECENT : sort);
        if (SORT_RATING.equals(mode)) return "IMDb Rating";
        if (SORT_YEAR.equals(mode)) return "Release Year";
        if (SORT_TITLE.equals(mode)) return "A–Z";
        return "Recently Added";
    }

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
