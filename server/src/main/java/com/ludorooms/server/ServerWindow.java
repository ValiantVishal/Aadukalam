package com.ludorooms.server;

import com.ludorooms.shared.AppIcon;
import com.ludorooms.shared.AppVersion;
import com.ludorooms.shared.LanAddresses;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The dedicated server's small window (the server jar started with a display and without
 * --nogui): the LAN addresses players join at, the ports, who is connected, the last log lines
 * and a Stop button. Closing the window stops the server too.
 */
public final class ServerWindow {

    private static final int REFRESH_MS = 1000;
    private static final int LOG_LINES = 300;
    private static final int WIDTH = 780;
    private static final int HEIGHT = 580;

    private final LogTail log;
    private final JFrame frame = new JFrame("Aadukalam Server");
    private final JLabel status = new JLabel();
    private final JTextArea addresses = new JTextArea(3, 40);
    private final JLabel players = new JLabel(" ");
    private final JTextArea logArea = new JTextArea();
    private final JButton stopButton = new JButton("Stop Server");
    private LanHost host;
    private long shownLogVersion = -1;

    private ServerWindow(LogTail log) {
        this.log = log;
    }

    // tees System.out/err into the log view, opens the window, then starts the server
    public static void open(int tcpPort, int udpPort) {
        LogTail log = new LogTail(LOG_LINES);
        System.setErr(log.tee(System.err));
        System.setOut(log.tee(System.out));
        SwingUtilities.invokeLater(() -> {
            ServerWindow window = new ServerWindow(log);
            window.build();
            window.start(tcpPort, udpPort);
        });
    }

    private void build() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
            // the default look is fine too
        }
        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setBorder(new EmptyBorder(14, 16, 14, 16));

        JPanel top = new JPanel(new GridLayout(0, 1, 0, 4));
        JLabel title = new JLabel("Aadukalam Server  v" + AppVersion.display(AppVersion.current()));
        title.setFont(title.getFont().deriveFont(Font.BOLD, 18f));
        top.add(title);
        top.add(status);
        content.add(top, BorderLayout.NORTH);

        JPanel middle = new JPanel(new BorderLayout(0, 10));
        JPanel info = new JPanel(new BorderLayout(0, 8));
        addresses.setEditable(false);
        addresses.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 14));
        addresses.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createTitledBorder("Players join at (Join a Game also finds it by itself)"),
                new EmptyBorder(2, 6, 4, 6)));
        info.add(addresses, BorderLayout.NORTH);
        players.setFont(players.getFont().deriveFont(Font.BOLD, 13f));
        info.add(players, BorderLayout.SOUTH);
        middle.add(info, BorderLayout.NORTH);

        logArea.setEditable(false);
        logArea.setLineWrap(true);
        logArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        logScroll.setBorder(BorderFactory.createTitledBorder("Log"));
        middle.add(logScroll, BorderLayout.CENTER);
        content.add(middle, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        stopButton.addActionListener(e -> stopAndExit());
        bottom.add(stopButton);
        content.add(bottom, BorderLayout.SOUTH);

        frame.setContentPane(content);
        frame.setIconImages(AppIcon.images());
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                stopAndExit();
            }
        });
        frame.setSize(WIDTH, HEIGHT);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);

        new Timer(REFRESH_MS, e -> refresh()).start();
    }

    // on a worker thread: binding waits for the voice relay
    private void start(int tcpPort, int udpPort) {
        status.setText("Starting...");
        Thread.ofVirtual().name("server-window-start").start(() -> {
            try {
                LanHost started = LanHost.start(tcpPort, udpPort, 1);
                SwingUtilities.invokeLater(() -> {
                    host = started;
                    showRunning();
                });
            } catch (IOException e) {
                SwingUtilities.invokeLater(() -> {
                    status.setText("Not running: " + e.getMessage());
                    status.setForeground(new Color(0xB42318));
                    stopButton.setText("Close");
                });
            }
        });
    }

    private void showRunning() {
        status.setText("Running. Ports: TCP " + host.tcpPort() + ", voice UDP " + host.udpPort()
                + (host.discoveryProblem() == null ? ", discovery UDP " + host.discoveryPort() : ". LAN discovery is off"));
        status.setForeground(new Color(0x067647));
        List<LanAddresses.Address> lan = LanAddresses.find();
        addresses.setText(lan.isEmpty() ? "No network found: only this PC can join (127.0.0.1:" + host.tcpPort() + ")"
                : lan.stream().map(a -> a.ip() + ":" + host.tcpPort() + "   (" + a.adapter() + ")")
                .collect(Collectors.joining("\n")));
        refresh();
    }

    private void refresh() {
        if (host != null && host.isRunning()) {
            List<String> names = host.server().getNicknameMap().values().stream()
                    .map(ClientHandler::getNickname)
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();
            players.setText("Connected players (" + names.size() + "): " + (names.isEmpty() ? "none yet" : String.join(", ", names)));
        }
        long version = log.version();
        if (version != shownLogVersion) {
            shownLogVersion = version;
            logArea.setText(String.join("\n", log.lines()));
            logArea.setCaretPosition(logArea.getDocument().getLength());
        }
    }

    private void stopAndExit() {
        LanHost h = host;
        if (h != null && h.isRunning() && h.connectionCount() > 0) {
            int answer = JOptionPane.showConfirmDialog(frame, "Players will be disconnected. Stop the server?",
                    "Stop server", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
            if (answer != JOptionPane.OK_OPTION) {
                return;
            }
        }
        stopButton.setEnabled(false);
        status.setText("Stopping...");
        Thread.ofVirtual().name("server-window-stop").start(() -> {
            if (h != null) {
                h.stop();
            }
            System.exit(0);
        });
    }
}
