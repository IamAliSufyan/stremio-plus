package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ReviewFixesTest {
    private static LibraryItem item(String id, double offset) throws Exception {
        return LibraryItem.parse(new JSONObject("{\"_id\":\"" + id + "\",\"type\":\"movie\",\"name\":\"" + id + "\",\"state\":{\"timeOffset\":" + offset + "}}"));
    }

    /** Leaving the player: the library the screens read is updated at once, before the network save. */
    @Test public void replaceUpdatesOneItemAndKeepsTheRest() throws Exception {
        List<LibraryItem> lib = new ArrayList<>(Arrays.asList(item("a", 10), item("b", 20)));
        List<LibraryItem> out = LibraryItem.replace(lib, item("a", 99));
        assertEquals(2, out.size());
        assertEquals(99, out.get(0).timeOffset, 0);
        assertEquals("b", out.get(1).id);
        assertEquals(10, lib.get(0).timeOffset, 0);          // the old list isn't changed (other threads may read it)
        assertEquals(3, LibraryItem.replace(lib, item("c", 1)).size());
    }

    /** Continue watching refreshed while focused: focus goes back to the same title. */
    @Test public void rowFindsTitleById() {
        MetaItem x = new MetaItem("x", "movie", "X", null, null, null, null, null, null, null);
        MetaItem y = new MetaItem("y", "movie", "Y", null, null, null, null, null, null, null);
        HomeRows.Row r = new HomeRows.Row("Continue watching", Arrays.asList(x, y), null);
        assertEquals(1, r.indexOf("y"));
        assertEquals(-1, r.indexOf("z"));
    }
}
