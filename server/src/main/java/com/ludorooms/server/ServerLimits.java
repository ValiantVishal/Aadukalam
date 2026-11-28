package com.ludorooms.server;

import com.ludorooms.shared.ConfigLoader;

/**
 * Connection limits, from config.properties (or -D):
 * server.max.connections, server.max.connections.per.ip, server.nick.timeout.seconds.
 * The per-IP cap doesn't apply to loopback, so many local clients can be tested on one machine.
 */
public record ServerLimits(int maxConnections, int maxConnectionsPerIp, int nickTimeoutSeconds) {

    public static final int DEFAULT_MAX_CONNECTIONS = 64;
    public static final int DEFAULT_MAX_CONNECTIONS_PER_IP = 8;
    public static final int DEFAULT_NICK_TIMEOUT_SECONDS = 10;

    public static ServerLimits fromConfig() {
        return new ServerLimits(
                ConfigLoader.getInt("server.max.connections", DEFAULT_MAX_CONNECTIONS),
                ConfigLoader.getInt("server.max.connections.per.ip", DEFAULT_MAX_CONNECTIONS_PER_IP),
                ConfigLoader.getInt("server.nick.timeout.seconds", DEFAULT_NICK_TIMEOUT_SECONDS));
    }
}
