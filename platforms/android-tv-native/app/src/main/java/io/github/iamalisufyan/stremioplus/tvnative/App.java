package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Application;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import io.github.iamalisufyan.stremioplus.tvnative.data.TitleInfo;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** App-wide helpers: one small thread pool for network work, the UI thread, and saved settings. */
public final class App extends Application {
    private static App instance;
    private static final ExecutorService IO = Executors.newFixedThreadPool(4);
    /** Slow, fire-and-forget calls (telling the server about a torrent, subtitle lookups) so they never hold up IO. */
    private static final ExecutorService SLOW = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        io.github.iamalisufyan.stremioplus.tvnative.ui.Ui.applyTheme();
        Sync.listen();
        // Ratings, genres and years seen before: read once at start, written when a screen goes away.
        java.io.File titles = new java.io.File(getFilesDir(), "titles.json");
        IO.execute(() -> {
            try { TitleInfo.fromJson(new String(java.nio.file.Files.readAllBytes(titles.toPath()), "UTF-8")); } catch (Exception ignored) { }
        });
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override public void onActivityStopped(android.app.Activity a) {
                if (!TitleInfo.changed()) return;
                IO.execute(() -> {
                    try {
                        java.io.File tmp = new java.io.File(getFilesDir(), "titles.json.tmp");
                        java.nio.file.Files.write(tmp.toPath(), TitleInfo.toJson().getBytes("UTF-8"));
                        //noinspection ResultOfMethodCallIgnored
                        tmp.renameTo(titles);
                    } catch (Exception ignored) { }
                });
            }
            @Override public void onActivityCreated(android.app.Activity a, android.os.Bundle b) { }
            @Override public void onActivityStarted(android.app.Activity a) { IO.execute(() -> Downloads.get().wake()); }
            @Override public void onActivityResumed(android.app.Activity a) { }
            @Override public void onActivityPaused(android.app.Activity a) { }
            @Override public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle b) { }
            @Override public void onActivityDestroyed(android.app.Activity a) { }
        });
    }

    public static App get() { return instance; }
    public static ExecutorService io() { return IO; }
    public static ExecutorService slow() { return SLOW; }
    public static void main(Runnable r) { MAIN.post(r); }
    public static void mainDelayed(Runnable r, long ms) { MAIN.postDelayed(r, ms); }
    public static void cancel(Runnable r) { MAIN.removeCallbacks(r); }
    public static SharedPreferences prefs() { return instance.getSharedPreferences("lite", MODE_PRIVATE); }
}
