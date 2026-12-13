package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Pure helpers for Downloads: smoothed-speed ETA, series grouping, and header totals. */
public final class DownloadTools {
    private DownloadTools() {}

    /** Exponentially smoothed bytes/sec so ETA doesn't jump wildly; 0 when stalled or stopped. */
    public static long smoothSpeed(long prevSmoothed, long sample) {
        if (sample <= 0) return 0;
        if (prevSmoothed <= 0) return sample;
        return (prevSmoothed * 7 + sample * 3) / 10;
    }

    /** Whole seconds remaining, or -1 when unknown / speed is 0 / already complete. */
    public static long etaSeconds(long remainingBytes, long smoothedSpeed) {
        if (remainingBytes <= 0 || smoothedSpeed <= 0) return -1;
        return remainingBytes / smoothedSpeed;
    }

    /** "~45s left", "~6 min left", "~1h 12m left", or "" when speed is 0 or remaining <= 0. */
    public static String etaText(long remainingBytes, long smoothedSpeed) {
        long sec = etaSeconds(remainingBytes, smoothedSpeed);
        if (sec < 0) return "";
        if (sec < 60) return "~" + Math.max(1, sec) + "s left";
        long mins = (sec + 30) / 60;
        if (mins < 60) return "~" + mins + " min left";
        long hours = mins / 60;
        long remMins = mins % 60;
        return remMins == 0 ? "~" + hours + "h left" : String.format(Locale.US, "~%dh %dm left", hours, remMins);
    }

    /** Summary counts for the Downloads header and bulk action buttons. */
    public static final class Summary {
        public final int count, activeCount, resumableCount, doneCount;
        public final long usedBytes;
        public final boolean resumableNeedsServer;

        Summary(int count, long usedBytes, int activeCount, int resumableCount, int doneCount, boolean resumableNeedsServer) {
            this.count = count; this.usedBytes = usedBytes;
            this.activeCount = activeCount; this.resumableCount = resumableCount;
            this.doneCount = doneCount; this.resumableNeedsServer = resumableNeedsServer;
        }
    }

    public static Summary summarize(List<Download> list) {
        int count = 0, active = 0, resumable = 0, done = 0;
        long used = 0;
        boolean needsServer = false;
        if (list != null) {
            for (Download d : list) {
                count++;
                used += Download.DONE.equals(d.status) && d.total > 0 ? d.total : Math.max(0, d.downloaded);
                if (d.active()) active++;
                else if (Download.DONE.equals(d.status)) done++;
                else if (Download.PAUSED.equals(d.status) || Download.FAILED.equals(d.status) || Download.WAITING.equals(d.status)) {
                    resumable++;
                    if (d.createUrl != null) needsServer = true;
                }
            }
        }
        return new Summary(count, used, active, resumable, done, needsServer);
    }

    /** One visible row in DownloadsActivity: either a collapsible series header or a single download. */
    public static final class Entry {
        public final boolean isGroup;
        public final boolean isChild;
        public final String key;
        public final String seriesMetaId;
        public final String seriesName;
        public final String poster;
        public final boolean expanded;
        public final List<Download> episodes;
        public final Download download;

        private Entry(String seriesMetaId, String seriesName, String poster, boolean expanded, List<Download> episodes) {
            this.isGroup = true; this.isChild = false;
            this.key = "group:" + seriesMetaId;
            this.seriesMetaId = seriesMetaId; this.seriesName = seriesName; this.poster = poster;
            this.expanded = expanded; this.episodes = episodes; this.download = null;
        }

        private Entry(Download d, boolean isChild) {
            this.isGroup = false; this.isChild = isChild;
            this.key = "item:" + d.id;
            this.seriesMetaId = d.metaId; this.seriesName = d.name; this.poster = d.poster;
            this.expanded = false; this.episodes = null; this.download = d;
        }

        public static Entry group(String metaId, String name, String poster, boolean expanded, List<Download> episodes) {
            return new Entry(metaId, name, poster, expanded, episodes);
        }

        public static Entry item(Download d, boolean isChild) {
            return new Entry(d, isChild);
        }
    }

    private static boolean isSeriesEpisode(Download d) {
        return d != null && d.metaId != null && !d.metaId.isEmpty()
            && ("series".equals(d.type) || d.label != null);
    }

    /** Season and episode as one number, from a label like S01E02 (as text, E100 would come before E99). */
    private static long episodeOrder(Download d) {
        long order = 0, n = 0;
        for (char c : (d.label == null ? "" : d.label).toCharArray()) {
            if (c >= '0' && c <= '9') n = n * 10 + (c - '0');
            else if (n > 0) { order = order * 100000 + n; n = 0; }
        }
        return order * 100000 + n;
    }

    /**
     * Series with 2+ episodes collapse into one group row; single downloads stay flat.
     * Expanded series insert their episodes right under the group header, sorted by episode label.
     */
    public static List<Entry> buildEntries(List<Download> list, Set<String> expandedSeries) {
        List<Entry> out = new ArrayList<>();
        if (list == null || list.isEmpty()) return out;

        Map<String, List<Download>> bySeries = new LinkedHashMap<>();
        for (Download d : list) {
            if (isSeriesEpisode(d)) {
                bySeries.computeIfAbsent(d.metaId, k -> new ArrayList<>()).add(d);
            }
        }

        List<String> emittedSeries = new ArrayList<>();
        for (Download d : list) {
            if (isSeriesEpisode(d)) {
                List<Download> eps = bySeries.get(d.metaId);
                if (eps != null && eps.size() >= 2) {
                    if (emittedSeries.contains(d.metaId)) continue;
                    emittedSeries.add(d.metaId);
                    boolean open = expandedSeries != null && expandedSeries.contains(d.metaId);
                    List<Download> sorted = new ArrayList<>(eps);
                    sorted.sort(Comparator.comparingLong(DownloadTools::episodeOrder));
                    out.add(Entry.group(d.metaId, d.name, d.poster, open, sorted));
                    if (open) {
                        for (Download ep : sorted) out.add(Entry.item(ep, true));
                    }
                    continue;
                }
            }
            out.add(Entry.item(d, false));
        }
        return out;
    }

    /** Status summary line for a collapsed/expanded series group row. */
    public static String groupStatus(List<Download> episodes) {
        int total = episodes.size(), done = 0, running = 0, queued = 0, paused = 0, waiting = 0, failed = 0;
        long bytes = 0;
        Download active = null;
        for (Download d : episodes) {
            bytes += Download.DONE.equals(d.status) && d.total > 0 ? d.total : Math.max(0, d.downloaded);
            switch (d.status) {
                case Download.DONE: done++; break;
                case Download.RUNNING: running++; active = d; break;
                case Download.QUEUED: queued++; break;
                case Download.PAUSED: paused++; break;
                case Download.WAITING: waiting++; break;
                case Download.FAILED: failed++; break;
            }
        }
        String count = total + " episodes";
        if (done == total) return count + " · " + Download.bytes(bytes) + " · Downloaded";
        if (active != null) {
            String eta = active.total > 0 ? etaText(active.total - active.downloaded, active.smoothSpeed) : "";
            String speed = active.speed > 0 ? " · " + Download.bytes(active.speed) + "/s" : "";
            String left = eta.isEmpty() ? "" : " · " + eta;
            return count + " · " + done + " done · Downloading " + (active.label != null ? active.label : "") + speed + left;
        }
        if (queued > 0) return count + " · " + done + " done · " + queued + " waiting";
        if (waiting > 0) return count + " · " + done + " done · Waiting";
        if (paused > 0) return count + " · " + done + " done · Paused";
        if (failed > 0) return count + " · " + done + " done · " + failed + " stopped";
        return count + " · " + Download.bytes(bytes);
    }

    /** Combined progress 0..1 for a series group, or -1 if all done or totals unknown. */
    public static float groupProgress(List<Download> episodes) {
        long dl = 0, tot = 0;
        boolean anyIncomplete = false;
        for (Download d : episodes) {
            if (!Download.DONE.equals(d.status)) anyIncomplete = true;
            if (d.total > 0) {
                tot += d.total;
                dl += Download.DONE.equals(d.status) ? d.total : Math.min(d.downloaded, d.total);
            }
        }
        if (!anyIncomplete || tot <= 0) return -1f;
        return Math.max(0f, Math.min(1f, (float) dl / tot));
    }
}
