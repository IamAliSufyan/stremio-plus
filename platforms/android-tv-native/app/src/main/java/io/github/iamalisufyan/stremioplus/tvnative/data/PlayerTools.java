package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure formatting and layout math for PlayerActivity: remaining time, seek delta badge,
 * aspect ratio sizing, subtitle appearance options, and in-player panel labels.
 */
public final class PlayerTools {
    private PlayerTools() {}

    public static final int ASPECT_FIT = 0, ASPECT_FILL = 1, ASPECT_16_9 = 2;
    public static final String[] ASPECT_LABELS = {"Fit", "Fill (crop)", "16:9 (stretch)"};
    public static final float[] SPEEDS = {0.75f, 1f, 1.25f, 1.5f, 2f};
    public static final String[] SPEED_LABELS = {"0.75×", "1×", "1.25×", "1.5×", "2×"};

    public static final String[] SUB_SIZES = {"small", "medium", "large"};
    public static final String[] SUB_SIZE_LABELS = {"Small", "Medium", "Large"};
    public static final float[] SUB_SIZE_SP = {21f, 26f, 32f};

    public static final String SUB_BG_NONE = "none", SUB_BG_BOX = "box";

    /** Clock string: "1:04:05" or "4:05". */
    public static String clock(long ms) {
        long s = Math.max(0, ms / 1000);
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0
            ? String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
            : String.format(Locale.US, "%d:%02d", m, sec);
    }

    /** Remaining time with leading minus: "-1:42:10", or "" if duration is unknown. */
    public static String remaining(long posMs, long durMs) {
        if (durMs <= 0) return "";
        return "-" + clock(Math.max(0, durMs - Math.max(0, posMs)));
    }

    /** Seek badge delta text: "« 10 s", "30 s »", "« 1 m 30 s", "2 m »". */
    public static String seekDelta(long deltaMs) {
        boolean back = deltaMs < 0;
        long sec = Math.max(1, Math.round(Math.abs(deltaMs) / 1000.0));
        String amount;
        if (sec < 60) {
            amount = sec + " s";
        } else {
            long m = sec / 60, r = sec % 60;
            amount = r == 0 ? m + " m" : m + " m " + r + " s";
        }
        return back ? "« " + amount : amount + " »";
    }

    /** Delay readout with arrows: "‹  +250 ms  ›", "‹  0 ms  ›", "‹  -50 ms  ›". */
    public static String delayLabel(int ms) {
        return "‹  " + (ms > 0 ? "+" : "") + ms + " ms  ›";
    }

    /** Computes SurfaceView [width, height] inside container for Fit, Fill (crop), or 16:9 (stretch). */
    public static int[] aspectSize(int containerW, int containerH, int videoW, int videoH, float pixelRatio, int mode) {
        if (containerW <= 0 || containerH <= 0) return new int[]{containerW, containerH};
        if (mode == ASPECT_16_9) {
            float target = 16f / 9f;
            float containerRatio = (float) containerW / containerH;
            if (Math.abs(containerRatio - target) < 0.01f) return new int[]{containerW, containerH};
            return containerRatio > target
                ? new int[]{Math.round(containerH * target), containerH}
                : new int[]{containerW, Math.round(containerW / target)};
        }
        if (videoW <= 0 || videoH <= 0) return new int[]{containerW, containerH};
        float par = pixelRatio > 0 ? pixelRatio : 1f;
        float videoRatio = (videoW * par) / videoH;
        float containerRatio = (float) containerW / containerH;
        if (mode == ASPECT_FILL) {
            return videoRatio > containerRatio
                ? new int[]{Math.round(containerH * videoRatio), containerH}
                : new int[]{containerW, Math.round(containerW / videoRatio)};
        }
        // ASPECT_FIT
        return videoRatio > containerRatio
            ? new int[]{containerW, Math.round(containerW / videoRatio)}
            : new int[]{Math.round(containerH * videoRatio), containerH};
    }

    public static int subSizeIndex(String pref) {
        for (int i = 0; i < SUB_SIZES.length; i++) if (SUB_SIZES[i].equals(pref)) return i;
        return 1; // medium
    }

    public static float subSizeSp(String pref) { return SUB_SIZE_SP[subSizeIndex(pref)]; }

    public static String subSizeLabel(String pref) { return SUB_SIZE_LABELS[subSizeIndex(pref)]; }

    public static String stepSubSize(String pref, int dir) {
        int i = subSizeIndex(pref) + (dir < 0 ? -1 : 1);
        if (i < 0) i = SUB_SIZES.length - 1;
        else if (i >= SUB_SIZES.length) i = 0;
        return SUB_SIZES[i];
    }

    public static boolean subBgOn(String pref) { return SUB_BG_BOX.equals(pref); }

    public static String subBgLabel(String pref) { return subBgOn(pref) ? "Translucent" : "None"; }

    public static String toggleSubBg(String pref) { return subBgOn(pref) ? SUB_BG_NONE : SUB_BG_BOX; }

    /** Episodes in the same season as videoId, in watching order. */
    public static List<Video> seasonEpisodes(MetaItem meta, String videoId) {
        List<Video> out = new ArrayList<>();
        if (meta == null || meta.videos == null || meta.videos.isEmpty()) return out;
        int season = currentSeason(meta, videoId);
        for (Video v : Sources.episodes(meta)) if (v.season == season) out.add(v);
        return out;
    }

    /** Season number of videoId, or the first season if not found. */
    public static int currentSeason(MetaItem meta, String videoId) {
        if (meta == null || meta.videos == null || meta.videos.isEmpty()) return 1;
        if (videoId != null) {
            for (Video v : meta.videos) if (videoId.equals(v.id)) return v.season;
        }
        List<Integer> s = Sources.seasons(meta);
        return s.isEmpty() ? 1 : s.get(0);
    }

    /** Compact primary line for a source inside the player's Sources panel. */
    public static String sourceTitle(StreamItem s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        List<SourceText.Badge> badges = SourceText.badges(s);
        int max = Math.min(badges.size(), 4);
        for (int i = 0; i < max; i++) {
            if (b.length() > 0) b.append(" · ");
            b.append(badges.get(i).label);
        }
        String name = s.name == null ? "" : s.name.replace('\n', ' ').trim();
        if (b.length() == 0) return name.isEmpty() ? (s.addonName == null ? "Source" : s.addonName) : name;
        if (s.addonName != null && !s.addonName.trim().isEmpty()) b.append("  ·  ").append(s.addonName.trim());
        return b.toString();
    }

    /** Compact secondary line for a source inside the player's Sources panel. */
    public static String sourceSubtitle(StreamItem s) {
        if (s == null) return "";
        SourceText parsed = SourceText.parse(s.title);
        StringBuilder b = new StringBuilder();
        if (!parsed.lines.isEmpty()) b.append(parsed.lines.get(0));
        else if (s.name != null && !s.name.trim().isEmpty()) b.append(s.name.replace('\n', ' ').trim());
        for (SourceText.Chip c : parsed.chips) {
            if (c.kind == SourceText.SIZE || c.kind == SourceText.SEEDERS) {
                if (b.length() > 0) b.append("  ·  ");
                b.append(c.text).append(c.kind == SourceText.SEEDERS ? " seeders" : "");
            }
        }
        return b.toString();
    }

    /** Matches two StreamItems pointing to the same playable stream. */
    public static boolean sameStream(StreamItem a, StreamItem b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        if (a.url != null && a.url.equals(b.url)) return true;
        return a.infoHash != null && a.infoHash.equalsIgnoreCase(b.infoHash) && a.fileIdx == b.fileIdx;
    }

    /** Converts a 2-letter ISO-639-1 code ("en", "es") to ISO-639-2 ("eng", "spa") for subtitle addons. */
    public static String iso3(String lang) {
        if (lang == null || lang.trim().isEmpty()) return "";
        String t = lang.trim().toLowerCase(Locale.US);
        if (t.length() == 3) return t;
        try {
            return new Locale(t).getISO3Language();
        } catch (Exception e) {
            return t;
        }
    }
}
