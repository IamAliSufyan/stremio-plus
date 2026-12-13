package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

public class DownloadToolsTest {
    private static Download dl(String id, String metaId, String type, String name, String label, String status) {
        Download d = new Download(id, metaId, type, label == null ? metaId : metaId + ":" + label,
            name, label, null, "http://x.test/" + id, null, null, null);
        d.status = status;
        return d;
    }

    @Test public void smoothSpeedAndEta() {
        assertEquals(0, DownloadTools.smoothSpeed(1000, 0));
        assertEquals(2000, DownloadTools.smoothSpeed(0, 2000));
        assertEquals(1700, DownloadTools.smoothSpeed(2000, 1000));

        assertEquals(-1, DownloadTools.etaSeconds(1000, 0));
        assertEquals("", DownloadTools.etaText(1000, 0));
        assertEquals("", DownloadTools.etaText(0, 1000));
        assertEquals("~45s left", DownloadTools.etaText(45_000, 1000));
        assertEquals("~6 min left", DownloadTools.etaText(360_000, 1000));
        assertEquals("~1h 12m left", DownloadTools.etaText(4320_000, 1000));
        assertEquals("~2h left", DownloadTools.etaText(7200_000, 1000));
    }

    @Test public void groupsMultiEpisodeSeriesOnly() {
        Download m = dl("m1", "tt001", "movie", "Nosferatu", null, Download.DONE);
        Download s1e2 = dl("e2", "tt002", "series", "Show A", "S01E02", Download.DONE);
        Download s1e1 = dl("e1", "tt002", "series", "Show A", "S01E01", Download.PAUSED);
        Download solo = dl("s1", "tt003", "series", "Show B", "S01E01", Download.DONE);

        List<Download> list = Arrays.asList(m, s1e2, s1e1, solo);
        List<DownloadTools.Entry> collapsed = DownloadTools.buildEntries(list, Collections.emptySet());
        assertEquals(3, collapsed.size());
        assertFalse(collapsed.get(0).isGroup);
        assertTrue(collapsed.get(1).isGroup);
        assertEquals("Show A", collapsed.get(1).seriesName);
        assertEquals(2, collapsed.get(1).episodes.size());
        assertEquals("S01E01", collapsed.get(1).episodes.get(0).label);
        assertFalse(collapsed.get(2).isGroup);
        assertEquals("Show B", collapsed.get(2).download.name);

        List<DownloadTools.Entry> expanded = DownloadTools.buildEntries(list, new HashSet<>(Collections.singletonList("tt002")));
        assertEquals(5, expanded.size());
        assertTrue(expanded.get(1).isGroup);
        assertTrue(expanded.get(1).expanded);
        assertTrue(expanded.get(2).isChild);
        assertEquals("S01E01", expanded.get(2).download.label);
        assertTrue(expanded.get(3).isChild);
        assertEquals("S01E02", expanded.get(3).download.label);
    }

    @Test public void episodesSortByNumberNotText() {
        List<DownloadTools.Entry> rows = DownloadTools.buildEntries(Arrays.asList(
            dl("a", "tt002", "series", "Show A", "S02E01", Download.DONE),
            dl("b", "tt002", "series", "Show A", "S01E100", Download.DONE),
            dl("c", "tt002", "series", "Show A", "S01E99", Download.DONE)), Collections.emptySet());
        assertEquals("S01E99", rows.get(0).episodes.get(0).label);
        assertEquals("S01E100", rows.get(0).episodes.get(1).label);
        assertEquals("S02E01", rows.get(0).episodes.get(2).label);
    }

    @Test public void summarizeCountsAndBytes() {
        Download d1 = dl("1", "tt1", "movie", "Nosferatu", null, Download.DONE);
        d1.total = 500; d1.downloaded = 500;
        Download d2 = dl("2", "tt2", "movie", "Carmencita", null, Download.RUNNING);
        d2.total = 1000; d2.downloaded = 250;
        Download d3 = dl("3", "tt3", "movie", "Metropolis", null, Download.PAUSED);
        d3.total = 1000; d3.downloaded = 100;

        DownloadTools.Summary s = DownloadTools.summarize(Arrays.asList(d1, d2, d3));
        assertEquals(3, s.count);
        assertEquals(850, s.usedBytes);
        assertEquals(1, s.activeCount);
        assertEquals(1, s.resumableCount);
        assertEquals(1, s.doneCount);
        assertFalse(s.resumableNeedsServer);
    }
}
