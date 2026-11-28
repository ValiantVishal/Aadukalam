package com.ludorooms.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntSupplier;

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

    private static final Logger logger = LoggerFactory.getLogger(VoiceRelay.class);
    private static final int BUFFER_SIZE = 1024; // 8 byte header + 320 byte frame
    private static final int HEADER_BYTES = 8;

    private final int udpPort;
    private final Map<Integer, VoiceClientInfo> registeredClients = new ConcurrentHashMap<>();
    private final AtomicInteger nextSpeakerId = new AtomicInteger(1);
    private DatagramSocket socket;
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

    private static final SecureRandom RANDOM = new SecureRandom();
    private final IntSupplier tokenSource;

    public VoiceRelay(int udpPort) {
        this(udpPort, () -> RANDOM.nextInt(1, Integer.MAX_VALUE));
    }

    // tests pass a source that repeats itself to check collisions
    VoiceRelay(int udpPort, IntSupplier tokenSource) {
        this.udpPort = udpPort;
        this.tokenSource = tokenSource;
    }

    // picks a token nobody holds right now; putIfAbsent makes check-and-claim one step
    public Registration register(ClientHandler clientHandler) {
        int speakerId = nextSpeakerId.getAndIncrement();
        VoiceClientInfo info = new VoiceClientInfo(speakerId, clientHandler);
        int token;
        do {
            token = tokenSource.getAsInt();
        } while (token == 0 || registeredClients.putIfAbsent(token, info) != null);
        logger.info("Registered voice for client {} (speaker {})", clientHandler.getNickname(), speakerId);
        return new Registration(token, speakerId);
    }

    public int getUdpPort() {
        return udpPort;
    }

    // registers again under a token the client already has; returns the public speaker id
    public int registerClient(int voiceToken, ClientHandler clientHandler) {
        int speakerId = nextSpeakerId.getAndIncrement();
        registeredClients.put(voiceToken, new VoiceClientInfo(speakerId, clientHandler));
        logger.info("Registered voice for client {} (speaker {})", clientHandler.getNickname(), speakerId);
        return speakerId;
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

    public void unregisterClient(int voiceToken) {
        VoiceClientInfo removed = registeredClients.remove(voiceToken);
        if (removed != null && removed.getClientHandler() != null) {
            logger.info("Unregistered voice for client {} (speaker {})", removed.getClientHandler().getNickname(), removed.getSpeakerId());
        }
    }

    @Override
    public void run() {
        try {
            socket = new DatagramSocket(udpPort);
            logger.info("VoiceRelay listening on UDP port {}", udpPort);

            byte[] receiveBuffer = new byte[BUFFER_SIZE];

            while (running) {
                DatagramPacket packet = new DatagramPacket(receiveBuffer, receiveBuffer.length);
                socket.receive(packet);

                int length = packet.getLength();
                if (length < 8) {
                    logger.debug("Dropped short packet ({} bytes) from {}", length, packet.getSocketAddress());
                    continue;
                }

                byte[] data = packet.getData();
                int voiceToken = ByteBuffer.wrap(data, packet.getOffset(), 4).getInt();
                int seq = ByteBuffer.wrap(data, packet.getOffset() + 4, 4).getInt();

                VoiceClientInfo senderInfo = registeredClients.get(voiceToken);
                if (senderInfo == null) {
                    logger.debug("Dropped packet with unknown token {} from {}", voiceToken, packet.getSocketAddress());
                    continue;
                }

                InetSocketAddress senderAddress = (InetSocketAddress) packet.getSocketAddress();
                ClientHandler sender = senderInfo.getClientHandler();
                boolean hello = seq == 0 && length == HEADER_BYTES;

                // first packet, or a hello: (re)learn the client's address
                if (senderInfo.getUdpAddress() == null || hello) {
                    if (!isSameHost(senderAddress.getAddress(), sender.getRemoteAddress())) {
                        logger.debug("Ignored voice packet for {} from {}: not the client's TCP host", sender.getNickname(), senderAddress);
                        continue;
                    }
                    senderInfo.setUdpAddress(senderAddress);
                    logger.debug("Learned UDP address {} for {}", senderAddress, sender.getNickname());
                } else if (!senderAddress.equals(senderInfo.getUdpAddress())) {
                    logger.debug("Voice packet for {} from {} but registered to {}", sender.getNickname(), senderAddress, senderInfo.getUdpAddress());
                    continue;
                }

                if (hello) {
                    continue;
                }

                Room currentRoom = sender.getCurrentRoom();
                if (currentRoom == null) {
                    continue;
                }

                // same audio, but the secret token swapped for the public speaker id
                byte[] forward = Arrays.copyOfRange(data, packet.getOffset(), packet.getOffset() + length);
                ByteBuffer.wrap(forward).putInt(0, senderInfo.getSpeakerId());

                for (ClientHandler member : currentRoom.getMembers()) {
                    if (member.equals(senderInfo.getClientHandler())) {
                        continue; // don't echo back to the sender
                    }

                    for (VoiceClientInfo recipientInfo : registeredClients.values()) {
                        if (member.equals(recipientInfo.getClientHandler())) {
                            // no address yet means their hello hasn't arrived
                            if (recipientInfo.getUdpAddress() != null) {
                                DatagramPacket forwardPacket = new DatagramPacket(
                                        forward, forward.length, recipientInfo.getUdpAddress());
                                socket.send(forwardPacket);
                            }
                            break;
                        }
                    }
                }
            }
        } catch (IOException e) {
            if (running) {
                logger.error("VoiceRelay UDP socket error: {}", e.getMessage());
            }
        } finally {
            stop();
        }
    }

    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        if (socket != null && !socket.isClosed()) {
            socket.close();
        }
        logger.info("VoiceRelay stopped.");
    }
}
