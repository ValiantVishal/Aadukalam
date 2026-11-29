package com.ludorooms.server;

import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The last lines the server printed or logged, for the server window. tee() wraps a stream
 * (System.err, where the logger writes) so everything still goes there too.
 */
public final class LogTail {

    private final int maxLines;
    private final ReentrantLock lock = new ReentrantLock();
    private final Deque<String> lines = new ArrayDeque<>();
    private final StringBuilder partial = new StringBuilder();
    private long version = 0; // goes up with every new line, so the window repaints only then

    public LogTail(int maxLines) {
        this.maxLines = maxLines;
    }

    public PrintStream tee(PrintStream original) {
        OutputStream both = new OutputStream() {
            @Override
            public void write(int b) {
                original.write(b);
                append(new byte[]{(byte) b}, 0, 1);
            }

            @Override
            public void write(byte[] b, int off, int len) {
                original.write(b, off, len);
                append(b, off, len);
            }

            @Override
            public void flush() {
                original.flush();
            }
        };
        return new PrintStream(both, true, StandardCharsets.UTF_8);
    }

    void append(byte[] b, int off, int len) {
        String text = new String(b, off, len, StandardCharsets.UTF_8);
        lock.lock();
        try {
            for (char c : text.toCharArray()) {
                if (c == '\n') {
                    addLine(partial.toString());
                    partial.setLength(0);
                } else if (c != '\r') {
                    partial.append(c);
                }
            }
        } finally {
            lock.unlock();
        }
    }

    private void addLine(String line) {
        lines.addLast(line);
        while (lines.size() > maxLines) {
            lines.removeFirst();
        }
        version++;
    }

    public List<String> lines() {
        lock.lock();
        try {
            return new ArrayList<>(lines);
        } finally {
            lock.unlock();
        }
    }

    public long version() {
        lock.lock();
        try {
            return version;
        } finally {
            lock.unlock();
        }
    }
}
