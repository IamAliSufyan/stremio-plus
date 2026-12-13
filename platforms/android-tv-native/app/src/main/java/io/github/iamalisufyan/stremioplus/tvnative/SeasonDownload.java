package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;

import io.github.iamalisufyan.stremioplus.tvnative.data.Download;
import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.SeasonPlan;
import io.github.iamalisufyan.stremioplus.tvnative.data.Server;
import io.github.iamalisufyan.stremioplus.tvnative.data.Sources;
import io.github.iamalisufyan.stremioplus.tvnative.data.StreamItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Video;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Choice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Downloads every released episode of a season: finds a source for each one (the person's own sort and filters),
 * shows how many and how big, and puts them in Downloads once confirmed.
 */
final class SeasonDownload {
    /** Episodes looked up at once. Each asks every addon, so more would flood a weak TV. */
    private static final int AT_ONCE = 3;

    interface Added { void added(int count); }

    private SeasonDownload() { }

    static String name(int season) { return season == 0 ? "Specials" : "Season " + season; }

    /** True when every released episode is already in Downloads. */
    static boolean allHad(MetaItem meta, int season) {
        List<Video> out = SeasonPlan.released(meta, season, System.currentTimeMillis());
        for (Video v : out) if (Downloads.get().of(v.id) == null) return false;
        return !out.isEmpty();
    }

    static void start(Activity a, MetaItem meta, int season, String sort, Set<String> filters, Added added) {
        List<Video> episodes = SeasonPlan.released(meta, season, System.currentTimeMillis());
        String title = "Download " + name(season);
        if (episodes.isEmpty()) { Choice.notice(a, title, "This season has no episodes out yet."); return; }
        List<Video> wanted = new ArrayList<>();
        for (Video v : episodes) if (Downloads.get().of(v.id) == null) wanted.add(v);

        // Episodes already in Downloads aren't looked up; their place stays empty.
        List<List<StreamItem>> found = new ArrayList<>(java.util.Collections.nCopies(episodes.size(), null));
        ExecutorService pool = Executors.newFixedThreadPool(AT_ONCE);
        Choice.Progress progress = Choice.progress(a, title, "Finding sources: 0 of " + wanted.size() + " episodes…", pool::shutdownNow);
        AtomicInteger done = new AtomicInteger();
        for (Video v : wanted) {
            int at = episodes.indexOf(v);
            pool.execute(() -> {
                List<StreamItem> list = null;
                try { list = Sources.load(Store.api(), Store.addons, meta.type, v.id); } catch (Exception ignored) { }
                synchronized (found) { found.set(at, list); }
                int n = done.incrementAndGet();
                App.main(() -> {
                    if (a.isFinishing() || a.isDestroyed() || !progress.open()) { pool.shutdownNow(); return; }
                    progress.line("Finding sources: " + n + " of " + wanted.size() + " episodes…");
                    if (n < wanted.size()) return;
                    pool.shutdown();
                    progress.close();
                    SeasonPlan plan;
                    synchronized (found) { plan = SeasonPlan.make(episodes, found, sort, filters, id -> Downloads.get().of(id) != null); }
                    confirm(a, meta, season, plan, !filters.isEmpty(), added);
                });
            });
        }
    }

    private static void confirm(Activity a, MetaItem meta, int season, SeasonPlan plan, boolean filtered, Added added) {
        String title = "Download " + name(season);
        if (plan.picks.isEmpty()) {
            Choice.notice(a, title, filtered ? "No source matches your filters for these episodes. Change the filters on an episode's sources and try again."
                : "None of your addons give sources for these episodes.");
            return;
        }
        int n = plan.picks.size();
        double gb = plan.totalGb();
        int unknown = plan.unknownSizes();
        long room = Downloads.get().room();
        List<String> lines = new ArrayList<>();
        String size = gb <= 0 ? "Size unknown" : "About " + Download.bytes((long) (gb * 1024 * 1024 * 1024))
            + (unknown > 0 ? " (" + unknown + " of unknown size)" : "");
        lines.add(n + (n == 1 ? " episode" : " episodes") + " · " + size + " · " + Download.bytes(room) + " free");
        if (gb * 1024 * 1024 * 1024 > room) lines.add("They won't all fit. The ones that don't fit will stop with a message.");
        if (!plan.have.isEmpty()) lines.add("Already in Downloads: " + numbers(plan.have));
        if (!plan.missing.isEmpty()) lines.add((filtered ? "No source matching your filters: " : "No source: ") + numbers(plan.missing));
        Choice.confirm(a, title + "?", String.join("\n", lines), "Cancel", "Download", R.drawable.ic_download, () -> {
            Runnable add = () -> {
                // First episode first: the queue runs oldest first.
                int count = 0;
                for (SeasonPlan.Pick p : plan.picks) {
                    if (Downloads.get().of(p.video.id) != null) continue;
                    Downloads.get().add(meta, p.video.id, Download.episodeLabel(p.video.season, p.video.episode), p.source);
                    count++;
                }
                added.added(count);
            };
            boolean torrents = false;
            for (SeasonPlan.Pick p : plan.picks) if (p.source.infoHash != null) torrents = true;
            if (!torrents) { add.run(); return; }
            Server.ensureRunning(a, add, () -> {
                if (!a.isFinishing() && !a.isDestroyed())
                    Choice.notice(a, title, "Stremio's streaming server isn't running, so torrents can't be downloaded now.");
            });
        });
    }

    /** "E4, E7–E9" */
    static String numbers(List<Video> list) {
        StringBuilder b = new StringBuilder();
        int[] e = new int[list.size()];
        for (int i = 0; i < e.length; i++) e[i] = list.get(i).episode;
        Arrays.sort(e);
        for (int i = 0; i < e.length; i++) {
            int j = i;
            while (j + 1 < e.length && e[j + 1] == e[j] + 1) j++;
            if (b.length() > 0) b.append(", ");
            b.append('E').append(e[i]);
            if (j > i) b.append(j == i + 1 ? ", E" : "–E").append(e[j]);
            i = j;
        }
        return b.toString();
    }
}
