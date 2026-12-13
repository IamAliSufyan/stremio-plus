package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.util.Locale;

/** What an audio or subtitle track is called in the player: each fact once, even when the file's own label already says it. */
public final class TrackName {
    private TrackName() {}

    public static String of(String language, String label, int channels, String codec) {
        String own = label == null ? "" : label.trim(), all = own.toLowerCase(Locale.ROOT);
        StringBuilder s = new StringBuilder();
        if (language != null && !language.isEmpty() && !language.equals("und")) {
            String name = new Locale(language).getDisplayLanguage(Locale.ENGLISH);
            if (!all.contains(name.toLowerCase(Locale.ROOT))) s.append(name);
        }
        add(s, own);
        String ch = channels <= 0 ? "" : channels == 1 ? "Mono" : channels == 2 ? "Stereo" : channels == 6 ? "5.1" : channels == 8 ? "7.1" : channels + " ch";
        if (!all.contains(ch.toLowerCase(Locale.ROOT))) add(s, ch);
        if (codec != null && !all.contains(codec.toLowerCase(Locale.ROOT))) add(s, codec);
        return s.length() == 0 ? "Track" : s.toString();
    }

    private static void add(StringBuilder s, String part) {
        if (!part.isEmpty()) s.append(s.length() > 0 ? " · " : "").append(part);
    }
}
