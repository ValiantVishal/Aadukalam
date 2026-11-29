package com.ludorooms.client;

import com.ludorooms.server.DiscoveryResponder;
import com.ludorooms.shared.AppVersion;
import com.ludorooms.shared.Discovery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DiscoveryBrowserTest {

    private static final long WAIT_MS = 5000;

    @Test
    @DisplayName("The Join list finds a hosting server and shows what it says about itself")
    void findsAResponder() throws Exception {
        Discovery.GameInfo info = new Discovery.GameInfo("Ann's game", AppVersion.current(), 5000, 2, 4, false, "s1", "");
        DiscoveryResponder responder = new DiscoveryResponder(0, () -> info);
        responder.bind();
        Thread t = new Thread(responder, "test-discovery");
        t.setDaemon(true);
        t.start();

        GameList games = new GameList();
        DiscoveryBrowser browser = new DiscoveryBrowser(games, responder.getPort());
        browser.addTarget(InetAddress.getLoopbackAddress());
        browser.start();
        try {
            long deadline = System.currentTimeMillis() + WAIT_MS;
            List<GameList.FoundGame> found = games.current(System.currentTimeMillis());
            while (found.isEmpty() && System.currentTimeMillis() < deadline) {
                Thread.onSpinWait();
                found = games.current(System.currentTimeMillis());
            }
            assertFalse(found.isEmpty(), "the game was found");
            assertEquals(info, found.get(0).info());
            assertTrue(found.get(0).compatible());
        } finally {
            browser.stop();
            responder.stop();
        }
        assertFalse(browser.isRunning());
        assertFalse(responder.isRunning());
    }
}
