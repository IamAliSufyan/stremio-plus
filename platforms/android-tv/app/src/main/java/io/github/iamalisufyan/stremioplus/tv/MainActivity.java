package io.github.iamalisufyan.stremioplus.tv;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.graphics.Color;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;

import dev.jdtech.mpv.MPVLib;

/**
 * Stremio Plus for Android TV (prototype).
 *
 * Shows Stremio's own web app (web.stremio.com) full screen with the shared Stremio Plus
 * page scripts (the repo's web/ folder) added, the same way the Mac app does. Video plays
 * in mpv on a surface behind the page: the page talks to it through the same
 * window.chrome.webview messages Stremio's desktop apps use (see ShellBridge).
 */
public class MainActivity extends Activity {
    private WebView web;
    private ShellBridge bridge;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        startMpv();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        SurfaceView video = new SurfaceView(this);
        video.getHolder().addCallback(new VideoSurface());
        root.addView(video, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Debug builds only: lets Chrome's DevTools (chrome://inspect) look into the page.
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) WebView.setWebContentsDebuggingEnabled(true);
        web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);   // the video shows through once the player page is transparent
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);   // a streaming server on the home network is plain http
        // Stremio's desktop layout (what the mod is made for) needs a page wider than 1000 CSS px;
        // the TV's 960x540 dp would get the tablet layout. 1280x720 keeps text readable from the sofa.
        s.setUseWideViewPort(false);
        web.setInitialScale(Math.round(getResources().getDisplayMetrics().widthPixels * 100f / 1280));

        PagePatcher patcher = new PagePatcher(this, s.getUserAgentString());
        bridge = new ShellBridge(web, this::startStremioServer);
        web.addJavascriptInterface(bridge, "StremioPlusShell");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return patcher.intercept(request);
            }

            // Only Stremio's web app runs in this app. Links to other sites (Plex, IMDb, trailers on
            // the web...) open in another app on the TV, the way Stremio's own apps hand them off.
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (PagePatcher.HOST.equals(request.getUrl().getHost())) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, request.getUrl()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(MainActivity.this, "No app on this TV can open this link.", Toast.LENGTH_LONG).show();
                }
                return true;
            }
        });
        // Stremio's service worker would serve the page from its cache, without our scripts.
        ServiceWorkerController.getInstance().setServiceWorkerClient(new ServiceWorkerClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebResourceRequest request) {
                return patcher.intercept(request);
            }
        });
        root.addView(web, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
        hideSystemBars();

        Downloads.get(this);                     // downloads that were running carry on
        web.loadUrl(PagePatcher.HOME);
        web.requestFocus();
    }

    // ---- Stremio's streaming server ----------------------------------------------------
    // Stremio's TV app runs the streaming server the page uses (127.0.0.1:11470), but only its
    // own main screen starts it, and other apps can't start the service. So open Stremio's screen
    // on top of ours, in this app's own task, and come back after a few seconds: being in the same
    // task is what lets this app return to the front on Android 10+ (opening Stremio as its own app
    // would leave it in front). Coming back closes Stremio's screen; its server keeps running, and
    // shell.js picks it up as soon as it answers.
    private long lastServerStart = -60000;

    private void startStremioServer() {
        // One at a time: a second start while Stremio's screen is still opening would stack it twice.
        if (SystemClock.uptimeMillis() - lastServerStart < 10000) return;
        lastServerStart = SystemClock.uptimeMillis();
        Intent launch = getPackageManager().getLeanbackLaunchIntentForPackage(ShellBridge.STREMIO_TV_APP);
        if (launch == null) launch = getPackageManager().getLaunchIntentForPackage(ShellBridge.STREMIO_TV_APP);
        if (launch == null) return;
        startActivity(new Intent(Intent.ACTION_MAIN).setComponent(launch.getComponent())   // no NEW_TASK: stays in our task
                .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION));
        new Thread(() -> {
            long until = SystemClock.uptimeMillis() + 4000;
            SystemClock.sleep(1500);                       // Stremio's screen starts its server as it opens
            while (SystemClock.uptimeMillis() < until && !localServerAnswers()) SystemClock.sleep(300);
            // singleTask: brings this screen back and closes Stremio's, which is above it in the task.
            runOnUiThread(() -> startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)));
        }, "start-stremio-server").start();
    }

    private static boolean localServerAnswers() {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:11470/settings").openConnection();
            c.setConnectTimeout(1000);
            c.setReadTimeout(1000);
            try { return c.getResponseCode() == 200; } finally { c.disconnect(); }
        } catch (IOException e) {
            return false;
        }
    }

    private void startMpv() {
        MPVLib.create(this);
        MPVLib.setOptionString("vo", "gpu");
        MPVLib.setOptionString("gpu-context", "android");
        MPVLib.setOptionString("opengl-es", "yes");
        MPVLib.setOptionString("hwdec", "mediacodec-copy");
        MPVLib.setOptionString("hwdec-codecs", "h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1");
        MPVLib.setOptionString("ao", "audiotrack,opensles");
        MPVLib.setOptionString("idle", "yes");
        MPVLib.setOptionString("keep-open", "yes");          // the end of a video is reported as eof-reached
        MPVLib.setOptionString("force-window", "no");
        MPVLib.setOptionString("input-default-bindings", "no");
        MPVLib.setOptionString("ytdl", "no");                // no yt-dlp on the TV
        MPVLib.setOptionString("cache", "yes");
        MPVLib.setOptionString("demuxer-max-bytes", "48MiB");   // TVs have little memory
        MPVLib.setOptionString("demuxer-max-back-bytes", "16MiB");
        MPVLib.init();
    }

    private static final class VideoSurface implements SurfaceHolder.Callback {
        @Override public void surfaceCreated(SurfaceHolder holder) {
            MPVLib.attachSurface(holder.getSurface());
            MPVLib.setOptionString("force-window", "yes");
            MPVLib.setPropertyString("vo", "gpu");
        }
        @Override public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
            MPVLib.setPropertyString("android-surface-size", w + "x" + h);
        }
        @Override public void surfaceDestroyed(SurfaceHolder holder) {
            MPVLib.setPropertyString("vo", "null");
            MPVLib.setOptionString("force-window", "no");
            MPVLib.detachSurface();
        }
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    // In the player, the remote's OK and play/pause buttons do what Space does in Stremio's
    // player (play/pause and show the controls); elsewhere OK clicks the focused item as usual.
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        boolean playPause = code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY
                || code == KeyEvent.KEYCODE_MEDIA_PAUSE;
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER;
        String url = web.getUrl();
        if (playPause || ok && url != null && url.contains("#/player/")) {
            return super.dispatchKeyEvent(new KeyEvent(event.getDownTime(), event.getEventTime(), event.getAction(),
                    KeyEvent.KEYCODE_SPACE, event.getRepeatCount(), event.getMetaState()));
        }
        return super.dispatchKeyEvent(event);
    }

    // The remote's Back button goes back in Stremio (its pages are history entries); on the first page it leaves the app.
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            // First let the page close an open panel or dialog (shell.js); otherwise go back a page.
            web.evaluateJavascript("window.__plusBack ? window.__plusBack() : false", closed -> {
                if ("true".equals(closed)) return;
                if (web.canGoBack()) web.goBack();
                else finish();
            });
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onPause() {
        super.onPause();
        MPVLib.setPropertyBoolean("pause", true);
    }

    @Override
    protected void onDestroy() {
        bridge.close();
        web.destroy();
        MPVLib.destroy();
        super.onDestroy();
    }
}
