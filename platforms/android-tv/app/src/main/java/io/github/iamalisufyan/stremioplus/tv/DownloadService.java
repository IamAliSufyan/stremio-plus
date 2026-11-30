package io.github.iamalisufyan.stremioplus.tv;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

/**
 * Keeps the app running while downloads are going, so they finish after its screen is closed
 * (Back on the first page, or another app opened). Android only lets that happen with a
 * notification on show; it says what's downloading and stops by itself once nothing is.
 */
public final class DownloadService extends Service {
    private static final String TAG = "StremioPlusDownloads";
    private static final String CHANNEL = "downloads";
    private static final int ID = 1;
    private static volatile boolean running;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private String shown = "";

    /** Called whenever a download starts; does nothing if the service is already running. */
    static void start(Context context) {
        if (running) return;
        try {
            Intent i = new Intent(context, DownloadService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(i);
            else context.startService(i);
            running = true;
        } catch (Exception e) {
            // Android refuses this while the app is in the background; downloads then go on
            // for as long as the app is open, and the service starts with the next download.
            Log.w(TAG, "Couldn't keep downloads going in the background", e);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        running = true;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW));
        }
        shown = Downloads.get(this).summary();
        Notification n = notification(shown);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(ID, n);
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 2000);
        return START_NOT_STICKY;
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            Downloads downloads = Downloads.get(DownloadService.this);
            if (!downloads.busy()) {
                stopForeground(true);
                stopSelf();
                return;
            }
            String text = downloads.summary();
            if (!text.equals(shown)) {
                shown = text;
                NotificationManager nm = getSystemService(NotificationManager.class);
                if (nm != null) nm.notify(ID, notification(text));
            }
            handler.postDelayed(this, 2000);
        }
    };

    private Notification notification(String text) {
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return b.setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("Stremio Plus is downloading")
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(tick);
        running = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
