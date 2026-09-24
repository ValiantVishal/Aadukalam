package com.ludorooms.client;

import com.ludorooms.shared.ConfigLoader;
import com.ludorooms.shared.Protocol;
import com.ludorooms.shared.RoomCodeUtil;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

/**
 * Main Terminal Client class for Ludo Rooms.
 * Handles server connection setup, guest nickname registration, and interactive console input loop.
 */
public class ChatClient {

    private static final String DEFAULT_HOST = ConfigLoader.getString("server.host", "127.0.0.1");
    private static final int DEFAULT_PORT = ConfigLoader.getInt("server.tcp.port", 5000);

    private ServerConnection connection;
    private final CommandParser commandParser = new CommandParser();
    private String nickname;

    public static void main(String[] args) {
        ChatClient client = new ChatClient();
        client.start();
    }

    public void start() {
        BufferedReader consoleReader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        System.out.println("==================================================");
        System.out.println("        Welcome to Ludo Rooms Client!             ");
        System.out.println("==================================================");

        try {
            // 1. Prompt for Host & Port
            System.out.print("Enter server host [" + DEFAULT_HOST + "]: ");
            String hostInput = consoleReader.readLine();
            String host = (hostInput != null && !hostInput.isBlank()) ? hostInput.trim() : DEFAULT_HOST;

            System.out.print("Enter server TCP port [" + DEFAULT_PORT + "]: ");
            String portInput = consoleReader.readLine();
            int port = DEFAULT_PORT;
            if (portInput != null && !portInput.isBlank()) {
                try {
                    port = Integer.parseInt(portInput.trim());
                } catch (NumberFormatException e) {
                    System.out.println("[Warning] Invalid port entered, using default " + DEFAULT_PORT);
                }
            }

            // 2. Connect to Server
            connection = new ServerConnection(host, port);
            System.out.println("[System] Connecting to server at " + host + ":" + port + "...");
            connection.connect();
            System.out.println("[System] Connected to server successfully!");

            // 3. Guest Nickname Registration Loop
            registerNicknameLoop(consoleReader);

            // 4. Interactive Command Loop
            CommandParser.printHelp();
            interactiveCommandLoop(consoleReader);

        } catch (IOException e) {
            System.err.println("[Error] Could not connect to server: " + e.getMessage());
        } finally {
            if (connection != null) {
                connection.close();
            }
            System.out.println("[System] Goodbye!");
        }
    }

    /**
     * Synchronously prompts the user for a valid, available guest nickname.
     */
    private void registerNicknameLoop(BufferedReader consoleReader) throws IOException {
        while (connection.isConnected()) {
            System.out.print("Enter your nickname (2-16 chars, letters/numbers/_/-): ");
            String input = consoleReader.readLine();
            if (input == null) {
                System.exit(0);
            }
            String candidate = input.trim();

            if (!RoomCodeUtil.isValidNickname(candidate)) {
                System.out.println("[Error] Nickname must be 2-16 characters long and contain only letters, numbers, '_', or '-'.");
                continue;
            }

            // Synchronously wait for server OK or ERR response
            CompletableFuture<Boolean> resultFuture = new CompletableFuture<>();
            connection.setResponseListener(line -> {
                if (line.startsWith(Protocol.CMD_OK)) {
                    resultFuture.complete(true);
                } else if (line.startsWith(Protocol.CMD_ERR)) {
                    String errorMsg = line.contains(Protocol.SEPARATOR) ? line.split(Protocol.SEPARATOR_REGEX, 2)[1] : line;
                    System.out.println("[Error] " + errorMsg);
                    resultFuture.complete(false);
                }
            });

            connection.send(Protocol.CMD_NICK + Protocol.SEPARATOR + candidate);

            try {
                Boolean success = resultFuture.get();
                // Clear response listener after registration completes
                connection.setResponseListener(null);
                if (Boolean.TRUE.equals(success)) {
                    this.nickname = candidate;
                    System.out.println("[System] Nickname registered as: " + nickname);
                    break;
                }
            } catch (Exception e) {
                connection.setResponseListener(null);
                System.out.println("[Error] Server communication error: " + e.getMessage());
            }
        }
    }

    /**
     * Interactive terminal loop reading commands from user input.
     */
    private void interactiveCommandLoop(BufferedReader consoleReader) throws IOException {
        while (connection.isConnected()) {
            System.out.print("> ");
            System.out.flush();

            String line = consoleReader.readLine();
            if (line == null) {
                break;
            }

            if (line.trim().equalsIgnoreCase("/quit")) {
                connection.send(Protocol.CMD_QUIT);
                break;
            }

            String wireMessage = commandParser.parseInput(line);
            if (wireMessage != null) {
                connection.send(wireMessage);
            }
        }
    }
}
