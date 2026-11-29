package com.ludorooms.client.ui;

import com.ludorooms.client.VoiceClient;
import com.ludorooms.client.VoiceStats;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.function.Supplier;

/**
 * F3: a small box in the top-right corner with live voice numbers (see VoiceStats). It sits on
 * the window's glass pane, has no mouse listeners (clicks go through) and is hidden by default.
 * Refreshed twice a second on the EDT from a snapshot; the audio threads never touch it.
 */
final class VoiceStatsOverlay extends JComponent {

    private static final int REFRESH_MS = 500;
    private static final int MARGIN = 12;
    private static final int TOP = 96; // below the screen headers, so their buttons stay usable
    private static final int PAD = 10;
    private static final Font FONT = new Font(Font.MONOSPACED, Font.PLAIN, 12);

    private final Supplier<VoiceClient> voice;
    private final Timer timer = new Timer(REFRESH_MS, e -> refresh());
    private List<String> lines = List.of("Voice off");

    VoiceStatsOverlay(Supplier<VoiceClient> voice) {
        this.voice = voice;
        setOpaque(false);
        setVisible(false);
    }

    void toggle() {
        boolean show = !isVisible();
        setVisible(show);
        if (show) {
            refresh();
            timer.start();
        } else {
            timer.stop();
        }
    }

    private void refresh() {
        VoiceClient client = voice.get();
        lines = client == null || client.getStatus() == VoiceClient.Status.OFF
                ? List.of("Voice off")
                : format(client.getStats().snapshot());
        repaint();
    }

    static List<String> format(VoiceStats.Snapshot s) {
        return List.of(
                "VOICE (F3)",
                String.format("delay (this side)  %5.0f ms", s.estimatedDelayMs()),
                String.format("loss               %5.1f %%", s.lossPercent()),
                String.format("jitter             %5.1f ms", s.jitterMs()),
                String.format("jitter buffer      %5.0f ms (start %d)", s.jitterBufferMs(), s.jitterTargetMs()),
                String.format("playback queue     %5d frames", s.queuedFrames()),
                String.format("speaker line fill  %5.0f ms", s.playbackFillMs()),
                String.format("mic / speaker line %s / %s", ms(s.captureBufferMs()), ms(s.playbackBufferMs())),
                String.format("missing frames     %5.1f /s", s.missingPerSecond()),
                String.format("line underruns     %5.1f /s", s.underrunsPerSecond()),
                String.format("queue drops        %5.1f /s", s.queueDropsPerSecond()),
                String.format("packets sent/recv  %4.0f / %.0f /s", s.sentPerSecond(), s.receivedPerSecond()));
    }

    private static String ms(double value) {
        return value < 0 ? "none" : String.format("%.0f ms", value);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        UiTheme.antialiasWithText(g2);
        g2.setFont(FONT);
        FontMetrics fm = g2.getFontMetrics();
        int width = 0;
        for (String line : lines) {
            width = Math.max(width, fm.stringWidth(line));
        }
        int boxW = width + 2 * PAD;
        int boxH = lines.size() * fm.getHeight() + 2 * PAD;
        int x = getWidth() - boxW - MARGIN;
        int y = TOP;
        g2.setColor(UiTheme.withAlpha(Color.BLACK, 200));
        g2.fillRoundRect(x, y, boxW, boxH, 10, 10);
        g2.setColor(UiTheme.BORDER_STRONG);
        g2.drawRoundRect(x, y, boxW, boxH, 10, 10);
        int baseline = y + PAD + fm.getAscent();
        for (int i = 0; i < lines.size(); i++) {
            g2.setColor(i == 0 ? UiTheme.GOLD : UiTheme.TEXT_PRIMARY);
            g2.drawString(lines.get(i), x + PAD, baseline + i * fm.getHeight());
        }
        g2.dispose();
    }
}
