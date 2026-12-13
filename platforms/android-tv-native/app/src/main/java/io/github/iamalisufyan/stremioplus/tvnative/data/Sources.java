package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Sources for a video from the user's stream addons, and which episode Play should start. */
public final class Sources {
    private Sources() {}
    static final int STREAM_TIMEOUT = 15000;

    /** Called with the sources found so far each time an addon adds some, and once more (done) at the end. */
    public interface Listener { void update(List<StreamItem> sofar, boolean done); }

    /** All addons are asked at once; the list keeps addon order and each addon's own order. */
    public static List<StreamItem> load(Api api, List<Addon> addons, String type, String videoId) {
        List<List<StreamItem>> last = new ArrayList<>();
        load(api, addons, type, videoId, (sofar, done) -> { if (done) last.add(sofar); });
        return last.isEmpty() ? new ArrayList<>() : last.get(0);
    }

    /** Like load, but reports as each addon answers, so a slow addon doesn't hold back the others. */
    public static void load(Api api, List<Addon> addons, String type, String videoId, Listener listener) {
        List<Addon> asked = new ArrayList<>();
        for (Addon a : addons) if (a.servesStreams(type, videoId)) asked.add(a);
        if (asked.isEmpty()) { listener.update(new ArrayList<>(), true); return; }
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(4, asked.size()));
        try {
            CompletionService<Map.Entry<Integer, List<StreamItem>>> done = new ExecutorCompletionService<>(pool);
            List<List<StreamItem>> answers = new ArrayList<>();
            for (int i = 0; i < asked.size(); i++) {
                answers.add(null);
                final int n = i;
                done.submit(() -> {
                    List<StreamItem> ok = new ArrayList<>();
                    for (StreamItem s : api.streams(asked.get(n), type, videoId, STREAM_TIMEOUT)) if (s.playable()) ok.add(s);
                    return new AbstractMap.SimpleEntry<>(n, ok);
                });
            }
            long end = System.currentTimeMillis() + STREAM_TIMEOUT + 2000;
            for (int i = 0; i < asked.size(); i++) {
                Future<Map.Entry<Integer, List<StreamItem>>> f = done.poll(Math.max(0, end - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
                if (f == null) break;                                  // the rest took too long
                Map.Entry<Integer, List<StreamItem>> answer;
                try { answer = f.get(); } catch (ExecutionException e) { continue; }   // that addon failed
                if (answer.getValue().isEmpty()) continue;
                answers.set(answer.getKey(), answer.getValue());
                listener.update(merge(answers), false);
            }
            listener.update(merge(answers), true);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();                        // the page was closed
        } finally {
            pool.shutdownNow();
        }
    }

    private static List<StreamItem> merge(List<List<StreamItem>> answers) {
        List<StreamItem> out = new ArrayList<>();
        for (List<StreamItem> l : answers) if (l != null) out.addAll(l);
        return out;
    }

    /** A series' episodes in watching order: season 1 first, specials (season 0) last. */
    public static List<Video> episodes(MetaItem meta) {
        List<Video> list = new ArrayList<>(meta.videos);
        list.sort((a, b) -> {
            int sa = a.season == 0 ? Integer.MAX_VALUE : a.season, sb = b.season == 0 ? Integer.MAX_VALUE : b.season;
            return sa != sb ? Integer.compare(sa, sb) : Integer.compare(a.episode, b.episode);
        });
        return list;
    }

    /** Unique season numbers in watching order: season 1 first, specials (0) last. */
    public static List<Integer> seasons(MetaItem meta) {
        List<Integer> out = new ArrayList<>();
        if (meta == null) return out;
        for (Video v : episodes(meta)) if (!out.contains(v.season)) out.add(v.season);
        return out;
    }

    /** The season Episodes opens on: nextEpisode's season, else the first season, else 1. */
    public static int initialSeason(MetaItem meta, LibraryItem item) {
        Video next = nextEpisode(meta, item);
        if (next != null) return next.season;
        List<Integer> s = seasons(meta);
        return s.isEmpty() ? 1 : s.get(0);
    }

    /** Index of the first episode in seasonEpisodes not in watchedIds, or -1 if all watched or empty. */
    public static int firstUnwatched(List<Video> seasonEpisodes, java.util.Set<String> watchedIds) {
        if (seasonEpisodes == null || seasonEpisodes.isEmpty()) return -1;
        for (int i = 0; i < seasonEpisodes.size(); i++) {
            Video v = seasonEpisodes.get(i);
            if (v != null && (watchedIds == null || !watchedIds.contains(v.id))) return i;
        }
        return -1;
    }

    private static final String[] MONTHS = {
        "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    };

    /** Locale-independent human date ("2011-12-11T00:00:00.000Z" -> "Dec 11, 2011"); null when empty. */
    public static String formatDate(String iso) {
        if (iso == null) return null;
        String s = iso.trim();
        if (s.length() < 10) return s.isEmpty() ? null : s;
        if (s.charAt(4) == '-' && s.charAt(7) == '-') {
            try {
                int y = Integer.parseInt(s.substring(0, 4));
                int m = Integer.parseInt(s.substring(5, 7));
                int d = Integer.parseInt(s.substring(8, 10));
                if (m >= 1 && m <= 12 && d >= 1 && d <= 31) return MONTHS[m - 1] + " " + d + ", " + y;
            } catch (NumberFormatException ignored) { }
        }
        return s.substring(0, 10);
    }

    /** The episode Play starts: the one in progress, else the one after the last watched, else the first. */
    public static Video nextEpisode(MetaItem meta, LibraryItem item) {
        List<Video> list = episodes(meta);
        if (list.isEmpty()) return null;
        if (item != null && item.videoId != null) {
            for (int i = 0; i < list.size(); i++) {
                if (!list.get(i).id.equals(item.videoId)) continue;
                if (item.timeOffset > 0 || i == list.size() - 1) return list.get(i);
                Video next = list.get(i + 1);
                // Finished the last regular episode: stay on it rather than jump into the specials.
                return next.season == 0 && list.get(i).season != 0 ? list.get(i) : next;
            }
        }
        return list.get(0);
    }

    /** The episode after this one, for Next episode; null after the last regular one (specials aren't next). */
    public static Video after(MetaItem meta, String videoId) {
        List<Video> list = episodes(meta);
        for (int i = 0; i < list.size() - 1; i++) {
            if (!list.get(i).id.equals(videoId)) continue;
            Video next = list.get(i + 1);
            return list.get(i).season == 0 || next.season == 0 ? null : next;
        }
        return null;
    }

    /** The next episode's source most like this one: same release (bingeGroup), then same addon and name, then same addon, then the first. */
    public static StreamItem sameKind(StreamItem was, List<StreamItem> list) {
        if (list.isEmpty()) return null;
        if (was.bingeGroup != null) for (StreamItem s : list) if (was.bingeGroup.equals(s.bingeGroup)) return s;
        for (StreamItem s : list) if (eq(was.addonName, s.addonName) && eq(was.name, s.name)) return s;
        for (StreamItem s : list) if (eq(was.addonName, s.addonName)) return s;
        return list.get(0);
    }

    private static boolean eq(String a, String b) { return a == null ? b == null : a.equals(b); }
}
