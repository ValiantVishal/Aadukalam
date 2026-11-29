package com.ludorooms.server;

import com.ludorooms.shared.ConfigLoader;

/**
 * Connection and abuse limits, from config.properties (or -D):
 * server.max.connections, server.max.connections.per.ip, server.nick.timeout.seconds,
 * server.join.max.failures, server.join.failure.window.seconds,
 * server.chat.max.messages, server.chat.window.seconds.
 * The per-IP connection cap doesn't apply to loopback, so many local clients can be tested
 * on one machine. The wrong-room-code limit does (it only counts failed joins).
 */
public record ServerLimits(int maxConnections, int maxConnectionsPerIp, int nickTimeoutSeconds,
                           int maxJoinFailures, int joinFailureWindowSeconds,
                           int chatMaxMessages, int chatWindowSeconds) {

    public static final int DEFAULT_MAX_CONNECTIONS = 64;
    public static final int DEFAULT_MAX_CONNECTIONS_PER_IP = 8;
    public static final int DEFAULT_NICK_TIMEOUT_SECONDS = 10;
    public static final int DEFAULT_MAX_JOIN_FAILURES = 5;
    public static final int DEFAULT_JOIN_FAILURE_WINDOW_SECONDS = 30;
    public static final int DEFAULT_CHAT_MAX_MESSAGES = 5;
    public static final int DEFAULT_CHAT_WINDOW_SECONDS = 10;

    // connection limits only; the rest keep their defaults (tests)
    public ServerLimits(int maxConnections, int maxConnectionsPerIp, int nickTimeoutSeconds) {
        this(maxConnections, maxConnectionsPerIp, nickTimeoutSeconds,
                DEFAULT_MAX_JOIN_FAILURES, DEFAULT_JOIN_FAILURE_WINDOW_SECONDS,
                DEFAULT_CHAT_MAX_MESSAGES, DEFAULT_CHAT_WINDOW_SECONDS);
    }

    public static ServerLimits defaults() {
        return new ServerLimits(DEFAULT_MAX_CONNECTIONS, DEFAULT_MAX_CONNECTIONS_PER_IP, DEFAULT_NICK_TIMEOUT_SECONDS);
    }

    public static ServerLimits fromConfig() {
        return new ServerLimits(
                ConfigLoader.getInt("server.max.connections", DEFAULT_MAX_CONNECTIONS),
                ConfigLoader.getInt("server.max.connections.per.ip", DEFAULT_MAX_CONNECTIONS_PER_IP),
                ConfigLoader.getInt("server.nick.timeout.seconds", DEFAULT_NICK_TIMEOUT_SECONDS),
                ConfigLoader.getInt("server.join.max.failures", DEFAULT_MAX_JOIN_FAILURES),
                ConfigLoader.getInt("server.join.failure.window.seconds", DEFAULT_JOIN_FAILURE_WINDOW_SECONDS),
                ConfigLoader.getInt("server.chat.max.messages", DEFAULT_CHAT_MAX_MESSAGES),
                ConfigLoader.getInt("server.chat.window.seconds", DEFAULT_CHAT_WINDOW_SECONDS));
    }
}
