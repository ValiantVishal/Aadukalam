package com.ludorooms.client;

import com.ludorooms.shared.Protocol;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CommandParserTest {

    private final CommandParser parser = new CommandParser();

    @Test
    @DisplayName("Should parse regular text without slash as CHAT command")
    void testChatTextParsing() {
        CommandParser.ParseResult result = parser.parseInput("Hello, world!");
        assertEquals(CommandParser.ActionType.WIRE_SEND, result.getActionType());
        assertEquals("CHAT|Hello, world!", result.getWireMessage());
    }

    @Test
    @DisplayName("Should parse room commands (/create, /join, /leave, /members, /kick)")
    void testRoomCommands() {
        CommandParser.ParseResult createRes = parser.parseInput("/create 4");
        assertEquals(CommandParser.ActionType.WIRE_SEND, createRes.getActionType());
        assertEquals("CREATE|4", createRes.getWireMessage());

        CommandParser.ParseResult joinRes = parser.parseInput("/join ABC123");
        assertEquals(CommandParser.ActionType.WIRE_SEND, joinRes.getActionType());
        assertEquals("JOIN|ABC123", joinRes.getWireMessage());

        CommandParser.ParseResult leaveRes = parser.parseInput("/leave");
        assertEquals(CommandParser.ActionType.WIRE_SEND, leaveRes.getActionType());
        assertEquals("LEAVE", leaveRes.getWireMessage());

        CommandParser.ParseResult kickRes = parser.parseInput("/kick bob");
        assertEquals(CommandParser.ActionType.WIRE_SEND, kickRes.getActionType());
        assertEquals("KICK|bob", kickRes.getWireMessage());
    }

    @Test
    @DisplayName("Should parse voice commands (/talk, /stop, /mic, /mute, /unmute, /deafen)")
    void testVoiceCommands() {
        CommandParser.ParseResult talkRes = parser.parseInput("/talk");
        assertEquals(CommandParser.ActionType.TALK, talkRes.getActionType());

        CommandParser.ParseResult stopRes = parser.parseInput("/stop");
        assertEquals(CommandParser.ActionType.STOP, stopRes.getActionType());

        CommandParser.ParseResult micOnRes = parser.parseInput("/mic on");
        assertEquals(CommandParser.ActionType.TALK, micOnRes.getActionType());

        CommandParser.ParseResult micOffRes = parser.parseInput("/mic off");
        assertEquals(CommandParser.ActionType.STOP, micOffRes.getActionType());

        CommandParser.ParseResult muteRes = parser.parseInput("/mute alice");
        assertEquals(CommandParser.ActionType.MUTE, muteRes.getActionType());
        assertEquals("alice", muteRes.getArgument());

        CommandParser.ParseResult unmuteRes = parser.parseInput("/unmute alice");
        assertEquals(CommandParser.ActionType.UNMUTE, unmuteRes.getActionType());
        assertEquals("alice", unmuteRes.getArgument());

        CommandParser.ParseResult deafenRes = parser.parseInput("/deafen");
        assertEquals(CommandParser.ActionType.DEAFEN, deafenRes.getActionType());
    }
}
