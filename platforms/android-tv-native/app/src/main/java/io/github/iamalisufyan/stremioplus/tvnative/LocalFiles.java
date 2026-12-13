package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.content.Intent;
import android.os.SystemClock;

import io.github.iamalisufyan.stremioplus.tvnative.data.Addon;
import io.github.iamalisufyan.stremioplus.tvnative.data.Download;
import io.github.iamalisufyan.stremioplus.tvnative.data.HomeRows;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.LocalVideo;
import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.StreamItem;

import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * Videos in the download folder and the folders the person added, for the Library's Local files row. Each is
 * looked up by its file name in the addons' search; one without a match still plays, but nothing about it is
 * saved to the account.
 */
final class LocalFiles {
    private LocalFiles() { }

    /** Titles that aren't in any catalog: their id starts with this. */
    static final String NO_TITLE = "local:";
    private static final int MAX = 500, DEPTH = 4;

    static final class Item {
        final File file;
        final LocalVideo info;
        /** What the row shows: the matched title, or the file's own name. */
        MetaItem meta;
        Item(File file) {
            this.file = file;
            info = LocalVideo.parse(file.getName(), file.getParent());
            meta = named(MATCHES.get(key()));
        }
        String key() { return (info.label() != null ? "series" : "movie") + "|" + info.title + "|" + info.year; }
        private MetaItem named(MetaItem m) {
            String name = m != null ? m.name : info.title.isEmpty() ? file.getName().replaceFirst("\\.[^.]+$", "") : info.title;
            if (info.label() != null) name += " · " + info.label();
            return new MetaItem(m != null ? m.id : NO_TITLE + file.getPath(), info.label() != null ? "series" : "movie", name,
                m == null ? null : m.poster, m == null ? null : m.background, null,
                Folders.label(file.getParent()) + " · " + Download.bytes(file.length()), m == null ? info.year : m.releaseInfo,
                m == null ? null : m.imdbRating, null);
        }
    }

    private static final Map<String, MetaItem> MATCHES = new ConcurrentHashMap<>();       // kept on the TV
    private static final Map<String, Long> TRIED = new ConcurrentHashMap<>();             // not found or offline: asked again later
    private static final long AGAIN = 60 * 60 * 1000L;
    private static boolean read;
    /** From the last scan, so the Library shows them at once. */
    static volatile List<Item> last = new ArrayList<>();

    /** Scans, then looks up names while wanted says so; onNew runs on the main thread when the list changed. */
    static void scan(BooleanSupplier wanted, Runnable onNew) {
        App.slow().execute(() -> { synchronized (LocalFiles.class) {
            readMatches();
            Set<String> skip = new HashSet<>();                       // the Downloaded row has these, or they're unfinished
            for (Download d : Downloads.get().list()) if (d.file != null) skip.add(d.file);
            List<File> files = new ArrayList<>();
            Set<String> roots = new java.util.LinkedHashSet<>();
            roots.add(Downloads.get().folder().getPath());
            if (Folders.hasAccess()) roots.addAll(Folders.library());
            for (String r : roots) find(new File(r), 0, skip, files);
            files.sort((x, y) -> x.getName().compareToIgnoreCase(y.getName()));
            if (publish(files)) App.main(onNew);
            boolean found = false;
            for (Item i : last) {
                if (!wanted.getAsBoolean()) break;                    // a video plays, or another page is open
                String key = i.key();
                Long tried = TRIED.get(key);
                if (MATCHES.containsKey(key) || i.info.title.isEmpty() || (tried != null && SystemClock.elapsedRealtime() - tried < AGAIN)) continue;
                MetaItem m = match(i);
                if (m == null) TRIED.put(key, SystemClock.elapsedRealtime());
                else { MATCHES.put(key, m); found = true; }
            }
            if (found) saveMatches();
            if (found && publish(files)) App.main(onNew);
        } });
    }

    private static File matchesFile() { return new File(App.get().getFilesDir(), "local-titles.json"); }

    private static void readMatches() {
        if (read) return;
        read = true;
        try {
            JSONObject all = new JSONObject(new String(Files.readAllBytes(matchesFile().toPath()), StandardCharsets.UTF_8));
            for (Iterator<String> it = all.keys(); it.hasNext(); ) { String k = it.next(); MATCHES.put(k, MetaItem.parse(all.getJSONObject(k))); }
        } catch (Exception ignored) { }
    }

    private static void saveMatches() {
        try {
            JSONObject all = new JSONObject();
            for (Map.Entry<String, MetaItem> e : MATCHES.entrySet()) {
                MetaItem m = e.getValue();
                all.put(e.getKey(), new JSONObject().put("id", m.id).put("type", m.type).put("name", m.name).put("poster", m.poster)
                    .put("background", m.background).put("releaseInfo", m.releaseInfo).put("imdbRating", m.imdbRating));
            }
            Files.write(matchesFile().toPath(), all.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }

    private static boolean publish(List<File> files) {
        List<Item> now = new ArrayList<>(), was = last;
        for (File f : files) now.add(new Item(f));
        boolean same = now.size() == was.size();
        for (int i = 0; same && i < now.size(); i++) same = now.get(i).file.equals(was.get(i).file) && now.get(i).meta.id.equals(was.get(i).meta.id);
        last = now;
        return !same;
    }

    private static void find(File folder, int depth, Set<String> skip, List<File> out) {
        File[] list = folder.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (out.size() >= MAX) return;
            if (f.getName().startsWith(".")) continue;
            if (f.isDirectory()) { if (depth < DEPTH) find(f, depth + 1, skip, out); }
            else if (LocalVideo.isVideo(f.getName()) && f.length() > 0 && !skip.contains(f.getPath()) && !out.contains(f)) out.add(f);
        }
    }

    /** Only a title with the same name counts (searches are loose); the year picks between remakes. null: none found. */
    private static MetaItem match(Item i) {
        List<Addon> addons = Store.addons;
        if (addons.isEmpty()) return null;
        List<HomeRows.Row> rows;
        try { rows = HomeRows.search(Store.api(), addons, i.info.title); } catch (Exception e) { return null; }
        if (rows == null) return null;                // no addon could be reached
        String type = i.info.label() != null ? "series" : "movie";
        MetaItem first = null;
        for (HomeRows.Row r : rows) for (MetaItem m : r.items) {
            if (!type.equals(m.type) || !plain(m.name).equals(plain(i.info.title))) continue;
            if (i.info.year == null || (m.releaseInfo != null && m.releaseInfo.startsWith(i.info.year))) return m;
            if (first == null) first = m;
        }
        return first;
    }

    private static String plain(String s) {
        return java.text.Normalizer.normalize(s == null ? "" : s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "")
            .toLowerCase(java.util.Locale.ROOT).replace("&", "and").replaceAll("[^\\p{L}\\p{N}]+", "");
    }

    static void play(Activity a, Item i) {
        boolean known = !i.meta.id.startsWith(NO_TITLE);
        MetaItem full = known ? MetaCache.cached(i.meta.type, i.meta.id) : null;
        String name = i.info.label() == null || !known ? i.meta.name : i.meta.name.replace(" · " + i.info.label(), "");
        MetaItem meta = full != null ? full : new MetaItem(i.meta.id, i.meta.type, name, i.meta.poster, i.meta.background, null, null, i.meta.releaseInfo, i.meta.imdbRating, null);
        String videoId = known && i.info.label() != null ? i.meta.id + ":" + i.info.season + ":" + i.info.episode : i.meta.id;
        LibraryItem item = known ? Store.libraryItem(i.meta.id) : null;
        long resumeMs = item != null && item.timeOffset > 0 && videoId.equals(item.videoId) ? (long) item.timeOffset : 0;
        Playback.current = new Playback(meta, videoId, StreamItem.file(i.file.toURI().toString(), i.meta.name), resumeMs);
        a.startActivity(new Intent(a, PlayerActivity.class));
    }
}
