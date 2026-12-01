package com.ludorooms.client.ui;

import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.game.PlayerColor;

import javax.accessibility.AccessibleContext;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import java.awt.*;
import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.font.FontRenderContext;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.ToIntFunction;

/**
 * Chat as speech bubbles, painted in one component.
 * Other players: on the left, avatar (seat color and shape, or grey) and a cream bubble with their
 * name on the first line. Own messages: on the right, olive bubble, no avatar or name.
 * Messages from one sender within a minute form a group (avatar, name and tail only once).
 * The time shows under a bubble after hovering it, or for the message with keyboard focus
 * (Tab into the list, Up/Down between messages, Home/End, Page Up/Down).
 * New messages scroll into view unless the reader has scrolled up; then a "New messages" button shows.
 * Joins and leaves are one small centred grey line.
 */
public class ChatView extends JComponent implements Scrollable {

    // measured the way the text is painted (anti-aliased), so wrapped lines never overflow the bubble
    private static final FontRenderContext FRC = new FontRenderContext(null, true, false);
    private static final int NAME_GAP = 2;          // name line to message
    private static final int TIME_GAP = 3;          // bubble to its timestamp
    private static final int TIME_INSET = 4;        // timestamp in from the bubble's edge
    private static final int TAIL_OVERLAP = 4;      // the tail's base starts this far inside the bubble
    private static final int SELF_TAIL_Y = 14;      // own bubbles: tail tip below the bubble's top
    private static final int FOCUS_RING_GAP = 3;    // keyboard focus outline, outside the bubble
    private static final int SHADOW_ALPHA_FAR = 45; // soft shadow: copy 2 px down...
    private static final int SHADOW_ALPHA_NEAR = 35; // ...and 1 px down
    private static final int MIN_TEXT_WIDTH = 20;   // a bubble never gets narrower than this much text
    private static final int MIN_INNER_WIDTH = 40;
    private static final int FALLBACK_WIDTH = 300;  // before the component has a size
    private static final int PAGE_OVERLAP = 40;     // Page Up/Down keep this much of the last page in view
    private static final int UNIT_SCROLL = 16;
    private static final int INITIAL_VIEW_HEIGHT = 200;
    private static final int BUTTON_ICON = 14;      // "New messages" button: arrow size, gap to the text,
    private static final int BUTTON_ICON_GAP = 6;
    private static final int BUTTON_BOTTOM = 10;    // distance from the bottom of the list
    private static final int BUTTON_SIDE_MARGIN = 8;

    private final List<Entry> entries = new ArrayList<>();
    private final Timer hoverTimer;
    private LongSupplier clock = System::currentTimeMillis;

    private int layoutWidth = -1;
    private int layoutHeight = 0;
    private int hoverCandidate = -1;
    private int hoverIndex = -1;
    private int focusIndex = -1;
    private JButton newMessagesButton;

    public ChatView() {
        setOpaque(true);
        setBackground(UiTheme.BG_INPUT);
        setFocusable(true);
        getAccessibleContext().setAccessibleName("Chat messages");

        hoverTimer = new Timer(UiTheme.CHAT_HOVER_DELAY_MS, e -> setHover(hoverCandidate));
        hoverTimer.setRepeats(false);
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int index = messageAt(e.getY());
                if (index == hoverIndex) {
                    hoverTimer.stop();
                    return;
                }
                hoverCandidate = index;
                if (index < 0) {
                    hoverTimer.stop();
                    setHover(-1);
                } else {
                    hoverTimer.restart();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hoverTimer.stop();
                setHover(-1);
            }

            @Override
            public void mousePressed(MouseEvent e) {
                int index = messageAt(e.getY());
                if (index >= 0) {
                    focusIndex = index;
                }
                requestFocusInWindow();
                relayout();
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addFocusListener(new FocusListener() {
            @Override
            public void focusGained(FocusEvent e) {
                if (focusIndex < 0 || focusIndex >= entries.size()) {
                    focusIndex = lastMessage();
                }
                relayout();
                revealFocused();
            }

            @Override
            public void focusLost(FocusEvent e) {
                relayout();
            }
        });
        installKeys();
    }

    // ---------------------------------------------------------------- public API

    public void appendChat(String sender, String timestamp, String text, boolean fromSelf) {
        appendChat(sender, timestamp, text, fromSelf, null);
    }

    // color = the sender's seat in the running match, or null (waiting room, spectators): grey avatar
    public void appendChat(String sender, String timestamp, String text, boolean fromSelf, PlayerColor color) {
        long now = clock.getAsLong();
        Entry previous = entries.isEmpty() ? null : entries.get(entries.size() - 1);
        Entry message = Entry.message(sender, timestamp, text, fromSelf, color, now);
        message.groupStart = startsGroup(previous, message);
        add(message, fromSelf);
    }

    // Gives every message the sender's current seat (null = grey), older ones included, so one
    // player's avatar looks the same all the way up the chat. Only the avatars change: no relayout.
    public void recolor(Function<String, PlayerColor> colorOf) {
        boolean changed = false;
        for (Entry e : entries) {
            if (!e.notice) {
                PlayerColor color = colorOf.apply(e.sender);
                if (color != e.color) {
                    e.color = color;
                    changed = true;
                }
            }
        }
        if (changed) {
            repaint();
        }
    }

    // one small grey line, e.g. "sol joined the room."
    public void appendNotice(String message) {
        add(Entry.notice(message), false);
    }

    public void clear() {
        entries.clear();
        hoverIndex = -1;
        hoverCandidate = -1;
        focusIndex = -1;
        hoverTimer.stop();
        setNewMessagesVisible(false);
        relayout();
    }

    // the list in a scroll pane, with the "New messages" button floating over its bottom edge
    public JComponent inScrollPane() {
        return inScrollPane(false);
    }

    // translucent scroll pane for floating over 3D gameplay backdrops
    public JComponent inTransparentScrollPane() {
        return inScrollPane(true);
    }

    private JComponent inScrollPane(boolean transparent) {
        JScrollPane scroll = new JScrollPane(this);
        UiTheme.styleScroll(scroll);
        if (transparent) {
            setOpaque(false);
            scroll.setOpaque(false);
            scroll.setBorder(BorderFactory.createLineBorder(new Color(255, 255, 255, 35), 1));
            scroll.getViewport().setOpaque(false);
        } else {
            scroll.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_COLOR, 1));
            scroll.getViewport().setOpaque(true);
            scroll.getViewport().setBackground(UiTheme.BG_INPUT);
        }
        scroll.getVerticalScrollBar().addAdjustmentListener(e -> {
            if (isNearBottom()) {
                setNewMessagesVisible(false);
            }
        });

        // repaint instead of copying pixels on scroll: a blit would smear the floating button
        scroll.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);

        newMessagesButton = ThemedButtonUI.primary("New messages");
        newMessagesButton.setIcon(Icons.arrowDown(UiTheme.TEXT_ON_FILL, BUTTON_ICON));
        newMessagesButton.setHorizontalTextPosition(SwingConstants.LEFT);
        newMessagesButton.setIconTextGap(BUTTON_ICON_GAP);
        newMessagesButton.setFont(UiTheme.FONT_SMALL_BOLD);
        // the keyboard way is End in the list; a focusable button here would steal Space from push-to-talk
        newMessagesButton.setFocusable(false);
        newMessagesButton.setToolTipText("Jump to the newest message (End)");
        newMessagesButton.addActionListener(e -> scrollToNewest());
        newMessagesButton.setVisible(false);

        JLayeredPane layers = new JLayeredPane() {
            @Override
            public void doLayout() {
                scroll.setBounds(0, 0, getWidth(), getHeight());
                Dimension b = newMessagesButton.getPreferredSize();
                int w = Math.min(b.width, getWidth() - 2 * BUTTON_SIDE_MARGIN);
                newMessagesButton.setBounds((getWidth() - w) / 2, getHeight() - b.height - BUTTON_BOTTOM, w, b.height);
            }

            @Override
            public Dimension getPreferredSize() {
                return scroll.getPreferredSize();
            }
        };
        layers.add(scroll, JLayeredPane.DEFAULT_LAYER);
        layers.add(newMessagesButton, JLayeredPane.PALETTE_LAYER);
        return layers;
    }

    // caps a chat input at the server's limit and shows "n/200" next to it (gold near the limit, red at it)
    public static JPanel withCounter(JTextField field) {
        int max = Protocol.MAX_CHAT_LENGTH;
        JLabel counter = UiTheme.label("0/" + max, UiTheme.FONT_SMALL, UiTheme.TEXT_MUTED);
        counter.setToolTipText("Messages can be up to " + max + " characters");

        ((AbstractDocument) field.getDocument()).setDocumentFilter(new DocumentFilter() {
            @Override
            public void insertString(FilterBypass fb, int offset, String text, AttributeSet attr) throws BadLocationException {
                replace(fb, offset, 0, text, attr);
            }

            @Override
            public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs) throws BadLocationException {
                if (text == null) {
                    return;
                }
                int room = max - (fb.getDocument().getLength() - length);
                if (room <= 0) {
                    Toolkit.getDefaultToolkit().beep();
                    return;
                }
                super.replace(fb, offset, length, text.length() > room ? text.substring(0, room) : text, attrs);
            }
        });
        field.getDocument().addDocumentListener(new DocumentListener() {
            private void update() {
                int n = field.getDocument().getLength();
                counter.setText(n + "/" + max);
                counter.setForeground(n >= max ? UiTheme.DANGER : n >= max - 20 ? UiTheme.GOLD : UiTheme.TEXT_MUTED);
            }

            @Override
            public void insertUpdate(DocumentEvent e) {
                update();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                update();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                update();
            }
        });

        JPanel panel = new JPanel(new BorderLayout(6, 0));
        panel.setOpaque(false);
        panel.add(field, BorderLayout.CENTER);
        panel.add(counter, BorderLayout.EAST);
        return panel;
    }

    // ---------------------------------------------------------------- grouping and wrapping (pure, tested)

    // a new group starts unless the previous entry is a message from the same sender, less than a minute older
    static boolean startsGroup(Entry previous, Entry next) {
        return previous == null
                || previous.notice
                || next.notice
                || !previous.sender.equalsIgnoreCase(next.sender)
                || next.receivedAt - previous.receivedAt > UiTheme.CHAT_GROUP_WINDOW_MS;
    }

    // word wrap to maxWidth; a word longer than a line is broken between characters
    static List<String> wrap(String text, ToIntFunction<String> width, int maxWidth) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : text.trim().split("\\s+")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (width.applyAsInt(candidate) <= maxWidth) {
                line = candidate;
                continue;
            }
            if (!line.isEmpty()) {
                lines.add(line);
            }
            while (word.length() > 1 && width.applyAsInt(word) > maxWidth) {
                int cut = fit(word, width, maxWidth);
                lines.add(word.substring(0, cut));
                word = word.substring(cut);
            }
            line = word;
        }
        lines.add(line);
        return lines;
    }

    // how many chars of word fit in maxWidth (at least one code point)
    private static int fit(String word, ToIntFunction<String> width, int maxWidth) {
        int end = word.offsetByCodePoints(0, 1);
        while (end < word.length()) {
            int next = word.offsetByCodePoints(end, 1);
            if (width.applyAsInt(word.substring(0, next)) > maxWidth) {
                break;
            }
            end = next;
        }
        return end;
    }

    static int textWidth(Font font, String s) {
        return (int) Math.ceil(font.getStringBounds(s, FRC).getWidth());
    }

    // ---------------------------------------------------------------- layout

    private void add(Entry entry, boolean forceScroll) {
        boolean wasAtNewest = isNearBottom();
        entries.add(entry);
        relayout();
        if (wasAtNewest || forceScroll) {
            // own messages always jump to the newest: you just sent it, you want to see it
            SwingUtilities.invokeLater(this::scrollToNewest);
        } else {
            setNewMessagesVisible(true);
        }
    }

    private void relayout() {
        layoutWidth = -1;
        revalidate();
        repaint();
    }

    private int widthForLayout() {
        Container parent = getParent();
        int w = parent instanceof JViewport ? parent.getWidth() : getWidth();
        return w > 0 ? w : FALLBACK_WIDTH;
    }

    private void ensureLayout(int width) {
        if (width == layoutWidth) {
            return;
        }
        layoutWidth = width;
        int inner = Math.max(MIN_INNER_WIDTH, width - 2 * UiTheme.CHAT_PAD);
        int avatar = avatarSize(inner);
        int maxBubble = (int) (inner * UiTheme.CHAT_BUBBLE_MAX_SHARE);
        int bodyLine = lineHeight(UiTheme.FONT_BODY);
        int nameLine = lineHeight(UiTheme.FONT_BODY_BOLD);
        int smallLine = lineHeight(UiTheme.FONT_SMALL);
        boolean focused = isFocusOwner();

        int y = UiTheme.CHAT_PAD;
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            if (i > 0) {
                y += e.groupStart ? UiTheme.CHAT_MESSAGE_GAP : UiTheme.CHAT_GROUP_GAP;
            }
            e.top = y;
            if (e.notice) {
                wrapOnce(e, UiTheme.FONT_SMALL, inner);
                e.bubble = new Rectangle(UiTheme.CHAT_PAD, y, inner, e.lines.size() * smallLine);
                e.avatar = null;
                e.timeShown = false;
                y += e.bubble.height;
                e.bottom = y;
                continue;
            }

            boolean showName = !e.fromSelf && e.groupStart;
            int indent = e.fromSelf ? 0 : avatar + UiTheme.CHAT_AVATAR_GAP;
            int bubbleMax = Math.max(2 * UiTheme.CHAT_BUBBLE_PAD_X + MIN_TEXT_WIDTH, Math.min(maxBubble, inner - indent));
            int textMax = bubbleMax - 2 * UiTheme.CHAT_BUBBLE_PAD_X;
            wrapOnce(e, UiTheme.FONT_BODY, textMax);
            int content = e.linesWidth;
            if (showName) {
                content = Math.max(content, textWidth(UiTheme.FONT_BODY_BOLD, e.sender));
            }
            content = Math.min(content, textMax);
            int bubbleW = content + 2 * UiTheme.CHAT_BUBBLE_PAD_X;
            int bubbleH = 2 * UiTheme.CHAT_BUBBLE_PAD_Y + e.lines.size() * bodyLine + (showName ? nameLine + NAME_GAP : 0);
            int x = e.fromSelf ? UiTheme.CHAT_PAD + inner - bubbleW : UiTheme.CHAT_PAD + indent;
            e.bubble = new Rectangle(x, y, bubbleW, bubbleH);
            e.avatar = showName ? new Rectangle(UiTheme.CHAT_PAD, y, avatar, avatar) : null;
            int height = Math.max(bubbleH, e.avatar != null ? avatar : 0);
            e.timeShown = i == hoverIndex || (focused && i == focusIndex);
            if (e.timeShown) {
                height = Math.max(height, bubbleH + TIME_GAP + smallLine);
            }
            y += height;
            e.bottom = y;
        }
        layoutHeight = y + UiTheme.CHAT_PAD;
    }

    // wrapping measures every word, so it is redone only when the width changes, not on every hover or new message
    private static void wrapOnce(Entry e, Font font, int maxWidth) {
        if (e.wrappedFor == maxWidth) {
            return;
        }
        e.lines = wrap(e.text, s -> textWidth(font, s), maxWidth);
        int widest = 0;
        for (String line : e.lines) {
            widest = Math.max(widest, textWidth(font, line));
        }
        e.linesWidth = widest;
        e.wrappedFor = maxWidth;
    }

    static int avatarSize(int innerWidth) {
        return innerWidth < UiTheme.CHAT_COMPACT_WIDTH ? UiTheme.CHAT_AVATAR_COMPACT : UiTheme.CHAT_AVATAR;
    }

    private int lineHeight(Font font) {
        return getFontMetrics(font).getHeight();
    }

    @Override
    public Dimension getPreferredSize() {
        int width = widthForLayout();
        ensureLayout(width);
        return new Dimension(width, layoutHeight);
    }

    // ---------------------------------------------------------------- painting

    @Override
    protected void paintComponent(Graphics g) {
        ensureLayout(getWidth());
        Graphics2D g2 = (Graphics2D) g.create();
        if (isOpaque()) {
            g2.setColor(getBackground());
            g2.fillRect(0, 0, getWidth(), getHeight());
        }
        UiTheme.antialiasWithText(g2);
        Rectangle clip = g2.getClipBounds();
        boolean focused = isFocusOwner();
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            if (clip != null && (e.bottom + UiTheme.CHAT_TAIL < clip.y || e.top - UiTheme.CHAT_TAIL > clip.y + clip.height)) {
                continue;
            }
            if (e.notice) {
                paintNotice(g2, e);
            } else {
                paintMessage(g2, e, focused && i == focusIndex);
            }
        }
        g2.dispose();
    }

    private void paintNotice(Graphics2D g2, Entry e) {
        g2.setFont(UiTheme.FONT_SMALL);
        g2.setColor(UiTheme.TEXT_MUTED);
        FontMetrics fm = g2.getFontMetrics();
        int y = e.bubble.y;
        for (String line : e.lines) {
            int w = textWidth(UiTheme.FONT_SMALL, line);
            g2.drawString(line, e.bubble.x + (e.bubble.width - w) / 2f, y + fm.getAscent());
            y += fm.getHeight();
        }
    }

    private void paintMessage(Graphics2D g2, Entry e, boolean hasFocus) {
        Rectangle b = e.bubble;
        if (e.avatar != null) {
            Icons.paintAvatar(g2, e.avatar.x, e.avatar.y, e.avatar.width, e.initial, e.color);
        }
        Shape shape = bubbleShape(e);
        // soft shadow: two faint offset copies
        g2.setColor(UiTheme.withAlpha(UiTheme.SHADOW, SHADOW_ALPHA_FAR));
        g2.fill(AffineTransform.getTranslateInstance(0, 2).createTransformedShape(shape));
        g2.setColor(UiTheme.withAlpha(UiTheme.SHADOW, SHADOW_ALPHA_NEAR));
        g2.fill(AffineTransform.getTranslateInstance(0, 1).createTransformedShape(shape));
        g2.setColor(e.fromSelf ? UiTheme.CHAT_BUBBLE_SELF : UiTheme.CHAT_BUBBLE_OTHER);
        g2.fill(shape);
        if (hasFocus) {
            // keyboard focus: an outline, not just a color change
            g2.setColor(UiTheme.PRIMARY);
            g2.setStroke(new BasicStroke(2f));
            int ring = FOCUS_RING_GAP;
            g2.draw(new RoundRectangle2D.Float(b.x - ring, b.y - ring, b.width + 2 * ring, b.height + 2 * ring,
                    UiTheme.CHAT_BUBBLE_RADIUS + 2 * ring, UiTheme.CHAT_BUBBLE_RADIUS + 2 * ring));
        }

        Color textColor = e.fromSelf ? UiTheme.CHAT_TEXT_SELF : UiTheme.CHAT_TEXT_OTHER;
        int x = b.x + UiTheme.CHAT_BUBBLE_PAD_X;
        int y = b.y + UiTheme.CHAT_BUBBLE_PAD_Y;
        if (e.avatar != null) {
            g2.setFont(UiTheme.FONT_BODY_BOLD);
            g2.setColor(textColor);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(e.sender, x, y + fm.getAscent());
            y += fm.getHeight() + NAME_GAP;
        }
        g2.setFont(UiTheme.FONT_BODY);
        g2.setColor(textColor);
        FontMetrics fm = g2.getFontMetrics();
        for (String line : e.lines) {
            g2.drawString(line, x, y + fm.getAscent());
            y += fm.getHeight();
        }

        if (e.timeShown && !e.timestamp.isEmpty()) {
            g2.setFont(UiTheme.FONT_SMALL);
            g2.setColor(UiTheme.TEXT_MUTED);
            FontMetrics sm = g2.getFontMetrics();
            int w = textWidth(UiTheme.FONT_SMALL, e.timestamp);
            int tx = e.fromSelf ? b.x + b.width - w - TIME_INSET : b.x + TIME_INSET;
            g2.drawString(e.timestamp, tx, b.y + b.height + TIME_GAP + sm.getAscent());
        }
    }

    // rounded bubble; the first bubble of a group gets a small tail toward the avatar (or the right edge for own)
    private static Shape bubbleShape(Entry e) {
        Rectangle b = e.bubble;
        int r = UiTheme.CHAT_BUBBLE_RADIUS;
        Shape body = new RoundRectangle2D.Float(b.x, b.y, b.width, b.height, r, r);
        if (!e.groupStart) {
            return body;
        }
        int t = UiTheme.CHAT_TAIL;
        float tipY = e.avatar != null ? e.avatar.y + e.avatar.height / 2f : b.y + SELF_TAIL_Y;
        Path2D.Float tail = new Path2D.Float();
        if (e.fromSelf) {
            float edge = b.x + b.width;
            tail.moveTo(edge - TAIL_OVERLAP, tipY - t);
            tail.lineTo(edge + t, tipY);
            tail.lineTo(edge - TAIL_OVERLAP, tipY + t);
        } else {
            tail.moveTo(b.x + TAIL_OVERLAP, tipY - t);
            tail.lineTo(b.x - t, tipY);
            tail.lineTo(b.x + TAIL_OVERLAP, tipY + t);
        }
        tail.closePath();
        Area area = new Area(body);
        area.add(new Area(tail));
        return area;
    }

    // ---------------------------------------------------------------- hover, keyboard, scrolling

    // message whose row (bubble, avatar and time line) covers y, or -1
    private int messageAt(int y) {
        ensureLayout(getWidth());
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            if (!e.notice && y >= e.top && y < e.bottom) {
                return i;
            }
        }
        return -1;
    }

    private void setHover(int index) {
        if (index == hoverIndex) {
            return;
        }
        hoverIndex = index;
        relayout();
        if (index >= 0) {
            // the last message's time line can fall just below the view
            SwingUtilities.invokeLater(() -> reveal(index));
        }
    }

    private void installKeys() {
        bind(KeyEvent.VK_UP, "chatPrev", () -> moveFocus(-1));
        bind(KeyEvent.VK_DOWN, "chatNext", () -> moveFocus(1));
        bind(KeyEvent.VK_HOME, "chatFirst", () -> focusMessage(firstMessage()));
        bind(KeyEvent.VK_END, "chatLast", () -> {
            focusMessage(lastMessage());
            scrollToNewest();
        });
        bind(KeyEvent.VK_PAGE_UP, "chatPageUp", () -> scrollPage(-1));
        bind(KeyEvent.VK_PAGE_DOWN, "chatPageDown", () -> scrollPage(1));
    }

    private void bind(int key, String name, Runnable action) {
        getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(key, 0), name);
        getActionMap().put(name, ChatInputRow.action(action));
    }

    private void moveFocus(int direction) {
        int i = focusIndex;
        do {
            i += direction;
        } while (i >= 0 && i < entries.size() && entries.get(i).notice);
        if (i >= 0 && i < entries.size()) {
            focusMessage(i);
        }
    }

    private void focusMessage(int index) {
        if (index < 0) {
            return;
        }
        focusIndex = index;
        relayout();
        revealFocused();
    }

    private void revealFocused() {
        int index = focusIndex;
        SwingUtilities.invokeLater(() -> reveal(index));
    }

    private void reveal(int index) {
        if (index < 0 || index >= entries.size()) {
            return;
        }
        validateViewport();
        Entry e = entries.get(index);
        scrollRectToVisible(new Rectangle(0, e.top - UiTheme.CHAT_PAD, 1, e.bottom - e.top + 2 * UiTheme.CHAT_PAD));
    }

    private void scrollPage(int direction) {
        JViewport viewport = viewport();
        if (viewport == null) {
            return;
        }
        Point p = viewport.getViewPosition();
        int max = Math.max(0, getHeight() - viewport.getHeight());
        int y = Math.max(0, Math.min(max, p.y + direction * getScrollableBlockIncrement(viewport.getViewRect(), SwingConstants.VERTICAL, direction)));
        viewport.setViewPosition(new Point(p.x, y));
    }

    private void scrollToNewest() {
        JViewport viewport = viewport();
        if (viewport != null) {
            validateViewport();
            viewport.setViewPosition(new Point(0, Math.max(0, getHeight() - viewport.getHeight())));
        }
        setNewMessagesVisible(false);
    }

    private boolean isNearBottom() {
        JViewport viewport = viewport();
        if (viewport == null || getHeight() <= viewport.getHeight()) {
            return true;
        }
        Rectangle view = viewport.getViewRect();
        return view.y + view.height >= getHeight() - UiTheme.CHAT_NEAR_BOTTOM;
    }

    private void validateViewport() {
        JViewport viewport = viewport();
        if (viewport != null) {
            viewport.validate();
        }
    }

    private JViewport viewport() {
        return getParent() instanceof JViewport v ? v : null;
    }

    private void setNewMessagesVisible(boolean visible) {
        if (newMessagesButton != null && newMessagesButton.isVisible() != visible) {
            newMessagesButton.setVisible(visible);
        }
    }

    private int firstMessage() {
        for (int i = 0; i < entries.size(); i++) {
            if (!entries.get(i).notice) {
                return i;
            }
        }
        return -1;
    }

    private int lastMessage() {
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (!entries.get(i).notice) {
                return i;
            }
        }
        return -1;
    }

    // ---------------------------------------------------------------- Scrollable

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return new Dimension(widthForLayout(), INITIAL_VIEW_HEIGHT);
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
        return UNIT_SCROLL;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
        return Math.max(UNIT_SCROLL, visibleRect.height - PAGE_OVERLAP);
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }

    @Override
    public AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
            };
        }
        return accessibleContext;
    }

    // ---------------------------------------------------------------- testing hooks

    void setClock(LongSupplier clock) {
        this.clock = clock;
    }

    List<Entry> entries() {
        return entries;
    }

    void layoutFor(int width) {
        layoutWidth = -1;
        ensureLayout(width);
    }

    // one chat message or notice, plus where it was laid out
    static final class Entry {
        final boolean notice;
        final String sender;
        final String initial;
        final String timestamp;
        final String text;
        final boolean fromSelf;
        PlayerColor color;       // the sender's seat, null = grey; recolor() keeps it current
        final long receivedAt;
        boolean groupStart = true;

        // layout
        List<String> lines = List.of();
        int linesWidth;          // widest wrapped line
        int wrappedFor = -1;     // the width lines were wrapped to
        Rectangle bubble = new Rectangle();
        Rectangle avatar;
        boolean timeShown;
        int top;
        int bottom;

        private Entry(boolean notice, String sender, String timestamp, String text, boolean fromSelf,
                      PlayerColor color, long receivedAt) {
            this.notice = notice;
            this.sender = sender;
            this.initial = sender.isEmpty() ? "?" : sender.substring(0, sender.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT);
            this.timestamp = timestamp == null ? "" : timestamp;
            this.text = text == null ? "" : text;
            this.fromSelf = fromSelf;
            this.color = color;
            this.receivedAt = receivedAt;
        }

        static Entry message(String sender, String timestamp, String text, boolean fromSelf, PlayerColor color, long receivedAt) {
            return new Entry(false, sender == null ? "" : sender, timestamp, text, fromSelf, color, receivedAt);
        }

        static Entry notice(String text) {
            return new Entry(true, "", "", text, false, null, 0);
        }
    }
}
