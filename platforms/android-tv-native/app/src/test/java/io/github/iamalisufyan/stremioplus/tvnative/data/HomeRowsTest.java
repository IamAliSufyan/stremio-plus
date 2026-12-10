package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class HomeRowsTest {
    static final String ADDON = "{\"addons\":[{\"transportUrl\":\"https://a.test/manifest.json\",\"manifest\":{\"id\":\"a\",\"name\":\"A\","
        + "\"resources\":[\"catalog\"],\"types\":[\"movie\"],\"catalogs\":["
        + "{\"type\":\"movie\",\"id\":\"broken\",\"name\":\"Broken\"},"
        + "{\"type\":\"movie\",\"id\":\"empty\",\"name\":\"Empty\"},"
        + "{\"type\":\"movie\",\"id\":\"search\",\"name\":\"Search\",\"extra\":[{\"name\":\"search\",\"isRequired\":true}]},"
        + "{\"type\":\"movie\",\"id\":\"good\",\"name\":\"Good\"}]}}]}";

    static class FakeApi extends Api {
        final List<String> asked = Collections.synchronizedList(new ArrayList<>());
        FakeApi() { super("k"); }
        @Override public List<MetaItem> catalog(Addon a, Addon.Catalog c, int timeoutMs) throws IOException {
            asked.add(c.id);
            if (c.id.equals("broken")) throw new IOException("down");
            List<MetaItem> l = new ArrayList<>();
            if (c.id.equals("good")) for (int i = 0; i < 3; i++) l.add(new MetaItem("tt" + i, "movie", "M" + i, null, null, null, null, null, null, null));
            return l;
        }
        @Override public List<MetaItem> search(Addon a, Addon.Catalog c, String query, int timeoutMs) {
            asked.add(c.id + "?" + query);
            List<MetaItem> l = new ArrayList<>();
            l.add(new MetaItem("tt9", "movie", "Found", null, null, null, null, null, null, null));
            return l;
        }
    }

    @Test public void homeRowsSkipFailedCatalogs() throws Exception {
        FakeApi api = new FakeApi();
        List<HomeRows.Row> rows = HomeRows.load(api, Addon.parseCollection(new JSONObject(ADDON)));
        assertEquals(1, rows.size());
        assertEquals("Good · Movies", rows.get(0).title);
        assertEquals(3, rows.get(0).items.size());
    }

    @Test public void homeRowsSkipCatalogsWithRequiredExtra() throws Exception {
        FakeApi api = new FakeApi();
        HomeRows.load(api, Addon.parseCollection(new JSONObject(ADDON)));
        assertFalse(api.asked.contains("search"));
        assertEquals(3, api.asked.size());
    }

    @Test public void searchAsksOnlyCatalogsThatTakeASearch() throws Exception {
        FakeApi api = new FakeApi();
        List<HomeRows.Row> rows = HomeRows.search(api, Addon.parseCollection(new JSONObject(ADDON)), "night of");
        assertEquals(Collections.singletonList("search?night of"), api.asked);
        assertEquals(1, rows.size());
        assertEquals("A · Movies", rows.get(0).title);
        assertEquals("Found", rows.get(0).items.get(0).name);
    }

    @Test public void searchAddressFollowsStremio() throws Exception {
        Addon a = Addon.parseCollection(new JSONObject(ADDON)).get(0);
        assertEquals("https://a.test/catalog/movie/search/search=night%20of%20the.json",
            Api.catalogUrl(a, a.catalogs.get(2), "night of the"));
        assertEquals("https://a.test/catalog/movie/good.json", Api.catalogUrl(a, a.catalogs.get(3), null));
    }

    @Test public void catalogWithNullNameUsesItsId() throws Exception {
        String json = "{\"addons\":[{\"transportUrl\":\"https://b.test/manifest.json\",\"manifest\":{\"id\":\"b\",\"name\":\"B\","
            + "\"resources\":[\"catalog\"],\"types\":[\"movie\"],\"catalogs\":[{\"type\":\"movie\",\"id\":\"top\",\"name\":null}]}}]}";
        Addon b = Addon.parseCollection(new JSONObject(json)).get(0);
        assertEquals("top", b.catalogs.get(0).name);
    }
}
