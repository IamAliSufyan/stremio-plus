package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Guesses title, year and episode numbers from a video file's name, with a folder-name fallback
 * for generic names like "S01E02.mkv" (ported from web/features.js).
 */
public final class LocalVideo {
    public final String title;
    public final String year;
    public final int season, episode;

    private static final Set<String> EXTS = new HashSet<>(Arrays.asList("mkv", "mp4", "m4v", "webm", "avi", "mov", "ts"));
    private static final Pattern EP1 = Pattern.compile("(?i)\\bS(\\d{1,2}) ?E(\\d{1,3})\\b");
    private static final Pattern EP2 = Pattern.compile("\\b(\\d{1,2})x(\\d{2})\\b");
    private static final Pattern YEAR = Pattern.compile("[\\[( ](18[89]\\d|19\\d\\d|20[0-4]\\d)\\b");
    private static final Pattern TAG = Pattern.compile(
        "(?i)\\b(2160p|1080p|720p|480p|4k|uhd|web ?dl|webrip|bluray|brrip|hdrip|dvdrip|hdtv|x264|x265|h264|h265|hevc|remux|proper|repack)\\b");

    private LocalVideo(String title, String year, int season, int episode) {
        this.title = title; this.year = year; this.season = season; this.episode = episode;
    }

    public static boolean isVideo(String fileName) {
        if (fileName == null || fileName.isEmpty()) return false;
        String name = lastSegment(fileName);
        if (name.isEmpty() || name.startsWith(".")) return false;
        int dot = name.lastIndexOf('.');
        return dot > 0 && dot < name.length() - 1 && EXTS.contains(name.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    public static LocalVideo parse(String fileName, String folderName) {
        LocalVideo g = parseOne(fileName == null ? "" : lastSegment(fileName), true);
        // A generic file name ("S01E02.mkv"): the folder it sits in often has the title.
        if (g.title.length() < 2 && folderName != null && !folderName.isEmpty()) {
            String dir = lastSegment(folderName.replaceAll("[/\\\\]+$", ""));
            if (!dir.isEmpty()) {
                LocalVideo f = parseOne(dir, false);
                return new LocalVideo(f.title, g.year != null ? g.year : f.year, g.season, g.episode);
            }
        }
        return g;
    }

    private static LocalVideo parseOne(String raw, boolean stripExt) {
        String s = (stripExt ? raw.replaceFirst("\\.[^.]+$", "") : raw).replaceAll("[._]+", " ");
        Matcher ep = EP1.matcher(s);
        if (!ep.find()) { ep = EP2.matcher(s); if (!ep.find()) ep = null; }
        int cut = ep != null ? ep.start() : s.length();

        // Keep the last year in the name ("Blade Runner 2049 (2017)" is from 2017).
        String year = null;
        int yearAt = -1;
        for (Matcher y = YEAR.matcher(s); y.find(); ) { year = y.group(1); yearAt = y.start(); }
        if (year != null && yearAt > 0) cut = Math.min(cut, yearAt);

        Matcher tag = TAG.matcher(s);
        if (tag.find()) cut = Math.min(cut, tag.start());

        String title = s.substring(0, cut).replaceAll("[\\[\\]()\\-\\s]+$", "").trim();
        return new LocalVideo(title, year, ep != null ? Integer.parseInt(ep.group(1)) : -1, ep != null ? Integer.parseInt(ep.group(2)) : -1);
    }

    private static String lastSegment(String path) {
        int slash = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    /** "S01E02" or null when not an episode. */
    public String label() {
        return season >= 0 && episode >= 0 ? String.format(Locale.ROOT, "S%02dE%02d", season, episode) : null;
    }
}
