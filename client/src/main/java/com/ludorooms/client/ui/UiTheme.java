package com.ludorooms.client.ui;

import com.ludorooms.client.VoiceClient;
import com.ludorooms.shared.game.PlayerColor;

import javax.swing.BorderFactory;
import javax.swing.border.Border;
import java.awt.Color;
import java.awt.Font;

public final class UiTheme {

    private UiTheme() {
    }

    public static final Color BG_MAIN = new Color(248, 250, 252);
    public static final Color BG_CARD = Color.WHITE;
    public static final Color BORDER_COLOR = new Color(226, 232, 240);
    public static final Color TEXT_PRIMARY = new Color(15, 23, 42);
    public static final Color TEXT_MUTED = new Color(100, 116, 139);
    public static final Color PRIMARY = new Color(79, 70, 229);
    public static final Color SUCCESS = new Color(16, 185, 129);
    public static final Color DANGER = new Color(239, 68, 68);
    public static final Color GOLD = new Color(217, 119, 6);

    public static final Font FONT_TITLE = new Font("Segoe UI", Font.BOLD, 22);
    public static final Font FONT_SUBTITLE = new Font("Segoe UI", Font.PLAIN, 14);
    public static final Font FONT_HEADER = new Font("Segoe UI", Font.BOLD, 15);
    public static final Font FONT_BODY = new Font("Segoe UI", Font.PLAIN, 13);
    public static final Font FONT_BODY_BOLD = new Font("Segoe UI", Font.BOLD, 13);
    public static final Font FONT_SMALL = new Font("Segoe UI", Font.PLAIN, 11);
    public static final Font FONT_CODE = new Font("Consolas", Font.BOLD, 20);

    public static Color colorOf(PlayerColor color) {
        return Color.decode(color.getHexColor());
    }

    public static Color colorOf(VoiceClient.Status status) {
        return switch (status) {
            case READY -> SUCCESS;
            case MIC_UNAVAILABLE, SPEAKER_UNAVAILABLE -> GOLD;
            case NO_AUDIO, FAILED -> DANGER;
            case OFF, CONNECTING -> TEXT_MUTED;
        };
    }

    public static Border createCardBorder() {
        return BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_COLOR, 1, true),
                BorderFactory.createEmptyBorder(20, 24, 20, 24)
        );
    }
}
