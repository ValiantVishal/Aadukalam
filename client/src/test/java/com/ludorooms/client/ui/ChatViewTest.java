package com.ludorooms.client.ui;

import com.ludorooms.shared.game.PlayerColor;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Rectangle;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class ChatViewTest {

    private final AtomicLong now = new AtomicLong(1_000_000);

    private ChatView view() {
        ChatView view = new ChatView();
        view.setClock(now::get);
        return view;
    }

    // once a player has a seat, all their avatars take it, older messages too; grey again after
    @Test
    void recolorKeepsAPlayersAvatarsTheSame() {
        ChatView view = view();
        view.appendChat("Mathi", "10:00:00", "hi before the game", false);
        view.appendNotice("Mathi joined the room.");
        view.appendChat("Vishal", "10:00:05", "hello", true);
        view.appendChat("Mathi", "10:01:30", "in the game", false, PlayerColor.YELLOW);

        view.recolor(nick -> nick.equals("Mathi") ? PlayerColor.YELLOW : nick.equals("Vishal") ? PlayerColor.RED : null);
        List<ChatView.Entry> entries = view.entries();
        assertEquals(PlayerColor.YELLOW, entries.get(0).color, "the older message too");
        assertNull(entries.get(1).color, "notices have no avatar");
        assertEquals(PlayerColor.RED, entries.get(2).color);
        assertEquals(PlayerColor.YELLOW, entries.get(3).color);

        view.recolor(nick -> null); // back in the waiting room
        assertTrue(view.entries().stream().allMatch(e -> e.color == null));
    }

    @Test
    void wrapKeepsEveryLineInsideTheWidthAndBreaksLongWords() {
        String longWord = "a".repeat(80);
        String text = "hello there " + longWord + " bye";
        int max = 120;
        List<String> lines = ChatView.wrap(text, s -> ChatView.textWidth(UiTheme.FONT_BODY, s), max);

        assertTrue(lines.size() > 3, "the long word is split over several lines: " + lines);
        for (String line : lines) {
            assertTrue(ChatView.textWidth(UiTheme.FONT_BODY, line) <= max, "too wide: " + line);
        }
        assertEquals(text.replace(" ", ""), String.join("", lines).replace(" ", ""), "no text lost or reordered");
        assertEquals("hello there", lines.get(0));
    }

    @Test
    void sameSenderWithinAMinuteIsOneGroup() {
        ChatView.Entry first = ChatView.Entry.message("Ana", "12:00:00", "hi", false, null, 0);
        ChatView.Entry soon = ChatView.Entry.message("ana", "12:00:59", "there", false, null, 59_000);
        ChatView.Entry late = ChatView.Entry.message("Ana", "12:02:00", "again", false, null, 120_001);
        ChatView.Entry other = ChatView.Entry.message("Ben", "12:00:10", "yo", false, null, 10_000);
        ChatView.Entry notice = ChatView.Entry.notice("Cy joined the room.");

        assertTrue(ChatView.startsGroup(null, first));
        assertFalse(ChatView.startsGroup(first, soon), "same sender (any case) within a minute");
        assertTrue(ChatView.startsGroup(soon, late), "more than a minute after the previous message");
        assertTrue(ChatView.startsGroup(first, other), "different sender");
        assertTrue(ChatView.startsGroup(notice, soon), "a join/leave line breaks the group");
    }

    @Test
    void othersOnTheLeftWithOneAvatarPerGroupOwnOnTheRight() {
        ChatView view = view();
        view.appendChat("Ana", "12:00:00", "first message", false, PlayerColor.RED);
        now.addAndGet(5_000);
        view.appendChat("Ana", "12:00:05", "second one, same group", false, PlayerColor.RED);
        view.appendNotice("Ben joined the room.");
        view.appendChat("Me", "12:00:07", "my reply", true, PlayerColor.GREEN);

        int width = 400;
        view.layoutFor(width);
        List<ChatView.Entry> entries = view.entries();
        ChatView.Entry first = entries.get(0);
        ChatView.Entry second = entries.get(1);
        ChatView.Entry notice = entries.get(2);
        ChatView.Entry mine = entries.get(3);

        assertNotNull(first.avatar, "first of a group has the avatar");
        assertEquals(UiTheme.CHAT_AVATAR, first.avatar.width);
        assertNull(second.avatar, "the rest of the group has no avatar");
        assertFalse(second.groupStart);
        assertEquals(first.bubble.x, second.bubble.x, "grouped bubbles line up");
        assertTrue(first.bubble.x > first.avatar.x + first.avatar.width, "bubble sits right of the avatar");

        assertTrue(notice.notice);
        assertNull(notice.avatar);

        assertNull(mine.avatar, "own messages have no avatar");
        assertEquals(width - UiTheme.CHAT_PAD, mine.bubble.x + mine.bubble.width, "own bubble is right-aligned");
        assertTrue(first.bubble.y < second.bubble.y && second.bubble.y < mine.bubble.y);
    }

    @Test
    void bubblesStayWithinThreeQuartersOfTheWidthInTheNarrowSidebar() {
        ChatView view = view();
        String longText = "this is a long message that has to wrap over several lines in a narrow sidebar "
                + "and contains averyveryveryveryveryveryverylongwordwithoutspaces too";
        view.appendChat("Ana", "12:00:00", longText, false, PlayerColor.YELLOW);
        view.appendChat("Me", "12:00:01", longText, true, null);

        int width = 216; // the game sidebar at 920x680
        view.layoutFor(width);
        int inner = width - 2 * UiTheme.CHAT_PAD;
        for (ChatView.Entry e : view.entries()) {
            assertTrue(e.bubble.width <= inner * UiTheme.CHAT_BUBBLE_MAX_SHARE + 1, "bubble too wide: " + e.bubble.width);
            assertTrue(e.bubble.x >= UiTheme.CHAT_PAD && e.bubble.x + e.bubble.width <= width - UiTheme.CHAT_PAD);
            assertTrue(e.lines.size() > 3);
        }
        assertEquals(UiTheme.CHAT_AVATAR_COMPACT, view.entries().get(0).avatar.width, "smaller avatar when narrow");
    }

    @Test
    void entriesNeverOverlap() {
        ChatView view = view();
        for (int i = 0; i < 12; i++) {
            if (i % 4 == 3) {
                view.appendNotice("someone left the room.");
            } else {
                view.appendChat(i % 2 == 0 ? "Ana" : "Me", "12:00:0" + i, "message " + i, i % 2 == 1, null);
            }
            now.addAndGet(1_000);
        }
        view.layoutFor(300);
        Rectangle previous = null;
        for (ChatView.Entry e : view.entries()) {
            assertTrue(e.bottom > e.top);
            if (previous != null) {
                assertTrue(e.top >= previous.y + previous.height, "overlaps the entry above");
            }
            previous = new Rectangle(0, e.top, 1, e.bottom - e.top);
        }
    }

    @Test
    void messagesAreWrappedAgainOnlyWhenTheWidthChanges() {
        ChatView view = view();
        view.appendChat("Ana", "12:00:00", "a message long enough to wrap in a narrow chat", false, null);
        view.layoutFor(216);
        List<String> narrow = view.entries().get(0).lines;
        view.layoutFor(216);
        assertSame(narrow, view.entries().get(0).lines, "same width: reused");
        view.layoutFor(500);
        assertNotSame(narrow, view.entries().get(0).lines, "new width: wrapped again");
        assertTrue(view.entries().get(0).lines.size() < narrow.size());
    }

    @Test
    void chatColorsPassContrastChecks() {
        assertTrue(contrast(UiTheme.CHAT_TEXT_OTHER, UiTheme.CHAT_BUBBLE_OTHER) >= 4.5);
        assertTrue(contrast(UiTheme.CHAT_TEXT_SELF, UiTheme.CHAT_BUBBLE_SELF) >= 4.5);
        assertTrue(contrast(UiTheme.CHAT_AVATAR_LETTER_ON_GREY, UiTheme.CHAT_AVATAR_NO_COLOR) >= 4.5);
        assertTrue(contrast(UiTheme.TEXT_MUTED, UiTheme.BG_INPUT) >= 4.5, "timestamps and notices");
        for (PlayerColor c : PlayerColor.values()) {
            assertTrue(contrast(UiTheme.TEXT_ON_PLAYER, UiTheme.colorOf(c)) >= 4.5, "avatar letter on " + c);
        }
    }

    private static double contrast(Color a, Color b) {
        double la = luminance(a);
        double lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    private static double luminance(Color c) {
        return 0.2126 * channel(c.getRed()) + 0.7152 * channel(c.getGreen()) + 0.0722 * channel(c.getBlue());
    }

    private static double channel(int v) {
        double s = v / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }
}
