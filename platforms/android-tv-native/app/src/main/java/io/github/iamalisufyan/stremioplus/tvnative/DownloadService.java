package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/**
 * Keeps the app running while a download is going, so it carries on with the app's screen closed. Stops itself
 * when nothing is left to download. The notification says what is downloading.
 */
public final class DownloadService extends Service {
    private static final String CHANNEL = "downloads";
    private static final int ID = 1;
    private static boolean running;
    private static String shown;

    static void start(Context c) {
        if (running) return;
        running = true;
        try {
            c.startForegroundService(new Intent(c, DownloadService.class));
        } catch (Exception e) {
            running = false;          // not allowed from the background right now: the download still runs while the app is open
        }
    }

    /** Refreshes the notification, or stops the service when nothing is downloading. */
    static void update(Context c) {
        if (!running) return;
        if (!Downloads.get().busy()) { c.stopService(new Intent(c, DownloadService.class)); running = false; shown = null; return; }
        String text = Downloads.get().summary();
        if (text == null || text.equals(shown)) return;
        shown = text;
        c.getSystemService(NotificationManager.class).notify(ID, notification(c, text));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String text = Downloads.get().summary();
        Notification n = notification(this, text == null ? "Downloading" : text);
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(ID, n);
        if (!Downloads.get().busy()) { running = false; stopSelf(); }
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() { running = false; super.onDestroy(); }

    @Override public IBinder onBind(Intent intent) { return null; }

    private static Notification notification(Context c, String text) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(c, 0, new Intent(c, DownloadsActivity.class), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("Stremio Plus Lite")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .build();
    }
}
