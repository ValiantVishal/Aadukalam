package com.ludorooms.server;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class BoundedLineReaderTest {

    private static final int MAX = 512;

    private static BoundedLineReader reader(String text) {
        return new BoundedLineReader(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), MAX);
    }

    @Test
    @DisplayName("LF and CRLF lines, partial last line, then end of stream")
    void readsLines() throws IOException {
        BoundedLineReader r = reader("PING\r\nCHAT|hi\n\nLAST");
        assertEquals("PING", r.readLine());
        assertEquals("CHAT|hi", r.readLine());
        assertEquals("", r.readLine());
        assertEquals("LAST", r.readLine());
        assertNull(r.readLine());
    }

    @Test
    @DisplayName("Exactly 512 bytes is fine (with or without CR); 513 is too long and the next line still reads")
    void limitIsInclusive() throws IOException {
        String ok = "a".repeat(MAX);
        BoundedLineReader r = reader(ok + "\n" + ok + "\r\n" + ok + "b\nPING\n");
        assertEquals(ok, r.readLine());
        assertEquals(ok, r.readLine());
        assertThrows(BoundedLineReader.LineTooLongException.class, r::readLine);
        assertEquals("PING", r.readLine());
    }

    @Test
    @DisplayName("The limit counts UTF-8 bytes, not chars")
    void countsBytes() throws IOException {
        String twoByteChars = "é".repeat(MAX / 2); // 512 bytes
        BoundedLineReader r = reader(twoByteChars + "\n" + twoByteChars + "é\n");
        assertEquals(twoByteChars, r.readLine());
        assertThrows(BoundedLineReader.LineTooLongException.class, r::readLine);
    }

    @Test
    @DisplayName("A 50 MB line without a newline is skipped without being kept in memory")
    void hugeLineIsSkipped() throws IOException {
        long hugeBytes = 50L * 1024 * 1024;
        InputStream endless = new InputStream() {
            private long left = hugeBytes;

            @Override
            public int read() {
                return left-- > 0 ? 'x' : -1;
            }

            @Override
            public int read(byte[] b, int off, int len) {
                if (left <= 0) {
                    return -1;
                }
                int n = (int) Math.min(len, left);
                java.util.Arrays.fill(b, off, off + n, (byte) 'x');
                left -= n;
                return n;
            }
        };
        InputStream in = new SequenceInputStream(endless,
                new ByteArrayInputStream("\nPING\n".getBytes(StandardCharsets.UTF_8)));
        BoundedLineReader r = new BoundedLineReader(in, MAX);

        assertThrows(BoundedLineReader.LineTooLongException.class, r::readLine);
        assertEquals("PING", r.readLine());
    }
}
