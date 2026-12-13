package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.List;

public class SourceTextTest {
    @Test public void emojiFactsBecomeIconChips() {
        SourceText t = SourceText.parse("Nosferatu 1922 1080p BluRay\n👤 149 💾 1.41 GB ⚙️ YTS");
        assertEquals("Nosferatu 1922 1080p BluRay", t.lines.get(0));
        assertEquals(1, t.lines.size());
        List<SourceText.Chip> c = t.chips;
        assertEquals(3, c.size());
        assertEquals(SourceText.SEEDERS, c.get(0).kind); assertEquals("149", c.get(0).text);
        assertEquals(SourceText.SIZE, c.get(1).kind); assertEquals("1.41 GB", c.get(1).text);
        assertEquals(SourceText.SOURCE, c.get(2).kind); assertEquals("YTS", c.get(2).text);
    }

    @Test public void plainTextStaysAsLines() {
        SourceText t = SourceText.parse("1080p\n💾 1.51 GB");
        assertEquals("1080p", t.lines.get(0));
        assertEquals(SourceText.SIZE, t.chips.get(0).kind);
        assertTrue(SourceText.parse(null).lines.isEmpty());
    }

    @Test public void languageAndAudioToo() {
        SourceText t = SourceText.parse("🌐 English / Italian 🔊 5.1");
        assertEquals(SourceText.LANGUAGE, t.chips.get(0).kind);
        assertEquals("English / Italian", t.chips.get(0).text);
        assertEquals(SourceText.AUDIO, t.chips.get(1).kind);
    }

    @Test public void badgesParseVideoAudioHeavyAndDirect() throws Exception {
        StreamItem heavy = StreamItem.parse(new org.json.JSONObject()
            .put("name", "Addon 4K")
            .put("title", "Nosferatu.1922.2160p.DV.HDR10+.HEVC.TrueHD.Atmos.7.1\n💾 42 GB 👤 10")
            .put("infoHash", "abc"), "Addon");
        List<SourceText.Badge> b = SourceText.badges(heavy);
        List<String> labels = new java.util.ArrayList<>();
        List<String> heavyLabels = new java.util.ArrayList<>();
        for (SourceText.Badge x : b) { labels.add(x.label); if (x.heavy) heavyLabels.add(x.label); }
        assertTrue(labels.contains("4K"));
        assertTrue(labels.contains("DV"));
        assertTrue(labels.contains("HDR"));
        assertTrue(labels.contains("HEVC"));
        assertTrue(labels.contains("Atmos"));
        assertTrue(labels.contains("7.1"));
        assertTrue(heavyLabels.contains("TrueHD"));
        assertTrue(heavyLabels.contains("42 GB"));

        StreamItem direct = StreamItem.parse(new org.json.JSONObject()
            .put("name", "Direct 1080p")
            .put("title", "Film.1080p.DTS-HD.MA.5.1\n💾 4.2 GB")
            .put("url", "https://example.com/v.mp4"), "DirectAddon");
        List<SourceText.Badge> db = SourceText.badges(direct);
        boolean hasDirect = false, hasDtsHeavy = false, hasSizeHeavy = false;
        for (SourceText.Badge x : db) {
            if ("Direct".equals(x.label) && !x.heavy) hasDirect = true;
            if ("DTS-HD".equals(x.label) && x.heavy) hasDtsHeavy = true;
            if (x.label.contains("GB") && x.heavy) hasSizeHeavy = true;
        }
        assertTrue(hasDirect);
        assertTrue(hasDtsHeavy);
        assertFalse(hasSizeHeavy);
    }

    @Test public void showAddonHidesDuplicatePrefix() {
        assertFalse(SourceText.showAddon("Sample Addon 1080p", "Sample Addon"));
        assertFalse(SourceText.showAddon("sample addon 4k", "Sample Addon"));
        assertTrue(SourceText.showAddon("RD+ 1080p", "Sample Addon"));
        assertFalse(SourceText.showAddon("1080p", ""));
    }
}
