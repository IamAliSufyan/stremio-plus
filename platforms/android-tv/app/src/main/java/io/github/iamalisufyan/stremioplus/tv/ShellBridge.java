package io.github.iamalisufyan.stremioplus.tv;

import android.content.pm.PackageManager;
import android.util.Log;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.jdtech.mpv.MPVLib;

/**
 * Plays video for Stremio's page in mpv, speaking the same messages as Stremio's desktop
 * apps (window.chrome.webview, set up by assets/shell.js). The page sends JSON strings:
 *   {type:3}                         start: we answer with the shell's properties
 *   {type:6,args:[method, arg]}      mpv-command, mpv-set-prop, mpv-observe-prop
 * and gets back {type:1,args:[signal, data]}, mostly "mpv-prop-change" {name, data}.
 */
final class ShellBridge implements MPVLib.EventObserver {
    private static final String TAG = "StremioPlusShell";
    static final String STREMIO_TV_APP = "com.stremio.one";
    private static final int INIT = 3;
    private static final int INVOKE = 6;
    private static final int SIGNAL = 1;

    private static final Set<String> DOUBLES = new HashSet<>(Arrays.asList(
            "time-pos", "duration", "volume", "speed", "sub-scale", "sub-pos", "sub-delay",
            "demuxer-cache-time", "audio-delay", "cache-buffering-state"));
    private static final Set<String> FLAGS = new HashSet<>(Arrays.asList(
            "pause", "paused-for-cache", "seeking", "mute", "eof-reached", "sub-bold"));
    // Built from their sub-properties when they change (the page wants objects).
    private static final Set<String> OBJECTS = new HashSet<>(Arrays.asList("track-list", "video-params", "metadata"));
    // The desktop apps' window settings; this app has its own surface and no mpv window.
    private static final Set<String> IGNORED_PROPS = new HashSet<>(Arrays.asList(
            "vo", "osc", "input-default-bindings", "input-vo-keyboard"));

    private final WebView web;
    private final Runnable startStremioServer;
    private final Set<String> observed = new HashSet<>();
    private volatile boolean closed;

    ShellBridge(WebView web, Runnable startStremioServer) {
        this.web = web;
        this.startStremioServer = startStremioServer;
        MPVLib.addObserver(this);
    }

    void close() {
        closed = true;
        MPVLib.removeObserver(this);
    }

    // ---- page → shell ---------------------------------------------------------

    /** Starts Stremio's streaming server by opening Stremio's TV app for a moment (see MainActivity). */
    @JavascriptInterface
    public void openStremioApp() {
        web.post(startStremioServer);
    }

    /** Whether Stremio's TV app, which runs the streaming server at 127.0.0.1:11470, is installed. */
    @JavascriptInterface
    public boolean hasStremioApp() {
        try {
            web.getContext().getPackageManager().getPackageInfo(STREMIO_TV_APP, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /**
     * The page's requests to the helper (/__imdb/downloads/..., /__imdb/settings, ...), which
     * shell.js sends here instead of over the network: on the Mac the Node helper answers them.
     * Returns {"status": ..., "body": ...}.
     */
    @JavascriptInterface
    public String helper(String method, String path, String body) {
        return Downloads.get(web.getContext()).handle(method, path, body);
    }

    @JavascriptInterface
    public void postMessage(String message) {
        try {
            JSONObject msg = new JSONObject(message);
            int type = msg.optInt("type", -1);
            if (type == INIT) {
                sendInit(msg.optInt("id", 0));
            } else if (type == INVOKE) {
                JSONArray args = msg.optJSONArray("args");
                if (args != null && args.length() > 0) invoke(args.getString(0), args.opt(1));
            }
        } catch (Exception e) {
            Log.w(TAG, "Bad message from the page: " + message, e);
        }
    }

    private void sendInit(int id) throws JSONException {
        JSONArray props = new JSONArray();
        props.put(prop("shellVersion", PagePatcher.VERSION));
        JSONObject reply = new JSONObject()
                .put("id", id).put("type", INIT)
                .put("data", new JSONObject().put("transport", new JSONObject().put("properties", props)));
        toPage(reply.toString());
    }

    private static JSONArray prop(String name, String value) {
        return new JSONArray().put(0).put(name).put(0).put(value);
    }

    private void invoke(String method, Object arg) throws JSONException {
        switch (method) {
            case "mpv-command": {
                JSONArray a = (JSONArray) arg;
                String[] cmd = new String[a.length()];
                for (int i = 0; i < cmd.length; i++) cmd[i] = a.get(i).toString();
                MPVLib.command(cmd);
                break;
            }
            case "mpv-set-prop": {
                JSONArray a = (JSONArray) arg;
                setProp(a.getString(0), a.opt(1));
                break;
            }
            case "mpv-observe-prop":
                observe((String) arg);
                break;
            default:
                Log.i(TAG, "Not handled: " + method);   // e.g. mpv-set-gpu-video-processing, window calls
        }
    }

    private void setProp(String name, Object value) {
        if (IGNORED_PROPS.contains(name) || value == null || value == JSONObject.NULL) return;
        String v;
        if (value instanceof Boolean) v = (Boolean) value ? "yes" : "no";
        else v = value.toString();
        if (name.equals("hwdec") && !v.equals("no")) v = "mediacodec-copy";   // Android's hardware decoder
        try {
            MPVLib.setPropertyString(name, v);
        } catch (Exception e) {
            Log.w(TAG, "Couldn't set " + name + "=" + v, e);
        }
    }

    private void observe(String name) {
        boolean first;
        synchronized (observed) {
            first = observed.add(name);
        }
        // Every new player on the page asks again, and waits for some values (mpv-version) before
        // it loads. mpv only reports a value when it changes, so send the current one right away.
        if (!first) {
            sendCurrent(name);
            return;
        }
        int format;
        if (DOUBLES.contains(name)) format = MPVLib.MPV_FORMAT_DOUBLE;
        else if (FLAGS.contains(name)) format = MPVLib.MPV_FORMAT_FLAG;
        else if (OBJECTS.contains(name)) format = MPVLib.MPV_FORMAT_NONE;
        else format = MPVLib.MPV_FORMAT_STRING;
        MPVLib.observeProperty(name, format);
    }

    private void sendCurrent(String name) {
        try {
            if (DOUBLES.contains(name)) {
                Double v = MPVLib.getPropertyDouble(name);
                propChange(name, v == null ? JSONObject.NULL : v);
            } else if (FLAGS.contains(name)) {
                Boolean v = MPVLib.getPropertyBoolean(name);
                propChange(name, v == null ? JSONObject.NULL : v);
            } else if (OBJECTS.contains(name)) {
                eventProperty(name);
            } else {
                eventProperty(name, MPVLib.getPropertyString(name));
            }
        } catch (Exception e) {
            Log.w(TAG, "Couldn't read " + name, e);
        }
    }

    // ---- mpv → page -------------------------------------------------------------

    @Override public void eventProperty(String name) {
        Object data;
        switch (name) {
            case "track-list": data = trackList(); break;
            case "video-params": data = videoParams(); break;
            default: data = JSONObject.NULL;
        }
        propChange(name, data);
    }
    @Override public void eventProperty(String name, long value) { propChange(name, value); }
    @Override public void eventProperty(String name, double value) { propChange(name, value); }
    @Override public void eventProperty(String name, boolean value) {
        propChange(name, value);
        // keep-open=yes: the end of a video shows up here (a stop or a new file doesn't).
        if (name.equals("eof-reached") && value) signal("mpv-event-ended", jsonOrNull("{\"reason\":\"eof\"}"));
    }
    @Override public void eventProperty(String name, String value) {
        if (name.equals("mpv-version") || name.equals("ffmpeg-version")) value = plainVersion(value);
        propChange(name, value);
    }
    // A file that ends before it ever loaded couldn't be opened (bad link, server down):
    // tell the page, which shows Stremio's own error instead of loading forever.
    private volatile boolean opening;
    @Override public void event(int eventId) {
        if (eventId == MPVLib.MPV_EVENT_START_FILE) opening = true;
        else if (eventId == MPVLib.MPV_EVENT_FILE_LOADED) opening = false;
        else if (eventId == MPVLib.MPV_EVENT_END_FILE && opening) {
            opening = false;
            signal("mpv-event-ended", jsonOrNull("{\"reason\":\"error\",\"error\":{\"code\":3,\"message\":\"Stream failed to load\",\"critical\":true}}"));
        }
    }

    // "mpv v0.40.0-dirty" → "0.40.0": the page compares the numbers to pick its loadfile form.
    private static String plainVersion(String v) {
        if (v == null) return null;
        Matcher m = Pattern.compile("(\\d+\\.\\d+(?:\\.\\d+)?)").matcher(v);
        return m.find() ? m.group(1) : v;
    }

    private JSONArray trackList() {
        JSONArray list = new JSONArray();
        Integer count = MPVLib.getPropertyInt("track-list/count");
        for (int i = 0; count != null && i < count; i++) {
            String p = "track-list/" + i + "/";
            try {
                JSONObject t = new JSONObject();
                Integer id = MPVLib.getPropertyInt(p + "id");
                t.put("id", id == null ? i : id);
                t.put("type", MPVLib.getPropertyString(p + "type"));
                putIfSet(t, "lang", MPVLib.getPropertyString(p + "lang"));
                putIfSet(t, "title", MPVLib.getPropertyString(p + "title"));
                putIfSet(t, "codec", MPVLib.getPropertyString(p + "codec"));
                t.put("external", Boolean.TRUE.equals(MPVLib.getPropertyBoolean(p + "external")));
                putIfSet(t, "external-filename", MPVLib.getPropertyString(p + "external-filename"));
                list.put(t);
            } catch (JSONException ignored) { }
        }
        return list;   // always a list: the page filters it
    }

    private Object videoParams() {
        Integer w = MPVLib.getPropertyInt("video-params/w");
        if (w == null) return JSONObject.NULL;   // no video yet
        try {
            JSONObject o = new JSONObject();
            o.put("w", w);
            o.put("h", MPVLib.getPropertyInt("video-params/h"));
            putIfSet(o, "pixelformat", MPVLib.getPropertyString("video-params/pixelformat"));
            putIfSet(o, "gamma", MPVLib.getPropertyString("video-params/gamma"));
            putIfSet(o, "primaries", MPVLib.getPropertyString("video-params/primaries"));
            Double cll = MPVLib.getPropertyDouble("video-params/max-cll");
            if (cll != null) o.put("max-cll", cll);
            Double luma = MPVLib.getPropertyDouble("video-params/max-luma");
            if (luma != null) o.put("max-luma", luma);
            return o;
        } catch (JSONException e) {
            return JSONObject.NULL;
        }
    }

    private static void putIfSet(JSONObject o, String key, String value) throws JSONException {
        if (value != null) o.put(key, value);
    }

    private static Object jsonOrNull(String s) {
        try { return new JSONObject(s); } catch (JSONException e) { return JSONObject.NULL; }
    }

    private void propChange(String name, Object data) {
        try {
            signal("mpv-prop-change", new JSONObject().put("name", name).put("data", data == null ? JSONObject.NULL : data));
        } catch (JSONException ignored) { }
    }

    private void signal(String name, Object data) {
        toPage(new JSONArray().put(name).put(data).toString(), true);
    }

    private void toPage(String json) { toPage(json, false); }

    private void toPage(String payload, boolean isSignalArgs) {
        if (closed) return;
        String message = isSignalArgs ? "{\"type\":" + SIGNAL + ",\"args\":" + payload + "}" : payload;
        String js = "window.__plusShell&&window.__plusShell(" + PagePatcher.quote(message) + ")";
        web.post(() -> { if (!closed) web.evaluateJavascript(js, null); });
    }
}
