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
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class VoiceRelayTest {

    private static final int RECEIVE_TIMEOUT_MS = 1000;
    // long enough that a forwarded packet would have arrived on loopback
    private static final int NOTHING_ARRIVES_MS = 300;

    private VoiceRelay voiceRelay;
    private Thread relayThread;
    private InetAddress localhost;

    private static class DummyClientHandler extends ClientHandler {
        private final String mockNick;
        private final InetAddress tcpAddress;
        private Room room;
        // getCurrentRoom throws this many times first (to simulate a bug while relaying)
        private final AtomicInteger failuresLeft = new AtomicInteger();

        DummyClientHandler(String mockNick, InetAddress tcpAddress) {
            super(new Socket(), null, null, null);
            this.mockNick = mockNick;
            this.tcpAddress = tcpAddress;
        }

        void setRoom(Room room) {
            this.room = room;
        }

        @Override
        public Room getCurrentRoom() {
            if (failuresLeft.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
                throw new IllegalStateException("simulated failure");
            }
            return room;
        }

        @Override
        public String getNickname() {
            return mockNick;
        }

        @Override
        public InetAddress getRemoteAddress() {
            return tcpAddress;
        }
    }

    @BeforeEach
    void setUp() throws InterruptedException, IOException {
        localhost = InetAddress.getByName("127.0.0.1");
        voiceRelay = new VoiceRelay(0); // a free port
        relayThread = new Thread(voiceRelay, "test-voice-relay");
        relayThread.start();
        assertTrue(voiceRelay.awaitBound(2, TimeUnit.SECONDS));
        assertTrue(voiceRelay.isAvailable(), "relay bound its port");
    }

    @AfterEach
    void tearDown() {
        if (voiceRelay != null) {
            voiceRelay.stop();
        }
    }

    // waits until the relay has learned where each of these tokens' clients listen
    private void awaitAddresses(int... tokens) {
        TestClient.await(() -> java.util.Arrays.stream(tokens).allMatch(voiceRelay::knowsAddress),
                java.time.Duration.ofSeconds(2), "relay did not learn the UDP addresses");
    }

    private Room roomWith(DummyClientHandler... clients) {
        Room room = new Room("TEST01", 4, clients[0]);
        for (DummyClientHandler c : clients) {
            room.addMember(c);
            c.setRoom(room);
        }
        return room;
    }

    private void send(DatagramSocket from, int token, int seq, int audioBytes) throws IOException {
        byte[] payload = new byte[8 + audioBytes];
        ByteBuffer.wrap(payload).putInt(token).putInt(seq);
        for (int i = 8; i < payload.length; i++) {
            payload[i] = (byte) 0xAA;
        }
        from.send(new DatagramPacket(payload, payload.length, localhost, voiceRelay.getUdpPort()));
    }

    @Test
    @DisplayName("Forwarded audio carries the sender's public speaker id, never the secret token")
    void forwardsWithSpeakerId() throws IOException {
        DummyClientHandler alice = new DummyClientHandler("alice", localhost);
        DummyClientHandler bob = new DummyClientHandler("bob", localhost);
        roomWith(alice, bob);

        int aliceToken = 70707070;
        int bobToken = 80808080;
        int aliceSpeaker = voiceRelay.registerClient(aliceToken, alice);
        voiceRelay.registerClient(bobToken, bob);

        try (DatagramSocket aliceUdp = new DatagramSocket(); DatagramSocket bobUdp = new DatagramSocket()) {
            bobUdp.setSoTimeout(RECEIVE_TIMEOUT_MS);
            send(bobUdp, bobToken, 0, 0); // hello
            awaitAddresses(bobToken);

            send(aliceUdp, aliceToken, 1, 320);

            byte[] recvBuf = new byte[1024];
            DatagramPacket recvPacket = new DatagramPacket(recvBuf, recvBuf.length);
            bobUdp.receive(recvPacket);

            assertEquals(328, recvPacket.getLength());
            int header = ByteBuffer.wrap(recvBuf, 0, 4).getInt();
            assertEquals(aliceSpeaker, header);
            assertNotEquals(aliceToken, header);
            assertEquals((byte) 0xAA, recvBuf[8], "audio unchanged");
        }
    }

    @Test
    @DisplayName("A hello from another host can't take over a client's voice address")
    void helloFromOtherHostIgnored() throws IOException {
        DummyClientHandler alice = new DummyClientHandler("alice", localhost);
        // bob's TCP connection is from another machine; the packets below come from loopback
        DummyClientHandler bob = new DummyClientHandler("bob", InetAddress.getByName("10.0.0.99"));
        roomWith(alice, bob);

        int aliceToken = 70707070;
        int bobToken = 80808080;
        voiceRelay.registerClient(aliceToken, alice);
        voiceRelay.registerClient(bobToken, bob);

        try (DatagramSocket aliceUdp = new DatagramSocket(); DatagramSocket attackerUdp = new DatagramSocket()) {
            attackerUdp.setSoTimeout(NOTHING_ARRIVES_MS);
            send(attackerUdp, bobToken, 0, 0); // hello with bob's token, from the wrong host
            send(aliceUdp, aliceToken, 0, 0);
            awaitAddresses(aliceToken); // the relay handles packets in order: the bad hello is done too
            assertFalse(voiceRelay.knowsAddress(bobToken), "hello from the wrong host was not accepted");

            send(aliceUdp, aliceToken, 1, 320);

            DatagramPacket recvPacket = new DatagramPacket(new byte[1024], 1024);
            assertThrows(SocketTimeoutException.class, () -> attackerUdp.receive(recvPacket),
                    "bob's audio must not be sent to an address that didn't come from bob's host");
        }
    }

    @Test
    @DisplayName("An error on one packet drops that packet only; the relay keeps forwarding")
    void survivesAPacketError() throws IOException {
        DummyClientHandler alice = new DummyClientHandler("alice", localhost);
        DummyClientHandler bob = new DummyClientHandler("bob", localhost);
        roomWith(alice, bob);
        int aliceToken = 70707070;
        int bobToken = 80808080;
        voiceRelay.registerClient(aliceToken, alice);
        voiceRelay.registerClient(bobToken, bob);

        try (DatagramSocket aliceUdp = new DatagramSocket(); DatagramSocket bobUdp = new DatagramSocket()) {
            bobUdp.setSoTimeout(RECEIVE_TIMEOUT_MS);
            send(bobUdp, bobToken, 0, 0);
            send(aliceUdp, aliceToken, 0, 0);
            awaitAddresses(bobToken, aliceToken);

            alice.failuresLeft.set(1);
            send(aliceUdp, aliceToken, 1, 320); // relaying this one throws
            send(aliceUdp, aliceToken, 2, 320);

            DatagramPacket recv = new DatagramPacket(new byte[1024], 1024);
            bobUdp.receive(recv);
            assertEquals(2, ByteBuffer.wrap(recv.getData(), 4, 4).getInt(), "the packet after the failure arrives");
            assertTrue(voiceRelay.isAvailable());
        }
    }

    @Test
    @DisplayName("Registering again keeps the learned address and the speaker id")
    void reRegisterKeepsAddress() throws IOException {
        DummyClientHandler alice = new DummyClientHandler("alice", localhost);
        DummyClientHandler bob = new DummyClientHandler("bob", localhost);
        roomWith(alice, bob);
        int aliceToken = 70707070;
        int bobToken = 80808080;
        voiceRelay.registerClient(aliceToken, alice);
        int bobSpeaker = voiceRelay.registerClient(bobToken, bob);

        try (DatagramSocket aliceUdp = new DatagramSocket(); DatagramSocket bobUdp = new DatagramSocket()) {
            bobUdp.setSoTimeout(RECEIVE_TIMEOUT_MS);
            send(bobUdp, bobToken, 0, 0);
            send(aliceUdp, aliceToken, 0, 0);
            awaitAddresses(bobToken, aliceToken);

            // a second VOICE_REGISTER; the client sends no new hello for the same token
            assertEquals(bobSpeaker, voiceRelay.registerClient(bobToken, bob));

            send(aliceUdp, aliceToken, 1, 320);
            DatagramPacket recv = new DatagramPacket(new byte[1024], 1024);
            bobUdp.receive(recv); // times out if bob's address was forgotten
            assertEquals(328, recv.getLength());
        }
    }

    @Test
    @DisplayName("Voice is forwarded at once, even while the room is locked (game traffic can't hold it up)")
    void forwardsWhileTheRoomIsLocked() throws Exception {
        DummyClientHandler alice = new DummyClientHandler("alice", localhost);
        DummyClientHandler bob = new DummyClientHandler("bob", localhost);
        Room room = roomWith(alice, bob);
        int aliceToken = 70707070;
        int bobToken = 80808080;
        voiceRelay.registerClient(aliceToken, alice);
        voiceRelay.registerClient(bobToken, bob);

        java.lang.reflect.Field lockField = Room.class.getDeclaredField("lock");
        lockField.setAccessible(true);
        ReentrantLock roomLock = (ReentrantLock) lockField.get(room);
        java.util.concurrent.CountDownLatch held = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        Thread busyRoom = new Thread(() -> {
            roomLock.lock(); // as if a game were broadcasting under the room's lock
            try {
                held.countDown();
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                roomLock.unlock();
            }
        });
        busyRoom.start();
        try (DatagramSocket aliceUdp = new DatagramSocket(); DatagramSocket bobUdp = new DatagramSocket()) {
            assertTrue(held.await(2, TimeUnit.SECONDS));
            bobUdp.setSoTimeout(RECEIVE_TIMEOUT_MS);
            send(bobUdp, bobToken, 0, 0);
            send(aliceUdp, aliceToken, 0, 0);
            awaitAddresses(bobToken, aliceToken);

            long start = System.nanoTime();
            send(aliceUdp, aliceToken, 1, 640);
            DatagramPacket recv = new DatagramPacket(new byte[1024], 1024);
            bobUdp.receive(recv);
            long micros = (System.nanoTime() - start) / 1000;
            assertEquals(8 + 640, recv.getLength());
            assertTrue(micros < 50_000, "forwarded in " + micros + " us with the room locked");
        } finally {
            release.countDown();
            busyRoom.join(2000);
        }
    }

    @Test
    @DisplayName("Packets bigger than one frame are dropped, not forwarded cut short")
    void oversizedDropped() throws IOException {
        DummyClientHandler alice = new DummyClientHandler("alice", localhost);
        DummyClientHandler bob = new DummyClientHandler("bob", localhost);
        roomWith(alice, bob);
        int aliceToken = 70707070;
        int bobToken = 80808080;
        voiceRelay.registerClient(aliceToken, alice);
        voiceRelay.registerClient(bobToken, bob);

        try (DatagramSocket aliceUdp = new DatagramSocket(); DatagramSocket bobUdp = new DatagramSocket()) {
            bobUdp.setSoTimeout(NOTHING_ARRIVES_MS);
            send(bobUdp, bobToken, 0, 0);
            send(aliceUdp, aliceToken, 0, 0);
            awaitAddresses(bobToken, aliceToken);

            send(aliceUdp, aliceToken, 1, 2000);

            DatagramPacket recv = new DatagramPacket(new byte[4096], 4096);
            assertThrows(SocketTimeoutException.class, () -> bobUdp.receive(recv));
        }
    }

    @Test
    @DisplayName("If the UDP port is taken, the relay reports itself unavailable")
    void bindFailureMeansUnavailable() throws Exception {
        try (DatagramSocket squatter = new DatagramSocket()) {
            VoiceRelay blocked = new VoiceRelay(squatter.getLocalPort());
            Thread t = new Thread(blocked, "blocked-relay");
            t.start();
            assertTrue(blocked.awaitBound(2, TimeUnit.SECONDS));
            t.join(2000);
            assertFalse(blocked.isAvailable());
        }
    }

    @Test
    @DisplayName("VOICE_USERS lists speaker ids, not tokens")
    void voiceUsersHasNoTokens() {
        ClientHandler alice = new ClientHandler(new Socket(), null, null, null) {
            @Override
            public String getNickname() {
                return "alice";
            }

            @Override
            public int getVoiceToken() {
                return 70707070;
            }

            @Override
            public int getSpeakerId() {
                return 3;
            }
        };
        Room room = new Room("TEST01", 4, alice);
        room.addMember(alice);

        assertEquals("3:alice", room.getVoiceUsersMapString());
    }

    @Test
    @DisplayName("Tokens never collide: a token already in use (or 0) is drawn again")
    void tokensAreUnique() {
        // not started: register() doesn't need the socket
        int[] draws = {0, 42, 42, 42, 0, 7};
        int[] next = {0};
        VoiceRelay relay = new VoiceRelay(0, () -> draws[next[0]++]);

        VoiceRelay.Registration a = relay.register(new DummyClientHandler("alice", localhost));
        VoiceRelay.Registration b = relay.register(new DummyClientHandler("bob", localhost));

        assertEquals(42, a.token());
        assertEquals(7, b.token(), "42 was taken and 0 means 'no voice', so bob gets the next free one");
        assertNotEquals(a.speakerId(), b.speakerId());
    }

    @Test
    @DisplayName("Same-host check: loopback v4 and v6 match, different IPs don't")
    void sameHostCheck() throws IOException {
        InetAddress v4 = InetAddress.getByName("127.0.0.1");
        InetAddress v6 = InetAddress.getByName("::1");
        InetAddress lan = InetAddress.getByName("192.168.1.20");
        InetAddress other = InetAddress.getByName("192.168.1.21");

        assertTrue(VoiceRelay.isSameHost(v4, v6));
        assertTrue(VoiceRelay.isSameHost(lan, InetAddress.getByName("192.168.1.20")));
        assertFalse(VoiceRelay.isSameHost(other, lan));
        assertFalse(VoiceRelay.isSameHost(v4, lan));
        assertFalse(VoiceRelay.isSameHost(v4, null));
    }
}
