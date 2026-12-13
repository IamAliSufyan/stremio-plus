package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

public class AccountTest {
    @Test public void parsesLinkCode() throws Exception {
        Account.LinkCode c = Account.parseCreate(new JSONObject("{\"result\":{\"code\":\"ABCD\",\"link\":\"https://link.stremio.com/ABCD\",\"qrcode\":\"https://link.stremio.com/qr/ABCD.png\"}}"));
        assertEquals("ABCD", c.code);
        assertEquals("link.stremio.com/ABCD", c.link);
        assertEquals("https://link.stremio.com/qr/ABCD.png", c.qrUrl);
        assertEquals(0, c.expiresAtMs);
        assertNull(Account.parseCreate(new JSONObject("{\"result\":{}}")));
    }

    @Test public void parsesRealExpiryWhenPresent() throws Exception {
        Account.LinkCode iso = Account.parseCreate(new JSONObject(
            "{\"result\":{\"code\":\"WXYZ\",\"link\":\"https://link.stremio.com/WXYZ\",\"expiresAt\":\"2026-12-14T12:00:00Z\"}}"), 0);
        assertTrue(iso.expiresAtMs > 0);
        Account.LinkCode ttl = Account.parseCreate(new JSONObject(
            "{\"result\":{\"code\":\"WXYZ\",\"link\":\"https://link.stremio.com/WXYZ\",\"ttl\":300}}"), 1_000_000L);
        assertEquals(1_300_000L, ttl.expiresAtMs);
    }

    @Test public void readReturnsKeyOnlyWhenPresent() throws Exception {
        assertEquals("k1", Account.parseRead(new JSONObject("{\"result\":{\"authKey\":\"k1\"}}")));
        assertNull(Account.parseRead(new JSONObject("{\"error\":{\"code\":101}}")));
        assertNull(Account.parseRead(new JSONObject("{\"result\":{\"authKey\":\"\"}}")));
    }
}
