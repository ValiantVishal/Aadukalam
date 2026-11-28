package com.ludorooms.client.ui;

import com.ludorooms.shared.Protocol;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.Toolkit;

/**
 * Read-only chat log: bold sender names, muted timestamps, grey system lines and red errors.
 */
public class ChatView extends JTextPane {

    public ChatView(Font baseFont) {
        setEditable(false);
        setFont(baseFont);
        setBackground(UiTheme.BG_INPUT);
        setForeground(UiTheme.TEXT_PRIMARY);
        setBorder(new EmptyBorder(10, 12, 10, 12));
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

    public JScrollPane inScrollPane() {
        JScrollPane scroll = new JScrollPane(this);
        UiTheme.styleScroll(scroll);
        scroll.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_COLOR, 1));
        return scroll;
    }

    public void appendChat(String sender, String timestamp, String text, boolean fromSelf) {
        append(timestamp + "  ", style(UiTheme.TEXT_MUTED, false, false, Math.max(UiTheme.FONT_SMALL.getSize(), getFont().getSize() - 1)));
        append(sender, style(fromSelf ? UiTheme.PRIMARY : UiTheme.TEXT_PRIMARY, true, false, getFont().getSize()));
        append("  " + text + "\n", style(UiTheme.TEXT_PRIMARY, false, false, getFont().getSize()));
    }

    public void appendSystem(String message) {
        append(message + "\n", style(UiTheme.TEXT_MUTED, false, true, getFont().getSize()));
    }

    public void appendError(String message) {
        append(message + "\n", style(UiTheme.DANGER, false, false, getFont().getSize()));
    }

    public void clear() {
        setText("");
    }

    private void append(String text, SimpleAttributeSet attrs) {
        StyledDocument doc = getStyledDocument();
        try {
            doc.insertString(doc.getLength(), text, attrs);
        } catch (BadLocationException ignored) {
        }
        setCaretPosition(doc.getLength());
    }

    private SimpleAttributeSet style(Color color, boolean bold, boolean italic, int size) {
        SimpleAttributeSet attrs = new SimpleAttributeSet();
        StyleConstants.setForeground(attrs, color);
        StyleConstants.setBold(attrs, bold);
        StyleConstants.setItalic(attrs, italic);
        StyleConstants.setFontFamily(attrs, getFont().getFamily());
        StyleConstants.setFontSize(attrs, size);
        return attrs;
    }
}
