package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class SourceToolsTest {
    static StreamItem s(String addon, String name, String title) throws Exception {
        return StreamItem.parse(new JSONObject().put("name", name).put("title", title).put("infoHash", "h" + name.hashCode()), addon);
    }
    static List<String> names(List<StreamItem> l) { List<String> r = new ArrayList<>(); for (StreamItem x : l) r.add(x.name); return r; }

    @Test public void factsReadSeedersSizeQuality() {
        SourceTools.Facts f = SourceTools.facts("T 2160p\nFile.mkv\n👤 42 💾 1.5 GB");
        assertEquals(42, f.seeders);
        assertEquals(1.5, f.size, 1e-9);
        assertEquals(4, f.quality);
        SourceTools.Facts g = SourceTools.facts("Name 720p\n800 MB");
        assertEquals(-1, g.seeders);
        assertEquals(800 / 1024.0, g.size, 1e-9);
        assertEquals(2, g.quality);
    }

    @Test public void sortsInsideEachAddonKeepingAddonOrder() throws Exception {
        List<StreamItem> list = Arrays.asList(
            s("A", "a1", "👤 5 💾 2 GB 1080p"),
            s("A", "a2", "👤 50 💾 1 GB 720p"),
            s("B", "b1", "👤 1 💾 9 GB 2160p"),
            s("A", "a3", "👤 50 💾 4 GB 2160p"),
            s("B", "b2", "👤 9 💾 3 GB"));
        assertEquals(Arrays.asList("a2", "a3", "a1", "b2", "b1"), names(SourceTools.sort(list, "seeders")));   // tie a2/a3 keeps addon order
        assertEquals(Arrays.asList("a3", "a1", "a2", "b1", "b2"), names(SourceTools.sort(list, "quality")));
        assertEquals(Arrays.asList("a3", "a1", "a2", "b1", "b2"), names(SourceTools.sort(list, "size-desc")));
        assertEquals(Arrays.asList("a2", "a1", "a3", "b2", "b1"), names(SourceTools.sort(list, "size-asc")));
        assertEquals(Arrays.asList("a1", "a2", "a3", "b1", "b2"), names(SourceTools.sort(list, null)));       // addon order, grouped
    }

    @Test public void filtersWidenInAGroupAndNarrowAcross() throws Exception {
        List<StreamItem> list = Arrays.asList(
            s("A", "4k-hdr", "2160p HDR 🇬🇧"),
            s("A", "4k", "2160p 🇫🇷"),
            s("A", "1080", "1080p x265"),
            s("A", "720", "720p"));
        Set<String> on = new HashSet<>(Arrays.asList("4k", "1080p"));
        assertEquals(Arrays.asList("4k-hdr", "4k", "1080"), names(SourceTools.filter(list, on, "")));
        on.add("hdr");
        assertEquals(Arrays.asList("4k-hdr"), names(SourceTools.filter(list, on, "")));
        assertEquals(Arrays.asList("4k"), names(SourceTools.filter(list, new HashSet<>(Arrays.asList("lang:🇫🇷")), "")));
        assertEquals(Arrays.asList("1080"), names(SourceTools.filter(list, new HashSet<>(), "X265 1080")));   // every word, any case
    }

    @Test public void chipsOnlyForWhatIsThere() throws Exception {
        List<StreamItem> list = Arrays.asList(s("A", "x", "2160p HDR 🇬🇧"), s("A", "y", "1080p 🇬🇧 🇫🇷"));
        List<String> ids = new ArrayList<>();
        for (SourceTools.Chip c : SourceTools.chips(list, new HashSet<>(Arrays.asList("dv")))) ids.add(c.id);
        assertEquals(Arrays.asList("4k", "1080p", "hdr", "dv", "lang:🇬🇧", "lang:🇫🇷"), ids);   // dv kept because it's on
    }

    @Test public void languageNamesMapKnownAndKeepUnknownFlags() {
        assertEquals("English", SourceTools.languageName("🇬🇧"));
        assertEquals("🇬🇧 English", SourceTools.languageLabel("🇬🇧"));
        assertEquals("🇩🇪 German", SourceTools.languageLabel("🇩🇪"));
        assertNull(SourceTools.languageName("🇦🇶"));
        assertEquals("🇦🇶", SourceTools.languageLabel("🇦🇶"));
    }

    @Test public void heavyAndQuickFilter() throws Exception {
        StreamItem big = s("A", "big", "2160p 💾 30 GB");
        StreamItem dtsx = s("A", "dtsx", "1080p DTS:X 💾 5 GB");
        StreamItem ok = s("A", "ok", "1080p 💾 3 GB");
        StreamItem direct = StreamItem.parse(new JSONObject().put("name", "dir").put("title", "720p").put("url", "https://example.com/a.mp4"), "A");
        assertTrue(SourceTools.isHeavy(big));
        assertTrue(SourceTools.isHeavy(dtsx));
        assertFalse(SourceTools.isHeavy(ok));
        assertTrue(SourceTools.isDirect(direct));
        assertFalse(SourceTools.isDirect(ok));

        List<StreamItem> all = Arrays.asList(big, dtsx, ok, direct);
        assertEquals(Arrays.asList("big"), names(SourceTools.quickFilter(all, "4k")));
        assertEquals(Arrays.asList("dtsx", "ok"), names(SourceTools.quickFilter(all, "1080p")));
        assertEquals(Arrays.asList("dir"), names(SourceTools.quickFilter(all, "direct")));
        assertEquals(4, SourceTools.quickFilter(all, "all").size());
    }

    @Test public void pickBestAvoidsHeavyAndHonorsQualityAndLanguage() throws Exception {
        StreamItem heavy4k = s("A", "heavy4k", "2160p TrueHD 💾 40 GB 👤 200 🇬🇧");
        StreamItem light1080En = s("A", "light1080En", "1080p 💾 4 GB 👤 50 🇬🇧");
        StreamItem light1080Fr = s("A", "light1080Fr", "1080p 💾 4 GB 👤 90 🇫🇷");
        StreamItem light720En = s("A", "light720En", "720p 💾 1.5 GB 👤 80 🇬🇧");

        List<StreamItem> list = Arrays.asList(heavy4k, light1080Fr, light1080En, light720En);
        // Never picks heavy4k when lighter exists, prefers English + 1080p
        assertEquals("light1080En", SourceTools.pickBest(list, "1080p", Arrays.asList("English")).name);
        // Even when 4K is preferred, avoids heavy4k because lighter sources exist
        assertEquals("light1080En", SourceTools.pickBest(list, "4k", Arrays.asList("English")).name);
        // When only heavy exists, falls back to heavy
        assertEquals("heavy4k", SourceTools.pickBest(Arrays.asList(heavy4k), "1080p", null).name);
        // Empty returns null
        assertNull(SourceTools.pickBest(new ArrayList<>(), "1080p", null));
    }
}
