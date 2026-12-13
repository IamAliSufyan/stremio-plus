package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.util.List;
import java.util.Locale;

/** IMDb badges on cards. Titles without a rating of their own use what TitleInfo kept. */
public final class Ratings {
    private Ratings() {}

    public static void remember(List<MetaItem> items) { TitleInfo.remember(items); }

    /** The badge text for this title, or null when there's no rating. */
    public static String of(MetaItem m) {
        double r = TitleInfo.rating(m);
        return r > 0 ? String.format(Locale.US, "★ %.1f", r) : null;
    }

    public static String label(String rating) {
        double v = TitleInfo.number(rating);
        return v > 0 ? String.format(Locale.US, "★ %.1f", v) : null;
    }
}
