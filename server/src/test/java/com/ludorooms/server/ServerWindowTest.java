package com.ludorooms.server;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ServerWindowTest {

    @Test
    @DisplayName("The server jar opens its window unless --nogui or there's no display")
    void windowOrConsole() {
        assertTrue(ChatServer.wantsWindow(new String[0], false));
        assertFalse(ChatServer.wantsWindow(new String[]{"--nogui"}, false));
        assertFalse(ChatServer.wantsWindow(new String[]{"--NOGUI"}, false));
        assertFalse(ChatServer.wantsWindow(new String[0], true), "headless: console");
    }

    @Test
    @DisplayName("The log view keeps the last lines and still writes everything through")
    void logTail() {
        ByteArrayOutputStream original = new ByteArrayOutputStream();
        LogTail tail = new LogTail(3);
        PrintStream out = tail.tee(new PrintStream(original, true, StandardCharsets.UTF_8));
        out.print("one\r\ntwo\nthr");
        assertEquals(List.of("one", "two"), tail.lines(), "a half line waits for its end");
        out.println("ee");
        out.println("four");
        assertEquals(List.of("two", "three", "four"), tail.lines());
        assertEquals("one\r\ntwo\nthree" + System.lineSeparator() + "four" + System.lineSeparator(),
                original.toString(StandardCharsets.UTF_8));
    }
}
