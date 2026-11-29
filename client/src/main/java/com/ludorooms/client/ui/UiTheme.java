package com.ludorooms.client.ui;

import com.ludorooms.client.VoiceClient;
import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;

/**
 * Dark theme: every color and font the UI uses comes from here.
 * Text colors were checked against WCAG AA (4.5:1) on the backgrounds they sit on.
 */
public final class UiTheme {

    private UiTheme() {
    }

    // surfaces
    public static final Color BG_MAIN = new Color(0x0F172A);
    public static final Color BG_CARD = new Color(0x1E293B);
    public static final Color BG_INPUT = new Color(0x0B1220);
    public static final Color BG_RAISED = new Color(0x273449); // hover / selected rows
    public static final Color BORDER_COLOR = new Color(0x334155);
    public static final Color BORDER_STRONG = new Color(0x475569);

    // text
    public static final Color TEXT_PRIMARY = new Color(0xE2E8F0);   // 11.9:1 on cards
    public static final Color TEXT_MUTED = new Color(0x94A3B8);     // 5.7:1 on cards
    public static final Color TEXT_DISABLED = new Color(0x64748B);
    public static final Color TEXT_ON_FILL = Color.WHITE;           // on the *_FILL colors below
    public static final Color TEXT_ON_PLAYER = new Color(0x0F172A); // white fails on yellow (1.8:1)

    // accents as text/lines on dark surfaces
    public static final Color PRIMARY = new Color(0x818CF8);  // 4.9:1
    public static final Color SUCCESS = new Color(0x22C55E);  // 6.4:1
    public static final Color DANGER = new Color(0xF87171);   // 5.3:1
    public static final Color GOLD = new Color(0xF59E0B);     // 6.8:1

    // accents as button fills behind white text
    public static final Color PRIMARY_FILL = new Color(0x4F46E5); // 6.3:1
    public static final Color SUCCESS_FILL = new Color(0x15803D); // 5.0:1
    public static final Color DANGER_FILL = new Color(0xDC2626);  // 4.8:1

    // softer player colors (the protocol's PlayerColor hex values stay as they are)
    public static final Color PLAYER_RED = new Color(0xE5534B);
    public static final Color PLAYER_GREEN = new Color(0x3FB37F);
    public static final Color PLAYER_YELLOW = new Color(0xE8B931);
    public static final Color PLAYER_BLUE = new Color(0x4C8DF6);

    // board and dice (light surfaces inside the dark UI)
    public static final Color BOARD_FRAME = new Color(0x16213A);
    public static final Color BOARD_CELL = new Color(0xE6EBF2);
    public static final Color BOARD_GRID = new Color(0xB6C1D0);
    public static final Color BOARD_YARD_INNER = new Color(0xF4F6FA);
    public static final Color BOARD_STAR = new Color(0xC97A08);
    public static final Color DIE_FACE = new Color(0xF8FAFC);
    public static final Color DIE_PIP = new Color(0x0F172A);
    public static final Color MOVE_RING = new Color(0xFBBF24);
    public static final Color PAWN_RIM = Color.WHITE;
    public static final Color STAR_ON_COLOR = Color.WHITE;  // safe stars on the colored start cells
    public static final Color TURN_GLOW = Color.WHITE;      // reads on every yard color
    public static final Color SHADOW = Color.BLACK;         // always used with alpha

    public static final Font FONT_TITLE = new Font("Segoe UI", Font.BOLD, 26);
    public static final Font FONT_SUBTITLE = new Font("Segoe UI", Font.PLAIN, 14);
    public static final Font FONT_HEADER = new Font("Segoe UI", Font.BOLD, 16);
    public static final Font FONT_BODY = new Font("Segoe UI", Font.PLAIN, 14);
    public static final Font FONT_BODY_BOLD = new Font("Segoe UI", Font.BOLD, 14);
    // smallest text anywhere in the UI (tags, timestamps, hints); 13px minimum for readability
    public static final Font FONT_SMALL = new Font("Segoe UI", Font.PLAIN, 13);
    public static final Font FONT_SMALL_BOLD = new Font("Segoe UI", Font.BOLD, 13);
    public static final Font FONT_CODE = new Font("Consolas", Font.BOLD, 34);
    public static final Font FONT_CODE_INPUT = new Font("Consolas", Font.BOLD, 28);

    // animation timer periods: smooth motion, and slow glows that only need a few frames a second
    public static final int FRAME_MS = 16;
    public static final int PULSE_FRAME_MS = 60;

    public static final int CARD_RADIUS = 14;
    public static final int GAP = 12;

    // chat bubbles
    public static final Color CHAT_BUBBLE_OTHER = new Color(0xF1E9D2); // warm cream
    public static final Color CHAT_TEXT_OTHER = new Color(0x2B2620);   // 12.4:1 on the cream
    public static final Color CHAT_BUBBLE_SELF = new Color(0x766B3E);  // olive/gold; #8A7F4E gave only 3.6:1
    public static final Color CHAT_TEXT_SELF = new Color(0xF7F3E6);    // 4.8:1 on the olive
    public static final Color CHAT_AVATAR_NO_COLOR = BORDER_STRONG;    // no seat yet: grey with a light letter
    public static final Color CHAT_AVATAR_LETTER_ON_GREY = TEXT_PRIMARY; // 6.2:1 (dark text is 2.4:1)
    public static final int CHAT_AVATAR = 40;
    public static final int CHAT_AVATAR_COMPACT = 32;        // when the chat is narrower than CHAT_COMPACT_WIDTH
    public static final int CHAT_COMPACT_WIDTH = 280;
    public static final int CHAT_AVATAR_GAP = 10;            // avatar to bubble; the tail sits in this gap
    public static final int CHAT_TAIL = 7;
    public static final int CHAT_BUBBLE_RADIUS = 18;        // corner arc (diameter)
    public static final int CHAT_BUBBLE_PAD_X = 12;
    public static final int CHAT_BUBBLE_PAD_Y = 8;
    public static final double CHAT_BUBBLE_MAX_SHARE = 0.75; // of the chat width
    public static final int CHAT_PAD = 10;                   // around the message list
    public static final int CHAT_MESSAGE_GAP = 10;           // between groups
    public static final int CHAT_GROUP_GAP = 4;              // between bubbles of one group
    public static final long CHAT_GROUP_WINDOW_MS = 60_000;  // same sender within a minute: one group
    public static final int CHAT_HOVER_DELAY_MS = 300;       // timestamp appears after hovering this long
    public static final int CHAT_NEAR_BOTTOM = 24;           // px from the end that still counts as "at the newest"

    // game animation (Reduce motion skips these): a die roll from first tumble to landing,
    // one cell of a pawn's walk, and the beat between a capturing pawn landing and the captured one going home
    public static final int DICE_ROLL_MS = 1000;
    public static final int PAWN_HOP_MS = 120;
    public static final int CAPTURE_PAUSE_MS = 250;
    // only one pawn can move: it moves on its own after this beat, so you see the ring first
    public static final int AUTO_MOVE_DELAY_MS = 350;
    public static final int AUTO_MOVE_DELAY_REDUCED_MS = 50;  // with Reduce motion

    public static Color colorOf(PlayerColor color) {
        return switch (color) {
            case RED -> PLAYER_RED;
            case GREEN -> PLAYER_GREEN;
            case YELLOW -> PLAYER_YELLOW;
            case BLUE -> PLAYER_BLUE;
        };
    }

    public static Color colorOf(VoiceClient.Status status) {
        return switch (status) {
            case READY -> SUCCESS;
            case MIC_UNAVAILABLE, SPEAKER_UNAVAILABLE -> GOLD;
            case NO_AUDIO, FAILED -> DANGER;
            case OFF, CONNECTING -> TEXT_MUTED;
        };
    }

    // amountOfB = 0 gives a, 1 gives b
    public static Color mix(Color a, Color b, double amountOfB) {
        double k = 1 - amountOfB;
        return new Color(
                (int) (a.getRed() * k + b.getRed() * amountOfB),
                (int) (a.getGreen() * k + b.getGreen() * amountOfB),
                (int) (a.getBlue() * k + b.getBlue() * amountOfB));
    }

    public static Color lighten(Color c, double amount) {
        return mix(c, Color.WHITE, amount);
    }

    public static Color darken(Color c, double amount) {
        return mix(c, Color.BLACK, amount);
    }

    // smooth edges for painted shapes
    public static void antialias(Graphics2D g2) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    }

    // for components that also paint their own text
    public static void antialiasWithText(Graphics2D g2) {
        antialias(g2);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    }

    // baseline that centres one line of text on centerY
    public static float centeredBaseline(FontMetrics fm, float centerY) {
        return centerY + (fm.getAscent() - fm.getDescent()) / 2f;
    }

    public static Color withAlpha(Color c, int alpha) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha);
    }

    // rounded card with the standard padding; the panel must not paint its own square background
    public static <T extends JComponent> T card(T panel) {
        return card(panel, 20, 22);
    }

    public static <T extends JComponent> T card(T panel, int padV, int padH) {
        panel.setOpaque(false);
        panel.setBackground(BG_CARD);
        panel.setBorder(new CardBorder(CARD_RADIUS, new Insets(padV, padH, padV, padH)));
        return panel;
    }

    public static JLabel label(String text, Font font, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(font);
        label.setForeground(color);
        return label;
    }

    // HTML-wrapped text at a fixed width; escapes the text so user input can't inject markup
    public static String wrap(String text, int widthPx) {
        if (text == null || text.isBlank()) {
            return " ";
        }
        String escaped = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<html><div style='width:" + widthPx + "px'>" + escaped + "</div></html>";
    }

    public static void styleField(JTextField field) {
        field.setFont(FONT_BODY);
        field.setBackground(BG_INPUT);
        field.setForeground(TEXT_PRIMARY);
        field.setCaretColor(TEXT_PRIMARY);
        field.setSelectionColor(PRIMARY_FILL);
        field.setSelectedTextColor(TEXT_ON_FILL);
        field.setDisabledTextColor(TEXT_DISABLED);
        field.setBorder(new FieldBorder());
        // repaint the outline when focus moves in or out
        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                field.repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                field.repaint();
            }
        });
    }

    public static void styleScroll(JScrollPane scroll) {
        scroll.setBorder(new EmptyBorder(0, 0, 0, 0));
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUI(new ThemedScrollBarUI());
        scroll.getHorizontalScrollBar().setUI(new ThemedScrollBarUI());
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(8, 0));
        scroll.getVerticalScrollBar().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
    }

    // defaults for anything we don't style by hand (lists, text areas, tooltips, popups, spinners)
    public static void installDefaults() {
        put("Panel.background", BG_MAIN);
        put("Label.foreground", TEXT_PRIMARY);
        put("TextField.background", BG_INPUT);
        put("TextField.foreground", TEXT_PRIMARY);
        put("TextField.caretForeground", TEXT_PRIMARY);
        put("TextArea.background", BG_INPUT);
        put("TextArea.foreground", TEXT_PRIMARY);
        put("TextArea.caretForeground", TEXT_PRIMARY);
        put("List.background", BG_INPUT);
        put("List.foreground", TEXT_PRIMARY);
        put("List.selectionBackground", BG_RAISED);
        put("List.selectionForeground", TEXT_PRIMARY);
        put("ScrollPane.background", BG_CARD);
        put("Viewport.background", BG_INPUT);
        put("ToolTip.background", BG_RAISED);
        put("ToolTip.foreground", TEXT_PRIMARY);
        put("PopupMenu.background", BG_CARD);
        put("PopupMenu.border", null);
        put("MenuItem.background", BG_CARD);
        put("MenuItem.foreground", TEXT_PRIMARY);
        put("MenuItem.selectionBackground", BG_RAISED);
        put("MenuItem.selectionForeground", TEXT_PRIMARY);
        put("Separator.foreground", BORDER_COLOR);
        put("OptionPane.background", BG_CARD);
        put("OptionPane.messageForeground", TEXT_PRIMARY);
        UIManager.put("ToolTip.border", BorderFactory.createLineBorder(BORDER_COLOR));
        UIManager.put("ToolTip.font", new FontUIResource(FONT_SMALL));
        UIManager.put("MenuItem.font", new FontUIResource(FONT_BODY));
        UIManager.put("Label.font", new FontUIResource(FONT_BODY));
        UIManager.put("Button.font", new FontUIResource(FONT_BODY_BOLD));
        UIManager.put("ToggleButton.font", new FontUIResource(FONT_BODY_BOLD));
        UIManager.put("TextField.font", new FontUIResource(FONT_BODY));
        UIManager.put("TextArea.font", new FontUIResource(FONT_BODY));
        UIManager.put("List.font", new FontUIResource(FONT_BODY));
    }

    private static void put(String key, Color color) {
        UIManager.put(key, color != null ? new ColorUIResource(color) : null);
    }
}
