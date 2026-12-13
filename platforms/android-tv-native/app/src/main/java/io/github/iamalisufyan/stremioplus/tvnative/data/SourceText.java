package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A source's text split as the Mac sources list shows it: plain lines (the file name), and the
 * facts addons write with emoji (👤 149 💾 1.41 GB ⚙️ SITE) as chips that get an icon each,
 * plus parsed visual badges (4K, HDR, DV, HEVC, Atmos, heavy warnings) for line 1.
 */
public final class SourceText {
    public static final int SEEDERS = 1, SIZE = 2, SOURCE = 3, LANGUAGE = 4, AUDIO = 5;
    private static final Pattern MARK = Pattern.compile("(👤|👥|💾|📦|⚙️?|🌐|🌍|🔊)");
    private static final Pattern HDR = Pattern.compile("(?i)\\bhdr(?:10\\+?)?\\b");
    private static final Pattern DV = Pattern.compile("(?i)\\bdv\\b|dolby ?vision|\\bdovi\\b");
    private static final Pattern HEVC = Pattern.compile("(?i)\\bx265\\b|\\bhevc\\b|\\bh\\.?265\\b");
    private static final Pattern ATMOS = Pattern.compile("(?i)\\batmos\\b");
    private static final Pattern CH71 = Pattern.compile("(?i)\\b7\\.1\\b");
    private static final Pattern CH51 = Pattern.compile("(?i)\\b5\\.1\\b");
    private static final Pattern TRUEHD = Pattern.compile("(?i)\\btruehd\\b");
    private static final Pattern DTS_HD = Pattern.compile("(?i)\\bdts[- .]?hd(?:\\s*ma)?\\b");
    private static final Pattern DTS_X = Pattern.compile("(?i)\\bdts[: -]?x\\b");

    public static final class Chip {
        public final int kind; public final String text;
        Chip(int kind, String text) { this.kind = kind; this.text = text; }
    }

    /** A short tag drawn on line 1 of a source row; heavy tags render in amber as a weak-TV warning. */
    public static final class Badge {
        public final String label;
        public final boolean heavy;
        public Badge(String label, boolean heavy) { this.label = label; this.heavy = heavy; }
    }

    public final List<String> lines = new ArrayList<>();
    public final List<Chip> chips = new ArrayList<>();

    public static SourceText parse(String text) {
        SourceText t = new SourceText();
        if (text == null) return t;
        for (String line : text.split("\n")) {
            Matcher m = MARK.matcher(line);
            if (!m.find()) { if (!line.trim().isEmpty()) t.lines.add(line.trim()); continue; }
            String before = line.substring(0, m.start()).trim();
            if (!before.isEmpty()) t.lines.add(before);
            int kind = kind(m.group(1)), from = m.end();
            while (m.find()) {
                add(t, kind, line.substring(from, m.start()));
                kind = kind(m.group(1));
                from = m.end();
            }
            add(t, kind, line.substring(from));
        }
        return t;
    }

    /** Parses crisp badges for a source's line 1, including amber warnings for weak TVs (>25 GB, TrueHD/DTS-HD/DTS:X). */
    public static List<Badge> badges(StreamItem s) {
        List<Badge> out = new ArrayList<>();
        if (s == null) return out;
        String text = SourceTools.text(s);
        SourceTools.Facts f = SourceTools.facts(text);
        if (f.quality == 4) out.add(new Badge("4K", false));
        else if (f.quality == 3) out.add(new Badge("1080p", false));
        else if (f.quality == 2) out.add(new Badge("720p", false));
        else if (f.quality == 1) out.add(new Badge("480p", false));

        if (DV.matcher(text).find()) out.add(new Badge("DV", false));
        if (HDR.matcher(text).find()) out.add(new Badge("HDR", false));
        if (HEVC.matcher(text).find()) out.add(new Badge("HEVC", false));

        if (TRUEHD.matcher(text).find()) out.add(new Badge("TrueHD", true));
        if (DTS_HD.matcher(text).find()) out.add(new Badge("DTS-HD", true));
        if (DTS_X.matcher(text).find()) out.add(new Badge("DTS:X", true));
        if (ATMOS.matcher(text).find()) out.add(new Badge("Atmos", false));
        if (CH71.matcher(text).find()) out.add(new Badge("7.1", false));
        else if (CH51.matcher(text).find()) out.add(new Badge("5.1", false));

        if (f.size > SourceTools.HEAVY_GB) {
            String sz = Math.abs(f.size - Math.round(f.size)) < 0.05
                ? Math.round(f.size) + " GB"
                : String.format(Locale.US, "%.1f GB", f.size);
            out.add(new Badge(sz, true));
        }
        if (SourceTools.isDirect(s)) out.add(new Badge("Direct", false));
        return out;
    }

    /** False when the bottom addon line would just repeat the start of line 1. */
    public static boolean showAddon(String line1, String addonName) {
        if (addonName == null || addonName.trim().isEmpty()) return false;
        if (line1 == null) return true;
        return !line1.trim().toLowerCase(Locale.ROOT).startsWith(addonName.trim().toLowerCase(Locale.ROOT));
    }

    private static void add(SourceText t, int kind, String text) {
        String s = text.trim();
        if (!s.isEmpty()) t.chips.add(new Chip(kind, s));
    }

    private static int kind(String mark) {
        switch (mark.replace("️", "")) {
            case "👤": case "👥": return SEEDERS;
            case "💾": case "📦": return SIZE;
            case "🌐": case "🌍": return LANGUAGE;
            case "🔊": return AUDIO;
            default: return SOURCE;
        }
    }
}
