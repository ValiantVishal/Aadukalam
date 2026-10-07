package com.ludorooms.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * High-performance UDP Voice Relay server.
 * Listens for audio DatagramPackets, validates voice tokens and sender UDP addresses,
 * and forwards audio packets exclusively to other registered voice members in the same room.
 */
public class VoiceRelay implements Runnable {

    private static final Logger logger = LoggerFactory.getLogger(VoiceRelay.class);
    private static final int BUFFER_SIZE = 1024; // Audio packet size is 8 header bytes + payload

    private final int udpPort;
    private final Map<Integer, VoiceClientInfo> registeredClients = new ConcurrentHashMap<>();
    private DatagramSocket socket;
    private volatile boolean running = true;

    /**
     * Inner class holding UDP address and ClientHandler reference for a voice token.
     */
    public static class VoiceClientInfo {
        private final int voiceToken;
        private final ClientHandler clientHandler;
        private volatile InetSocketAddress udpAddress;

        public VoiceClientInfo(int voiceToken, ClientHandler clientHandler) {
            this.voiceToken = voiceToken;
            this.clientHandler = clientHandler;
        }

        public int getVoiceToken() {
            return voiceToken;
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

    public VoiceRelay(int udpPort) {
        this.udpPort = udpPort;
    }

    public int getUdpPort() {
        return udpPort;
    }

    /**
     * Registers a voice token and client handler.
     */
    public void registerClient(int voiceToken, ClientHandler clientHandler) {
        registeredClients.put(voiceToken, new VoiceClientInfo(voiceToken, clientHandler));
        logger.info("Registered voice token {} for client {}", voiceToken, clientHandler.getNickname());
    }

    /**
     * Unregisters a voice token.
     */
    public void unregisterClient(int voiceToken) {
        VoiceClientInfo removed = registeredClients.remove(voiceToken);
        if (removed != null && removed.getClientHandler() != null) {
            logger.info("Unregistered voice token {} for client {}", voiceToken, removed.getClientHandler().getNickname());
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
                socket.receive(packet); // Blocks until a UDP packet is received

                int length = packet.getLength();
                if (length < 8) {
                    // Invalid packet size (must contain at least 4-byte token + 4-byte sequence)
                    continue;
                }

                byte[] data = packet.getData();
                int voiceToken = ByteBuffer.wrap(data, packet.getOffset(), 4).getInt();

                VoiceClientInfo senderInfo = registeredClients.get(voiceToken);
                if (senderInfo == null) {
                    // Unknown voice token, discard
                    continue;
                }

                InetSocketAddress senderAddress = (InetSocketAddress) packet.getSocketAddress();

                // If UDP address not yet set or changed, bind sender UDP address on first packet ("hello")
                if (senderInfo.getUdpAddress() == null) {
                    senderInfo.setUdpAddress(senderAddress);
                    logger.info("Learned UDP address {} for voice token {} ({})",
                            senderAddress, voiceToken, senderInfo.getClientHandler().getNickname());
                } else if (!senderAddress.equals(senderInfo.getUdpAddress())) {
                    // Security check: UDP address mismatch, discard packet
                    continue;
                }

                // Forward packet to other members in the same room
                Room currentRoom = senderInfo.getClientHandler().getCurrentRoom();
                if (currentRoom == null) {
                    continue;
                }

                for (ClientHandler member : currentRoom.getMembers()) {
                    if (member.equals(senderInfo.getClientHandler())) {
                        continue; // Do not send audio back to sender
                    }

                    // Look up member's registered voice info
                    for (VoiceClientInfo recipientInfo : registeredClients.values()) {
                        if (member.equals(recipientInfo.getClientHandler()) && recipientInfo.getUdpAddress() != null) {
                            // Forward packet to recipient UDP address
                            DatagramPacket forwardPacket = new DatagramPacket(
                                    data,
                                    packet.getOffset(),
                                    length,
                                    recipientInfo.getUdpAddress()
                            );
                            socket.send(forwardPacket);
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

    /**
     * Gracefully closes the UDP socket.
     */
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
