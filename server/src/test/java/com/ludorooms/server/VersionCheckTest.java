package com.ludorooms.server;

import com.ludorooms.shared.AppVersion;
import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class VersionCheckTest {

    private TestServer testServer;

    @BeforeEach
    void startServer() {
        testServer = new TestServer();
    }

    @AfterEach
    void stopServer() {
        testServer.close();
    }

    @Test
    @DisplayName("Another app version is refused with both versions in the message")
    void otherVersionRefused() throws IOException {
        try (TestClient c = testServer.connect()) {
            c.send("NICK|bob|0.0.1");
            String err = c.readUntil(Protocol.CMD_ERR);
            assertEquals(Protocol.CMD_ERR + "|Version mismatch: host has " + AppVersion.display(AppVersion.current())
                    + ", you have 0.0.1. Install the same version to play together.", err);

            // not registered: the same name works with the right version
            c.send("NICK|bob|" + AppVersion.current());
            assertTrue(c.readUntil(Protocol.CMD_OK).contains("Welcome bob"));
        }
    }

    @Test
    @DisplayName("The same version, with or without -SNAPSHOT, and no version at all are accepted")
    void sameVersionAccepted() throws IOException {
        try (TestClient a = testServer.connect(); TestClient b = testServer.connect(); TestClient c = testServer.connect()) {
            a.send("NICK|amy|" + AppVersion.display(AppVersion.current()));
            assertTrue(a.readUntil(Protocol.CMD_OK).contains("Welcome amy"));
            b.send("NICK|ben|" + AppVersion.display(AppVersion.current()) + "-SNAPSHOT");
            assertTrue(b.readUntil(Protocol.CMD_OK).contains("Welcome ben"));
            c.send("NICK|cal");
            assertTrue(c.readUntil(Protocol.CMD_OK).contains("Welcome cal"));
        }
    }
}
