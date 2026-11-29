package com.ludorooms.client;

import com.ludorooms.shared.AppVersion;
import com.ludorooms.shared.Discovery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GameListTest {

    private static Discovery.GameInfo game(String name, int port, String version) {
        return new Discovery.GameInfo(name, version, port, 1, 4, false, name, "");
    }

    @Test
    @DisplayName("A game drops off the list once it stops answering")
    void staleGamesDisappear() {
        GameList list = new GameList();
        list.update("192.168.1.5", game("Ann's game", 5000, AppVersion.current()), 1000);
        list.update("192.168.1.9", game("Bob's game", 5000, AppVersion.current()), 1000);
        assertEquals(2, list.current(1000 + GameList.TIMEOUT_MS).size());

        list.update("192.168.1.9", game("Bob's game", 5000, AppVersion.current()), 5000); // Bob answers again
        List<GameList.FoundGame> later = list.current(1001 + GameList.TIMEOUT_MS);
        assertEquals(List.of("Bob's game"), later.stream().map(g -> g.info().name()).toList());
        assertTrue(list.current(5001 + GameList.TIMEOUT_MS).isEmpty());
    }

    @Test
    @DisplayName("One entry per host and port, newest answer wins, sorted by name")
    void oneEntryPerAddress() {
        GameList list = new GameList();
        list.update("10.0.0.2", game("zed's game", 5000, AppVersion.current()), 0);
        list.update("10.0.0.3", game("Amy's game", 5000, AppVersion.current()), 0);
        list.update("10.0.0.2", new Discovery.GameInfo("zed's game", AppVersion.current(), 5000, 3, 4, true, "zed's game", ""), 10);
        List<GameList.FoundGame> games = list.current(10);
        assertEquals(List.of("10.0.0.3:5000", "10.0.0.2:5000"), games.stream().map(GameList.FoundGame::address).toList());
        assertEquals(3, games.get(1).info().players());
        assertTrue(games.get(1).info().inProgress());
    }

    @Test
    @DisplayName("A host answering through two adapters is listed once, at the address it gives out")
    void oneEntryPerServer() {
        GameList list = new GameList();
        Discovery.GameInfo ann = new Discovery.GameInfo("Ann's game", AppVersion.current(), 5000, 1, 4, false,
                "server-1", "10.58.14.23");
        list.update("192.168.56.1", ann, 0); // VirtualBox adapter answered first
        list.update("10.58.14.23", ann, 1);
        list.update("192.168.56.1", ann, 2);
        List<GameList.FoundGame> games = list.current(2);
        assertEquals(1, games.size());
        assertEquals("10.58.14.23:5000", games.get(0).address());
    }

    @Test
    @DisplayName("Another app version is listed but marked incompatible")
    void versionMismatch() {
        GameList list = new GameList();
        list.update("10.0.0.2", game("old", 5000, "0.0.1"), 0);
        list.update("10.0.0.3", game("same", 5000, AppVersion.current()), 0);
        List<GameList.FoundGame> games = list.current(0);
        assertFalse(games.get(0).compatible());
        assertTrue(games.get(1).compatible());
    }
}
