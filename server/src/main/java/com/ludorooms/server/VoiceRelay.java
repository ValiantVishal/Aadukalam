package com.ludorooms.server;

import com.ludorooms.shared.ConfigLoader;
import com.ludorooms.shared.VoiceQos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntSupplier;
import java.util.concurrent.locks.ReentrantLock;

/**
 * UDP voice relay. Clients send [int token][int seq][audio]; the token is secret, only its
 * owner gets it (VOICE_READY). Forwarded packets are [int speakerId][int seq][audio], where
 * speakerId is the public id that VOICE_USERS maps to a nickname.
 *
 * A packet with seq 0 and no audio is a "hello": it tells us which address the
 * client's UDP socket shows up as (NAT changes it), so we know where to forward to.
 * An address is only learned from the same IP as the client's TCP connection.
 * Audio is forwarded to everyone else in the sender's room who registered voice.
 */
public class VoiceRelay implements Runnable {

    // instead of synchronized: on Java 21 a virtual thread blocked on a monitor pins its
    // carrier thread, a ReentrantLock doesn't
    private final ReentrantLock lock = new ReentrantLock();

    private static final Logger logger = LoggerFactory.getLogger(VoiceRelay.class);
    private static final int BUFFER_SIZE = 1024; // bigger than any valid packet, so oversize ones show up as such
    private static final int HEADER_BYTES = 8;
    private static final int DEFAULT_FRAME_BYTES = 640; // 20 ms of 16 kHz 16-bit mono PCM
    private static final SecureRandom RANDOM = new SecureRandom();

    private final int udpPort;
    private final int maxPacketBytes = HEADER_BYTES + ConfigLoader.getInt("audio.frame.bytes", DEFAULT_FRAME_BYTES);
    private final IntSupplier tokenSource;
    private final Map<Integer, VoiceClientInfo> registeredClients = new ConcurrentHashMap<>();
    private final AtomicInteger nextSpeakerId = new AtomicInteger(1);
    private final CountDownLatch bindDone = new CountDownLatch(1);
    private volatile DatagramSocket socket;
    private volatile boolean running = true;

    public static class VoiceClientInfo {
        private final int speakerId;
        private final ClientHandler clientHandler;
        private volatile InetSocketAddress udpAddress;

        public VoiceClientInfo(int speakerId, ClientHandler clientHandler) {
            this.speakerId = speakerId;
            this.clientHandler = clientHandler;
        }

        public int getSpeakerId() {
            return speakerId;
        }

        public ClientHandler getClientHandler() {
            return clientHandler;
        }

        public InetSocketAddress getUdpAddress() {
            return udpAddress;
        }

        public void setUdpAddress(InetSocketAddress udpAddress) {
            this.udpAddress = udpAddress;
        }
    }

    /** A new voice registration: the secret token for the client, the public id for the room. */
    public record Registration(int token, int speakerId) {
    }

    public VoiceRelay(int udpPort) {
        this(udpPort, () -> RANDOM.nextInt(1, Integer.MAX_VALUE));
    }

    // tests pass a source that repeats itself to check collisions
    VoiceRelay(int udpPort, IntSupplier tokenSource) {
        this.udpPort = udpPort;
        this.tokenSource = tokenSource;
    }

    // the bound port once running: differs from the configured one when that was 0 (tests)
    public int getUdpPort() {
        DatagramSocket s = socket;
        return s != null ? s.getLocalPort() : udpPort;
    }

    // tests: true once a hello (or first packet) has told us where this token's client listens
    boolean knowsAddress(int voiceToken) {
        VoiceClientInfo info = registeredClients.get(voiceToken);
        return info != null && info.getUdpAddress() != null;
    }

    // picks a token nobody holds right now; putIfAbsent makes check-and-claim one step
    public Registration register(ClientHandler clientHandler) {
        int speakerId = nextSpeakerId.getAndIncrement();
        VoiceClientInfo info = new VoiceClientInfo(speakerId, clientHandler);
        int token;
        do {
            token = tokenSource.getAsInt();
        } while (token == 0 || registeredClients.putIfAbsent(token, info) != null);
        logger.debug("Registered voice for client {} (speaker {})", clientHandler.getNickname(), speakerId);
        return new Registration(token, speakerId);
    }

    // Registers under a token the client already has; returns the public speaker id.
    // A repeat VOICE_REGISTER keeps the learned UDP address: the client doesn't send a new
    // hello for the same token, so forgetting it would cut off its incoming audio.
    public int registerClient(int voiceToken, ClientHandler clientHandler) {
        VoiceClientInfo info = registeredClients.compute(voiceToken, (k, old) ->
                old != null && old.getClientHandler() == clientHandler
                        ? old
                        : new VoiceClientInfo(nextSpeakerId.getAndIncrement(), clientHandler));
        logger.debug("Registered voice for client {} (speaker {})", clientHandler.getNickname(), info.getSpeakerId());
        return info.getSpeakerId();
    }

    public void unregisterClient(int voiceToken) {
        VoiceClientInfo removed = registeredClients.remove(voiceToken);
        if (removed != null && removed.getClientHandler() != null) {
            logger.debug("Unregistered voice for client {} (speaker {})", removed.getClientHandler().getNickname(), removed.getSpeakerId());
        }
    }

    // the UDP packet must come from the machine that holds the TCP connection
    static boolean isSameHost(InetAddress udpSender, InetAddress tcpPeer) {
        if (udpSender == null || tcpPeer == null) {
            return false;
        }
        if (udpSender.isLoopbackAddress() && tcpPeer.isLoopbackAddress()) {
            return true; // 127.0.0.1 and ::1 are the same machine
        }
        return udpSender.equals(tcpPeer);
    }

    // true once bound and until stopped; VOICE_REGISTER is refused otherwise
    public boolean isAvailable() {
        DatagramSocket s = socket;
        return running && s != null && !s.isClosed();
    }

    // waits until the relay has bound its port or failed to; false only on timeout
    public boolean awaitBound(long timeout, TimeUnit unit) throws InterruptedException {
        return bindDone.await(timeout, unit);
    }

    @Override
    public void run() {
        try {
            socket = new DatagramSocket(udpPort);
        } catch (SocketException e) {
            logger.error("Voice relay could not bind UDP port {}; voice chat is off", udpPort, e);
            stop();
            return;
        } finally {
            bindDone.countDown();
        }
        // forwarded voice goes out marked DSCP EF too
        boolean marked = VoiceQos.mark(socket);
        logger.info("VoiceRelay listening on UDP port {}{}", getUdpPort(), marked ? " (DSCP EF)" : "");

        byte[] receiveBuffer = new byte[BUFFER_SIZE];
        try {
            while (running) {
                DatagramPacket packet = new DatagramPacket(receiveBuffer, receiveBuffer.length);
                try {
                    socket.receive(packet);
                } catch (IOException e) {
                    if (!running || socket.isClosed()) {
                        break; // stop() closed it
                    }
                    logger.warn("Voice receive failed, carrying on", e);
                    continue;
                }
                // one bad packet (or a bug handling it) must not end voice for every room
                try {
                    relay(packet);
                } catch (RuntimeException e) {
                    logger.warn("Dropped a voice packet from {}", packet.getSocketAddress(), e);
                }
            }
        } finally {
            stop();
        }
    }

    private void relay(DatagramPacket packet) {
        int length = packet.getLength();
        if (length < HEADER_BYTES) {
            logger.debug("Dropped short packet ({} bytes) from {}", length, packet.getSocketAddress());
            return;
        }
        if (length > maxPacketBytes) {
            // bigger than one frame (or cut to BUFFER_SIZE): no client sends that
            logger.debug("Dropped oversized packet ({} bytes) from {}", length, packet.getSocketAddress());
            return;
        }

        byte[] data = packet.getData();
        int voiceToken = ByteBuffer.wrap(data, packet.getOffset(), 4).getInt();
        int seq = ByteBuffer.wrap(data, packet.getOffset() + 4, 4).getInt();

        VoiceClientInfo senderInfo = registeredClients.get(voiceToken);
        if (senderInfo == null) {
            logger.debug("Dropped packet with unknown token from {}", packet.getSocketAddress());
            return;
        }

        InetSocketAddress senderAddress = (InetSocketAddress) packet.getSocketAddress();
        ClientHandler sender = senderInfo.getClientHandler();
        boolean hello = seq == 0 && length == HEADER_BYTES;

        // first packet, or a hello: (re)learn the client's address
        if (senderInfo.getUdpAddress() == null || hello) {
            if (!isSameHost(senderAddress.getAddress(), sender.getRemoteAddress())) {
                logger.debug("Ignored voice packet for {} from {}: not the client's TCP host", sender.getNickname(), senderAddress);
                return;
            }
            senderInfo.setUdpAddress(senderAddress);
            logger.debug("Learned UDP address {} for {}", senderAddress, sender.getNickname());
        } else if (!senderAddress.equals(senderInfo.getUdpAddress())) {
            logger.debug("Voice packet for {} from {} but registered to {}", sender.getNickname(), senderAddress, senderInfo.getUdpAddress());
            return;
        }

        if (hello) {
            return;
        }

        Room currentRoom = sender.getCurrentRoom();
        if (currentRoom == null) {
            return;
        }

        // same audio, but the secret token swapped for the public speaker id
        byte[] forward = Arrays.copyOfRange(data, packet.getOffset(), packet.getOffset() + length);
        ByteBuffer.wrap(forward).putInt(0, senderInfo.getSpeakerId());

        for (ClientHandler member : currentRoom.getMembers()) {
            if (member.equals(sender)) {
                continue; // don't echo back to the sender
            }
            for (VoiceClientInfo recipientInfo : registeredClients.values()) {
                if (member.equals(recipientInfo.getClientHandler())) {
                    // no address yet means their hello hasn't arrived
                    InetSocketAddress to = recipientInfo.getUdpAddress();
                    if (to != null) {
                        send(forward, to);
                    }
                    break;
                }
            }
        }
    }

    // a failed send only loses this packet for this listener
    private void send(byte[] data, InetSocketAddress to) {
        try {
            socket.send(new DatagramPacket(data, data.length, to));
        } catch (IOException e) {
            logger.debug("Voice send to {} failed: {}", to, e.getMessage());
        }
    }

    public void stop() {
        lock.lock();
        try {
            if (!running) {
                return;
            }
            running = false;
            DatagramSocket s = socket;
            if (s != null && !s.isClosed()) {
                s.close();
            }
            logger.info("VoiceRelay stopped.");
        } finally {
            lock.unlock();
        }
    }
}
