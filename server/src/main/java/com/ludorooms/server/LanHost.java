package com.ludorooms.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.BindException;
import java.util.concurrent.TimeUnit;

/**
 * A server running inside the app for "Host a Game": the chat/game server and the voice relay
 * on background threads. If the usual ports are taken (another server on this PC), it tries
 * the next pairs: 5010/5011, 5020/5021... and says which ports it got.
 * stop() closes every connection and frees the ports; nothing keeps running after it.
 */
public final class LanHost {

    private static final Logger logger = LoggerFactory.getLogger(LanHost.class);

    public static final int PORT_STEP = 10;      // 5000/5001, then 5010/5011, ...
    public static final int DEFAULT_ATTEMPTS = 5;
    private static final long STOP_WAIT_MS = 3000;

    private final ChatServer server;
    private final Thread acceptThread;

    private LanHost(ChatServer server, Thread acceptThread) {
        this.server = server;
        this.acceptThread = acceptThread;
    }

    /**
     * Starts on tcpPort/udpPort, or the next free pair (up to attempts pairs).
     * Throws BindException with a message for people when none is free.
     */
    public static LanHost start(int tcpPort, int udpPort, int attempts) throws IOException {
        BindException last = null;
        for (int i = 0; i < Math.max(1, attempts); i++) {
            int tcp = tcpPort == 0 ? 0 : tcpPort + i * PORT_STEP;
            int udp = udpPort == 0 ? 0 : udpPort + i * PORT_STEP;
            ChatServer server = new ChatServer(tcp, udp);
            server.setPrintBanner(false);
            try {
                server.bind();
            } catch (BindException e) {
                logger.info("Ports {}/{} not free: {}", tcp, udp, e.getMessage());
                last = e;
                continue;
            }
            Thread accept = new Thread(server::start, "lan-host-accept");
            accept.setDaemon(true);
            accept.start();
            try {
                server.awaitListening(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            logger.info("Hosting on TCP {} / UDP {}", server.getTcpPort(), server.getVoiceRelay().getUdpPort());
            return new LanHost(server, accept);
        }
        throw new BindException("Ports " + tcpPort + "-" + (tcpPort + (attempts - 1) * PORT_STEP + 1)
                + " are all in use. Is another Ludo Rooms server running on this PC? ("
                + (last != null ? last.getMessage() : "") + ")");
    }

    public ChatServer server() {
        return server;
    }

    public int tcpPort() {
        return server.getTcpPort();
    }

    public int udpPort() {
        return server.getVoiceRelay().getUdpPort();
    }

    // open connections, the host's own included
    public int connectionCount() {
        return server.getConnectionCount();
    }

    public boolean isRunning() {
        return server.isRunning();
    }

    // disconnects everyone, frees both ports and waits (briefly) for the accept thread to end
    public void stop() {
        server.stop();
        try {
            acceptThread.join(STOP_WAIT_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
