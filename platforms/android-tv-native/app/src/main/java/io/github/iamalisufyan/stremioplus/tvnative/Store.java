package io.github.iamalisufyan.stremioplus.tvnative;

import io.github.iamalisufyan.stremioplus.tvnative.data.Account;
import io.github.iamalisufyan.stremioplus.tvnative.data.Addon;
import io.github.iamalisufyan.stremioplus.tvnative.data.Api;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryItem;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** What the screens share while the app runs: the account's API, addons and library. */
public final class Store {
    private Store() {}
    public static volatile List<Addon> addons = new ArrayList<>();
    public static volatile List<LibraryItem> library = new ArrayList<>();
    /** Home's row titles, hidden ones included, for Edit home rows. */
    public static volatile List<String> homeTitles = new ArrayList<>();
    /** Home's loaded catalog rows in memory, reused by Search's Popular grid (zero extra network calls). */
    public static volatile List<io.github.iamalisufyan.stremioplus.tvnative.data.HomeRows.Row> homeRows = new ArrayList<>();

    /** Run on the main thread when the library arrives: the title page on screen may have opened before it. */
    public static volatile Runnable onLibrary;

    // The addon list of the last start: without the internet every page still opens (Downloads above all).
    private static File addonsFile() { return new File(App.get().getNoBackupFilesDir(), "addons.json"); }

    /** Before asking the account (not on the main thread). */
    static void readAddons() {
        if (!addons.isEmpty()) return;
        try {
            List<Addon> saved = Addon.parseCollection(new JSONObject(new String(Files.readAllBytes(addonsFile().toPath()), StandardCharsets.UTF_8)));
            if (addons.isEmpty()) addons = saved;
        } catch (Exception ignored) { }
    }

    /** The account's own list, kept for the next start (not on the main thread). */
    static List<Addon> loadAddons(Api api) throws IOException {
        JSONObject list = api.addons();
        addons = Addon.parseCollection(list);
        try { Files.write(addonsFile().toPath(), list.toString().getBytes(StandardCharsets.UTF_8)); } catch (IOException ignored) { }
        return addons;
    }

    static void signOut() {
        Account.signOut();
        addons = new ArrayList<>();
        library = new ArrayList<>();
        //noinspection ResultOfMethodCallIgnored
        addonsFile().delete();
    }

    public static Api api() { return new Api(Account.authKey()); }

    public static LibraryItem libraryItem(String id) {
        for (LibraryItem i : library) if (i.id.equals(id)) return i;
        return null;
    }

    // ---- Local TV settings (not synced to the account) -----------------------------------------

    public static String preferredQuality() {
        String v = App.prefs().getString("preferredQuality", "auto");
        if ("4k".equals(v) || "1080p".equals(v) || "720p".equals(v) || "auto".equals(v)) return v;
        return "auto";
    }
    public static void setPreferredQuality(String v) { App.prefs().edit().putString("preferredQuality", v == null ? "auto" : v).apply(); }

    public static String audioLang() { return App.prefs().getString("audioLang", ""); }
    public static void setAudioLang(String v) { App.prefs().edit().putString("audioLang", v == null ? "" : v).apply(); }

    public static String subLang() { return App.prefs().getString("subLang", ""); }
    public static void setSubLang(String v) { App.prefs().edit().putString("subLang", v == null ? "" : v).apply(); }

    public static boolean autoNext() { return App.prefs().getBoolean("autoNext", true); }
    public static void setAutoNext(boolean on) { App.prefs().edit().putBoolean("autoNext", on).apply(); }

    public static int skipStep() {
        int s = App.prefs().getInt("skipStep", 10);
        return s == 15 || s == 30 ? s : 10;
    }
    public static void setSkipStep(int sec) {
        int v = sec == 15 || sec == 30 ? sec : 10;
        App.prefs().edit().putInt("skipStep", v).apply();
    }

    public static boolean instantPlay() { return App.prefs().getBoolean("instantPlay", false); }
    public static void setInstantPlay(boolean on) { App.prefs().edit().putBoolean("instantPlay", on).apply(); }

    public static boolean ultraLite() { return App.prefs().getBoolean("ultraLite", false); }
    public static void setUltraLite(boolean on) {
        App.prefs().edit().putBoolean("ultraLite", on).apply();
        io.github.iamalisufyan.stremioplus.tvnative.data.Features.generation++;
    }

    public static boolean removeWatched() { return App.prefs().getBoolean("removeWatched", false); }
    public static void setRemoveWatched(boolean on) { App.prefs().edit().putBoolean("removeWatched", on).apply(); }

    /** Effective speed flags: Ultra-Lite turns all three off without erasing their individual choices. */
    public static boolean backdropsOn() { return !ultraLite() && io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("speed:backdrops"); }
    public static boolean animationsOn() { return !ultraLite() && io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("speed:animations"); }
    public static boolean highResOn() { return !ultraLite() && io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("speed:highRes"); }
}
