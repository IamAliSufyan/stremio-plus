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
}
