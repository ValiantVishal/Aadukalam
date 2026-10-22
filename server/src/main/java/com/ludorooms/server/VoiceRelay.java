package com.ludorooms.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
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
        System.out.println("[VOICE-DEBUG:Server] Registered voice token " + voiceToken + " for client " + clientHandler.getNickname());
        logger.info("Registered voice token {} for client {}", voiceToken, clientHandler.getNickname());
    }

    /**
     * Unregisters a voice token.
     */
    public void unregisterClient(int voiceToken) {
        VoiceClientInfo removed = registeredClients.remove(voiceToken);
        if (removed != null && removed.getClientHandler() != null) {
            System.out.println("[VOICE-DEBUG:Server] Unregistered voice token " + voiceToken + " for client " + removed.getClientHandler().getNickname());
            logger.info("Unregistered voice token {} for client {}", voiceToken, removed.getClientHandler().getNickname());
        }
    }

    @Override
    public void run() {
        try {
            socket = new DatagramSocket(udpPort);
            System.out.println("[VOICE-DEBUG:Server] VoiceRelay listening on UDP port " + udpPort);
            logger.info("VoiceRelay listening on UDP port {}", udpPort);

            byte[] receiveBuffer = new byte[BUFFER_SIZE];
            long packetCounter = 0;

            while (running) {
                DatagramPacket packet = new DatagramPacket(receiveBuffer, receiveBuffer.length);
                socket.receive(packet); // Blocks until a UDP packet is received

                int length = packet.getLength();
                if (length < 8) {
                    System.out.println("[VOICE-DEBUG:Server] Discarded packet: length < 8 (len=" + length + ")");
                    continue;
                }

                byte[] data = packet.getData();
                int voiceToken = ByteBuffer.wrap(data, packet.getOffset(), 4).getInt();
                int seq = ByteBuffer.wrap(data, packet.getOffset() + 4, 4).getInt();

                VoiceClientInfo senderInfo = registeredClients.get(voiceToken);
                if (senderInfo == null) {
                    System.out.println("[VOICE-DEBUG:Server] Discarded packet: unknown voiceToken=" + voiceToken + " from " + packet.getSocketAddress());
                    continue;
                }

                InetSocketAddress senderAddress = (InetSocketAddress) packet.getSocketAddress();

                // Check UDP "hello" or bind address:
                // Learn or update address if not set yet OR if packet is a UDP hello (seq == 0, length == 8)
                if (senderInfo.getUdpAddress() == null || (seq == 0 && length == 8)) {
                    senderInfo.setUdpAddress(senderAddress);
                    System.out.println("[VOICE-DEBUG:Server] Learned/Updated UDP address " + senderAddress + " for voiceToken=" + voiceToken + " (" + senderInfo.getClientHandler().getNickname() + ")");
                    logger.info("Learned/Updated UDP address {} for voice token {} ({})",
                            senderAddress, voiceToken, senderInfo.getClientHandler().getNickname());
                } else if (!senderAddress.equals(senderInfo.getUdpAddress())) {
                    System.out.println("[VOICE-DEBUG:Server] Address mismatch for token=" + voiceToken + ": registered=" + senderInfo.getUdpAddress() + ", incoming=" + senderAddress);
                    continue;
                }

                // If this is just a hello packet (seq == 0, length == 8), no audio payload to forward
                if (seq == 0 && length == 8) {
                    System.out.println("[VOICE-DEBUG:Server] Handled UDP HELLO packet from " + senderInfo.getClientHandler().getNickname() + " (token=" + voiceToken + ")");
                    continue;
                }

                Room currentRoom = senderInfo.getClientHandler().getCurrentRoom();
                if (currentRoom == null) {
                    System.out.println("[VOICE-DEBUG:Server] Cannot forward audio: client " + senderInfo.getClientHandler().getNickname() + " is not in a room");
                    continue;
                }

                int forwardCount = 0;
                for (ClientHandler member : currentRoom.getMembers()) {
                    if (member.equals(senderInfo.getClientHandler())) {
                        continue; // Do not send audio back to sender
                    }

                    // Look up member's registered voice info
                    boolean foundRecipient = false;
                    for (VoiceClientInfo recipientInfo : registeredClients.values()) {
                        if (member.equals(recipientInfo.getClientHandler())) {
                            foundRecipient = true;
                            if (recipientInfo.getUdpAddress() != null) {
                                DatagramPacket forwardPacket = new DatagramPacket(
                                        data,
                                        packet.getOffset(),
                                        length,
                                        recipientInfo.getUdpAddress()
                                );
                                socket.send(forwardPacket);
                                forwardCount++;
                            } else {
                                System.out.println("[VOICE-DEBUG:Server] Member " + member.getNickname() + " has not completed UDP hello registration yet (udpAddress is null)");
                            }
                            break;
                        }
                    }
                    if (!foundRecipient) {
                        System.out.println("[VOICE-DEBUG:Server] Member " + member.getNickname() + " has not registered for voice yet");
                    }
                }

                packetCounter++;
                if (packetCounter == 1 || packetCounter % 50 == 0) {
                    System.out.println("[VOICE-DEBUG:Server] Received from token=" + voiceToken + " (" + senderInfo.getClientHandler().getNickname() + ", seq=" + seq + "), forwarding to " + forwardCount + " peers (packet #" + packetCounter + ")");
                }
            }
        } catch (IOException e) {
            if (running) {
                System.err.println("[VOICE-DEBUG:Server] VoiceRelay UDP socket error: " + e.getMessage());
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
