package com.ludorooms.shared;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.DatagramSocket;
import java.net.StandardSocketOptions;

import static org.junit.jupiter.api.Assertions.*;

class VoiceQosTest {

    @Test
    @DisplayName("Voice packets ask for DSCP EF (46), and marking never throws")
    void marksExpeditedForwarding() throws Exception {
        assertEquals(0xB8, VoiceQos.TRAFFIC_CLASS);
        try (DatagramSocket socket = new DatagramSocket()) {
            if (VoiceQos.mark(socket)) {
                assertEquals(VoiceQos.TRAFFIC_CLASS, socket.getOption(StandardSocketOptions.IP_TOS));
            }
        }
    }
}
