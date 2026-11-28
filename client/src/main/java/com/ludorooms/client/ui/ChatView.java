package com.ludorooms.client.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.Color;
import java.awt.Font;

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

    public JScrollPane inScrollPane() {
        JScrollPane scroll = new JScrollPane(this);
        UiTheme.styleScroll(scroll);
        scroll.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_COLOR, 1));
        return scroll;
    }

    public void appendChat(String sender, String timestamp, String text, boolean fromSelf) {
        append(timestamp + "  ", style(UiTheme.TEXT_MUTED, false, false, getFont().getSize() - 2));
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
