# Aadukalam

## LAN Multiplayer Ludo Platform

**Project Documentation**

**Version:** 1.0.3  
**Platform:** Java 21, Maven, Java Swing  
**Modes:** LAN multiplayer, dedicated server, terminal client  
**License:** AGPL-3.0

> This document describes the Aadukalam implementation found in the project repository. It follows the style of the supplied lab-project reference, but it uses the actual project title, technology stack, features and commands.

---

## Contents

1. Abstract
2. Introduction
3. System Requirements
4. Project Overview
5. Installation and Launch
6. User Guide
7. Ludo Rules and Match Flow
8. System Architecture
9. Module and Package Design
10. Network Protocol
11. Voice Communication
12. Configuration
13. Game State and Threading
14. Testing and Quality Assurance
15. Packaging and Deployment
16. Troubleshooting
17. Known Limitations
18. Conclusion

---

# 1. Abstract

Aadukalam is a desktop multiplayer Ludo system for 2–4 players over a local area network or trusted virtual network. The project combines a Java Swing client, an authoritative Java server, UDP LAN discovery and low-latency voice communication. A player can host a game directly from the client, while other players discover the room through UDP or join it with the host address.

The server validates all moves and turn transitions. It handles room membership, chat, voice registration, game rules, turn timers, captures, rankings and disconnections. The client provides the lobby, waiting room, board interface, chat and push-to-talk controls. A dedicated server can run with a graphical window or from a console.

# 2. Introduction

## 2.1 Background

Traditional board games require all players to share a physical location. Aadukalam provides a networked implementation that keeps players connected while preserving the traditional Ludo experience. The project demonstrates socket programming, networking protocols, client-server architecture, concurrency, Swing desktop development and multiplayer game-rule enforcement.

## 2.2 Project Objective

The objectives of Aadukalam are:

- Allow 2–4 players to play Ludo on a LAN.
- Support room hosting and joining without a cloud service.
- Broadcast room discovery over the local network.
- Provide text chat and push-to-talk voice.
- Make the server authoritative for every game action.
- Implement correct seating, captures, safe squares, extra turns and rankings.
- Supply an optional dedicated server and a terminal client.
- Package the application into Windows installers and portable distributions.

# 3. System Requirements

## 3.1 Development Requirements

| Requirement | Specification |
|---|---|
| Operating system | Windows 10/11; Linux or macOS for source builds |
| Java Development Kit | JDK 21 or newer |
| Build tool | Maven Wrapper included (`mvnw` / `mvnw.cmd`) |
| IDE | VS Code, IntelliJ IDEA or Eclipse |
| Network | TCP and UDP connectivity on the LAN |

## 3.2 Runtime Requirements

For source runs, JDK 21 is required. Packaged Windows releases include their own Java runtime and do not require a separate Java installation.

## 3.3 Network Ports

| Port | Protocol | Purpose |
|---|---|---|
| 5000 | TCP | Rooms, chat and game messages |
| 5001 | UDP | Voice traffic |
| 5002 | UDP | LAN game discovery |

If 5000/5001 are busy, an embedded host selects alternate pairs (5010/5011, and so on). The application displays the active address in the waiting room.

# 4. Project Overview

Aadukalam is a three-module Maven application:

| Module | Responsibility |
|---|---|
| `shared` | Protocol constants, configuration, discovery packets, board geometry, audio codecs and version data |
| `server` | TCP server, room management, voice relay, discovery response and server-side Ludo rules |
| `client` | Swing interface, TCP connection, discovery browser, audio capture/playback and UI event handling |

The client module depends on the server module because **Host a Game** starts an in-process `LanHost`.

# 5. Installation and Launch

## 5.1 Build from Source

On Windows:

```bat
.\mvnw.cmd clean package
```

On Linux or macOS:

```bash
./mvnw clean package
```

The build creates:

- `client/target/client-1.0.3.jar`
- `server/target/server-1.0.3.jar`

## 5.2 Run the Desktop Application

```bat
java -jar client\target\client-1.0.3.jar
```

## 5.3 Run the Dedicated Server

```bat
java -jar server\target\server-1.0.3.jar
```

For console-only operation:

```bat
java -jar server\target\server-1.0.3.jar --nogui
```

## 5.4 Run the Terminal Client

```bat
java -jar client\target\client-1.0.3.jar --cli
```

The terminal client supports rooms and chat but does not provide the graphical Ludo board.

# 6. User Guide

## 6.1 Home Screen

Enter a nickname containing 2–16 characters. The nickname may use letters, digits, `_` or `-`. Then select **Host a Game** or **Join a Game**.

## 6.2 Host a Game

1. Select **Host a Game**.
2. Allow Aadukalam through Windows Firewall for Private networks.
3. The host waiting-room screen displays the LAN address and port.
4. Share the address with joining players.
5. Wait until everyone has joined.
6. Select **Start Game** when at least two players are present.

The host plays the game and the server runs inside the host application.

## 6.3 Join a Game

1. Select **Join a Game**.
2. Choose a discovered game or enter the host address.
3. Accept the room invitation.
4. Wait in the waiting room.
5. Watch the match if joining after it has started.

If the host IP is `192.168.1.20`, enter `192.168.1.20:5000`, unless the waiting room shows another port.

## 6.4 Room Chat

- Press **Enter** to open chat.
- Press **Enter** again to send a message.
- Press **Esc** to close chat.
- Chat messages are limited to 200 characters.

## 6.5 Voice Chat

- Hold **Space** to transmit while push-to-talk is active.
- Use the microphone controls to enable or disable the microphone.
- Use the deafen control to stop hearing other players.
- Use the mute controls to silence a player locally.
- Press **F3** to display live voice statistics.

Headphones are recommended because Java audio does not provide echo cancellation.

## 6.6 Game Controls

| Control | Action |
|---|---|
| Click die or press `R` | Roll the die on your turn |
| Click a gold-ringed pawn or press `1`–`4` | Move a pawn |
| `M` | Mute the player card that has focus |
| `Enter` | Open or send chat |
| `Esc` | Close chat or leave a confirmation |

## 6.7 Terminal Client Commands

When running the terminal client (`--cli`), room and voice interactions use slash commands:

| Command | What it does |
|---|---|
| `/create [max]` | Create a room (2–8 players, default 8) |
| `/join <code>` | Join an existing room by code |
| `/leave` | Leave the current room |
| `/members` | List who is currently in the room |
| `/kick <name>` | Kick a player (room host only) |
| `/talk`, `/mic on` | Start transmitting voice |
| `/stop`, `/mic off` | Stop transmitting voice |
| `/mute <name>`, `/unmute <name>` | Mute or unmute a player locally |
| `/deafen` | Toggle hearing everyone |
| `/help` | Display list of available commands |
| `/quit` | Exit the terminal client |

Any line entered that does not begin with `/` is transmitted as room chat.

# 7. Ludo Rules and Match Flow

## 7.1 Player Seating

- 2 players occupy red and yellow seats, opposite corners.
- 3 players occupy red, green and yellow.
- 4 players use red, green, yellow and blue.
- Turns proceed clockwise.
- The first four room members can play. Additional members become spectators.

## 7.2 Core Rules

- A roll of 6 is required to move a pawn out of the yard.
- Pawns move clockwise along 52 shared track cells.
- A pawn enters its six-cell home column (steps 52–57) and must reach step 58 to finish.
- An exact roll is required to reach the final home position.
- Landing on a start or star square is safe.
- Two pawns of the same color can only share a square if it is a start or star safe square.
- Capturing occurs on a non-safe square and sends every opponent pawn there back to its yard.
- When a player has exactly one pawn on the board (and no other pawn can move), that pawn auto-moves on a legal roll without requiring manual selection. If 2 or more pawns are on the board, selection remains manual.
- An extra turn is granted for a 6, a capture or reaching home.
- Rolling three 6s in succession forfeits the turn.
- Each turn is limited to 15 seconds by default.
- Each move is validated by the server.

## 7.3 Rankings

When a player brings all four pawns home, that player receives the next place and sits out. The match continues until one player remains. In a 2-player match, the match ends after the first player finishes.

# 8. System Architecture

## 8.1 High-Level Architecture

![Aadukalam System Architecture](architecture.png)

```text
+------------------------+       TCP 5000        +-------------------------+
| Swing Client           | <====================> | ChatServer / LanHost    |
| - Lobby / rooms        |                        | - RoomManager           |
| - Game UI              |                        | - ClientHandler         |
| - Chat                 |                        | - GameRoom / RuleEngine |
+------------------------+                        +------------+------------+
          |                                                  |
          | UDP 5001 Voice                                  UDP Relay
          | UDP 5002 Discovery                           Discovery Responder
          v                                                  v
+------------------------+                        +-------------------------+
| Voice / discovery client|                       | Network / room services |
+------------------------+                        +-------------------------+
```

## 8.2 Host Modes

| Mode | TCP Rooms | UDP Voice | Discovery |
|---|---|---|---|
| Embedded host | `LanHost` inside the desktop app | Relay starts inside host | UDP 5002 |
| Dedicated server | `ChatServer` process | Relay starts in server | UDP 5002 |

## 8.3 Server Authority

The server is the source of truth. Clients send **ROLL_DICE** and **MOVE_PAWN** requests, but never decide whether moves are valid. The server:

1. Checks that the sender is the current player.
2. Validates the pawn and die result.
3. Applies the move.
4. Detects captures and extra turns.
5. Broadcasts the resulting game event to every player.

# 9. Module and Package Design

## 9.1 Shared Module

Important classes:

- `Protocol`: command names, separators and text limits.
- `RoomCodeUtil`: six-character room codes.
- `Discovery`: LAN discovery packet format.
- `LanAddresses`: local network address discovery.
- `AppVersion`: application version checks.
- `ConfigLoader`: configuration access.
- `MuLawCodec`: μ-law voice compression.
- `BoardGeometry`: shared board coordinates and safe squares.
- `PlayerColor`: player colors and seating.

## 9.2 Server Module

Important classes:

- `ChatServer`: server entry point and connection acceptance.
- `LanHost`: embedded server lifecycle for the desktop host.
- `ClientHandler`: one session and its command switch.
- `ClientConnection`: TCP input and outbound queue.
- `RoomManager`: creates and removes rooms.
- `Room`: room membership and broadcasts.
- `VoiceRelay`: UDP voice forwarding.
- `DiscoveryResponder`: answers discovery broadcasts.
- `GameRoom`: match state and turn timers.
- `RuleEngine`: move validation and captures.
- `Dice`: random or test dice values.

## 9.3 Client Module

Important classes:

- `ChatClient`: desktop or terminal entry point.
- `ServerConnection`: TCP messages and heartbeat.
- `DiscoveryBrowser`: LAN game discovery.
- `VoiceClient`: microphone and voice playback.
- `MainFrame`: Swing card layout and application state.
- `HomePanel`, `JoinGamePanel`, `WaitingRoomPanel`, `GamePanel`: main UI screens.
- `BoardRenderer` and `BoardArea`: Ludo board drawing.
- `UiEventBus`: routes network events safely to Swing.

# 10. Network Protocol

## 10.1 Message Format

Each TCP message is one UTF-8 line ending in `\n`. Fields are separated with `|`:

```text
CHAT|alice|12:30:10|Hello
```

Messages are limited to 512 bytes. Player text is sanitized to remove `|` and newline characters.

## 10.2 Room Commands

| Client to Server | Meaning |
|---|---|
| `NICK\|name\|version` | Register nickname and application version |
| `ROOMS` | List available rooms |
| `CREATE\|max` | Create a room |
| `JOIN\|code` | Join a room |
| `LEAVE` | Leave the room |
| `KICK\|nick` | Kick a member |
| `CHAT\|text` | Send room chat |
| `PING` | Heartbeat |
| `VOICE_REGISTER` | Request voice relay secret token and UDP port |
| `QUIT` | Graceful client disconnect |

## 10.3 Game Commands

| Direction | Command | Purpose |
|---|---|---|
| Client → Server | `START_GAME` | Start a match |
| Client → Server | `ROLL_DICE` | Roll dice |
| Client → Server | `MOVE_PAWN\|pawnId` | Move a pawn |
| Server → Client | `GAME_STARTED` | Signal start of match |
| Server → Client | `TURN_CHANGED` | Announce current player |
| Server → Client | `DICE_RESULT` | Publish roll |
| Server → Client | `VALID_MOVES` | Show movable pawns |
| Server → Client | `PAWN_MOVED` | Publish movement |
| Server → Client | `PAWN_CAPTURED` | Publish capture |
| Server → Client | `PLAYER_FINISHED` | Publish ranking |
| Server → Client | `GAME_OVER` | Complete the match |
| Server → Client | `GAME_STATE` | Full state snapshot for mid-game spectator or sync |
| Server → Client | `TEST_DICE` | Announce fixed dice test mode |

# 11. Voice Communication

## 11.1 Voice Flow

1. The client requests voice registration over TCP.
2. The server returns a secret token and UDP port.
3. The client sends an initial UDP packet to register its network address.
4. The voice relay forwards 20 ms PCM frames to other room members.
5. The client applies jitter buffering and playback.

## 11.2 Audio Configuration

- Sample rate: 16 kHz
- Format: 16-bit, mono, little-endian PCM
- Frame size: 640 bytes
- Frame duration: 20 ms
- μ-law compression: optional

The client includes noise gating and talk-fade processing. Live audio statistics include delay, loss, jitter and buffer status.

# 12. Configuration

The application reads `config.properties` from the working directory. Default values are used when the file or key is absent.

| Key | Default | Purpose |
|---|---:|---|
| `server.tcp.port` | 5000 | Room/chat/game TCP port |
| `server.udp.port` | 5001 | Voice UDP port |
| `server.discovery.port` | 5002 | Discovery UDP port |
| `game.turn.timeout.seconds` | 15 | Turn timer |
| `game.nomove.hold.ms` | 2000 | No-move transition hold |
| `game.dice.animation.ms` | 1400 | Dice animation duration |
| `game.dice.fixed.value` | 0 | Testing fixed dice value |
| `audio.sample.rate` | 16000 | Microphone sample rate |
| `audio.mulaw.enabled` | false | Enable μ-law compression |

For testing, `-Dgame.dice.fixed.value=6` overrides the fixed dice setting. A visible **TEST DICE** badge warns players that test mode is active.

# 13. Game State and Threading

## 13.1 Threading Model

The server uses virtual threads for client sessions on Java 21. Each client also has an outbound writer queue. Game timers use one scheduled executor for all matches.

The project avoids `synchronized` locks for virtual-thread paths because monitors can pin carrier threads. It uses `ReentrantLock` and consistent lock ordering:

```text
handler lock -> room lock -> game lock
```

The voice relay takes no room or game locks and uses a high-priority daemon thread.

## 13.2 Client Threading

Network and audio operations use separate threads. Swing components are updated through `UiEventBus.post(...)`, not directly from network or audio threads.

## 13.3 Board Model

The 15×15 board is represented with shared geometry:

- Step 0: yard
- Steps 1–51: shared track
- Steps 52–57: home column
- Step 58: finished

Pawn identifiers use `COLOR-i`, for example `RED-0` to `RED-3`. Safe track indices are 0, 8, 13, 21, 26, 34, 39 and 47.

# 14. Testing and Quality Assurance

## 14.1 Test Execution

Run all tests with:

```bat
.\mvnw.cmd clean test
```

The test run recorded:

| Module | Tests | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|
| `shared` | 21 | 0 | 0 | 0 |
| `server` | 116 | 0 | 0 | 0 |
| `client` | 49 | 0 | 0 | 0 |
| **Total** | **186** | **0** | **0** | **0** |

The Maven build completed with `BUILD SUCCESS`.

## 14.2 Test Areas

The suite covers:

- Protocol parsing and validation
- Room codes and nicknames
- LAN discovery and addresses
- μ-law codec and voice quality values
- TCP/UDP integration
- Connection and join limits
- Chat rate limiting
- Kicks and disconnect races
- Virtual-thread lock usage
- Ludo movement, captures and exact finishing
- Safe and shared squares
- Seating and rankings
- Turn timeout behavior
- Dice testing
- Swing UI timing and chat behavior

# 15. Packaging and Deployment

## 15.1 Windows Packages

The packaging script uses JDK 21 and `jpackage` to produce:

| Package | Purpose |
|---|---|
| Windows installer | Per-user installation with shortcuts |
| Portable ZIP | Unzip and run `Aadukalam.exe` |
| Dedicated server ZIP | Graphical or console server executable |

Each package contains a runtime built with only the modules required by the application.

## 15.2 Release Automation

GitHub Actions runs tests for Windows pushes and pull requests. Release workflows build Windows, Linux and macOS distributions for version tags.

# 16. Troubleshooting

| Problem | Recommended Action |
|---|---|
| Java package does not start | Verify JDK 21 or use a packaged release |
| Host is not discovered | Confirm both devices use the same LAN; UDP 5002 must be allowed |
| Join address is rejected | Enter `IP:5000` or the exact host address shown |
| Connection refused | Allow Aadukalam through firewall for Private networks |
| Voice does not work | Allow UDP 5001; choose a valid input/output device |
| Game is missing or stale | Confirm all players use the same application version |
| Windows SmartScreen appears | Select **More info**, then **Run anyway**; the app is currently not code-signed |
| Host and join use one computer | Start the host and client in separate application instances |

# 17. Known Limitations

- The project has no accounts or end-to-end encryption.
- Room and game state exist only in memory.
- A host departure ends or disrupts the shared session.
- Spectators cannot rejoin a running match as players.
- A dropped player may not automatically reconnect to their game position.
- The voice implementation does not provide echo cancellation.
- Discovery may fail on networks that isolate connected devices.
- The desktop application is not code-signed.

# 18. Conclusion

Aadukalam is a complete LAN multiplayer Ludo application. It demonstrates practical use of Java sockets, UDP discovery, virtual threads, Swing event handling and server-authoritative game logic. The project also includes text chat, push-to-talk voice, a dedicated server, terminal access, automated tests and packaged desktop distributions.

The repository is structured as a maintainable Maven multi-module project. Shared board geometry and protocol definitions prevent server and client rule differences, while the architecture keeps networking code separate from UI and game-rule code.

---

## References and Project Documents

- `README.md` — installation, play and configuration
- `docs/ARCHITECTURE.md` — architecture and contributor rules
- `CONTRIBUTING.md` — build and contribution guidelines
- `packaging/README.md` — Windows package creation
- `config.properties` — runtime configuration
- `.github/workflows/ci.yml` — continuous integration

**Repository:** ValiantVishal/Aadukalam  
**Project license:** GNU Affero General Public License v3.0
