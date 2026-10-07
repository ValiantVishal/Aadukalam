package com.ludorooms.server;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.*;

class VoiceRelayTest {

    private VoiceRelay voiceRelay;
    private int udpPort = 5557;
    private Thread relayThread;

    private static class DummyClientHandler extends ClientHandler {
        private final String mockNick;
        private Room room;

        public DummyClientHandler(String mockNick) {
            super(new Socket(), null, null, null);
            this.mockNick = mockNick;
        }

        public void setRoom(Room room) {
            this.room = room;
        }

        @Override
        public Room getCurrentRoom() {
            return room;
        }

        @Override
        public String getNickname() {
            return mockNick;
        }
    }

    @BeforeEach
    void setUp() throws InterruptedException {
        voiceRelay = new VoiceRelay(udpPort);
        relayThread = new Thread(voiceRelay, "test-voice-relay");
        relayThread.start();
        Thread.sleep(150); // Allow socket to bind
    }

    @AfterEach
    void tearDown() {
        if (voiceRelay != null) {
            voiceRelay.stop();
        }
    }

    @Test
    @DisplayName("VoiceRelay should learn client UDP address and forward audio packets to room member")
    void testVoiceRelayForwarding() throws IOException {
        DummyClientHandler client1 = new DummyClientHandler("alice");
        DummyClientHandler client2 = new DummyClientHandler("bob");

        Room room = new Room("TEST01", 4, client1);
        room.addMember(client1);
        room.addMember(client2);
        client1.setRoom(room);
        client2.setRoom(room);

        int token1 = 1001;
        int token2 = 1002;

        voiceRelay.registerClient(token1, client1);
        voiceRelay.registerClient(token2, client2);

        InetAddress localhost = InetAddress.getByName("127.0.0.1");

        try (DatagramSocket socket1 = new DatagramSocket();
             DatagramSocket socket2 = new DatagramSocket()) {

            socket2.setSoTimeout(1000);

            // Client 2 sends "hello" packet to register UDP port
            byte[] helloPayload2 = new byte[8];
            ByteBuffer.wrap(helloPayload2).putInt(token2).putInt(0);
            DatagramPacket hello2 = new DatagramPacket(helloPayload2, helloPayload2.length, localhost, udpPort);
            socket2.send(hello2);

            // Small delay to allow relay to learn socket2 address
            try { Thread.sleep(50); } catch (InterruptedException ignored) {}

            // Client 1 sends audio packet: [4 bytes token1][4 bytes seq=1][320 bytes dummy audio]
            byte[] audioPayload1 = new byte[328];
            ByteBuffer.wrap(audioPayload1).putInt(token1).putInt(1);
            for (int i = 8; i < 328; i++) {
                audioPayload1[i] = (byte) 0xAA;
            }

            DatagramPacket audioPacket1 = new DatagramPacket(audioPayload1, audioPayload1.length, localhost, udpPort);
            socket1.send(audioPacket1);

            // Client 2 should receive forwarded packet
            byte[] recvBuf = new byte[1024];
            DatagramPacket recvPacket = new DatagramPacket(recvBuf, recvBuf.length);
            socket2.receive(recvPacket);

            assertEquals(328, recvPacket.getLength());
            int recvToken = ByteBuffer.wrap(recvBuf, 0, 4).getInt();
            assertEquals(token1, recvToken, "Forwarded packet should carry sender's voiceToken");
        }
    }
}
