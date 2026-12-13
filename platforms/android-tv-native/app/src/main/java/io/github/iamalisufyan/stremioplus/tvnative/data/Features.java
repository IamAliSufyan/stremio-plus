package io.github.iamalisufyan.stremioplus.tvnative.data;

import io.github.iamalisufyan.stremioplus.tvnative.App;

/**
 * The feature switches of Settings, the same names as the mod's (Settings → Stremio Plus).
 * Everything is on by default.
 */
public final class Features {
    private Features() {}

    public static boolean on(String name) { return on(name, !"instantPlay".equals(name)); }

    public static boolean on(String name, boolean defaultOn) {
        return App.prefs().getBoolean("feature." + name, defaultOn);
    }

    /** Goes up on every change, so a page made before it (Home) knows to redraw. */
    public static int generation;

    public static void set(String name, boolean on) {
        App.prefs().edit().putBoolean("feature." + name, on).apply();
        generation++;
    }
}
