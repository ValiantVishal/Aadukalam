package com.ludorooms.client;

import com.ludorooms.shared.Protocol;

/**
 * Parses user terminal input into either local client actions (voice toggle, mute, deafen)
 * or wire protocol messages to send to the server.
 */
public class CommandParser {

    public enum ActionType {
        WIRE_SEND,  // Needs to be sent to server over TCP
        TALK,       // Enable push-to-talk mic
        STOP,       // Disable push-to-talk mic
        MUTE,       // Mute a specific user locally
        UNMUTE,     // Unmute a specific user locally
        DEAFEN,     // Toggle deafen locally
        HELP,       // Show local help
        QUIT,       // Exit application
        NONE        // No action / empty line
    }

    public static class ParseResult {
        private final ActionType actionType;
        private final String wireMessage;
        private final String argument;

        public ParseResult(ActionType actionType, String wireMessage, String argument) {
            this.actionType = actionType;
            this.wireMessage = wireMessage;
            this.argument = argument;
        }

        public ActionType getActionType() {
            return actionType;
        }

        public String getWireMessage() {
            return wireMessage;
        }

        public String getArgument() {
            return argument;
        }
    }

    /**
     * Parses terminal user input string.
     *
     * @param input line typed by user
     * @return ParseResult containing the identified action and wire message
     */
    public ParseResult parseInput(String input) {
        if (input == null || input.isBlank()) {
            return new ParseResult(ActionType.NONE, null, null);
        }

        String trimmed = input.trim();

        // Any line not starting with '/' is treated as text chat
        if (!trimmed.startsWith("/")) {
            return new ParseResult(ActionType.WIRE_SEND, Protocol.CMD_CHAT + Protocol.SEPARATOR + trimmed, null);
        }

        // Parse slash command
        String commandStr = trimmed.substring(1);
        String[] parts = commandStr.split("\\s+", 2);
        String command = parts[0].toLowerCase();
        String arg = parts.length > 1 ? parts[1].trim() : "";

        switch (command) {
            case "create" -> {
                String msg = arg.isEmpty() ? Protocol.CMD_CREATE : (Protocol.CMD_CREATE + Protocol.SEPARATOR + arg);
                return new ParseResult(ActionType.WIRE_SEND, msg, arg);
            }
            case "join" -> {
                if (arg.isEmpty()) {
                    System.out.println("[Error] Usage: /join <ROOM_CODE>");
                    return new ParseResult(ActionType.NONE, null, null);
                }
                return new ParseResult(ActionType.WIRE_SEND, Protocol.CMD_JOIN + Protocol.SEPARATOR + arg.toUpperCase(), arg);
            }
            case "leave" -> {
                return new ParseResult(ActionType.WIRE_SEND, Protocol.CMD_LEAVE, null);
            }
            case "members" -> {
                return new ParseResult(ActionType.WIRE_SEND, Protocol.CMD_LIST, null);
            }
            case "kick" -> {
                if (arg.isEmpty()) {
                    System.out.println("[Error] Usage: /kick <nickname>");
                    return new ParseResult(ActionType.NONE, null, null);
                }
                return new ParseResult(ActionType.WIRE_SEND, Protocol.CMD_KICK + Protocol.SEPARATOR + arg, arg);
            }
            case "talk" -> {
                return new ParseResult(ActionType.TALK, null, null);
            }
            case "stop" -> {
                return new ParseResult(ActionType.STOP, null, null);
            }
            case "mic" -> {
                if (arg.equalsIgnoreCase("on")) {
                    return new ParseResult(ActionType.TALK, null, null);
                } else if (arg.equalsIgnoreCase("off")) {
                    return new ParseResult(ActionType.STOP, null, null);
                } else {
                    System.out.println("[Error] Usage: /mic on or /mic off (or /talk and /stop)");
                    return new ParseResult(ActionType.NONE, null, null);
                }
            }
            case "mute" -> {
                if (arg.isEmpty()) {
                    System.out.println("[Error] Usage: /mute <nickname>");
                    return new ParseResult(ActionType.NONE, null, null);
                }
                return new ParseResult(ActionType.MUTE, null, arg);
            }
            case "unmute" -> {
                if (arg.isEmpty()) {
                    System.out.println("[Error] Usage: /unmute <nickname>");
                    return new ParseResult(ActionType.NONE, null, null);
                }
                return new ParseResult(ActionType.UNMUTE, null, arg);
            }
            case "deafen" -> {
                return new ParseResult(ActionType.DEAFEN, null, null);
            }
            case "help" -> {
                printHelp();
                return new ParseResult(ActionType.HELP, null, null);
            }
            case "quit" -> {
                return new ParseResult(ActionType.QUIT, Protocol.CMD_QUIT, null);
            }
            default -> {
                System.out.println("[Error] Unknown command: /" + command + ". Type /help for available commands.");
                return new ParseResult(ActionType.NONE, null, null);
            }
        }
    }

    /**
     * Displays available terminal commands.
     */
    public static void printHelp() {
        System.out.println("""
                ==================================================
                Available Commands:
                  /create [max]     Create a private room (default max 8)
                  /join <CODE>      Join a room using the 6-char room code
                  /leave            Leave the current room
                  /members          List members in the current room
                  /kick <name>      Host only: kick a member from the room
                  /talk             Start transmitting voice (/mic on)
                  /stop             Stop transmitting voice (/mic off)
                  /mute <name>      Mute a specific person locally
                  /unmute <name>    Unmute a person locally
                  /deafen           Toggle deafening (silence everyone)
                  /help             Show this help menu
                  /quit             Exit the client application

                Note: Any line not starting with '/' is sent as text chat to your room.
                ==================================================
                """);
    }
}
