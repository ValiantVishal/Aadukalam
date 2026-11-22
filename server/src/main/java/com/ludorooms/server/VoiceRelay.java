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
 * UDP voice relay. Packets are [int token][int seq][audio].
 *
 * A packet with seq 0 and no audio is a "hello": it tells us which address the
 * client's UDP socket shows up as (NAT changes it), so we know where to forward to.
 * Audio is forwarded to everyone else in the sender's room who registered voice.
 */
public class VoiceRelay implements Runnable {

    private static final Logger logger = LoggerFactory.getLogger(VoiceRelay.class);
    private static final int BUFFER_SIZE = 1024; // 8 byte header + 320 byte frame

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

    public void registerClient(int voiceToken, ClientHandler clientHandler) {
        registeredClients.put(voiceToken, new VoiceClientInfo(voiceToken, clientHandler));
        logger.info("Registered voice token {} for client {}", voiceToken, clientHandler.getNickname());
    }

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

                // first packet, or a hello: (re)learn the client's address
                if (senderInfo.getUdpAddress() == null || (seq == 0 && length == 8)) {
                    senderInfo.setUdpAddress(senderAddress);
                    logger.info("Learned/Updated UDP address {} for voice token {} ({})",
                            senderAddress, voiceToken, senderInfo.getClientHandler().getNickname());
                } else if (!senderAddress.equals(senderInfo.getUdpAddress())) {
                    logger.debug("Token {} sent from {} but is registered to {}", voiceToken, senderAddress, senderInfo.getUdpAddress());
                    continue;
                }

                if (seq == 0 && length == 8) {
                    continue;
                }

                Room currentRoom = senderInfo.getClientHandler().getCurrentRoom();
                if (currentRoom == null) {
                    continue;
                }

                for (ClientHandler member : currentRoom.getMembers()) {
                    if (member.equals(senderInfo.getClientHandler())) {
                        continue; // don't echo back to the sender
                    }

                    for (VoiceClientInfo recipientInfo : registeredClients.values()) {
                        if (member.equals(recipientInfo.getClientHandler())) {
                            // no address yet means their hello hasn't arrived
                            if (recipientInfo.getUdpAddress() != null) {
                                DatagramPacket forwardPacket = new DatagramPacket(
                                        data,
                                        packet.getOffset(),
                                        length,
                                        recipientInfo.getUdpAddress()
                                );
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
