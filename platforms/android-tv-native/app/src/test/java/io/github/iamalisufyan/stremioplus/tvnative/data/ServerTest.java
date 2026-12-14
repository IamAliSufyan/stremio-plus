package io.github.iamalisufyan.stremioplus.tvnative.data;

import static org.junit.Assert.*;

import org.junit.Test;

public class ServerTest {
    @Test public void serverCheckTimesOut() {
        long start = System.currentTimeMillis();
        assertFalse(Server.check("http://10.255.255.1:11470/", 500));
        assertTrue(System.currentTimeMillis() - start < 1500);
    }

    @Test public void normalisesAddress() {
        assertEquals("http://192.0.2.5:11470/", Server.normalise("192.0.2.5"));
        assertEquals("http://192.0.2.5:11470/", Server.normalise("http://192.0.2.5:11470"));
        assertEquals("https://box.test:8443/", Server.normalise("https://box.test:8443/"));
    }
}
