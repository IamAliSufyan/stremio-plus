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
}
