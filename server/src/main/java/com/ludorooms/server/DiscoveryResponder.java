package com.ludorooms.server;

import com.ludorooms.shared.Discovery;
import com.ludorooms.shared.LanAddresses;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Answers "Join a Game" broadcasts on UDP 5002 with this server's name, version, port and
 * players (see Discovery). Only queries from home-network addresses get an answer, each
 * address at most a few per second and everyone together at most MAX_REPLIES_PER_SECOND,
 * so it can't be used to bounce traffic at someone. Malformed packets are dropped.
 */
public final class DiscoveryResponder implements Runnable {

    private static final Logger logger = LoggerFactory.getLogger(DiscoveryResponder.class);

    static final int MAX_REPLIES_PER_ADDRESS = 4;   // per second; a browser asks every 2 s
    static final int MAX_REPLIES_PER_SECOND = 50;
    private static final long WINDOW_MS = 1000;
    private static final int MAX_TRACKED_ADDRESSES = 1024;

    private final int port;
    private final Supplier<Discovery.GameInfo> info;
    private volatile DatagramSocket socket;
    private volatile boolean running = true;

    // rate limiting, only touched by the receive thread
    private final Map<InetAddress, int[]> perAddress = new HashMap<>(); // count in this window
    private long windowStart = 0;
    private int repliesInWindow = 0;

    public DiscoveryResponder(int port, Supplier<Discovery.GameInfo> info) {
        this.port = port;
        this.info = info;
    }

    // binds now, so the caller knows whether discovery works; throws when the port is taken
    public void bind() throws SocketException {
        socket = new DatagramSocket(null);
        socket.setReuseAddress(false);
        try {
            socket.bind(new InetSocketAddress(port));
        } catch (SocketException e) {
            socket.close();
            running = false;
            throw e;
        }
    }

    public int getPort() {
        DatagramSocket s = socket;
        return s != null ? s.getLocalPort() : port;
    }

    public boolean isRunning() {
        DatagramSocket s = socket;
        return running && s != null && !s.isClosed();
    }

    @Override
    public void run() {
        DatagramSocket s = socket;
        if (s == null) {
            return;
        }
        logger.info("LAN discovery answering on UDP port {}", s.getLocalPort());
        byte[] buffer = new byte[Discovery.MAX_PACKET_BYTES + 1]; // one more: oversized shows up as such
        while (running) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                s.receive(packet);
            } catch (IOException e) {
                if (!running || s.isClosed()) {
                    break;
                }
                logger.debug("Discovery receive failed: {}", e.getMessage());
                continue;
            }
            try {
                handle(packet, System.currentTimeMillis());
            } catch (RuntimeException e) {
                logger.warn("Dropped a discovery packet from {}", packet.getSocketAddress(), e);
            }
        }
    }

    private void handle(DatagramPacket packet, long now) {
        InetAddress from = packet.getAddress();
        if (!LanAddresses.isPrivate(from) || !Discovery.isQuery(packet.getData(), packet.getLength())) {
            return;
        }
        if (!allowReply(from, now)) {
            return;
        }
        byte[] reply = Discovery.encode(info.get());
        try {
            socket.send(new DatagramPacket(reply, reply.length, packet.getSocketAddress()));
        } catch (IOException e) {
            logger.debug("Discovery reply to {} failed: {}", packet.getSocketAddress(), e.getMessage());
        }
    }

    boolean allowReply(InetAddress from, long now) {
        if (now - windowStart >= WINDOW_MS) {
            windowStart = now;
            repliesInWindow = 0;
            perAddress.clear();
        }
        if (repliesInWindow >= MAX_REPLIES_PER_SECOND) {
            return false;
        }
        if (!perAddress.containsKey(from) && perAddress.size() >= MAX_TRACKED_ADDRESSES) {
            return false;
        }
        int[] count = perAddress.computeIfAbsent(from, a -> new int[1]);
        if (count[0] >= MAX_REPLIES_PER_ADDRESS) {
            return false;
        }
        count[0]++;
        repliesInWindow++;
        return true;
    }

    public void stop() {
        running = false;
        DatagramSocket s = socket;
        if (s != null) {
            s.close();
        }
    }
}
