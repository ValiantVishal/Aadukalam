package com.ludorooms.client.ui;

import com.ludorooms.client.ClientPrefs;
import com.ludorooms.client.DiscoveryBrowser;
import com.ludorooms.client.GameList;
import com.ludorooms.client.GameLocation;
import com.ludorooms.server.ChatServer;
import com.ludorooms.shared.AppVersion;
import com.ludorooms.shared.ConfigLoader;
import com.ludorooms.shared.Discovery;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.List;

/**
 * "Join a Game": the games found on the network (LAN discovery, refreshed while this screen
 * shows), each with a Join button, and below them the host's address typed in by hand
 * (remembered for next time; the way in over a VPN, where discovery can't reach).
 */
public class JoinGamePanel extends JPanel {

    private static final int CARD_WIDTH = 520;
    private static final int LIST_HEIGHT = 230;
    private static final int LIST_REFRESH_MS = 500;

    private final MainFrame mainFrame;
    private final JTextField hostField;
    private final JTextField portField;
    private final JButton joinButton;
    private final JButton backButton;
    private final JLabel errorLabel;
    private final JPanel gameRows = new JPanel();
    private final JLabel listStatus;
    private final GameList gameList = new GameList();
    private final DiscoveryBrowser browser = new DiscoveryBrowser(gameList);
    private final Timer listTimer;
    private List<GameList.FoundGame> shown = new ArrayList<>();
    private boolean joining = false;

    public JoinGamePanel(MainFrame mainFrame) {
        this.mainFrame = mainFrame;
        setLayout(new GridBagLayout());
        setBackground(UiTheme.BG_MAIN);

        JPanel card = UiTheme.card(new JPanel(new GridBagLayout()), 24, 28);
        card.setBackground(new Color(15, 23, 42, 175));
        card.setBorder(new CardBorder(UiTheme.CARD_RADIUS, new Insets(24, 28, 24, 28), new Color(255, 255, 255, 48)));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1;

        gbc.insets = new Insets(0, 0, 4, 0);
        JLabel title = UiTheme.label("Join a Game", UiTheme.FONT_TITLE, UiTheme.TEXT_PRIMARY);
        title.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(title, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 16, 0);
        JLabel subtitle = UiTheme.label("Games on your network", UiTheme.FONT_SUBTITLE, UiTheme.TEXT_MUTED);
        subtitle.setHorizontalAlignment(SwingConstants.CENTER);
        card.add(subtitle, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 6, 0);
        gameRows.setLayout(new BoxLayout(gameRows, BoxLayout.Y_AXIS));
        gameRows.setOpaque(false);
        // rows stay at the top and as wide as the list, so the Join buttons are always visible
        JPanel rowsTop = new WidthTrackingPanel();
        rowsTop.setOpaque(false);
        rowsTop.add(gameRows, BorderLayout.NORTH);
        JScrollPane listScroll = new JScrollPane(rowsTop) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                UiTheme.antialias(g2);
                g2.setColor(new Color(10, 15, 28, 125));
                g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 12, 12));
                g2.dispose();
                super.paintComponent(g);
            }
        };
        listScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        UiTheme.styleScroll(listScroll);
        listScroll.setOpaque(false);
        listScroll.setBorder(BorderFactory.createLineBorder(new Color(255, 255, 255, 36), 1));
        listScroll.getViewport().setOpaque(false);
        listScroll.setPreferredSize(new Dimension(CARD_WIDTH, LIST_HEIGHT));
        card.add(listScroll, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 18, 0);
        listStatus = UiTheme.label(" ", UiTheme.FONT_SMALL, UiTheme.TEXT_MUTED);
        card.add(listStatus, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 8, 0);
        card.add(UiTheme.label("Or enter the IP manually", UiTheme.FONT_HEADER, UiTheme.TEXT_PRIMARY), gbc);

        gbc.gridy++;
        gbc.gridwidth = 1;
        gbc.insets = new Insets(0, 0, 6, 8);
        card.add(UiTheme.label("Host IP address", UiTheme.FONT_SMALL_BOLD, UiTheme.TEXT_MUTED), gbc);
        gbc.gridx = 1;
        gbc.weightx = 0;
        gbc.insets = new Insets(0, 0, 6, 0);
        card.add(UiTheme.label("Port", UiTheme.FONT_SMALL_BOLD, UiTheme.TEXT_MUTED), gbc);

        gbc.gridx = 0;
        gbc.gridy++;
        gbc.weightx = 1;
        gbc.insets = new Insets(0, 0, 12, 8);
        hostField = new JTextField(ClientPrefs.getLastHost(ConfigLoader.getString("server.host", "")));
        UiTheme.styleField(hostField);
        hostField.setPreferredSize(new Dimension(300, 40));
        card.add(hostField, gbc);

        gbc.gridx = 1;
        gbc.weightx = 0;
        gbc.insets = new Insets(0, 0, 12, 0);
        portField = new JTextField(String.valueOf(ClientPrefs.getLastPort(
                ConfigLoader.getInt("server.tcp.port", ChatServer.DEFAULT_TCP_PORT))));
        UiTheme.styleField(portField);
        portField.setPreferredSize(new Dimension(100, 40));
        card.add(portField, gbc);

        gbc.gridx = 0;
        gbc.gridy++;
        gbc.gridwidth = 2;
        gbc.weightx = 1;
        gbc.insets = new Insets(0, 0, 8, 0);
        errorLabel = UiTheme.label(" ", UiTheme.FONT_SMALL, UiTheme.DANGER);
        card.add(errorLabel, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(0, 0, 10, 0);
        joinButton = ThemedButtonUI.primary("Join");
        joinButton.setFont(UiTheme.FONT_HEADER);
        joinButton.setPreferredSize(new Dimension(CARD_WIDTH, 44));
        joinButton.addActionListener(e -> joinManual());
        card.add(joinButton, gbc);

        gbc.gridy++;
        gbc.fill = GridBagConstraints.NONE;
        gbc.insets = new Insets(0, 0, 0, 0);
        backButton = ThemedButtonUI.link("Back");
        backButton.addActionListener(e -> {
            if (!joining) {
                mainFrame.showCard(MainFrame.CARD_HOME);
            }
        });
        card.add(backButton, gbc);

        KeyAdapter enterJoins = new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_ENTER && !joining) {
                    joinManual();
                }
            }
        };
        hostField.addKeyListener(enterJoins);
        portField.addKeyListener(enterJoins);

        add(card);

        listTimer = new Timer(LIST_REFRESH_MS, e -> refreshList());
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        int w = getWidth();
        int h = getHeight();
        GameLocation loc = ClientPrefs.getSelectedLocation();
        BufferedImage bg = loc != null ? loc.getGameplayImage() : null;
        if (bg != null && w > 0 && h > 0) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            double imgRatio = (double) bg.getWidth() / bg.getHeight();
            double pRatio = (double) w / h;
            int drawW, drawH, drawX, drawY;
            if (pRatio > imgRatio) {
                drawW = w;
                drawH = (int) (w / imgRatio);
                drawX = 0;
                drawY = (h - drawH) / 2;
            } else {
                drawH = h;
                drawW = (int) (h * imgRatio);
                drawX = (w - drawW) / 2;
                drawY = 0;
            }
            g2.drawImage(bg, drawX, drawY, drawW, drawH, null);
            g2.setColor(new Color(8, 12, 24, 55));
            g2.fillRect(0, 0, w, h);
            g2.dispose();
        }
    }

    public void onEntered() {
        setJoining(false);
        showError(" ");
        gameList.clear();
        shown = null;
        try {
            browser.start();
            listStatus.setText("Looking for games...");
        } catch (SocketException e) {
            listStatus.setText("Can't search the network (" + e.getMessage() + "). Enter the IP below.");
        }
        refreshList();
        listTimer.start();
        repaint();
    }

    // another screen is showing: stop broadcasting
    public void onLeft() {
        listTimer.stop();
        browser.stop();
    }

    private void refreshList() {
        List<GameList.FoundGame> games = gameList.current(System.currentTimeMillis());
        if (shown != null && sameGames(games, shown)) {
            return;
        }
        shown = games;
        gameRows.removeAll();
        if (games.isEmpty()) {
            JLabel empty = UiTheme.label(UiTheme.wrap("No games found yet. Make sure you're on the same Wi-Fi as the host "
                    + "and that they clicked Host a Game.", CARD_WIDTH - 40), UiTheme.FONT_SMALL, UiTheme.TEXT_MUTED);
            empty.setBorder(new EmptyBorder(14, 14, 14, 14));
            gameRows.add(empty);
        }
        for (GameList.FoundGame game : games) {
            gameRows.add(row(game));
        }
        if (browser.isRunning()) {
            listStatus.setText(games.isEmpty() ? "Looking for games..."
                    : games.size() + (games.size() == 1 ? " game found" : " games found") + ". Still looking...");
        }
        gameRows.revalidate();
        gameRows.repaint();
    }

    // the list only changes when a game appears, goes, or its players/state change
    private static boolean sameGames(List<GameList.FoundGame> a, List<GameList.FoundGame> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).address().equals(b.get(i).address()) || !a.get(i).info().equals(b.get(i).info())) {
                return false;
            }
        }
        return true;
    }

    private JComponent row(GameList.FoundGame game) {
        Discovery.GameInfo info = game.info();
        boolean ok = game.compatible();
        JPanel row = new JPanel(new BorderLayout(12, 0)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                UiTheme.antialias(g2);
                g2.setColor(new Color(255, 255, 255, 18));
                g2.fill(new RoundRectangle2D.Float(4, 3, getWidth() - 8, getHeight() - 6, 10, 10));
                g2.dispose();
                super.paintComponent(g);
            }
        };
        row.setOpaque(false);
        row.setBorder(new EmptyBorder(10, 14, 10, 12));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));

        JPanel text = new JPanel(new GridLayout(2, 1, 0, 2));
        text.setOpaque(false);
        text.add(UiTheme.label(info.name(), UiTheme.FONT_BODY_BOLD, ok ? UiTheme.TEXT_PRIMARY : UiTheme.TEXT_MUTED));
        String state = info.inProgress() ? "playing, you'd watch" : "waiting";
        String dot = "  \u00B7  ";
        text.add(UiTheme.label(game.address() + dot + "v" + AppVersion.display(info.version()) + dot
                + info.players() + "/" + info.capacity() + " players" + dot + state, UiTheme.FONT_SMALL, UiTheme.TEXT_MUTED));
        row.add(text, BorderLayout.CENTER);

        JButton join = ok ? ThemedButtonUI.primary("Join") : ThemedButtonUI.secondary("Other version");
        join.setEnabled(ok && !joining);
        join.setToolTipText(ok ? "Join " + info.name()
                : "This game runs version " + AppVersion.display(info.version()) + ", you have "
                + AppVersion.display(AppVersion.current()) + ". Install the same version to join.");
        join.addActionListener(e -> join(game.host(), info.tcpPort()));
        JPanel buttonWrap = new JPanel(new GridBagLayout());
        buttonWrap.setOpaque(false);
        buttonWrap.add(join);
        row.add(buttonWrap, BorderLayout.EAST);
        return row;
    }

    private void joinManual() {
        String host = hostField.getText().trim();
        if (host.isEmpty()) {
            showError("Type the host's IP address, e.g. 192.168.1.20.");
            return;
        }
        int port;
        try {
            port = Integer.parseInt(portField.getText().trim());
            if (port < 1 || port > 65535) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException e) {
            showError("Port must be a number between 1 and 65535.");
            return;
        }
        join(host, port);
    }

    void join(String host, int port) {
        if (joining) {
            return;
        }
        showError(" ");
        setJoining(true);
        mainFrame.joinGame(host, port, ClientPrefs.getLastNickname(), message -> {
            setJoining(false);
            showError(message);
        });
    }

    // a list body that scrolls up and down only: it always has the viewport's width
    private static final class WidthTrackingPanel extends JPanel implements Scrollable {
        WidthTrackingPanel() {
            super(new BorderLayout());
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return visible.height;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        // fill the list's height when there are only a few games, scroll when there are many
        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() instanceof JViewport viewport && viewport.getHeight() > getPreferredSize().height;
        }
    }

    private void setJoining(boolean joining) {
        this.joining = joining;
        shown = new ArrayList<>(); // redraw the rows with their Join buttons on or off
        joinButton.setEnabled(!joining);
        backButton.setEnabled(!joining);
        hostField.setEnabled(!joining);
        portField.setEnabled(!joining);
        joinButton.setText(joining ? "Joining..." : "Join");
    }

    private void showError(String message) {
        errorLabel.setText(message.isBlank() ? " " : UiTheme.wrap(message, CARD_WIDTH - 20));
    }
}
