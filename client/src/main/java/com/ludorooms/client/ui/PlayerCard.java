package com.ludorooms.client.ui;

import com.ludorooms.client.ClientPrefs;
import com.ludorooms.client.VoiceClient;
import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.RoundRectangle2D;

/**
 * One player's seat beside their yard: shape chip, name, YOU/HOST/MUTED/LEFT tags, pawns home,
 * speaking dot and, on their turn, a glowing border with the draining turn timer.
 * Right-click, or focus it and press M / Shift+F10 / the context-menu key, to mute or unmute.
 */
public class PlayerCard extends JComponent {

    public static final int HEIGHT = 112;
    private static final int GLOW = 4;     // margin kept free for the turn glow
    private static final int PAD = 12;
    private static final int LOW_TIME_SECONDS = 5;

    private final MainFrame mainFrame;
    private final PlayerColor color;

    private String nickname;
    private int finished = 0;
    private boolean left = false;
    private boolean speaking = false;
    private boolean turn = false;
    private int place = 0; // 1 = finished 1st; 0 = still playing
    private long turnDeadline = 0;
    private long turnLengthMs = 1;

    public PlayerCard(MainFrame mainFrame, PlayerColor color) {
        this.mainFrame = mainFrame;
        this.color = color;
        setFocusable(true);
        setOpaque(false);
        setToolTipText("Right-click to mute or unmute (keyboard: select and press M, or Shift+F10)");

        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                maybeShowMenu(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybeShowMenu(e); // popup trigger comes on release on Windows
            }
        });
        addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                repaint();
            }
        });

        // bound WHEN_FOCUSED, so M never fires while typing in chat
        InputMap im = getInputMap(JComponent.WHEN_FOCUSED);
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_M, 0), "toggleMute");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_F10, InputEvent.SHIFT_DOWN_MASK), "muteMenu");
        im.put(KeyStroke.getKeyStroke(KeyEvent.VK_CONTEXT_MENU, 0), "muteMenu");
        getActionMap().put("toggleMute", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                toggleMute();
            }
        });
        getActionMap().put("muteMenu", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                showMenu(PAD + GLOW, getHeight() - PAD);
            }
        });
    }

    public PlayerColor getPlayerColor() {
        return color;
    }

    public String getNickname() {
        return nickname;
    }

    // a seat with nobody in it isn't shown at all
    public void setPlayer(String nickname) {
        this.nickname = nickname;
        this.finished = 0;
        this.left = false;
        this.speaking = false;
        this.turn = false;
        this.place = 0;
        setVisible(nickname != null);
        repaint();
    }

    public void setFinished(int finished) {
        this.finished = finished;
        repaint();
    }

    public void setPlace(int place) {
        this.place = place;
        repaint();
    }

    public void setLeft(boolean left) {
        this.left = left;
        this.turn = left ? false : turn;
        repaint();
    }

    public boolean isLeft() {
        return left;
    }

    public void setSpeaking(boolean speaking) {
        this.speaking = speaking;
        repaint();
    }

    public void setTurn(boolean turn, long localDeadline) {
        this.turn = turn;
        if (turn) {
            this.turnDeadline = localDeadline;
            this.turnLengthMs = Math.max(1, localDeadline - System.currentTimeMillis());
        }
        repaint();
    }

    public boolean isTurn() {
        return turn;
    }

    public long remainingMs() {
        return Math.max(0, turnDeadline - System.currentTimeMillis());
    }

    private boolean isMe() {
        return nickname != null && nickname.equalsIgnoreCase(mainFrame.getCurrentNickname());
    }

    private boolean isMuted() {
        VoiceClient voice = mainFrame.getVoiceClient();
        return voice != null && nickname != null && voice.isUserMuted(nickname);
    }

    private void toggleMute() {
        VoiceClient voice = mainFrame.getVoiceClient();
        if (voice == null || nickname == null || isMe()) {
            return;
        }
        if (voice.isUserMuted(nickname)) {
            voice.unmuteUser(nickname);
        } else {
            voice.muteUser(nickname);
        }
        repaint();
    }

    private void maybeShowMenu(MouseEvent e) {
        if (e.isPopupTrigger()) {
            showMenu(e.getX(), e.getY());
        }
    }

    private void showMenu(int x, int y) {
        VoiceClient voice = mainFrame.getVoiceClient();
        if (voice == null || nickname == null || isMe()) {
            return;
        }
        boolean muted = voice.isUserMuted(nickname);
        JMenuItem item = new JMenuItem(muted ? "Unmute " + nickname : "Mute " + nickname);
        item.addActionListener(a -> toggleMute());
        JPopupMenu menu = new JPopupMenu();
        menu.add(item);
        menu.show(this, x, y);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(140, HEIGHT);
    }

    @Override
    protected void paintComponent(Graphics g) {
        if (nickname == null) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        Color playerColor = UiTheme.colorOf(color);
        float x = GLOW;
        float y = GLOW;
        float w = getWidth() - GLOW * 2f;
        float h = getHeight() - GLOW * 2f;
        RoundRectangle2D.Float shape = new RoundRectangle2D.Float(x, y, w, h, UiTheme.CARD_RADIUS, UiTheme.CARD_RADIUS);

        // current player: soft glow outside the border, tinted fill, colored border
        if (turn) {
            for (int i = GLOW; i >= 1; i--) {
                g2.setColor(UiTheme.withAlpha(playerColor, 30 + (GLOW - i) * 20));
                g2.setStroke(new BasicStroke(i * 2f));
                g2.draw(shape);
            }
        }
        g2.setColor(turn ? UiTheme.mix(UiTheme.BG_CARD, playerColor, 0.14) : UiTheme.BG_CARD);
        g2.fill(shape);
        g2.setStroke(new BasicStroke(turn ? 2f : 1f));
        g2.setColor(turn ? playerColor : UiTheme.BORDER_COLOR);
        g2.draw(shape);

        // keyboard focus: an outline, not just a color change
        if (isFocusOwner()) {
            g2.setColor(UiTheme.PRIMARY);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(new RoundRectangle2D.Float(x + 3, y + 3, w - 6, h - 6, UiTheme.CARD_RADIUS - 2, UiTheme.CARD_RADIUS - 2));
        }

        float cx = x + PAD;
        float cw = w - PAD * 2;

        // row 1: shape chip, name, speaking dot
        Color chip = left ? UiTheme.mix(playerColor, UiTheme.BG_CARD, 0.7) : playerColor;
        float rowY = y + PAD;
        g2.setColor(chip);
        g2.fill(Icons.playerShape(color, cx + 7, rowY + 9, 7));
        g2.setFont(UiTheme.FONT_BODY_BOLD);
        FontMetrics fm = g2.getFontMetrics();
        float nameX = cx + 20;
        float nameMax = cw - 20 - (speaking ? 14 : 0);
        g2.setColor(left ? UiTheme.TEXT_DISABLED : UiTheme.TEXT_PRIMARY);
        g2.drawString(fit(nickname, fm, nameMax), nameX, rowY + 9 + (fm.getAscent() - fm.getDescent()) / 2f);
        if (speaking) {
            g2.setColor(UiTheme.SUCCESS);
            g2.fillOval((int) (cx + cw - 9), (int) (rowY + 5), 9, 9);
        }

        // row 2: tags
        rowY += 24;
        StringBuilder tags = new StringBuilder();
        if (isMe()) {
            tags.append("YOU  ");
        }
        if (nickname.equalsIgnoreCase(mainFrame.getCurrentHost())) {
            tags.append("HOST  ");
        }
        boolean muted = isMuted();
        if (muted) {
            tags.append("MUTED  ");
        }
        if (left) {
            tags.append("LEFT");
        }
        g2.setFont(UiTheme.FONT_SMALL_BOLD);
        fm = g2.getFontMetrics();
        g2.setColor(left || muted ? UiTheme.DANGER : UiTheme.TEXT_MUTED);
        g2.drawString(fit(tags.toString().trim(), fm, cw), cx, rowY + fm.getAscent());

        // row 3: pawns home
        rowY += 22;
        Icons.homePips(finished, playerColor).paintIcon(this, g2, (int) cx, (int) rowY + 2);
        if (place > 0) {
            // finished: a gold "1st" pill where "home" was, so the name keeps its full width
            String placeText = GameOverDialog.placeText(place);
            g2.setFont(UiTheme.FONT_SMALL_BOLD);
            fm = g2.getFontMetrics();
            float badgeW = fm.stringWidth(placeText) + 14;
            float bx = cx + 58;
            g2.setColor(UiTheme.GOLD);
            g2.fill(new RoundRectangle2D.Float(bx, rowY - 3, badgeW, 18, 18, 18));
            g2.setColor(UiTheme.TEXT_ON_PLAYER);
            g2.drawString(placeText, bx + 7, rowY + 6 + (fm.getAscent() - fm.getDescent()) / 2f);
        } else {
            g2.setFont(UiTheme.FONT_SMALL);
            fm = g2.getFontMetrics();
            g2.setColor(UiTheme.TEXT_MUTED);
            g2.drawString("home", cx + 58, rowY + fm.getAscent() - 1);
        }

        // row 4: the draining turn timer, only on the current player's card
        rowY += 22;
        if (turn && turnDeadline > 0) {
            long remaining = remainingMs();
            int seconds = (int) Math.ceil(remaining / 1000.0);
            boolean low = remaining > 0 && seconds <= LOW_TIME_SECONDS;
            g2.setFont(UiTheme.FONT_BODY_BOLD.deriveFont(16f));
            fm = g2.getFontMetrics();
            String secText = seconds + "s";
            int secW = fm.stringWidth(secText);
            g2.setColor(low ? UiTheme.DANGER : UiTheme.TEXT_PRIMARY);
            g2.drawString(secText, cx + cw - secW, rowY + fm.getAscent() - 2);

            float barW = cw - secW - 10;
            float barY = rowY + 6;
            g2.setColor(UiTheme.BG_INPUT);
            g2.fill(new RoundRectangle2D.Float(cx, barY, barW, 6, 6, 6));
            float fraction = Math.min(1f, remaining / (float) turnLengthMs);
            if (fraction > 0) {
                Color fill = low ? UiTheme.DANGER : playerColor;
                if (low && !ClientPrefs.isReduceMotion()) {
                    double pulse = (Math.sin(System.currentTimeMillis() / 160.0) + 1) / 2;
                    fill = UiTheme.mix(fill, UiTheme.TEXT_PRIMARY, 0.25 * pulse);
                }
                g2.setColor(fill);
                g2.fill(new RoundRectangle2D.Float(cx, barY, Math.max(6, barW * fraction), 6, 6, 6));
            }
        }
        g2.dispose();
    }

    // cut text to fit, with "..." at the end
    private static String fit(String text, FontMetrics fm, float maxWidth) {
        if (fm.stringWidth(text) <= maxWidth) {
            return text;
        }
        String cut = text;
        while (!cut.isEmpty() && fm.stringWidth(cut + "...") > maxWidth) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + "...";
    }
}
