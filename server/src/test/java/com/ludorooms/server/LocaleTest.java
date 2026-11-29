package com.ludorooms.server;

import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.Socket;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LocaleTest {

    @Test
    @DisplayName("Commands work on a Turkish-locale server ('ping' must not become 'PİNG')")
    void commandsIgnoreDefaultLocale() {
        Locale before = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            List<String> sent = new CopyOnWriteArrayList<>();
            ClientHandler handler = new ClientHandler(new Socket(), null, null, null) {
                @Override
                public void sendMessage(String msg) {
                    sent.add(msg);
                }
            };

            handler.processCommandLine("ping");

            assertEquals(List.of(Protocol.CMD_PONG), sent);
        } finally {
            Locale.setDefault(before);
        }
    }
}
