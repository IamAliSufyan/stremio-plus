package io.github.iamalisufyan.stremioplus.tv;

import android.content.Context;
import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Adds the shared page scripts to Stremio's web app, like helper/server.js does on the Mac:
 * index.html gets our scripts at the top of its head, Stremio's worker.js gets
 * worker-hook.js in front, the service worker is turned away, and the page's
 * /__imdb/... calls are answered here (only what the TV supports).
 */
final class PagePatcher {
    static final String HOST = "web.stremio.com";
    static final String HOME = "https://" + HOST + "/";
    static final String VERSION = BuildConfig.VERSION_NAME + " (Android TV prototype)";

    private final Context context;
    private final String userAgent;

    PagePatcher(Context context, String userAgent) {
        this.context = context.getApplicationContext();
        this.userAgent = userAgent;
    }

    /** Returns our own response for the requests we change, or null to let the WebView load it as usual. */
    WebResourceResponse intercept(WebResourceRequest request) {
        Uri url = request.getUrl();
        // The streaming server of Stremio's TV app has no ffprobe set up (that app plays videos
        // natively), and its /hlsv2/probe never answers. Answer "not available" right away, so
        // Stremio's page skips the check and hands the stream to mpv, as it does when a probe fails.
        if ("127.0.0.1".equals(url.getHost()) && url.getPort() == 11470 && "/hlsv2/probe".equals(url.getPath())) {
            return text("application/json", 503, "{\"error\":\"Media probe isn't available on this server.\"}");
        }
        if (!HOST.equals(url.getHost())) return null;
        String path = url.getPath() == null ? "/" : url.getPath();
        try {
            if (path.equals("/__imdb/mod.js")) {
                return text("application/javascript", asset("mod.js") + "\n" + asset("downloads.js") + "\n" + asset("features.js") + "\n" + asset("tv.js"));
            }
            if (path.equals("/__imdb/shell.js")) return text("application/javascript", asset("shell.js"));
            if (path.equals("/__imdb/settings")) {
                return text("application/json", "{\"version\":" + quote(VERSION) + ",\"downloadsDir\":\"\"}");
            }
            if (path.equals("/__imdb/carry-login")) return text("application/json", "{\"items\":null}");
            if (path.startsWith("/__imdb/")) {
                return text("application/json", "{\"error\":\"Not available on Android TV yet.\"}");
            }
            // No service worker: it would cache the page and serve it without our scripts.
            if (path.endsWith("service-worker.js") || path.endsWith("/sw.js")) return notFound();

            if (!"GET".equals(request.getMethod())) return null;
            if (path.equals("/") || path.equals("/index.html")) {
                // Tried three times: if it fails, the WebView loads Stremio without the mod.
                String html = null;
                for (int attempt = 1; html == null; attempt++) {
                    try {
                        html = fetch(url.toString(), request.getRequestHeaders());
                    } catch (IOException e) {
                        if (attempt == 3) throw e;
                        android.os.SystemClock.sleep(1000L * attempt);
                    }
                }
                html = html.replaceFirst("<head>", "<head><script src=\"/__imdb/shell.js\"></script><script src=\"/__imdb/mod.js\"></script>");
                return text("text/html", html);
            }
            if (path.endsWith("/scripts/worker.js")) {
                return text("application/javascript", asset("worker-hook.js") + "\n" + fetch(url.toString(), request.getRequestHeaders()));
            }
        } catch (IOException e) {
            return null;   // let the WebView try on its own (it shows Stremio without the mod rather than nothing)
        }
        return null;
    }

    private String asset(String name) throws IOException {
        try (InputStream in = context.getAssets().open(name)) {
            return read(in);
        }
    }

    private String fetch(String url, Map<String, String> headers) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", userAgent);
        String lang = headers.get("Accept-Language");
        if (lang != null) c.setRequestProperty("Accept-Language", lang);
        try (InputStream in = c.getInputStream()) {
            return read(in);
        } finally {
            c.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        return out.toString("UTF-8");
    }

    private static WebResourceResponse text(String mime, String body) {
        return text(mime, 200, body);
    }

    private static WebResourceResponse text(String mime, int status, String body) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-store");
        headers.put("Access-Control-Allow-Origin", "https://" + HOST);
        return new WebResourceResponse(mime, "utf-8", status, status == 200 ? "OK" : "Service Unavailable", headers,
                new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
    }

    private static WebResourceResponse notFound() {
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", new HashMap<>(),
                new ByteArrayInputStream(new byte[0]));
    }

    static String quote(String s) {
        if (s == null) return "null";
        StringBuilder b = new StringBuilder("\"");
        for (char ch : s.toCharArray()) {
            if (ch == '"' || ch == '\\') b.append('\\').append(ch);
            else if (ch < 0x20) b.append(String.format("\\u%04x", (int) ch));
            else b.append(ch);
        }
        return b.append('"').toString();
    }
}
