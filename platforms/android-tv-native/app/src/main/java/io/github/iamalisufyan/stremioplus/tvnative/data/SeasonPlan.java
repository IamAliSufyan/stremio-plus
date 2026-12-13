package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Picks one source per released episode of a season, the same rules as the mod (web/downloads.js),
 * except sources are ranked across all addons rather than inside each addon's group.
 */
public final class SeasonPlan {
    public static final class Pick {
        public final Video video;
        public final StreamItem source;
        public Pick(Video video, StreamItem source) { this.video = video; this.source = source; }
    }

    public final List<Pick> picks;
    public final List<Video> have;
    public final List<Video> missing;

    private SeasonPlan(List<Pick> picks, List<Video> have, List<Video> missing) {
        this.picks = picks; this.have = have; this.missing = missing;
    }

    /** The season's episodes already released at nowMs, in order; Video.released is an ISO date string or null (null = include). */
    public static List<Video> released(MetaItem meta, int season, long nowMs) {
        List<Video> out = new ArrayList<>();
        if (meta == null) return out;
        for (Video v : meta.videos) {
            if (v == null || v.season != season) continue;
            long ms = releasedAt(v.released);
            if (ms != Long.MIN_VALUE && ms > nowMs) continue;
            out.add(v);
        }
        Collections.sort(out, (a, b) -> Integer.compare(a.episode, b.episode));
        return out;
    }

    private static long releasedAt(String s) {
        if (s == null) return Long.MIN_VALUE;
        String t = s.trim();
        if (t.isEmpty()) return Long.MIN_VALUE;
        try { return Instant.parse(t).toEpochMilli(); } catch (Exception ignored) { }
        try { return OffsetDateTime.parse(t).toInstant().toEpochMilli(); } catch (Exception ignored) { }
        try { return LocalDate.parse(t).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(); } catch (Exception ignored) { }
        return Long.MIN_VALUE;
    }

    private static int compare(String id, SourceTools.Facts x, SourceTools.Facts y) {
        switch (id) {
            case "quality": return Integer.compare(y.quality, x.quality);
            case "size-desc": return Double.compare(y.size, x.size);
            case "size-asc": return Double.compare(x.size < 0 ? 1e9 : x.size, y.size < 0 ? 1e9 : y.size);
            default: return Integer.compare(y.seeders, x.seeders);    // seeders (and any unknown id)
        }
    }

    /** found.get(i) = sources of episodes.get(i) (may be null or empty); sortId null = most seeders; have tells if a video id is already in Downloads. */
    public static SeasonPlan make(List<Video> episodes, List<List<StreamItem>> found, String sortId,
                                  Set<String> filters, Predicate<String> have) {
        List<Pick> picks = new ArrayList<>();
        List<Video> haveList = new ArrayList<>();
        List<Video> missing = new ArrayList<>();
        if (episodes == null) return new SeasonPlan(picks, haveList, missing);

        String sort = sortId == null || sortId.isEmpty() ? "seeders" : sortId;
        Set<String> on = filters == null ? Collections.emptySet() : filters;
        String preferGroup = null;

        for (int i = 0; i < episodes.size(); i++) {
            Video v = episodes.get(i);
            if (v == null) continue;
            if (have != null && have.test(v.id)) { haveList.add(v); continue; }

            List<StreamItem> raw = found != null && i < found.size() ? found.get(i) : null;
            List<StreamItem> cand = new ArrayList<>();
            Map<StreamItem, SourceTools.Facts> facts = new IdentityHashMap<>();
            if (raw != null) {
                for (StreamItem s : raw) {
                    if (s == null || !s.playable()) continue;
                    String text = SourceTools.text(s);
                    if (!SourceTools.matches(text, on, "")) continue;
                    cand.add(s);
                    facts.put(s, SourceTools.facts(text));
                }
            }
            Collections.sort(cand, (a, b) -> {
                int d = compare(sort, facts.get(a), facts.get(b));
                return d != 0 || "seeders".equals(sort) ? d : compare("seeders", facts.get(a), facts.get(b));
            });
            if (cand.isEmpty()) { missing.add(v); continue; }

            // Stay with the first pick's release group across episodes when available.
            StreamItem pick = null;
            if (preferGroup != null) {
                for (StreamItem s : cand) if (preferGroup.equals(s.bingeGroup)) { pick = s; break; }
            }
            if (pick == null) pick = cand.get(0);
            if (preferGroup == null && pick.bingeGroup != null && !pick.bingeGroup.isEmpty()) preferGroup = pick.bingeGroup;
            picks.add(new Pick(v, pick));
        }
        return new SeasonPlan(picks, haveList, missing);
    }

    /** Sum of known sizes in GB, 0 when none known. */
    public double totalGb() {
        double sum = 0;
        for (Pick p : picks) {
            double size = SourceTools.facts(SourceTools.text(p.source)).size;
            if (size >= 0) sum += size;
        }
        return sum;
    }

    public int unknownSizes() {
        int n = 0;
        for (Pick p : picks) if (SourceTools.facts(SourceTools.text(p.source)).size < 0) n++;
        return n;
    }
}
