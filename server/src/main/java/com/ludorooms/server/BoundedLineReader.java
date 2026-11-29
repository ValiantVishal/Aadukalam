package com.ludorooms.server;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Reads UTF-8 lines ending in "\n" or "\r\n", but never holds more than maxBytes of one.
 * BufferedReader.readLine reads the whole line into memory first, however long it is,
 * so a client could send one endless line and run the server out of memory.
 */
final class BoundedLineReader {

    /** The line was longer than the limit; it has been read to its end and dropped. */
    static final class LineTooLongException extends IOException {
        LineTooLongException(int maxBytes) {
            super("Line longer than " + maxBytes + " bytes");
        }
    }

    private final InputStream in;
    private final int maxBytes;
    private final byte[] buffer; // one extra byte for a '\r' before the '\n'

    BoundedLineReader(InputStream in, int maxBytes) {
        this.in = new BufferedInputStream(in);
        this.maxBytes = maxBytes;
        this.buffer = new byte[maxBytes + 1];
    }

    // the next line without its line ending, or null at the end of the stream
    String readLine() throws IOException {
        int length = 0;
        boolean tooLong = false;
        while (true) {
            int b = in.read();
            if (b == -1) {
                // a partial last line is still a line, like BufferedReader
                return (length == 0 || tooLong) ? null : decode(length);
            }
            if (b == '\n') {
                if (length > 0 && buffer[length - 1] == '\r') {
                    length--;
                }
                if (tooLong || length > maxBytes) {
                    throw new LineTooLongException(maxBytes);
                }
                return decode(length);
            }
            if (tooLong) {
                continue; // skip the rest of an over-long line without keeping it
            }
            if (length == buffer.length) {
                tooLong = true;
                continue;
            }
            buffer[length++] = (byte) b;
        }
    }

    private String decode(int length) {
        return new String(buffer, 0, length, StandardCharsets.UTF_8);
    }
}
