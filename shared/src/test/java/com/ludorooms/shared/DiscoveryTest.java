package com.ludorooms.shared;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class DiscoveryTest {

    private static Optional<Discovery.GameInfo> decode(String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        return Discovery.decode(b, b.length);
    }

    @Test
    @DisplayName("A reply round-trips: name, version, port, players, capacity, in progress")
    void replyRoundTrip() {
        Discovery.GameInfo info = new Discovery.GameInfo("Ann's game", "1.2.0", 5010, 3, 4, true, "a1b2", "192.168.1.5");
        byte[] packet = Discovery.encode(info);
        assertEquals("AADUKALAM_GAME|1|Ann's game|1.2.0|5010|3|4|1|a1b2|192.168.1.5", new String(packet, StandardCharsets.UTF_8));
        assertEquals(Optional.of(info), Discovery.decode(packet, packet.length));
    }

    @Test
    @DisplayName("Names can't add fields, and long names are cut")
    void nameIsSanitized() {
        Discovery.GameInfo info = new Discovery.GameInfo("a|b\nc" + "x".repeat(80), "1.0.0", 5000, 1, 4, false, "id", "");
        Discovery.GameInfo back = Discovery.decode(Discovery.encode(info), Discovery.encode(info).length).orElseThrow();
        assertFalse(back.name().contains("|"));
        assertEquals(Discovery.MAX_NAME_LENGTH, back.name().length());
        assertEquals(5000, back.tcpPort());
    }

    @Test
    @DisplayName("Malformed, foreign or oversized packets are ignored")
    void malformedIgnored() {
        assertTrue(decode("").isEmpty());
        assertTrue(decode("HELLO").isEmpty());
        assertTrue(decode("AADUKALAM_GAME|2|name|1.0|5000|1|4|0|id|ip").isEmpty(), "other format version");
        assertTrue(decode("AADUKALAM_GAME|1|name|1.0|5000|1|4|0|id").isEmpty(), "missing field");
        assertTrue(decode("AADUKALAM_GAME|1|name|1.0|port|1|4|0|id|ip").isEmpty(), "not a number");
        assertTrue(decode("AADUKALAM_GAME|1|name|1.0|70000|1|4|0|id|ip").isEmpty(), "port out of range");
        assertTrue(decode("AADUKALAM_GAME|1||1.0|5000|1|4|0|id|ip").isEmpty(), "no name");
        assertTrue(decode("AADUKALAM_GAME|1|n|1.0|5000|-1|4|0|id|ip").isEmpty(), "negative players");
        assertTrue(decode("AADUKALAM_GAME|1|n|1.0|5000|1|4|0|id|ip" + " ".repeat(600)).isEmpty(), "too long");
        assertTrue(Discovery.decode(null, 0).isEmpty());
    }

    @Test
    @DisplayName("Only the exact query counts as a query")
    void query() {
        byte[] q = Discovery.query();
        assertTrue(Discovery.isQuery(q, q.length));
        byte[] other = "AADUKALAM_DISCOVER|2".getBytes(StandardCharsets.UTF_8);
        assertFalse(Discovery.isQuery(other, other.length));
        assertFalse(Discovery.isQuery(q, 0));
    }
}
