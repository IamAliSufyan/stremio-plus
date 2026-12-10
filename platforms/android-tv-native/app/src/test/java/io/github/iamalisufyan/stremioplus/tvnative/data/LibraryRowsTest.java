package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class LibraryRowsTest {
    static LibraryItem item(String id, String type, boolean removed, boolean temp, long mtime) throws Exception {
        return LibraryItem.parse(new JSONObject().put("_id", id).put("type", type).put("name", id)
            .put("removed", removed).put("temp", temp).put("_mtime", mtime));
    }

    @Test public void libraryRowsByTypeNewestFirstWithoutRemoved() throws Exception {
        List<LibraryItem> lib = new ArrayList<>();
        lib.add(item("s1", "series", false, false, 10));
        lib.add(item("m1", "movie", false, false, 5));
        lib.add(item("m2", "movie", false, false, 20));
        lib.add(item("gone", "movie", true, false, 30));
        lib.add(item("watchedOnly", "movie", true, true, 40));
        lib.add(item("c1", "channel", false, false, 1));
        List<HomeRows.Row> rows = LibraryRows.from(lib);
        assertEquals(3, rows.size());
        assertEquals("Movies", rows.get(0).title);
        assertEquals("m2", rows.get(0).items.get(0).id);
        assertEquals("m1", rows.get(0).items.get(1).id);
        assertEquals(2, rows.get(0).items.size());
        assertEquals("Series", rows.get(1).title);
        assertEquals("channel", rows.get(2).title);
    }

    @Test public void emptyLibraryHasNoRows() {
        assertTrue(LibraryRows.from(new ArrayList<>()).isEmpty());
    }
}
