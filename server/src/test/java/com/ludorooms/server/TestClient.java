package com.ludorooms.server;

import com.ludorooms.shared.Protocol;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * A raw TCP client for tests: send lines, wait for a line with a given prefix (with a timeout).
 */
final class TestClient implements Closeable {

    static final int READ_TIMEOUT_MS = 5000;
    private static final long POLL_NANOS = 2_000_000; // 2 ms between checks in await

    private final Socket socket;
    private final PrintWriter out;
    private final BufferedReader in;

    TestClient(int port) throws IOException {
        socket = new Socket("127.0.0.1", port);
        socket.setSoTimeout(READ_TIMEOUT_MS);
        out = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
        in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
    }

    void send(String line) {
        out.println(line);
    }

    // next line, or null if the server closed the connection
    String readLine() throws IOException {
        try {
            return in.readLine();
        } catch (SocketTimeoutException e) {
            fail("No line from the server within " + READ_TIMEOUT_MS + " ms");
            return null;
        }
    }

    // skips lines until one starts with prefix; fails on timeout or close
    String readUntil(String prefix) throws IOException {
        String line;
        while ((line = readLine()) != null) {
            if (line.startsWith(prefix)) {
                return line;
            }
        }
        fail("Connection closed before " + prefix);
        return null;
    }

    // skips lines until one starts with any of the prefixes
    String readUntilAny(String... prefixes) throws IOException {
        String line;
        while ((line = readLine()) != null) {
            for (String p : prefixes) {
                if (line.startsWith(p)) {
                    return line;
                }
            }
        }
        fail("Connection closed before any of " + String.join(", ", prefixes));
        return null;
    }

    // NICK and wait for the OK; fails with the server's ERR text
    void nick(String nickname) throws IOException {
        send(Protocol.CMD_NICK + Protocol.SEPARATOR + nickname);
        String reply = readLine();
        if (reply == null || !reply.startsWith(Protocol.CMD_OK)) {
            fail("NICK " + nickname + " failed: " + reply);
        }
    }

    // CREATE, wait for ROOM_JOINED, return the room code
    String create(int capacity) throws IOException {
        send(Protocol.CMD_CREATE + Protocol.SEPARATOR + capacity);
        String code = readUntil(Protocol.CMD_ROOM_CREATED).split(Protocol.SEPARATOR_REGEX)[1];
        readUntil(Protocol.CMD_ROOM_JOINED);
        return code;
    }

    void join(String code) throws IOException {
        send(Protocol.CMD_JOIN + Protocol.SEPARATOR + code);
        readUntil(Protocol.CMD_ROOM_JOINED);
    }

    Socket socket() {
        return socket;
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }

    // waits for a condition on server state; fails with message after timeout
    static void await(BooleanSupplier condition, Duration timeout, String message) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                fail(message);
            }
            LockSupport.parkNanos(POLL_NANOS);
        }
    }
}
