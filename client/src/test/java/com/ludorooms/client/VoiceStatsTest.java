package com.ludorooms.client;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VoiceStatsTest {

    @Test
    @DisplayName("Loss comes from sequence gaps; delay adds the frame, the queue and the speaker line")
    void snapshotNumbers() {
        VoiceStats stats = new VoiceStats();
        stats.lineFormat(20, 16); // 8 kHz 16-bit mono: 16 bytes per ms
        stats.captureBuffer(1280);
        stats.playbackBuffer(1600);
        for (int i = 0; i < 9; i++) {
            stats.packetReceived(0);
        }
        stats.packetReceived(1); // one frame missing before this one
        stats.queued(3);
        stats.playbackFill(800);

        VoiceStats.Snapshot s = stats.snapshot();
        assertEquals(100.0 / 11, s.lossPercent(), 1e-9);
        assertEquals(60, s.jitterBufferMs(), 1e-9);
        assertEquals(50, s.playbackFillMs(), 1e-9);
        assertEquals(20 + 60 + 50, s.estimatedDelayMs(), 1e-9);
        assertEquals(80, s.captureBufferMs(), 1e-9);
        assertEquals(100, s.playbackBufferMs(), 1e-9);

        // rates are per snapshot window: nothing new, nothing counted
        assertEquals(0, stats.snapshot().receivedPerSecond(), 1e-9);
    }
}
