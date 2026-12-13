package io.github.iamalisufyan.stremioplus.tvnative;

import android.content.SharedPreferences;

import io.github.iamalisufyan.stremioplus.tvnative.data.Account;
import io.github.iamalisufyan.stremioplus.tvnative.data.Api;
import io.github.iamalisufyan.stremioplus.tvnative.data.Features;
import io.github.iamalisufyan.stremioplus.tvnative.data.SettingsSync;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Keeps Settings the same on every device with this Stremio account, through the mod's hidden Library entry
 * (SettingsSync). Only choices changed here are sent; the account's own win for everything else, and for
 * everything the first time an account is used here, so this app's defaults never replace them.
 */
final class Sync {
    private Sync() { }

    /** Which sign-in "at" belongs to (never the key itself), when it was last in step, and what changed here since. */
    private static final String FOR = "sync.for", AT = "sync.at", CHANGED = "sync.changed";
    private static final long AGAIN = 10 * 60 * 1000L;

    private static long askedAt;
    private static boolean applying;
    private static final Runnable PUSH = () -> App.slow().execute(() -> run(null));

    // Held here: SharedPreferences keeps only a weak reference. Called on the main thread, only for a real change.
    private static final SharedPreferences.OnSharedPreferenceChangeListener LISTENER = (prefs, key) -> {
        if (applying || !SettingsSync.syncs(key) || Account.authKey() == null) return;
        Set<String> changed = new HashSet<>(prefs.getStringSet(CHANGED, new HashSet<>()));
        changed.add(key);
        prefs.edit().putStringSet(CHANGED, changed).apply();
        App.cancel(PUSH);
        App.mainDelayed(PUSH, 2000);          // several changes go together
    };

    static void listen() { App.prefs().registerOnSharedPreferenceChangeListener(LISTENER); }

    /** On Home: at start and after signing in (now), and when coming back to it after a while. */
    static void pull(boolean now, Runnable onChanged) {
        long time = android.os.SystemClock.elapsedRealtime();
        if (!now && time - askedAt < AGAIN) return;
        askedAt = time;
        App.slow().execute(() -> run(onChanged));
    }

    /** onChanged: on the main thread, when the account's settings changed something here. */
    private static synchronized void run(Runnable onChanged) {
        String key = Account.authKey();
        if (key == null) return;
        try {
            SharedPreferences prefs = App.prefs();
            String who = Integer.toHexString(key.hashCode());
            Api api = Store.api();
            JSONObject item = api.libraryItem(SettingsSync.ID);
            JSONObject data = SettingsSync.read(item);
            long at = who.equals(prefs.getString(FOR, null)) ? prefs.getLong(AT, 0) : 0;
            long t = data == null ? 0 : data.getLong("t");

            Map<String, Object> mine = new HashMap<>();
            for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) if (SettingsSync.syncs(e.getKey())) mine.put(e.getKey(), e.getValue());
            Map<String, Object> theirs = data == null ? new HashMap<>() : SettingsSync.toPrefs(data.getJSONObject("settings"));
            Set<String> changed = new HashSet<>(prefs.getStringSet(CHANGED, new HashSet<>()));

            Map<String, Object> send = SettingsSync.toSend(mine, data == null ? null : theirs, at == 0, changed);
            Map<String, Object> take = t > at ? SettingsSync.toTake(mine, theirs, send) : new HashMap<>();

            long synced = t;
            if (!send.isEmpty()) {
                synced = Math.max(System.currentTimeMillis(), t + 1);
                JSONObject settings = SettingsSync.toSettings(send, data == null ? null : data.getJSONObject("settings"));
                api.putLibraryItem(SettingsSync.record(settings, synced, item == null ? null : item.optString("_ctime", null)));
            }
            final long done = synced;
            App.main(() -> {
                if (!key.equals(Account.authKey())) return;             // signed out meanwhile
                apply(prefs, who, done, mine, take);
                if (!take.isEmpty() && onChanged != null) onChanged.run();
            });
        } catch (Exception ignored) { }       // offline: what changed is kept, and sent the next time
    }

    private static void apply(SharedPreferences prefs, String who, long at, Map<String, Object> was, Map<String, Object> take) {
        // Changed again while this was under way: that choice stays, and goes with the next push.
        Set<String> still = new HashSet<>();
        Map<String, ?> now = prefs.getAll();
        for (String k : prefs.getStringSet(CHANGED, new HashSet<>())) if (!java.util.Objects.equals(now.get(k), was.get(k))) still.add(k);
        SharedPreferences.Editor e = prefs.edit().putString(FOR, who).putLong(AT, at).putStringSet(CHANGED, still);
        for (Map.Entry<String, Object> x : take.entrySet()) {
            if (still.contains(x.getKey())) continue;
            if (x.getValue() instanceof Boolean) e.putBoolean(x.getKey(), (Boolean) x.getValue());
            else e.putString(x.getKey(), String.valueOf(x.getValue()));
        }
        applying = true;
        e.apply();            // on the main thread the listener runs inside this call
        applying = false;
        if (take.isEmpty()) return;
        Ui.applyTheme();
        Features.generation++;
    }
}
