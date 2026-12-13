package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sort, filters and search for the sources list, the same rules as the mod (web/downloads.js):
 * sorting happens inside each addon's group, filter chips in one group widen the choice (4K or 1080p),
 * chips in different groups narrow it (4K and HDR), and search needs every word.
 */
public final class SourceTools {
    private SourceTools() {}

    public static final String[] SORT_IDS = {"seeders", "quality", "size-desc", "size-asc"};
    public static final String[] SORT_LABELS = {"Most seeders", "Best quality", "Largest first", "Smallest first"};
    /** Short names for the button, so the search box beside it keeps its room. */
    public static final String[] SORT_SHORT = {"Seeders", "Quality", "Largest", "Smallest"};

    public static final class Facts {
        public final int seeders, quality;
        public final double size;            // GB, -1 when unknown
        Facts(int seeders, double size, int quality) { this.seeders = seeders; this.size = size; this.quality = quality; }
    }

    /** Size threshold (GB) above which a stream is flagged heavy for a weak 32-bit TV. */
    public static final double HEAVY_GB = 25.0;

    private static final Pattern SEEDS = Pattern.compile("(?:👤|👥)\\s*(\\d+)"), SEEDS2 = Pattern.compile("(?i)seed(?:er)?s?\\W{0,3}(\\d+)");
    private static final Pattern SIZE = Pattern.compile("(?i)(?:💾|📦)\\s*([\\d.,]+)\\s*(TB|GB|MB)"), SIZE2 = Pattern.compile("(?i)([\\d.]+)\\s*(TB|GB|MB)\\b");
    private static final Pattern Q4 = Pattern.compile("(?i)2160p|\\b4k\\b|\\buhd\\b"), Q3 = Pattern.compile("(?i)1080p"),
        Q2 = Pattern.compile("(?i)720p"), Q1 = Pattern.compile("(?i)480p|\\bsd\\b");
    private static final Pattern FLAG = Pattern.compile("[\\x{1F1E6}-\\x{1F1FF}]{2}");
    private static final Pattern HEAVY_AUDIO = Pattern.compile("(?i)\\btruehd\\b|\\bdts[- .]?hd(?:\\s*ma)?\\b|\\bdts[: -]?x\\b");

    private static final Map<String, String> FLAG_NAMES = new LinkedHashMap<>();
    static {
        String[][] table = {
            {"🇬🇧", "English"}, {"🇺🇸", "English (US)"}, {"🇦🇺", "English (AU)"}, {"🇨🇦", "English / French"},
            {"🇫🇷", "French"}, {"🇩🇪", "German"}, {"🇪🇸", "Spanish"}, {"🇲🇽", "Spanish (Latin)"},
            {"🇮🇹", "Italian"}, {"🇵🇹", "Portuguese"}, {"🇧🇷", "Portuguese (BR)"}, {"🇷🇺", "Russian"},
            {"🇯🇵", "Japanese"}, {"🇰🇷", "Korean"}, {"🇨🇳", "Chinese"}, {"🇹🇼", "Chinese (TW)"},
            {"🇮🇳", "Hindi"}, {"🇵🇰", "Urdu"}, {"🇸🇦", "Arabic"}, {"🇹🇷", "Turkish"},
            {"🇵🇱", "Polish"}, {"🇳🇱", "Dutch"}, {"🇸🇪", "Swedish"}, {"🇳🇴", "Norwegian"},
            {"🇩🇰", "Danish"}, {"🇫🇮", "Finnish"}, {"🇬🇷", "Greek"}, {"🇨🇿", "Czech"},
            {"🇭🇺", "Hungarian"}, {"🇷🇴", "Romanian"}, {"🇺🇦", "Ukrainian"}, {"🇮🇱", "Hebrew"},
            {"🇹🇭", "Thai"}, {"🇻🇳", "Vietnamese"}, {"🇮🇩", "Indonesian"}, {"🇵🇭", "Tagalog"},
            {"🇧🇬", "Bulgarian"}, {"🇭🇷", "Croatian"}, {"🇷🇸", "Serbian"}, {"🇸🇰", "Slovak"},
            {"🇸🇮", "Slovenian"}, {"🇮🇷", "Persian"}, {"🇧🇩", "Bengali"}, {"🇲🇾", "Malay"},
            {"🇦🇷", "Spanish (AR)"}, {"🇨🇴", "Spanish (CO)"}, {"🇦🇹", "German (AT)"}, {"🇨🇭", "German / French"},
        };
        for (String[] pair : table) FLAG_NAMES.put(pair[0], pair[1]);
    }

    /** Full language name for a flag emoji, or null when unknown. */
    public static String languageName(String flag) { return flag == null ? null : FLAG_NAMES.get(flag); }

    /** "🇬🇧 English" for known flags, or the flag emoji alone when unknown. */
    public static String languageLabel(String flag) {
        if (flag == null) return "";
        String name = FLAG_NAMES.get(flag);
        return name == null ? flag : flag + " " + name;
    }

    /** True for direct HTTP streams (not torrents). */
    public static boolean isDirect(StreamItem s) { return s != null && s.url != null && s.infoHash == null; }

    /** True when the source is likely too heavy for a weak TV: >25 GB or lossless TrueHD/DTS-HD/DTS:X audio. */
    public static boolean isHeavy(StreamItem s) { return s != null && isHeavy(text(s)); }

    public static boolean isHeavy(String text) {
        if (text == null || text.isEmpty()) return false;
        return facts(text).size > HEAVY_GB || HEAVY_AUDIO.matcher(text).find();
    }

    public static String text(StreamItem s) { return (s.name == null ? "" : s.name) + "\n" + (s.title == null ? "" : s.title); }

    public static Facts facts(String text) {
        Matcher m = SEEDS.matcher(text);
        if (!m.find()) { m = SEEDS2.matcher(text); if (!m.find()) m = null; }
        int seeders = m == null ? -1 : Integer.parseInt(m.group(1));
        Matcher z = SIZE.matcher(text);
        if (!z.find()) { z = SIZE2.matcher(text); if (!z.find()) z = null; }
        double size = -1;
        if (z != null) {
            try {
                String unit = z.group(2).toUpperCase(Locale.ROOT);
                size = Double.parseDouble(z.group(1).replace(',', '.')) * (unit.equals("TB") ? 1024 : unit.equals("GB") ? 1 : 1 / 1024.0);
            } catch (NumberFormatException ignored) { }
        }
        int q = Q4.matcher(text).find() ? 4 : Q3.matcher(text).find() ? 3 : Q2.matcher(text).find() ? 2 : Q1.matcher(text).find() ? 1 : 0;
        return new Facts(seeders, size, q);
    }

    private static int compare(String id, Facts x, Facts y) {
        switch (id) {
            case "seeders": return Integer.compare(y.seeders, x.seeders);
            case "quality": return Integer.compare(y.quality, x.quality);
            case "size-desc": return Double.compare(y.size, x.size);
            default: return Double.compare(x.size < 0 ? 1e9 : x.size, y.size < 0 ? 1e9 : y.size);    // size-asc, unknown last
        }
    }

    /** Groups by addon (first-seen order), then sorts inside each group; seeders break ties, then the addon's order. */
    public static List<StreamItem> sort(List<StreamItem> list, String sortId) {
        Map<String, List<StreamItem>> groups = new LinkedHashMap<>();
        for (StreamItem s : list) {
            String key = s.addonName == null ? "" : s.addonName;
            List<StreamItem> g = groups.get(key);
            if (g == null) groups.put(key, g = new ArrayList<>());
            g.add(s);
        }
        List<StreamItem> out = new ArrayList<>(list.size());
        for (List<StreamItem> g : groups.values()) {
            if (sortId != null) {
                Map<StreamItem, Facts> f = new IdentityHashMap<>();
                for (StreamItem s : g) f.put(s, facts(text(s)));
                Comparator<StreamItem> c = (a, b) -> {
                    int d = compare(sortId, f.get(a), f.get(b));
                    return d != 0 || sortId.equals("seeders") ? d : compare("seeders", f.get(a), f.get(b));
                };
                Collections.sort(g, c);                   // stable: full ties keep the addon's order
            }
            out.addAll(g);
        }
        return out;
    }

    // ---- Filters --------------------------------------------------------------------------

    public static final class Chip {
        public final String id, label, group;
        Chip(String id, String label, String group) { this.id = id; this.label = label; this.group = group; }
    }

    private static final String[][] FILTERS = {      // id, label, group, pattern
        {"4k", "4K", "res", "(?i)2160p|\\b4k\\b|\\buhd\\b"},
        {"1080p", "1080p", "res", "(?i)1080p"},
        {"720p", "720p", "res", "(?i)720p"},
        {"hdr", "HDR", "hdr", "(?i)\\bhdr(?:10\\+?)?\\b"},
        {"dv", "Dolby Vision", "dv", "(?i)\\bdv\\b|dolby ?vision|\\bdovi\\b"},
        {"hevc", "HEVC", "hevc", "(?i)\\bx265\\b|\\bhevc\\b|\\bh\\.?265\\b"},
    };
    private static final Pattern[] FILTER_RE = new Pattern[FILTERS.length];
    static { for (int i = 0; i < FILTERS.length; i++) FILTER_RE[i] = Pattern.compile(FILTERS[i][3]); }

    private static int filterAt(String id) {
        for (int i = 0; i < FILTERS.length; i++) if (FILTERS[i][0].equals(id)) return i;
        return -1;
    }

    /** Only chips that match something here (plus any that are on), then the languages present, most used first (16 at most). */
    public static List<Chip> chips(List<StreamItem> list, Set<String> on) {
        List<String> texts = new ArrayList<>();
        for (StreamItem s : list) texts.add(text(s));
        List<Chip> out = new ArrayList<>();
        for (int i = 0; i < FILTERS.length; i++) {
            boolean any = on.contains(FILTERS[i][0]);
            for (int t = 0; !any && t < texts.size(); t++) any = FILTER_RE[i].matcher(texts.get(t)).find();
            if (any) out.add(new Chip(FILTERS[i][0], FILTERS[i][1], FILTERS[i][2].equals("res") ? "Quality" : "Video"));
        }
        Map<String, Integer> flags = new LinkedHashMap<>();
        for (String t : texts) for (Matcher m = FLAG.matcher(t); m.find(); ) flags.merge(m.group(), 1, Integer::sum);
        for (String id : on) if (id.startsWith("lang:")) flags.putIfAbsent(id.substring(5), 0);
        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(flags.entrySet());
        Collections.sort(sorted, (a, b) -> b.getValue() - a.getValue());
        for (int i = 0; i < sorted.size() && i < 16; i++) {
            String flag = sorted.get(i).getKey();
            out.add(new Chip("lang:" + flag, languageLabel(flag), "Languages"));
        }
        return out;
    }

    public static boolean matches(String text, Set<String> on, String search) {
        Map<String, Boolean> groups = new LinkedHashMap<>();
        for (String id : on) {
            int f = filterAt(id);
            String g = f >= 0 ? FILTERS[f][2] : "lang";
            boolean hit = f >= 0 ? FILTER_RE[f].matcher(text).find() : id.startsWith("lang:") && text.contains(id.substring(5));
            groups.put(g, groups.getOrDefault(g, false) || hit);
        }
        for (boolean ok : groups.values()) if (!ok) return false;
        String lower = text.toLowerCase(Locale.ROOT);
        for (String w : (search == null ? "" : search).toLowerCase(Locale.ROOT).trim().split("\\s+")) {
            if (!w.isEmpty() && !lower.contains(w)) return false;
        }
        return true;
    }

    public static List<StreamItem> filter(List<StreamItem> list, Set<String> on, String search) {
        List<StreamItem> out = new ArrayList<>();
        for (StreamItem s : list) if (matches(text(s), on, search)) out.add(s);
        return out;
    }

    /** Quick pill filter above the sources list: "all", "4k", "1080p", or "direct". */
    public static List<StreamItem> quickFilter(List<StreamItem> list, String mode) {
        if (list == null) return new ArrayList<>();
        if (mode == null || mode.isEmpty() || "all".equals(mode)) return new ArrayList<>(list);
        List<StreamItem> out = new ArrayList<>();
        for (StreamItem s : list) {
            if ("direct".equals(mode)) {
                if (isDirect(s)) out.add(s);
            } else if ("4k".equals(mode)) {
                if (facts(text(s)).quality == 4) out.add(s);
            } else if ("1080p".equals(mode)) {
                if (facts(text(s)).quality == 3) out.add(s);
            } else {
                out.add(s);
            }
        }
        return out;
    }

    /**
     * Picks the best playable source from the user's own addons for Instant Play:
     * never picks a heavy source (>25 GB or TrueHD/DTS-HD/DTS:X) when a lighter one exists,
     * prefers matching language(s) and preferredQuality ("4k", "1080p", "720p", "480p", or "" for best),
     * then direct streams / most seeders, keeping addon order on ties.
     */
    public static StreamItem pickBest(List<StreamItem> list, String preferredQuality, List<String> preferredLanguages) {
        if (list == null || list.isEmpty()) return null;
        List<StreamItem> playable = new ArrayList<>();
        List<StreamItem> light = new ArrayList<>();
        for (StreamItem s : list) {
            if (s == null || !s.playable()) continue;
            playable.add(s);
            if (!isHeavy(s)) light.add(s);
        }
        List<StreamItem> pool = light.isEmpty() ? playable : light;
        if (pool.isEmpty()) return null;

        int wantQ = parseQualityPref(preferredQuality);
        List<String> langs = new ArrayList<>();
        if (preferredLanguages != null) {
            for (String l : preferredLanguages) {
                if (l != null && !l.trim().isEmpty()) langs.add(l.trim().toLowerCase(Locale.ROOT));
            }
        }

        StreamItem best = null;
        int bestLang = -1, bestQScore = Integer.MIN_VALUE, bestRel = Integer.MIN_VALUE;
        for (StreamItem s : pool) {
            String t = text(s);
            Facts f = facts(t);
            int lang = matchesLanguage(t, langs) ? 1 : 0;
            int qScore = qualityScore(f.quality, wantQ);
            int rel = isDirect(s) && f.seeders < 0 ? 1000 : f.seeders;
            if (best == null
                || lang > bestLang
                || (lang == bestLang && qScore > bestQScore)
                || (lang == bestLang && qScore == bestQScore && rel > bestRel)) {
                best = s;
                bestLang = lang;
                bestQScore = qScore;
                bestRel = rel;
            }
        }
        return best;
    }

    private static int parseQualityPref(String pref) {
        if (pref == null) return 0;
        String p = pref.trim().toLowerCase(Locale.ROOT);
        if (p.equals("4k") || p.equals("2160p") || p.equals("uhd")) return 4;
        if (p.equals("1080p") || p.equals("fhd")) return 3;
        if (p.equals("720p") || p.equals("hd")) return 2;
        if (p.equals("480p") || p.equals("sd")) return 1;
        return 0;
    }

    private static int qualityScore(int actual, int want) {
        if (want <= 0) return actual;                        // no preference: higher quality wins
        if (actual == want) return 100;                      // exact match
        if (actual > 0 && actual < want) return 50 + actual; // prefer closest lower quality over oversized
        if (actual > want) return 20 - (actual - want);      // then closest higher quality
        return 0;                                            // unknown quality last
    }

    private static boolean matchesLanguage(String text, List<String> langs) {
        if (langs.isEmpty()) return false;
        String lower = text.toLowerCase(Locale.ROOT);
        for (String want : langs) {
            if (lower.contains(want)) return true;
        }
        for (Matcher m = FLAG.matcher(text); m.find(); ) {
            String name = languageName(m.group());
            if (name != null) {
                String nl = name.toLowerCase(Locale.ROOT);
                for (String want : langs) {
                    if (nl.startsWith(want) || nl.contains(want)) return true;
                }
            }
        }
        return false;
    }
}
