package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Collections;

public class DownloadTest {
    @Test public void fileNameForMovieAndEpisode() {
        assertEquals("Night of the Living Dead.mp4", Download.fileName("Night of the Living Dead", null, "video/mp4", "http://x.test/a"));
        assertEquals("Show S01E03.mkv", Download.fileName("Show", Download.episodeLabel(1, 3), "video/x-matroska", "http://x.test/a"));
        // Characters a file system refuses are dropped; an empty name still gives a file.
        assertEquals("AC DC Live.mp4", Download.fileName("AC/DC: Live?", null, null, null));
        assertEquals("Video.mp4", Download.fileName("  ", null, null, null));
        assertTrue(Download.fileName(new String(new char[300]).replace('\0', 'a'), null, null, null).length() <= 124);
    }

    @Test public void extensionFromTypeThenLink() {
        assertEquals("webm", Download.extension("video/webm; charset=binary", null));
        assertEquals("avi", Download.extension("video/x-msvideo", null));
        assertEquals("mkv", Download.extension("application/octet-stream", "http://x.test/film.MKV?token=1"));
        assertEquals("mp4", Download.extension("application/octet-stream", "http://127.0.0.1:11470/abc/0"));
        assertEquals("mp4", Download.extension(null, "http://x.test/page.html"));
    }

    @Test public void sizes() {
        assertEquals("0 KB", Download.bytes(0));
        assertEquals("512 KB", Download.bytes(512 * 1024));
        assertEquals("4.5 MB", Download.bytes((long) (4.5 * 1024 * 1024)));
        assertEquals("230 MB", Download.bytes(230L * 1024 * 1024));
        assertEquals("1.2 GB", Download.bytes((long) (1.2 * 1024 * 1024 * 1024)));
    }

    @Test public void resumeOnlyWhenTheServerSendsTheRest() {
        assertEquals(1000, Download.resumeFrom(206, 1000));
        assertEquals(0, Download.resumeFrom(200, 1000));      // the server ignored the range: start again
    }

    @Test public void savedAndLoaded() throws Exception {
        Download d = new Download("id1", "tt1", "series", "tt1:1:3", "Show", "S01E03", "http://p.test/p.jpg",
            "http://127.0.0.1:11470/abc/-1", Collections.singletonMap("Referer", "http://r.test"),
            "http://127.0.0.1:11470/abc/create", new JSONObject("{\"torrent\":{\"infoHash\":\"abc\"}}"));
        d.status = Download.PAUSED; d.file = "/x/Show S01E03.mkv"; d.total = 100; d.downloaded = 40; d.error = "Lost";
        Download e = Download.fromJson(new JSONObject(d.toJson().toString()));
        assertEquals("id1", e.id); assertEquals("tt1", e.metaId); assertEquals("series", e.type); assertEquals("tt1:1:3", e.videoId);
        assertEquals("Show", e.name); assertEquals("S01E03", e.label); assertEquals("http://p.test/p.jpg", e.poster);
        assertEquals("http://127.0.0.1:11470/abc/-1", e.url); assertEquals("http://r.test", e.headers.get("Referer"));
        assertEquals("http://127.0.0.1:11470/abc/create", e.createUrl); assertEquals("abc", e.createBody.getJSONObject("torrent").getString("infoHash"));
        assertEquals(Download.PAUSED, e.status); assertEquals("/x/Show S01E03.mkv", e.file);
        assertEquals(100, e.total); assertEquals(40, e.downloaded); assertEquals("Lost", e.error);
    }

    @Test public void carriesOnFromWhatIsSurelyWritten() {
        assertEquals(1000, Download.have(1000, 1500));        // stopped after writing more than was noted
        assertEquals(900, Download.have(1000, 900));          // the end never reached the drive
        assertEquals(0, Download.have(1000, 0));              // the file is gone
    }

    @Test public void waitingForItsServer() throws Exception {
        Download d = new Download("id1", "tt1", "movie", "tt1", "M", null, null, "http://127.0.0.1:11470/abc/0", null,
            "http://127.0.0.1:11470/abc/create", new JSONObject());
        assertEquals("http://127.0.0.1:11470/", d.server());
        d.status = Download.WAITING;
        assertFalse(d.active());                              // the app doesn't have to stay running for it
        assertEquals(Download.WAITING, Download.fromJson(d.toJson()).status);
    }

    @Test public void runningOnesComeBackQueued() throws Exception {
        // A download that was running when the app stopped starts again by itself.
        Download d = new Download("id1", "tt1", "movie", "tt1", "M", null, null, "http://x.test/a", null, null, null);
        d.status = Download.RUNNING;
        assertEquals(Download.QUEUED, Download.fromJson(d.toJson()).status);
    }

    @Test public void title() {
        Download m = new Download("a", "tt1", "movie", "tt1", "Nosferatu", null, null, "u", null, null, null);
        Download s = new Download("b", "tt2", "series", "tt2:1:3", "Show", "S01E03", null, "u", null, null, null);
        assertEquals("Nosferatu", m.title());
        assertEquals("Show · S01E03", s.title());
    }
}
