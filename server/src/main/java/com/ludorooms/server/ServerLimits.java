package com.ludorooms.server;

import com.ludorooms.shared.ConfigLoader;

/**
 * Connection and abuse limits, from config.properties (or -D):
 * server.max.connections, server.max.connections.per.ip, server.nick.timeout.seconds,
 * server.join.max.failures, server.join.failure.window.seconds.
 * The per-IP connection cap doesn't apply to loopback, so many local clients can be tested
 * on one machine. The wrong-room-code limit does (it only counts failed joins).
 */
public record ServerLimits(int maxConnections, int maxConnectionsPerIp, int nickTimeoutSeconds,
                           int maxJoinFailures, int joinFailureWindowSeconds) {

    public static final int DEFAULT_MAX_CONNECTIONS = 64;
    public static final int DEFAULT_MAX_CONNECTIONS_PER_IP = 8;
    public static final int DEFAULT_NICK_TIMEOUT_SECONDS = 10;
    public static final int DEFAULT_MAX_JOIN_FAILURES = 5;
    public static final int DEFAULT_JOIN_FAILURE_WINDOW_SECONDS = 30;

    // connection limits only; the join limits keep their defaults (tests)
    public ServerLimits(int maxConnections, int maxConnectionsPerIp, int nickTimeoutSeconds) {
        this(maxConnections, maxConnectionsPerIp, nickTimeoutSeconds,
                DEFAULT_MAX_JOIN_FAILURES, DEFAULT_JOIN_FAILURE_WINDOW_SECONDS);
    }

    public static ServerLimits fromConfig() {
        return new ServerLimits(
                ConfigLoader.getInt("server.max.connections", DEFAULT_MAX_CONNECTIONS),
                ConfigLoader.getInt("server.max.connections.per.ip", DEFAULT_MAX_CONNECTIONS_PER_IP),
                ConfigLoader.getInt("server.nick.timeout.seconds", DEFAULT_NICK_TIMEOUT_SECONDS),
                ConfigLoader.getInt("server.join.max.failures", DEFAULT_MAX_JOIN_FAILURES),
                ConfigLoader.getInt("server.join.failure.window.seconds", DEFAULT_JOIN_FAILURE_WINDOW_SECONDS));
    }
}
