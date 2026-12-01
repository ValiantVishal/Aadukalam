package com.ludorooms.client.ui;

import com.ludorooms.client.SoundEffects;
import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import java.awt.*;
import java.util.EnumMap;
import java.util.Map;

/**
 * The board with each player's card beside their own yard:
 * red top-left, green top-right, blue bottom-left, yellow bottom-right.
 * Cards sit in columns outside the board, lined up with the board frame, so they never overlap it.
 */
public class BoardArea extends JPanel {

    private static final int GAP = 10;
    private static final int MIN_COLUMN = 116;
    private static final int MAX_COLUMN = 190;
    private static final int TURN_TICK_MS = 100;

    private final MainFrame mainFrame;
    private final GameBoardPanel board;
    private final DiceView dice;
    private PlayerColor diceColor; // the die sits next to this player's card
    private final Map<PlayerColor, PlayerCard> cards = new EnumMap<>(PlayerColor.class);

    private PlayerCard turnCard;
    private boolean lowTimeWarned = false;
    // repaints only the current player's card while their timer drains
    private final Timer turnTimer = new Timer(TURN_TICK_MS, e -> tickTurn());

    public BoardArea(MainFrame mainFrame, GameBoardPanel board, DiceView dice) {
        super(null); // positioned in doLayout
        this.mainFrame = mainFrame;
        this.board = board;
        this.dice = dice;
        setOpaque(false);
        dice.setVisible(false);
        add(dice); // added first so it paints above anything it touches
        add(board);
        for (PlayerColor c : PlayerColor.values()) {
            PlayerCard card = new PlayerCard(mainFrame, c);
            card.setVisible(false);
            cards.put(c, card);
            add(card);
        }
    }

    public static boolean isLeftColumn(PlayerColor c) {
        return c == PlayerColor.RED || c == PlayerColor.BLUE;
    }

    public static boolean isTopRow(PlayerColor c) {
        return c == PlayerColor.RED || c == PlayerColor.GREEN;
    }

    @Override
    public void doLayout() {
        int w = getWidth();
        int h = getHeight();
        int column = Math.max(MIN_COLUMN, Math.min(MAX_COLUMN, (int) (w * 0.17)));
        int boardX = column + GAP;
        int boardW = Math.max(0, w - 2 * (column + GAP));
        board.setBounds(boardX, 0, boardW, h);

        Rectangle frame = GameBoardPanel.frameBounds(boardW, h, board.getGameLocation());
        int top = Math.max(4, frame.y);
        int bottom = Math.min(h - PlayerCard.HEIGHT - 4, frame.y + frame.height - PlayerCard.HEIGHT);
        for (PlayerCard card : cards.values()) {
            PlayerColor c = card.getPlayerColor();
            int x = isLeftColumn(c) ? 0 : w - column;
            int y = isTopRow(c) ? top : bottom;
            card.setBounds(x, y, column, PlayerCard.HEIGHT);
        }

        // die: next to the current player's card, on the board side of the column
        // (below a top card, above a bottom card), so it never covers the board
        if (diceColor != null && cards.get(diceColor).isVisible()) {
            // space between the top and bottom cards of this column
            int gapTop = top + PlayerCard.HEIGHT + 6;
            int gapBottom = bottom - 6;
            int size = Math.max(32, Math.min(DiceView.SIZE, gapBottom - gapTop));
            int x = isLeftColumn(diceColor) ? column - size : w - column;
            int y;
            if (gapBottom - gapTop >= DiceView.SIZE * 2) {
                y = isTopRow(diceColor) ? gapTop : gapBottom - size; // room to sit right next to the card
            } else {
                y = gapTop + (gapBottom - gapTop - size) / 2;        // tight: centre between the two cards
            }
            dice.setBounds(x, y, size, size);
            dice.setVisible(true);
        } else {
            dice.setVisible(false);
        }
    }

    public void setupPlayers(Map<String, PlayerColor> playerColors) {
        stopTimer();
        for (PlayerCard card : cards.values()) {
            card.setPlayer(null);
        }
        for (Map.Entry<String, PlayerColor> entry : playerColors.entrySet()) {
            cards.get(entry.getValue()).setPlayer(entry.getKey());
        }
        revalidate();
        repaint();
    }

    public void setTurn(PlayerColor color, long localDeadline) {
        for (PlayerCard card : cards.values()) {
            card.setTurn(false, 0);
        }
        turnCard = color != null ? cards.get(color) : null;
        diceColor = color;
        revalidate();
        doLayout();
        repaint();
        lowTimeWarned = false;
        if (turnCard != null) {
            turnCard.setTurn(true, localDeadline);
            turnTimer.start();
        } else {
            turnTimer.stop();
        }
    }

    // the die goes next to whoever rolled, on every client (normally already there since TURN_CHANGED)
    public void moveDiceTo(PlayerColor color) {
        if (color != null && color != diceColor) {
            diceColor = color;
            doLayout();
            repaint();
        }
    }

    public void stopTimer() {
        turnTimer.stop();
        diceColor = null;
        dice.setVisible(false);
        for (PlayerCard card : cards.values()) {
            card.setTurn(false, 0);
        }
        turnCard = null;
    }

    private void tickTurn() {
        if (turnCard == null) {
            turnTimer.stop();
            return;
        }
        long remaining = turnCard.remainingMs();
        boolean mine = turnCard.getNickname() != null
                && turnCard.getNickname().equalsIgnoreCase(mainFrame.getCurrentNickname());
        if (mine && !lowTimeWarned && remaining > 0 && remaining <= PlayerCard.LOW_TIME_SECONDS * 1000L) {
            lowTimeWarned = true;
            SoundEffects.play(SoundEffects.Sound.TIME_LOW); // one tick, only on your own turn
        }
        turnCard.repaint();
        if (remaining <= 0) {
            turnTimer.stop();
        }
    }

    public void setFinished(PlayerColor color, int finished) {
        cards.get(color).setFinished(finished);
    }

    public void setPlace(String nickname, int place) {
        PlayerCard card = find(nickname);
        if (card != null) {
            card.setPlace(place);
        }
    }

    public void markLeft(String nickname) {
        PlayerCard card = find(nickname);
        if (card != null) {
            card.setLeft(true);
        }
    }

    public void setSpeaking(String nickname, boolean speaking) {
        PlayerCard card = find(nickname);
        if (card != null) {
            card.setSpeaking(speaking);
        }
    }

    public void repaintCards() {
        cards.values().forEach(Component::repaint);
    }

    private PlayerCard find(String nickname) {
        for (PlayerCard card : cards.values()) {
            if (card.getNickname() != null && card.getNickname().equalsIgnoreCase(nickname)) {
                return card;
            }
        }
        return null;
    }
}
