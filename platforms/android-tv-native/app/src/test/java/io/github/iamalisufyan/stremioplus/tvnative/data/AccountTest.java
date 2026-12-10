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
        assertNull(Account.parseCreate(new JSONObject("{\"result\":{}}")));
    }

    @Test public void readReturnsKeyOnlyWhenPresent() throws Exception {
        assertEquals("k1", Account.parseRead(new JSONObject("{\"result\":{\"authKey\":\"k1\"}}")));
        assertNull(Account.parseRead(new JSONObject("{\"error\":{\"code\":101}}")));
        assertNull(Account.parseRead(new JSONObject("{\"result\":{\"authKey\":\"\"}}")));
    }
}
