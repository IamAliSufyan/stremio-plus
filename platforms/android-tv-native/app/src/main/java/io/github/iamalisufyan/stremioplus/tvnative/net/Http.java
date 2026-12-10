package io.github.iamalisufyan.stremioplus.tvnative.net;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Plain JSON over HTTP, no libraries. Callers run it off the UI thread. */
public final class Http {
    private Http() {}

    public static JSONObject getJson(String url, int timeoutMs) throws IOException {
        return request(url, null, timeoutMs);
    }

    public static JSONObject postJson(String url, JSONObject body, int timeoutMs) throws IOException {
        return request(url, body, timeoutMs);
    }

    private static JSONObject request(String url, JSONObject body, int timeoutMs) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(timeoutMs);
        c.setReadTimeout(timeoutMs);
        c.setRequestProperty("Accept", "application/json");
        try {
            if (body != null) {
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = c.getOutputStream()) { out.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            }
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code + " for " + url);
            try (InputStream in = c.getInputStream()) {
                String text = readAll(in);
                return new JSONObject(text);
            } catch (JSONException e) {
                throw new IOException("Not JSON: " + url, e);
            }
        } finally {
            c.disconnect();
        }
    }

    static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] b = new byte[16384];
        for (int n; (n = in.read(b)) > 0; ) buf.write(b, 0, n);
        return buf.toString("UTF-8");
    }
}
