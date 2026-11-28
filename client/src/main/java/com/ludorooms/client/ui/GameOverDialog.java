package com.ludorooms.client.ui;

import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;

/**
 * Shown when the match ends. Back to the room (for a rematch) or leave the room.
 */
public class GameOverDialog extends JDialog {

    // one row of the final standings
    public record Standing(String nickname, PlayerColor color, int finished, boolean left) {
    }

    private boolean closed = false;

    public GameOverDialog(Frame owner, String winnerNickname, boolean isLocalWinner, List<Standing> standings,
                          Runnable onBackToRoom, Runnable onLeaveRoom) {
        super(owner, "Game Over", true);
        // the X button does the same as "Back to Room", otherwise we'd be stuck on a dead game screen
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                close(onBackToRoom);
            }
        });
        setResizable(false);

        JPanel content = new JPanel(new BorderLayout(0, 22));
        content.setBackground(UiTheme.BG_CARD);
        content.setBorder(new EmptyBorder(28, 36, 26, 36));

        JPanel centerPanel = new JPanel();
        centerPanel.setLayout(new BoxLayout(centerPanel, BoxLayout.Y_AXIS));
        centerPanel.setOpaque(false);

        JLabel starLabel = new JLabel(Icons.star(UiTheme.GOLD, 56));
        starLabel.setAlignmentX(CENTER_ALIGNMENT);
        centerPanel.add(starLabel);
        centerPanel.add(Box.createVerticalStrut(14));

        JLabel titleLabel = UiTheme.label(isLocalWinner ? "Victory!" : "Game Over", UiTheme.FONT_TITLE,
                isLocalWinner ? UiTheme.SUCCESS : UiTheme.TEXT_PRIMARY);
        titleLabel.setAlignmentX(CENTER_ALIGNMENT);
        centerPanel.add(titleLabel);
        centerPanel.add(Box.createVerticalStrut(6));

        // a win with fewer than 4 pawns home means everyone else left
        boolean byForfeit = standings.stream()
                .anyMatch(st -> st.nickname().equalsIgnoreCase(winnerNickname) && st.finished() < 4);
        String desc;
        if (byForfeit) {
            desc = isLocalWinner ? "Everyone else left, so you win!" : "Everyone else left, so " + winnerNickname + " wins.";
        } else {
            desc = isLocalWinner ? "Congratulations! You moved all 4 pawns home!" : winnerNickname + " moved all 4 pawns home!";
        }
        JLabel messageLabel = UiTheme.label(desc, UiTheme.FONT_BODY, UiTheme.TEXT_MUTED);
        messageLabel.setAlignmentX(CENTER_ALIGNMENT);
        centerPanel.add(messageLabel);
        centerPanel.add(Box.createVerticalStrut(18));

        // final standings: most pawns home first
        JPanel table = UiTheme.card(new JPanel(new GridLayout(0, 1, 0, 6)), 12, 16);
        table.setBackground(UiTheme.BG_RAISED);
        for (Standing st : standings) {
            JPanel row = new JPanel(new BorderLayout(10, 0));
            row.setOpaque(false);
            JLabel name = UiTheme.label(st.nickname() + (st.left() ? "  (left)" : ""), UiTheme.FONT_BODY_BOLD,
                    st.left() ? UiTheme.TEXT_DISABLED : UiTheme.TEXT_PRIMARY);
            name.setIcon(Icons.playerMark(st.color(), UiTheme.colorOf(st.color()), 14));
            name.setIconTextGap(10);
            row.add(name, BorderLayout.WEST);
            JLabel home = new JLabel(Icons.homePips(st.finished(), UiTheme.colorOf(st.color())));
            home.setToolTipText(st.finished() + " of 4 pawns home");
            row.add(home, BorderLayout.EAST);
            table.add(row);
        }
        table.setAlignmentX(CENTER_ALIGNMENT);
        centerPanel.add(table);

        content.add(centerPanel, BorderLayout.CENTER);

        JButton roomButton = ThemedButtonUI.primary("Back to Room");
        roomButton.setFont(UiTheme.FONT_HEADER);
        roomButton.setPreferredSize(new Dimension(180, 44));
        roomButton.setToolTipText("Stay in the room. The host can start a rematch.");
        roomButton.addActionListener(e -> close(onBackToRoom));

        JButton leaveButton = ThemedButtonUI.danger("Leave Room");
        leaveButton.setPreferredSize(new Dimension(140, 44));
        leaveButton.addActionListener(e -> close(onLeaveRoom));

        JPanel buttonWrapper = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
        buttonWrapper.setOpaque(false);
        buttonWrapper.add(roomButton);
        buttonWrapper.add(leaveButton);
        content.add(buttonWrapper, BorderLayout.SOUTH);

        setContentPane(content);
        getRootPane().setDefaultButton(roomButton);
        pack();
        setLocationRelativeTo(owner);
    }

    // closes without running either action (e.g. the host already started a rematch)
    public void dismiss() {
        close(null);
    }

    private void close(Runnable action) {
        if (closed) {
            return;
        }
        closed = true;
        dispose();
        if (action != null) {
            action.run();
        }
    }
}
