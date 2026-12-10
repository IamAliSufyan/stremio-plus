package io.github.iamalisufyan.stremioplus.tvnative.data;

import android.app.Activity;
import android.content.Intent;
import android.os.SystemClock;

import io.github.iamalisufyan.stremioplus.tvnative.App;

import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Stremio's streaming server: the one inside Stremio's TV app on this TV, or a computer on the
 * home network the user picked in Settings.
 */
public final class Server {
    private Server() {}
    public static final String LOCAL = "http://127.0.0.1:11470/";
    public static final String STREMIO_TV_APP = "com.stremio.one";
    private static final String KEY = "server";

    public static String address() { return App.prefs().getString(KEY, LOCAL); }
    public static void setAddress(String a) {
        if (a == null || LOCAL.equals(a)) App.prefs().edit().remove(KEY).apply();
        else App.prefs().edit().putString(KEY, normalise(a)).apply();
    }
    public static boolean isLocal() { return LOCAL.equals(address()); }

    /** "192.0.2.5" → "http://192.0.2.5:11470/". */
    public static String normalise(String a) {
        String s = a.trim();
        if (!s.matches("(?i)^https?://.*")) s = "http://" + s;
        String rest = s.replaceFirst("(?i)^https?://", "").replaceFirst("/+$", "");
        if (!rest.matches(".*:\\d+$")) s = s.replaceFirst("/+$", "") + ":11470";
        return s.replaceFirst("/+$", "") + "/";
    }

    public static boolean check(String address, int timeoutMs) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(address + "settings").openConnection();
            c.setConnectTimeout(timeoutMs);
            c.setReadTimeout(timeoutMs);
            try { return c.getResponseCode() == 200; } finally { c.disconnect(); }
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean stremioInstalled() {
        try { App.get().getPackageManager().getPackageInfo(STREMIO_TV_APP, 0); return true; } catch (Exception e) { return false; }
    }

    /**
     * Makes sure the server answers. Stremio's TV app starts its server only when its own screen
     * opens, and other apps can't start it directly: so its screen is opened on top of ours, in our
     * own task, and closed again once the server answers (the same as the WebView TV app does).
     * Calls onReady or onMissing on the UI thread; runs network checks off it.
     */
    public static void ensureRunning(Activity a, Runnable onReady, Runnable onMissing) {
        String addr = address();
        App.io().execute(() -> {
            if (check(addr, 1500)) { App.main(onReady); return; }
            if (!LOCAL.equals(addr) || !stremioInstalled()) { App.main(onMissing); return; }
            App.main(() -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                Intent launch = a.getPackageManager().getLeanbackLaunchIntentForPackage(STREMIO_TV_APP);
                if (launch == null) launch = a.getPackageManager().getLaunchIntentForPackage(STREMIO_TV_APP);
                if (launch == null) { onMissing.run(); return; }
                a.startActivity(new Intent(Intent.ACTION_MAIN).setComponent(launch.getComponent())
                    .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION));
                App.io().execute(() -> {
                    long until = SystemClock.uptimeMillis() + 30000;   // its server can take ~10 s to start on a slow TV
                    SystemClock.sleep(1500);
                    boolean ok;
                    while (!(ok = check(addr, 800)) && SystemClock.uptimeMillis() < until) SystemClock.sleep(300);
                    boolean ready = ok;
                    App.main(() -> {
                        if (a.isFinishing() || a.isDestroyed()) return;     // the person left while we waited
                        // Back to the player: closes Stremio's screen above it in our task.
                        a.startActivity(new Intent(a, a.getClass()).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP
                            | Intent.FLAG_ACTIVITY_NO_ANIMATION));
                        (ready ? onReady : onMissing).run();
                    });
                });
            });
        });
    }
}
