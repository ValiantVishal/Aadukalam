package com.ludorooms.server;

import com.ludorooms.shared.Protocol;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * The socket side of one client: bounded line reading, and an outbound queue drained by
 * its own writer thread.
 *
 * send() only puts the line on the queue, so it never blocks and takes no lock. Rooms and
 * games send while holding their own locks; a blocking send there used to deadlock two
 * clients leaving at the same time. One queue per client keeps its messages in order.
 */
final class ClientConnection {

    private static final Logger logger = LoggerFactory.getLogger(ClientConnection.class);

    // a client that falls this far behind is dropped instead of holding up the room
    static final int OUTBOX_CAPACITY = 1024;
    // on a normal disconnect, how long the writer gets to send what's still queued
    private static final long DRAIN_TIMEOUT_MS = 2000;
    // compared by identity: tells the writer to flush and stop
    private static final String END_OF_OUTPUT = new String("END_OF_OUTPUT");

    private final Socket socket;
    private final Supplier<String> name; // for log lines: nickname once known, else the address
    private final BlockingQueue<String> outbox = new LinkedBlockingQueue<>(OUTBOX_CAPACITY);
    private final AtomicBoolean outputClosed = new AtomicBoolean(false);
    private BoundedLineReader reader;
    private volatile Thread writerThread;

    ClientConnection(Socket socket, Supplier<String> name) {
        this.socket = socket;
        this.name = name;
    }

    // reader thread: set up the streams and start the writer
    void open() throws IOException {
        reader = new BoundedLineReader(socket.getInputStream(), Protocol.MAX_LINE_BYTES);
        Writer out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        writerThread = Thread.ofVirtual().name("client-out-", 1).start(() -> writeLoop(out));
    }

    // next line, or null when the client is gone; throws LineTooLongException for an over-long line
    String readLine() throws IOException {
        return reader.readLine();
    }

    // Never blocks and takes no lock, so it's safe to call while holding a Room or GameRoom lock.
    void send(String message) {
        if (outputClosed.get()) {
            return;
        }
        if (!outbox.offer(message) && outputClosed.compareAndSet(false, true)) {
            logger.warn("Dropping {}: {} messages waiting, client is not reading", name.get(), OUTBOX_CAPACITY);
            close();
        }
    }

    // reader thread, at the end: let the writer send what's queued (e.g. "OK|Left room"), then close
    void finish() {
        if (!outputClosed.get() && !outbox.offer(END_OF_OUTPUT)) {
            close(); // queue full: the client isn't reading anyway
        }
        outputClosed.set(true);
        Thread writer = writerThread;
        if (writer != null) {
            try {
                writer.join(DRAIN_TIMEOUT_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        close();
    }

    // closes at once, waking a reader blocked on the socket
    void close() {
        try {
            socket.close();
        } catch (IOException e) {
            logger.debug("Error closing socket for {}: {}", name.get(), e.getMessage());
        }
    }

    InetAddress remoteAddress() {
        return socket.getInetAddress();
    }

    SocketAddress remoteSocketAddress() {
        return socket.getRemoteSocketAddress();
    }

    // writer thread: send queued lines, flush whenever the queue runs dry
    private void writeLoop(Writer out) {
        try {
            while (true) {
                String message = outbox.take();
                if (message == END_OF_OUTPUT) {
                    break;
                }
                out.write(message);
                out.write('\n');
                if (outbox.isEmpty()) {
                    out.flush();
                }
            }
            out.flush();
        } catch (IOException e) {
            logger.debug("Write failed for {}: {}", name.get(), e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            outputClosed.set(true);
            close(); // also ends the reader if the write side died first
        }
    }
}
