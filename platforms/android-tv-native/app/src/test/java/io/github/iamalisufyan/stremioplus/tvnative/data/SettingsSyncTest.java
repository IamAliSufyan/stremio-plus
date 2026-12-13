package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SettingsSyncTest {
    @Test public void keysAndAddressesStayOnTheTv() {
        for (String k : Arrays.asList("authKey", "server", "feature.speed:blur", "feature.", "downloads.folder", "discover.type", "synced.t"))
            assertFalse(k, SettingsSync.syncs(k));
        for (String k : Arrays.asList("feature.badges", "theme", "homeRows", "sources.sort", "library.sort")) assertTrue(k, SettingsSync.syncs(k));
    }

    @Test public void nothingPrivateIsWritten() {
        Map<String, Object> p = new HashMap<>();
        p.put("authKey", "secret-key");
        p.put("server", "http://secret-host:11470/");
        p.put("theme", "ocean");
        String out = SettingsSync.record(SettingsSync.toSettings(p, null), 5, null).toString() + SettingsSync.toSettings(p, null);
        assertFalse(out.contains("secret"));
        assertEquals("ocean", SettingsSync.toSettings(p, null).optString("imdbmod.theme"));
    }

    @Test public void choicesGoThereAndBack() {
        Map<String, Object> p = new HashMap<>();
        p.put("feature.badges", false);
        p.put("discover.sort", true);
        p.put("discover.watched", "hide");
        p.put("sources.sort", "quality");
        p.put("sources.filters", "1080p\nhdr");
        p.put("player.night", true);
        p.put("player.voice", false);
        p.put("theme", "rose");
        p.put("library.sort", true);
        Map<String, Object> back = SettingsSync.toPrefs(SettingsSync.toSettings(p, null));
        assertEquals(p, back);
    }

    @Test public void clearingTheSortIsAChoiceToo() {
        Map<String, Object> p = new HashMap<>();
        p.put("sources.sort", "");
        assertEquals("", SettingsSync.toSettings(p, null).optString("imdbmod.sourceSort", "none"));
        assertEquals("", SettingsSync.toPrefs(SettingsSync.toSettings(p, null)).get("sources.sort"));
    }

    @Test public void whatThisAppDoesNotKnowIsKept() throws Exception {
        JSONObject base = new JSONObject().put("menuBarIcon", true).put("imdbmod.localFiles", "1")
            .put("imdbmod.features", "{\"badges\":true,\"speed:blur\":false,\"newThing\":true}")
            .put("imdbmod.libraryFilter", "{\"genre\":\"Drama\",\"sort\":false}");
        Map<String, Object> p = new HashMap<>();
        p.put("feature.badges", false);
        p.put("library.sort", true);
        JSONObject out = SettingsSync.toSettings(p, base);
        assertTrue(out.getBoolean("menuBarIcon"));
        assertEquals("1", out.getString("imdbmod.localFiles"));
        JSONObject f = new JSONObject(out.getString("imdbmod.features"));
        assertFalse(f.getBoolean("badges"));
        assertFalse(f.getBoolean("speed:blur"));
        assertTrue(f.getBoolean("newThing"));
        assertEquals("Drama", new JSONObject(out.getString("imdbmod.libraryFilter")).getString("genre"));
        assertFalse(SettingsSync.toPrefs(base).containsKey("feature.speed:blur"));
    }

    @Test public void homeRowsKeepEachAppsTitles() throws Exception {
        JSONObject base = new JSONObject().put("imdbmod.boardRows",
            "{\"order\":[\"Popular - Series\",\"Popular - Movie\",\"Only on the Mac - Other\"],\"hidden\":[\"New - Movie\"]}");
        RowPrefs lite = RowPrefs.parse((String) SettingsSync.toPrefs(base).get("homeRows"));
        assertEquals(Arrays.asList("Popular · Series", "Popular · Movies", "Only on the Mac · Other"), lite.order);
        assertEquals(Arrays.asList("New · Movies"), lite.hidden);
        List<String> here = Arrays.asList("Popular · Movies", "Popular · Series", "New · Movies", "Featured · Movies");
        lite.move(here, 0, 1);
        Map<String, Object> p = new HashMap<>();
        p.put("homeRows", lite.toJson());
        RowPrefs web = RowPrefs.parse(SettingsSync.toSettings(p, base).getString("imdbmod.boardRows"));
        assertEquals(Arrays.asList("Popular - Movie", "Popular - Series", "New - Movie", "Featured - Movie", "Only on the Mac - Other"), web.order);
        assertEquals(Arrays.asList("New - Movie"), web.hidden);
    }

    @Test public void brokenValuesAreLeftOut() throws Exception {
        JSONObject s = new JSONObject().put("imdbmod.features", "not json").put("imdbmod.theme", "pink").put("imdbmod.watchedFilter", "x")
            .put("imdbmod.sourceFilters", "{").put("imdbmod.sourceSort", "[\"size-desc\",\"seeders\"]").put("imdbmod.boardRows", "");
        Map<String, Object> out = SettingsSync.toPrefs(s);
        assertEquals(1, out.size());
        assertEquals("size-desc", out.get("sources.sort"));
        assertTrue(SettingsSync.toPrefs(null).isEmpty());
    }

    @Test public void theItemIsHiddenAndReadsBack() throws Exception {
        JSONObject settings = new JSONObject().put("imdbmod.theme", "teal").put("note", "é ★");
        JSONObject item = SettingsSync.record(settings, 1765300000000L, "2025-01-01T00:00:00Z");
        assertEquals("2025-01-01T00:00:00Z", item.getString("_ctime"));
        assertTrue(item.getBoolean("removed"));
        assertTrue(ContinueWatching.from(Arrays.asList(LibraryItem.parse(item)), 9).isEmpty());
        JSONObject data = SettingsSync.read(item);
        assertEquals(1765300000000L, data.getLong("t"));
        assertEquals("é ★", data.getJSONObject("settings").getString("note"));
        assertNull(SettingsSync.read(null));
        assertNull(SettingsSync.read(new JSONObject().put("poster", "https://x.test/a.jpg")));
        assertNull(SettingsSync.read(new JSONObject().put("poster", "data:application/json;base64,!!!")));
    }

    @org.junit.Test public void accountWinsTheFirstTimeThenOnlyChangesAreSent() {
        java.util.Map<String, Object> mine = new java.util.HashMap<>(), theirs = new java.util.HashMap<>();
        mine.put("theme", "stremio"); mine.put("player.night", true); mine.put("library.sort", true);
        theirs.put("theme", "ocean"); theirs.put("library.sort", true); theirs.put("discover.sort", true);
        java.util.Set<String> changed = new java.util.HashSet<>(java.util.Collections.singleton("theme"));
        // First time: the account's theme stays, even though it was changed here.
        java.util.Map<String, Object> send = SettingsSync.toSend(mine, theirs, true, changed);
        org.junit.Assert.assertEquals(java.util.Collections.singletonMap("player.night", true), send);
        java.util.Map<String, Object> take = SettingsSync.toTake(mine, theirs, send);
        org.junit.Assert.assertEquals("ocean", take.get("theme"));
        org.junit.Assert.assertEquals(2, take.size());
        // Later: only the theme changed here, so only it is sent, and another device's new choice is still taken.
        send = SettingsSync.toSend(mine, theirs, false, changed);
        org.junit.Assert.assertEquals(java.util.Collections.singletonMap("theme", "stremio"), send);
        org.junit.Assert.assertEquals(java.util.Collections.singletonMap("discover.sort", true), SettingsSync.toTake(mine, theirs, send));
        // An account without settings gets everything.
        org.junit.Assert.assertEquals(mine, SettingsSync.toSend(mine, null, true, changed));
    }
}
