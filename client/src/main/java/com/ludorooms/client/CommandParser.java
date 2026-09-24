package com.ludorooms.client;

import com.ludorooms.shared.Protocol;

/**
 * Parses terminal user input into network protocol command lines.
 * Lines starting with '/' are parsed as slash commands; other lines are treated as text chat messages.
 */
public class CommandParser {

    /**
     * Parses terminal user input string.
     *
     * @param input line typed by user
     * @return protocol line to send to server, or null if handled locally (e.g. /help)
     */
    public String parseInput(String input) {
        if (input == null || input.isBlank()) {
            return null;
        }

        String trimmed = input.trim();
        
        // If not starting with '/', treat as text chat
        if (!trimmed.startsWith("/")) {
            return Protocol.CMD_CHAT + Protocol.SEPARATOR + trimmed;
        }

        // Parse slash command
        String commandStr = trimmed.substring(1);
        String[] parts = commandStr.split("\\s+", 2);
        String command = parts[0].toLowerCase();
        String arg = parts.length > 1 ? parts[1].trim() : "";

        switch (command) {
            case "create" -> {
                if (!arg.isEmpty()) {
                    return Protocol.CMD_CREATE + Protocol.SEPARATOR + arg;
                }
                return Protocol.CMD_CREATE;
            }
            case "join" -> {
                if (arg.isEmpty()) {
                    System.out.println("[Error] Usage: /join <ROOM_CODE>");
                    return null;
                }
                return Protocol.CMD_JOIN + Protocol.SEPARATOR + arg.toUpperCase();
            }
            case "leave" -> {
                return Protocol.CMD_LEAVE;
            }
            case "members" -> {
                return Protocol.CMD_LIST;
            }
            case "kick" -> {
                if (arg.isEmpty()) {
                    System.out.println("[Error] Usage: /kick <nickname>");
                    return null;
                }
                return Protocol.CMD_KICK + Protocol.SEPARATOR + arg;
            }
            case "help" -> {
                printHelp();
                return null;
            }
            case "quit" -> {
                return Protocol.CMD_QUIT;
            }
            default -> {
                System.out.println("[Error] Unknown command: /" + command + ". Type /help for available commands.");
                return null;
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
                  /help             Show this help menu
                  /quit             Exit the client application
                
                Note: Any line not starting with '/' is sent as text chat to your room.
                ==================================================
                """);
    }
}
