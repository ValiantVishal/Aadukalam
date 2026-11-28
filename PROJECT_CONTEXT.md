# PROJECT_CONTEXT.md — Ludo Rooms (repo folder: `Aadukalam`)

> Written on 2026-11-22 after reading every source file, config file, POM, test, the README and the git history.
> The test suite was run (`mvn -B test`): **28 tests, 0 failures, BUILD SUCCESS**.
> Line numbers below refer to the code as of commit `9c7f79f`.
>
> **Updated 2026-11-28 after the `feature/frontend` branch** (Broken → Missing → Polish batches, one commit per item).
> The GUI was overhauled (dark theme, rematch, spectators, push-to-talk, sounds, many fixes) and the protocol changed in three places
> (`TURN_CHANGED`, `ROOM_JOINED`, new `GAME_STATE`). Sections 3–9 below reflect the branch; old line numbers may be off.
> Tests: **33, all passing** (8 shared, 22 server, 3 client).

---

## 1. PROJECT OVERVIEW

### Name
**Ludo Rooms**. The Maven artifact is `com.ludorooms:ludo-rooms-parent`. The repository folder is called `Aadukalam`, which is Tamil for "playground" or "arena". That meaning is not stated anywhere in the repo.

### Summary
Ludo Rooms is a desktop app, written in plain Java 21, for playing **Ludo with friends in private rooms while talking over live voice chat**. One computer runs a small server. Each player runs a client, picks a nickname (no account needed), and then creates a room or joins one with a 6-character code. Inside a room, players can text chat, talk over push-to-talk voice (UDP), and the host can start a Ludo match for 2–4 players. The server enforces all game rules. The client draws the board with Java Swing. A terminal (CLI) client also exists, but it only covers chat and voice, not the game.

### Goal / audience
- **Problem it solves:** playing Ludo together with built-in voice, on a LAN or over a VPN such as Tailscale, with no accounts, no database and no third-party services.
- **Who it's for:** small groups of friends, and the author as a learning project. The README says it is a "hands-on learning project for Java socket programming, virtual threads, and UDP voice streaming".

### Current status
**Working MVP. It runs locally or on a LAN and is not deployed.**
- The server, the Swing GUI client, room management, chat, voice relay and the full Ludo match flow are implemented. The project builds and all tests pass.
- There is no hosting, Docker, CI or release process. Distribution means copying the shaded JARs by hand.
- The README is **out of date**. It still describes the project as terminal-only with "no GUI dependencies" and does not mention the Ludo game at all (see §7).

---

## 2. TECH STACK

| Area | Technology | Version (from POMs) | Why / where it's used |
|---|---|---|---|
| Language | Java | **21** (`maven.compiler.release=21`) | Uses virtual threads (`Thread.ofVirtual()`), switch expressions and text blocks. The dev machine currently has Java 25.0.2 installed. |
| Build | Apache Maven (multi-module) | Maven 3.9.9 via wrapper 3.3.4 | Parent POM plus `shared`, `server` and `client` modules. |
| Compiler plugin | maven-compiler-plugin | 3.13.0 | `release 21`. |
| Tests runner | maven-surefire-plugin | 3.2.5 | Runs the JUnit 5 tests. |
| Packaging | maven-shade-plugin | 3.5.3 | Builds runnable "uber" JARs for the server and the client. |
| | maven-jar-plugin | 3.4.1 | Declared in pluginManagement. |
| Logging | SLF4J API + slf4j-simple | 2.0.12 | `shared` uses only the API. `server` and `client` include `slf4j-simple`. |
| Testing | JUnit Jupiter | 5.10.2 | Unit tests and socket-level integration tests. |
| GUI | Java Swing / AWT (JDK built-in) | JDK | `client/ui/*`: CardLayout screens, Graphics2D board rendering. |
| Audio | `javax.sound.sampled` (JDK built-in) | JDK | Microphone capture (`TargetDataLine`) and speaker playback (`SourceDataLine`). |
| Networking | `java.net` sockets (JDK built-in) | JDK | TCP text protocol on port 5000 and UDP voice relay on port 5001. |
| Audio codec | Custom ITU-T G.711 µ-law | in-repo (`MuLawCodec`) | Optional. Halves voice bandwidth when `audio.mulaw.enabled=true`. |
| Database | **None** | — | All state lives in server memory and is lost when the server restarts. |
| Auth | **None** (guest nicknames only) | — | Nicknames are unique per server connection. |
| Hosting / deploy | **None** | — | Run the JARs by hand. The README suggests Tailscale for internet play. |
| Containers / CI | **None** | — | No Dockerfile, compose file or CI config. |
| License | GNU AGPL v3 | — | `LICENSE`. |

The project deliberately uses no frameworks: there is no Spring, Netty, web server or JavaFX. The README calls it "built purely in Java 21 without any external frameworks".

---

## 3. ARCHITECTURE

### 3.1 Folder structure

```text
Aadukalam/
├── pom.xml                      Parent POM: modules, versions, plugin management
├── config.properties            External runtime config (ports, audio). Read from the *working directory*
├── README.md                    User docs (outdated: no mention of GUI game / Ludo)
├── LICENSE                      AGPL-3.0
├── mvnw, mvnw.cmd               Maven wrapper (downloads Maven 3.9.9)
├── mvn.cmd, mvn.ps1             Helper: use system mvn → ~/.maven/apache-maven-3.9.9 → wrapper
├── .mvn/wrapper/                Wrapper properties
├── .vscode/settings.json        VS Code Java auto-build setting (tracked even though .gitignore lists .vscode/)
├── src/                         EMPTY directory (leftover, unused)
│
├── shared/                      Code used by both server and client
│   └── src/main/java/com/ludorooms/shared/
│       ├── Protocol.java        Wire command constants (CMD_*), limits, sanitizeText(), line-length check
│       ├── RoomCodeUtil.java    Nickname/room-code validation, SecureRandom room-code generation
│       ├── ConfigLoader.java    Loads config.properties (working dir → classpath → defaults; -D overrides for some getters)
│       ├── MuLawCodec.java      G.711 µ-law encode/decode
│       └── game/
│           ├── PlayerColor.java   RED/GREEN/YELLOW/BLUE + track start offsets (0/13/26/39)
│           └── BoardGeometry.java 15×15 board coordinates, safe cells, home columns, yard spots
│   └── src/main/resources/config.properties   Classpath fallback copy of config (identical to root file)
│
├── server/                      TCP chat/game server + UDP voice relay
│   └── src/main/java/com/ludorooms/server/
│       ├── ChatServer.java      Entry point (main). Accept loop, one virtual thread per client, inactivity sweeper
│       ├── ClientHandler.java   Per-connection command dispatcher (NICK, CREATE, JOIN, CHAT, KICK, game cmds…)
│       ├── Room.java            Room model: members (join order), host, host migration, broadcast, active game
│       ├── RoomManager.java     ConcurrentHashMap registry of rooms; unique code generation
│       ├── RateLimiter.java     Sliding-window chat limiter (5 msgs / 10 s)
│       ├── VoiceRelay.java      UDP loop: token check, address learning, forward audio to room members
│       └── game/
│           ├── GameRoom.java    One Ludo match: colors, turns, dice, legal moves, 20 s turn timer, win/leave
│           ├── RuleEngine.java  Pure Ludo rules (yard exit on 6, exact finish, captures, safe cells, extra turns)
│           ├── Player.java      Nickname + color + 4 pawns
│           ├── Pawn.java        Pawn id "COLOR-i" + steps (0 yard, 1–51 track, 52–57 home column, 58 finished)
│           └── Dice.java        SecureRandom d6 with test hook / config override
│   └── src/test/java/...        IntegrationTest, RoomManagerTest, RateLimiterTest, VoiceRelayTest, game/*Test
│
└── client/                      Desktop client (Swing GUI by default, CLI with --cli)
    └── src/main/java/com/ludorooms/client/
        ├── ChatClient.java      Entry point (main). Chooses GUI vs CLI; contains the CLI loop
        ├── ServerConnection.java TCP connection, reader thread, 10 s PING, parses server lines → events
        ├── CommandParser.java   CLI slash-command parser (/create, /join, /talk, …)
        ├── VoiceClient.java     UDP send/receive, hello packet, mute list, speaking detection
        ├── AudioCapture.java    Mic → 20 ms PCM frames (push-to-talk gate)
        ├── AudioPlayback.java   Per-speaker jitter buffer, mixing with clipping, speaker output
        ├── ClientPrefs.java     java.util.prefs: last host/port/nickname, sound on/off
        ├── SoundEffects.java    Generated sine-tone game sounds (no audio files), own output line
        └── ui/
            ├── MainFrame.java       JFrame + CardLayout; owns ServerConnection & VoiceClient; room state,
            │                        shared mic/deafen/voice-status/sound state, returnToRoom (rematch)
            ├── UiEventBus.java      Posts network events onto the Swing EDT
            ├── UiEventListener.java Event interface (default no-op methods), incl. local UI events
            ├── UiTheme.java         Dark theme: every color/font, contrast notes, card/field/scroll helpers
            ├── ThemedButtonUI.java  Custom-painted buttons: PRIMARY/SUCCESS/DANGER/DANGER_SOLID/SECONDARY/LINK, toggles
            ├── CardBorder.java      Rounded card border (fills + outline); FieldBorder.java: rounded text fields
            ├── ThemedScrollBarUI.java Thin dark scrollbar
            ├── Icons.java           Painted icons (dot, triangle, star, eye, logo, chip, home pips) — no emoji
            ├── ChatView.java        Styled read-only chat log + 200-char input counter
            ├── ConfirmDialog.java   Dark Yes/No and OK dialogs (replaces JOptionPane)
            ├── PushToTalk.java      Hold-Space key dispatcher (ignored while typing)
            ├── HomePanel.java       Screen 1: host/port/nickname → connect (5 s connect + 10 s reply timeouts)
            ├── LobbyChoicePanel.java Screen 2: Create / Join tiles, Disconnect link
            ├── CreateRoomPanel.java Screen 3: 2/3/4 segmented choice → CREATE
            ├── JoinRoomPanel.java   Screen 4: 6-char code → JOIN
            ├── WaitingRoomPanel.java Screen 5: big room code, members (avatars/tags), kick, mute, voice, chat, Start Game
            ├── GamePanel.java       Screen 6: board + turn + dice + players + voice + chat; spectator mode; shortcuts
            ├── GameBoardPanel.java  Graphics2D board, tokens, cell-by-cell walk animation, turn-yard pulse, click-to-move
            ├── DicePanel.java       Dice face (tumble animation) + Roll button
            ├── TurnIndicatorPanel.java Turn banner + countdown (tinted on your turn)
            ├── PlayerListPanel.java Players, pawns-home pips, turn/speaking markers, right-click mute
            └── GameOverDialog.java  Winner + standings → Back to Room (rematch) / Leave Room
    └── src/test/java/.../CommandParserTest.java
```

`*/target/` (compiled classes and surefire reports, 49 files) and `*/dependency-reduced-pom.xml` are **committed to git** even though `.gitignore` excludes them. See §7.

### 3.2 How the parts connect

```text
 ┌───────────────── Client (per player) ─────────────────┐          ┌──────────── Server (one machine) ────────────┐
 │ Swing UI panels  ◄── UiEventBus (EDT) ◄── ServerConnection ──TCP 5000 (UTF-8 lines "CMD|a|b")──► ChatServer      │
 │      │                                     (reader thread,   │          │   └─ virtual thread per client:      │
 │      │ send(...)                            PING every 10 s) │          │      ClientHandler ─► RoomManager    │
 │      ▼                                                       │          │                       └─► Room       │
 │ MainFrame ── VoiceClient ── AudioCapture (mic)               │          │                            └─► GameRoom│
 │                 │   └──── AudioPlayback (speaker, jitter buf)│          │                                 └─ RuleEngine│
 │                 └──────────────── UDP 5001 (token|seq|PCM) ──┼──────────► VoiceRelay (forwards to room peers) │
 └──────────────────────────────────────────────────────────────┘          └──────────────────────────────────────┘
```

- **Control, chat and game traffic** uses TCP. The protocol is text-based: one line per message, fields separated by `|`, and lines limited to 512 bytes.
- **Voice** uses UDP. The client gets a numeric `voiceToken` over TCP (`VOICE_READY`), then sends an 8-byte "hello" packet so the relay learns its UDP address. After that it sends audio frames. The relay forwards each frame to every other voice-registered member of the same room.
- **There is no database.** The server keeps everything in memory: `ChatServer.nicknameMap`, `RoomManager.activeRooms`, `Room.members`, `Room.activeGame` and `VoiceRelay.registeredClients`.
- The **server is authoritative** for all game logic. Clients only send `ROLL_DICE` and `MOVE_PAWN|<pawnId>` and then render whatever the server broadcasts.

### 3.3 Main data models (in-memory, server side)

| Model | Key fields | Relationships |
|---|---|---|
| `ClientHandler` | `nickname`, `currentRoom`, `voiceToken`, `lastActiveTime`, socket I/O | Registered in `ChatServer.nicknameMap` (nickname → handler). Belongs to at most 1 `Room`. |
| `Room` | `roomCode` (6 chars), `maxMembers` (2–8), `host`, `members` (CopyOnWriteArrayList in join order), `activeGame` | Has 1..8 `ClientHandler`s. Has 0..1 `GameRoom`. Stored in `RoomManager.activeRooms` (code → room). |
| `GameRoom` | `players`, `currentTurnIndex`, `consecutiveSixes`, `lastRoll`, `rollDoneThisTurn`, `currentLegalMoves`, turn timer | Belongs to 1 `Room`. Has 2–4 `Player`s (the first 4 members, in join order). |
| `Player` | `nickname`, `color` | Has exactly 4 `Pawn`s. |
| `Pawn` | `id` (`RED-0`…`BLUE-3`), `color`, `index`, `steps` | `steps`: 0 = yard, 1–51 = shared track, 52–57 = home column, 58 = finished. |
| `VoiceRelay.VoiceClientInfo` | `voiceToken`, `clientHandler`, learned `udpAddress` | Map key is `voiceToken`. Points to a `ClientHandler`. |

Board math lives in `BoardGeometry`. A pawn's absolute track cell is `(color.startOffset + steps − 1) % 52`. The safe cells are `{0, 8, 13, 21, 26, 34, 39, 47}` (the four start squares and the four stars).

### 3.4 "API" — TCP protocol commands

There are no HTTP endpoints. The API is the line protocol defined in `shared/Protocol.java`.

**Client → Server**

| Command | Args | Purpose | Preconditions (server-checked) |
|---|---|---|---|
| `NICK` | `<nickname>` | Register a guest nickname (`^[a-zA-Z0-9_-]{2,16}$`, unique) | none |
| `CREATE` | `[maxMembers]` | Create a room (clamped to 2–8, default 8) and auto-join it | nickname set, not in a room |
| `JOIN` | `<roomCode>` | Join a room by code (case-insensitive) | nickname set, not in a room, room exists and is not full |
| `LEAVE` | — | Leave the current room (host migrates, empty room deleted) | in a room |
| `CHAT` | `<text>` | Room chat. Sanitized and truncated to 200 chars, server adds a timestamp | in a room, rate limit 5 per 10 s |
| `KICK` | `<nickname>` | Remove a member | sender is host, target is in the room and is not self |
| `LIST` | — | Get the member list | in a room |
| `VOICE_REGISTER` | — | Get a voice token and the UDP port | in a room |
| `START_GAME` | — | Start a Ludo match | host, ≥ 2 members, **no game in progress** (a finished game is stopped and replaced) |
| `ROLL_DICE` | — | Roll for the current turn | game active, your turn, not rolled yet |
| `MOVE_PAWN` | `<pawnId>` | Move one of the legal pawns | your turn, already rolled, pawn is in the legal list |
| `PING` | — | Heartbeat (the server replies `PONG`) | none |
| `QUIT` | — | Disconnect | none |

**Server → Client**

| Command | Payload | Meaning |
|---|---|---|
| `OK` | `<message>` | Success (welcome, left room…). The client detects "left room" by matching that text. |
| `ERR` | `<message>` | Error |
| `ROOM_CREATED` | `code|capacity` | Room created |
| `ROOM_JOINED` | `code|host|m1,m2,…|capacity` | You are in a room. The client then auto-sends `VOICE_REGISTER`. |
| `MEMBER_JOINED` / `MEMBER_LEFT` | `nickname` | Membership change |
| `HOST_CHANGED` | `nickname` | Host migrated |
| `KICKED` | `reason` | You were kicked |
| `SYSTEM` | `text` | Informational message |
| `CHAT` | `nick|HH:mm:ss|text` | Chat message |
| `MEMBERS` | `m1,m2,…` | Reply to `LIST` |
| `VOICE_READY` | `token|udpPort` | Voice credentials |
| `VOICE_USERS` | `token:nick,…` | Voice token-to-nickname map for the room (**this exposes every member's token**; see §7) |
| `GAME_STARTED` | `nick:COLOR,…` | Match started with color assignments |
| `TURN_CHANGED` | `nick|millisLeft` | New turn plus the time left. The client turns it into a deadline on its own clock (clock skew safe). |
| `DICE_RESULT` | `nick|value` | Dice roll |
| `VALID_MOVES` | `id,id,…` (may be empty) | Legal pawns for the current roll (broadcast to **everyone**) |
| `PAWN_MOVED` | `pawnId|newSteps` | Pawn moved |
| `PAWN_CAPTURED` | `capturedId|byId` | Capture |
| `PLAYER_FINISHED` | `nick|place` | A player got all 4 pawns home (or is the last one left) and takes this place, 1 = 1st |
| `TEST_DICE` | `value` | The server's dice are fixed (`game.dice.fixed.value`); sent after `GAME_STARTED` / `GAME_STATE`. Clients show a red "TEST DICE" badge in the game header. |
| `GAME_OVER` | `winnerNick` | Match ended: every place is decided; names 1st place |
| `GAME_STATE` | `nick:COLOR,…|pawnId:steps,…|turnNick|millisLeft|lastRoll|nick:place,…` | Sent only to someone who joins **during** a match: full snapshot; they watch as a spectator. `lastRoll` 0 = not rolled yet. The last field lists places decided so far. |
| `PONG` | — | Heartbeat reply |

**UDP voice packet** (`VoiceRelay`, `VoiceClient`):
`[int32 voiceToken][int32 seq][payload]`. The payload is 320 bytes of 16-bit PCM, or 160 bytes of µ-law. `seq == 0` with total length 8 means a "hello" (address registration) packet.

### 3.5 Main user flows

**A. Connect (GUI)**
1. Launch the client JAR. `ChatClient.main` opens `MainFrame` unless `--cli` is passed or the environment is headless.
2. On the Home screen, enter host, port and nickname. The client validates them locally.
3. `MainFrame.connect` opens the TCP connection on a virtual thread, creates a `VoiceClient`, and sends `NICK|name`.
4. On `OK`, the client shows the Lobby screen. On `ERR`, it shows the error inline.

**B. Create room**
1. Lobby → Create, choose a capacity of 2–4 (the GUI limit) → `CREATE|n`.
2. The server replies `ROOM_CREATED` and then `ROOM_JOINED`. The client shows the Waiting Room and auto-sends `VOICE_REGISTER`.
3. `VOICE_READY` triggers `VoiceClient.start`: UDP hello, mic and speaker lines open, receiver thread starts.

**C. Join room**
1. Lobby → Join, enter the 6-char code (auto-uppercased) → `JOIN|CODE`.
2. Existing members get `MEMBER_JOINED` and a `SYSTEM` message. The joiner gets `ROOM_JOINED` and the same voice setup as above.
3. If a match is running, the joiner also gets `GAME_STATE` and goes straight to the board as a **spectator** (SPECTATING badge, no Roll button). Members 5–8 at match start are spectators too.

**D. In the waiting room**
- Chat with `CHAT|text` (200-char counter). **Hold Space** to talk (or click Mic to latch it on); deafen; both local only and shared between the waiting room and game screens (`MainFrame`). Mute a member locally. The host can kick (themed confirm dialog) and press **Start Game** once there are ≥ 2 members; non-hosts see "Waiting for <host> to start the game."

**E. Play Ludo**
1. Host → `START_GAME`. The server assigns RED, GREEN, YELLOW, BLUE to the first 4 members by join order and broadcasts `GAME_STARTED` and then `TURN_CHANGED`.
2. All clients switch to the Game screen.
3. On your turn, click **Roll Dice** → `ROLL_DICE`. The server broadcasts `DICE_RESULT` and then `VALID_MOVES`.
4. If there are no legal moves, the turn passes automatically. Otherwise, click a highlighted pawn → `MOVE_PAWN|RED-0`. The server broadcasts `PAWN_MOVED` and any `PAWN_CAPTURED`.
5. Rolling a 6, capturing, or finishing a pawn gives an extra turn. Three 6s in a row forfeit the turn.
6. Each turn has a 20 s timer (`game.turn.timeout.seconds`). When it runs out, the server auto-rolls and auto-moves the first legal pawn.
7. When one player finishes all 4 pawns, or fewer than 2 players remain, the server sends `GAME_OVER`. The dialog shows standings and offers **Back to Room** (default, also the window X: everyone stays in the room and the host can start a **rematch**) or **Leave Room** (sends `LEAVE`).

**F. Leave / kick / disconnect**
- `LEAVE`: the server unregisters voice, removes the member (and migrates the host if needed), deletes the room if it is empty, and otherwise broadcasts `MEMBER_LEFT` / `HOST_CHANGED` / `VOICE_USERS`.
- Closing the window sends `QUIT`. A server-side sweeper disconnects registered clients that have been silent for more than 30 s.

**G. CLI client (`--cli`)**
- Prompts for host, port and nickname, then accepts `/create`, `/join`, `/leave`, `/members`, `/kick`, `/talk`, `/stop`, `/mic on|off`, `/mute`, `/unmute`, `/deafen`, `/help`, `/quit`. Any other text is sent as chat. **The CLI has no game commands.**

---

## 4. HOW TO RUN IT

### Prerequisites
- **JDK 21 or newer.** Virtual threads require it.
- Maven is optional. The wrapper (`mvnw` / `mvnw.cmd`) downloads Maven 3.9.9. `mvn.cmd` and `mvn.ps1` prefer an installed `mvn`, then fall back to `%USERPROFILE%\.maven\apache-maven-3.9.9`, then to the wrapper.
- A microphone and speakers for voice. Headphones are recommended because there is no echo cancellation.
- Firewall: allow **TCP 5000** and **UDP 5001** inbound on the server machine.

### Configuration
There is no `.env` or `.env.example`. Configuration lives in `config.properties`. **No secrets are needed.**

`ConfigLoader` looks for configuration in this order:
1. `config.properties` in the **current working directory**.
2. Otherwise, the classpath copy in `shared/src/main/resources`.
3. Otherwise, hard-coded defaults.

JVM `-Dkey=value` overrides work for `getString` and `getInt` only. `getBoolean` and `getFloat` ignore them.

Keys the code **actually reads**:

| Key | Default | Used by |
|---|---|---|
| `server.host` | `127.0.0.1` | Client default host field |
| `server.tcp.port` | `5000` | Server bind port, client default |
| `server.udp.port` | `5001` | Voice relay bind port |
| `audio.sample.rate` / `audio.sample.size.bits` / `audio.channels` / `audio.signed` / `audio.big.endian` | 8000 / 16 / 1 / true / false | Audio format |
| `audio.frame.bytes` | `320` | 20 ms frame size |
| `audio.mulaw.enabled` | `false` | Sender-side µ-law compression |
| `game.turn.timeout.seconds` | `15` | Turn timer (`GameRoom.DEFAULT_TURN_TIMEOUT_SECONDS`) |
| `game.dice.fixed.value` | `0` (off) | **Debug:** forces every dice roll. A `-D` system property overrides the file. When set, the server prints a WARNING at startup and every client shows a "TEST DICE" badge. |

Keys that appear in `config.properties` but are **ignored** because the values are hard-coded in `Protocol`, `ClientHandler` or `RateLimiter`: `room.default.capacity`, `room.min.capacity`, `room.max.capacity`, `room.code.length`, `chat.max.length`, `chat.rate.limit.messages`, `chat.rate.limit.seconds`, `protocol.max.line.bytes`, `audio.frame.ms`.

### Build and test
```bash
# Windows
.\mvnw.cmd clean package          # build + test, produces shaded JARs
.\mvnw.cmd test                   # tests only
.\mvnw.cmd package -DskipTests

# macOS / Linux
chmod +x mvnw && ./mvnw clean package
```
Build outputs:
- `server/target/server-1.0.0-SNAPSHOT.jar` (main class `com.ludorooms.server.ChatServer`)
- `client/target/client-1.0.0-SNAPSHOT.jar` (main class `com.ludorooms.client.ChatClient`)

### Run
```bash
java -jar server/target/server-1.0.0-SNAPSHOT.jar          # prints LAN IPs to share
java -jar client/target/client-1.0.0-SNAPSHOT.jar          # Swing GUI
java -jar client/target/client-1.0.0-SNAPSHOT.jar --cli    # terminal client (chat + voice only)
```
For a quick local test, start one server and two clients, both pointed at `127.0.0.1:5000`.

The tests use fixed ports **5556 (TCP)**, **5557 (UDP)** and **5001 (UDP, IntegrationTest's relay)**. If a real server is already running locally, `IntegrationTest`'s voice relay cannot bind 5001. That only logs an error and does not fail the test.

---

## 5. WHAT IS DONE

Based on the code and the git history: 9 commits between 2026-08-13 and 2026-10-22. The last two commits added the Swing GUI and then the Ludo game.

### Shared module
- Line protocol constants, text sanitization (strips `|`, `\r`, `\n` and truncates to 200 chars), and a 512-byte line check.
- Nickname validation and secure, unambiguous room-code generation (no 0/O/1/I).
- G.711 µ-law codec.
- Layered config loader.
- Ludo board geometry: 52 track cells, 4 home columns, yard and finish spots, safe cells.

### Server
- TCP accept loop with **one virtual thread per client**, plus a shutdown hook.
- Prints LAN IPv4 addresses on startup.
- Unique nicknames.
- Room create/join/leave with capacity limits, host migration to the longest-present member, and automatic deletion of empty rooms.
- Host-only kick.
- Chat with a server timestamp, sanitization and a sliding-window rate limit (5 per 10 s).
- Heartbeat: clients send `PING`, and registered clients silent for more than 30 s are disconnected.
- UDP voice relay: token lookup, address learning from a hello packet, address-mismatch rejection, and forwarding only to voice-registered room peers.
- **Ludo engine:**
  - Seats by player count (`PlayerColor.seatsFor`): 2 players RED + YELLOW (diagonal), 3 players RED, GREEN, YELLOW, 4 players all. Turns go clockwise RED → GREEN → YELLOW → BLUE, skipping unused colors.
  - Exit the yard only on a 6, onto the color's own start square. The exact roll is needed to finish.
  - Captures on non-safe track cells send every opponent pawn there back to its yard (two opponent tokens on one square are both captured).
  - **No sharing with your own token except on safe squares:** a pawn may not land on a square already holding a pawn of its own color, on the track or in the home column, unless that square is a start or star square. The final home (step 58) holds all 4. Blocked pawns are left out of `VALID_MOVES` and a `MOVE_PAWN` for them is rejected. Opponents never block: on a normal square they are captured, on a safe square anyone can share.
  - Extra turn on a 6, a capture, or a finish. Three 6s in a row forfeit the turn.
  - If there are no legal moves, the turn passes automatically.
  - 15 s turn timeout with auto-roll and auto-move.
  - **Rankings:** a player with all 4 pawns home gets the next place (`PLAYER_FINISHED`), gets no extra turn, and is skipped from then on. When one player is still playing, they get the last place and `GAME_OVER` is sent (with 2 players, at the first finish). If leavers bring the active count to one, the same happens.
- `Dice` test hook (`setFixedRoll`) and config override.

### Client: networking and voice
- `ServerConnection`: a reader thread, a 10 s ping, and parsing of every server command into `UiEventBus` events and terminal output.
- `VoiceClient`: UDP hello, push-to-talk transmit, receive loop, local mute by nickname, deafen, and "is speaking / stopped" detection (1 s of silence).
- `AudioCapture`: 20 ms frames from the mic.
- `AudioPlayback`: per-speaker jitter buffer (3 frames ≈ 60 ms), drops out-of-order packets, caps the queue at 10 frames, mixes speakers with clipping protection, cleans up idle streams.
- Automatic µ-law decode when the payload is 160 bytes.

### Client: Swing GUI (default) — after `feature/frontend`
- Home → Lobby → Create/Join → Waiting Room → Game screens, using CardLayout. Cross-platform look and feel with a **dark theme**; all colors/fonts in `UiTheme`, text contrast checked against WCAG AA. No emoji anywhere (Java on Windows draws them as boxes); icons are painted (`Icons`).
- Home: remembers last host/port/nickname (`ClientPrefs`), 5 s connect timeout, 10 s nickname-reply timeout, errors inline.
- Waiting room: big copyable room code, member rows with colored avatars (join order = game color), YOU/HOST/MUTED tags, speaking ring, kick (themed confirm), local mute, voice card with real status (connecting / connected / no mic / no speaker / failed), styled chat, Start Game (double-click safe) or a waiting note for non-hosts, warning when > 4 members.
- Game screen:
  - Board with softer colors, rounded token pawns with shadow and number, pawns walk cell by cell, captured pawns slide home after the capturer lands, pulsing glow on the current player's yard (repaints only that yard).
  - Only the current player can click movable pawns (gold ring); others see a faint hint.
  - Dice with tumble animation; "no moves, turn passes" note; roll/move errors shown and recoverable.
  - Turn banner (tinted with your color on your turn) with a clock-skew-safe countdown; taskbar flash + title change when it's your turn and the window is in the background.
  - Player list with pawns-home pips, turn/speaking markers, "(left)" players greyed out (their pawns removed), right-click mute.
  - SYSTEM messages (timeouts, extra turns, three 6s, captures) in game chat; chat kept across rematches.
  - Spectator mode (badge, no Roll button) for late joiners and members 5–8.
  - Sounds (dice, your turn, capture, pawn home, win, member joined) with a saved Sound toggle.
  - Keyboard: hold Space = talk, R / Ctrl+R = roll, 1–4 = move that pawn, Esc = leave the chat box, Enter = send.
  - Sidebar fits the window height (player list shrinks to 2 rows and scrolls before the chat disappears).
- Game-over dialog with standings and forfeit message → Back to Room (rematch) / Leave Room.
- Themed dialogs for kick, leave match, close-during-match, connection lost (with the real reason) and kicked.

### Client: CLI
- Full chat, room and voice command set (see 3.5 G), with help text.

### Tests (all passing, 62 total)
| Module | Test class | Covers |
|---|---|---|
| shared | `MuLawCodecTest` (2) | Round-trip accuracy, buffer sizes |
| shared | `ProtocolTest` (3) | Sanitization, truncation, line length |
| shared | `RoomCodeUtilTest` (3) | Code format and uniqueness, nickname rules |
| server | `RoomManagerTest` (4) | Create, capacity, host transfer, empty-room removal |
| server | `RateLimiterTest` (1) | 6th message blocked |
| server | `IntegrationTest` (4) | Real TCP: NICK → CREATE (+ capacity in ROOM_JOINED); chat and kick; START_GAME rejected while running; GAME_STATE on mid-game join |
| server | `VoiceRelayTest` (1) | Real UDP: hello, then forward to a peer |
| server | `RuleEngineTest` (6) | Yard exit, exact finish, safe cell, capture, no moves, win |
| server | `GameRoomTest` (7) | Start, auto-pass on no move, three-sixes forfeit, TURN_CHANGED millis, GAME_STATE snapshot, three-6s on timeout announced, 15 s default |
| server | `GameSeatingTest` (4) | Seats for 2/3/4 players, clockwise turns, 5th member watches |
| server | `GameRankingTest` (6) | Places, finished players skipped, last player ranked, leavers, places in GAME_STATE |
| server | `RuleAuditTest` (13) | One test per rule below that had no test |
| server | `TestDiceTest` (4) | Shipped config has random dice; TEST_DICE sent only when the dice are fixed |
| shared | `PlayerColorTest` (1) | `seatsFor` |

### Rule audit
| Rule | Where | Test |
|---|---|---|
| Need a 6 to leave the yard | `RuleEngine.isMoveLegal` | `RuleEngineTest.testLeavingYardNeedsSix` |
| Leaving lands on own start square | `RuleEngine.applyMove` + `PlayerColor.startOffset` | `RuleAuditTest.testLeavingYardLandsOnOwnStart` |
| Extra turn on 6 / capture / reaching home | `RuleEngine.applyMove` → `GameRoom.doMove` | `RuleEngineTest.testLeavingYardNeedsSix`, `testCaptureSendsPawnToYardAndGrantsExtraTurn`, `testExactRollRequiredToFinish` |
| Three 6s forfeit | `GameRoom.handleRoll`, `handleTurnTimeout` | `GameRoomTest.testThreeSixesForfeitsTurn`, `testTimeoutThirdSixAnnouncesForfeit` |
| Clockwise along own path into own home column | `BoardGeometry` | `RuleAuditTest.testPathIsClockwiseIntoOwnHomeColumn` |
| Exact roll to finish | `RuleEngine.isMoveLegal` | `RuleEngineTest.testExactRollRequiredToFinish` |
| Finished tokens can't be selected | `RuleEngine.isMoveLegal` | `RuleAuditTest.testFinishedTokenCannotMove` |
| Capture only on non-safe squares; captured token to its yard | `RuleEngine.applyMove` | `RuleEngineTest.testCaptureSendsPawnToYardAndGrantsExtraTurn`, `testSafeCellBlocksCapture` |
| Start and star squares are safe | `BoardGeometry.SAFE_CELLS` | `RuleAuditTest.testStartsAndStarsAreSafe` |
| Two opponent tokens on a normal square: both captured | `RuleEngine.applyMove` | `RuleAuditTest.testTwoOpponentTokensBothCaptured` |
| Own token blocks a normal square | `RuleEngine.isBlockedByOwnToken` | `RuleAuditTest.testOwnTokenBlocksNormalSquare` |
| Own tokens may share a star | same | `RuleAuditTest.testOwnTokensShareStar` |
| Own tokens may share a start square | same | `RuleAuditTest.testOwnTokensShareStart` |
| Own token blocks a home column square | same | `RuleAuditTest.testOwnTokenBlocksHomeColumn` |
| Final home holds all 4 | same | `RuleAuditTest.testFinalHomeHoldsFour` |
| Opponents still captured on normal squares, share safe squares | `RuleEngine.applyMove` | `RuleAuditTest.testOpponentsStillCapturedAndShareSafe` |
| Only the current player can roll and move | `GameRoom.handleRoll`, `handleMove` | `RuleAuditTest.testServerRejectsOutOfTurnActions` |
| Blocked move rejected by the server; no legal move → auto-pass | `GameRoom.handleMove`, `handleRoll` | `RuleAuditTest.testBlockedMoveRejectedAndAutoPass`, `GameRoomTest.testNoLegalMovesAutoPassesTurn` |
| client | `CommandParserTest` (3) | Chat, room and voice command parsing |

---

## 6. WHAT IS NOT DONE / IN PROGRESS

### TODO / FIXME comments
- **None found.** A search for `TODO|FIXME|XXX|HACK` across all `.java` files returned nothing.

### Half-built or missing features
- ~~No rematch~~ — **done** on `feature/frontend` (Back to Room).
- **The CLI cannot play Ludo.** `CommandParser` has no `/start`, `/roll` or `/move` (`client/.../CommandParser.java:71-140`). CLI users see game events printed but cannot act on them.
- ~~Joining mid-game not handled~~ — **done** (`GAME_STATE` + spectator mode).
- **No state resync or reconnect.** If a client drops, it cannot rejoin its game. The server has no "game snapshot" message.
- Rooms with more than 4 members: members 5–8 now get the spectator UI, and the host is warned in the waiting room.
- **Unused config keys** (listed in §4). The `config.properties` file suggests chat, room and rate-limit settings are tunable, but they are not.
- **Unused code:**
  - `AudioPlayback.muteToken/unmuteToken/mutedTokens`: muting is actually done by nickname in `VoiceClient`.
  - `GameRoom.playerClients` is written but never read.
  - `UiEventListener.onConnected` is never posted.
  - `RuleEngine.MoveResult.getMovedPawn/getOldSteps` are never used.
- ~~`GamePanel` ignores `SYSTEM` messages~~ — **done**.
- **Leftover scaffolding:**
  - The root `src/` directory is empty.
  - `ChatClient`'s Javadoc still says "Main Terminal Client class".
  - The parent POM `<description>` says "Terminal-based…".

### Placeholder or dummy code
- `Dice` reads `game.dice.fixed.value` on every roll. This is a debug hook that lives in production code; when it is on, the server warns at startup and clients show a TEST DICE badge.
- ~~Hard-coded "Voice Ready" label~~ — **done** (`VoiceClient.Status`).

### Missing tests
- No tests for:
  - `ClientHandler` command flows beyond create/chat/kick: leave, host migration over the wire, `START_GAME` permissions, join-full or invalid code.
  - `GameRoom` turn timeout, `handlePlayerLeft`, capture over the wire, or game over.
  - `ServerConnection` message parsing.
  - `VoiceClient`, `AudioPlayback` mixing and jitter, or any Swing UI.
- `IntegrationTest` uses `Thread.sleep(200)` and fixed ports, so it can be flaky on slow or busy machines.

---

## 7. PROBLEMS AND RISKS

### Security
| # | Issue | Where | Impact |
|---|---|---|---|
| S1 | **Voice tokens are broadcast to every room member, and a "hello" packet re-learns the sender address with no other proof.** Any member can send `[victimToken][0]` from their own socket. The relay then forwards the victim's incoming audio to the attacker, and the attacker can speak as the victim. | `Room.getVoiceUsersMapString` (`Room.java:151-156`), `VoiceRelay.java:118-121` | Voice hijacking and impersonation inside a room |
| S2 | **No encryption or authentication.** TCP and UDP are plaintext, there are no passwords, and anyone who can reach port 5000 can connect. The room code is the only access control (32^6 ≈ 1 billion codes, with no limit on join attempts). | whole design | Fine on a LAN or Tailscale. Unsafe if exposed directly to the internet. |
| S3 | **Unbounded line read.** `BufferedReader.readLine()` reads the whole line into memory *before* the 512-byte check runs. | `ClientHandler.java:76-81` | Memory denial of service from a single client |
| S4 | **Unregistered sockets are never timed out.** The inactivity sweeper only checks clients in `nicknameMap`, so a client that never sends `NICK` holds a socket forever. There is also no connection limit. | `ChatServer.java:171-181` | Resource exhaustion |
| S5 | Voice tokens are random but not checked for collisions (`10000000 + nextInt(89999999)`). Collisions are unlikely but possible. | `ClientHandler.java:289` | Mixed-up voice routing (rare) |
| S6 | `game.dice.fixed.value` lets whoever runs the server fix every roll. This is only a risk if someone else hosts. | `Dice.java:34` | Cheating by the server host |

There are **no hardcoded secrets**: the repo has no keys, passwords or tokens.

### Bugs (confirmed by reading the code)
| # | Bug | Where |
|---|---|---|
| B1 | **Fixed on `feature/frontend`:** `START_GAME` is rejected while a game runs, and a finished game is stopped before being replaced. *Original:* **`START_GAME` is accepted while a game is already running.** A new `GameRoom` replaces the old one, but the old game's timer thread and its pending turn timeout are never stopped. The stale timer can still fire and broadcast old `DICE_RESULT` / `PAWN_MOVED` messages into the room. | `ClientHandler.java:405-421` |
| B2 | **Mostly fixed:** the previous game is now stopped when a new one starts (rematch) and when the room empties; a finished game's thread still lives until then. *Original:* **Every finished game leaks a thread.** Each `GameRoom` creates its own `ScheduledExecutorService`, and `stop()` is only called when the room becomes empty, not on `GAME_OVER`. | `GameRoom.java:30-34, 233-238, 351-357` |
| B3 | **Client side fixed** (only the current player can click; others see a faint hint). The server still broadcasts. *Original:* **`VALID_MOVES` is broadcast to all players**, so every client highlights the current player's pawns and lets others click them. The server rejects those clicks with "Not your turn", but the UI is misleading. | `GameRoom.java:159,170,175` → `GamePanel.java:336-338` |
| B4 | **Fixed.** *Original:* **Spurious "Connection Lost" dialog on intentional disconnect.** The Lobby "Disconnect" button calls `connection.close()` on the EDT, which dispatches `onDisconnected` synchronously while `currentCard` is still LOBBY. | `MainFrame.java:169-182, 229-234` |
| B5 | **Fixed** (one state in `MainFrame`, `VoiceClient.setDeafened`). *Original:* **Mic and deafen toggles are separate per screen.** The waiting room and the game panel each keep their own toggle state, and deafen uses `toggleDeafen()` instead of setting an explicit value. Switching screens can show "OFF" while the mic is actually on, or flip deafen the wrong way. | `WaitingRoomPanel.java:346-376`, `GamePanel.java:258-290` |
| B6 | **CLI chat drops text after a `|`.** The CLI sends raw text, and the server only reads `parts[1]`. The GUI is not affected because it sanitizes first. | `CommandParser.java:61-62`, `ClientHandler.java:323` |
| B7 | **Log spam while deafened.** `AudioPlayback.enqueueFrame` prints a line for *every* dropped packet (≈ 50 per second per speaker). | `AudioPlayback.java:96-99` |
| B8 | **Fixed** (X = Back to Room). *Original:* Closing `GameOverDialog` with the window "X" skips the callback. The user stays on a dead game screen without having sent `LEAVE`. | `GameOverDialog.java:15` |
| B9 | Changing nickname (`NICK`) while in a room or game is allowed. The game identifies players by nickname string, so turn checks would break. The GUI never does this, but the protocol permits it. | `ClientHandler.java:129-156` |
| B10 | **Fixed** (`TURN_CHANGED` carries millis left). *Original:* The turn countdown uses the **server's** epoch time compared with the **client's** clock, so clock skew between machines shows the wrong remaining time. | `GameRoom.java:117-119`, `TurnIndicatorPanel.java:100` |

### Concurrency risks
- **Deadlock (lock-ordering) — confirmed in testing on `feature/frontend`, not fixed there.**
  - Seen twice in thread dumps: (1) two players of a running game disconnecting at the same moment; (2) the host's `START_GAME` broadcasting while another client's `JOIN` is still broadcasting `MEMBER_JOINED`/`SYSTEM` (host clicks Start just as someone joins). Either way the server hangs.
  - The integration tests currently avoid it on purpose: they wait for the joiner's `ROOM_JOINED` before `START_GAME`, and make players leave one at a time before closing sockets.
  - `ClientHandler` methods are `synchronized` on the handler, and `sendMessage` is also `synchronized` on the *receiving* handler.
  - `handleLeave`/`disconnect` hold handler A's lock, then `Room` (synchronized), then `GameRoom` (synchronized), and then broadcast, which needs handler B's lock.
  - If B is doing the same thing toward A at the same moment (two players leaving at once, or a kick racing a leave), the two threads can deadlock.
  - Files: `ClientHandler.java:238,339,462,471`, `Room.java:88-113`.
- **Thread pinning on Java 21.** On Java 21, `synchronized` blocks pin virtual threads to carrier threads. JDK 24+ fixed this. It hurts scalability, not correctness.
- `handleKick` changes the *target's* `voiceToken` and `currentRoom` fields from the host's thread without holding the target's lock.

### Performance and quality concerns
- **~40 `System.out.println("[VOICE-DEBUG…]")` calls** in the server and client hot paths: `VoiceRelay` 13, `AudioPlayback` 10, `AudioCapture` 7, `VoiceClient` 7, `ServerConnection` 2, `ClientHandler` 1. They should go through SLF4J at debug level.
- In `VoiceRelay`, each forwarded packet does an O(members × registeredClients) search (`VoiceRelay.java:141-169`). This is fine at the current scale.
- The microphone line opens as soon as voice starts, even when push-to-talk is off. The OS mic indicator stays on, and the frames are read and thrown away (`AudioCapture.java:49-53`).
- Playback timing uses `Thread.sleep` with `currentTimeMillis`. On Windows, sleep granularity is about 15 ms, which may cause small gaps or drift.
- **Repo hygiene:**
  - `*/target/**` (49 files) and `dependency-reduced-pom.xml` are committed despite `.gitignore`, so every build dirties `git status`.
  - `.vscode/settings.json` is also tracked despite being ignored.
  - `config.properties` is duplicated in the root and in `shared/src/main/resources`.
- **Style inconsistencies:**
  - Fully qualified class names used inline (e.g. `com.ludorooms.server.game.GameRoom` in `ClientHandler`/`Room`, `java.util.concurrent.atomic.AtomicLong` in the audio classes).
  - Player colors are hard-coded as RGB in 3 UI classes instead of using `PlayerColor.getHexColor()`.
- **Docs drift:**
  - The README calls the project "terminal-based" with "no GUI dependencies", says capacity is "2 to 8" (the GUI allows 2–4), and does not mention Ludo gameplay.
  - The README has two sections both numbered "2.", and a `file:///c:/Users/...` link to LICENSE that only works on the author's machine.

---

## 8. NEXT STEPS (prioritized)

### Next task (after the frontend work)
0. **Fix the lock-ordering deadlock on a separate `fix/deadlock` branch** (see §7 Concurrency). Stop calling `sendMessage` on other clients while holding locks (per-client outbound queue with its own writer, or collect messages and broadcast after releasing locks). **When it's fixed, put the integration tests back to the racy timing:** the "START_GAME is rejected while a game is running" test should close both sockets at the same time again, and both game tests should send `START_GAME` without waiting for the joiner's `ROOM_JOINED`. *Reason: the server can hang in normal play.*

### High
1. **Fix voice hijacking (S1).** Stop sending secret tokens in `VOICE_USERS`: send a separate public speaker id, or send nicknames only and add the sender's nickname or id when forwarding. Only accept an address change on hello when it comes from the same IP as the client's TCP connection, or require a per-client secret. *Reason: this is a real security hole between room members.*
2. **Guard `START_GAME` and clean up game timers (B1, B2).** Reject starting while a game is active. Call `game.stop()` on game over and before replacing a game. Consider one shared scheduler for all games. *Reason: stale timers can corrupt the next match, and each game leaks a thread.*
3. ~~Remove the lock-ordering deadlock risk~~ — moved up to **Next task** (step 0).
4. **Harden input handling (S3, S4).** Read lines with a bounded reader that fails beyond 512 bytes. Time out sockets that have not sent `NICK` within N seconds. Cap the total number of connections. *Reason: one client can currently crash or exhaust the server.*
5. **Send `VALID_MOVES` only to the current player** (B3). The client already ignores it unless it's your turn; the server change is optional now (spectators use it as a hint).

### Medium
6. ~~Add a rematch flow~~ — done. *Original:* **Add a rematch flow.** After `GAME_OVER`, return everyone to the waiting room instead of forcing `LEAVE`. *Reason: right now the room breaks up after every match.*
7. ~~Handle join during an active game~~ — done (`GAME_STATE`). *Original:* **Handle join during an active game.** Either reject it with an error or add a `GAME_STATE` snapshot message so the joiner can spectate. *Reason: today the joiner gets a silently broken experience.*
8. ~~Move mic and deafen state into one place~~ — done. *Original:* **Move mic and deafen state into one place** (`MainFrame`/`VoiceClient`) and sync both panels from it (B5). Use an explicit `setDeafened(boolean)` instead of `toggleDeafen()`. *Reason: the toggles currently show the wrong state.*
9. ~~Fix the spurious disconnect dialog (B4), the GameOverDialog close path (B8), add onSystemMessage to GamePanel~~ — done. *Reason: these are visible UI annoyances.*
10. **Replace `[VOICE-DEBUG]` printlns with `logger.debug`**, and remove the per-packet print when deafened (B7). *Reason: console noise and wasted CPU in the hot path.*
11. **Stop tracking `target/`, `dependency-reduced-pom.xml` and `.vscode/`** (`git rm -r --cached …`). *Reason: every build creates noisy diffs.*
12. **Update the README** to cover the Swing GUI, Ludo rules and flow, GUI capacity 2–4, and the CLI's limits. Fix the section numbering and the LICENSE link. *Reason: new users currently get wrong information.*
13. **Either wire the unused config keys** (rate limit, capacity, chat length) into `Protocol`, `RateLimiter` and `ClientHandler`, **or delete them.** Make `getBoolean`/`getFloat` honor `-D` overrides like the other getters. *Reason: the config file currently suggests settings that do nothing.*

### Low
14. **Add tests** for leave and host migration over TCP, `START_GAME` permissions, `GameRoom` timeout and player-left, `ServerConnection` parsing, and the CLI chat-with-pipe case. *Reason: these code paths currently have no tests.*
15. **Add CLI game commands** (`/start`, `/roll`, `/move <id>`) or clearly document that the CLI is chat-only. Sanitize CLI chat on the client side (B6). *Reason: CLI users see game events but cannot play.*
16. ~~Send the remaining turn time in milliseconds (B10)~~ — done. *Reason: clock skew currently breaks the countdown.*
17. **Open the mic only while transmitting.** Use nanoTime-based pacing for playback. *Reason: privacy, because the OS mic indicator stays on, and smoother audio.*
18. **Tidy up:**
    - Delete the empty `src/` and the duplicate config file.
    - Use `PlayerColor.getHexColor()` in the UI instead of hard-coded RGB.
    - Replace inline fully qualified names with imports.
    - Remove the unused fields and methods.
    - Use a `ReentrantLock` instead of `synchronized` if staying on Java 21.

    *Reason: these are maintainability improvements.*
19. If internet play without a VPN is ever a goal, add **TLS for TCP**, an optional room password, and rate-limiting on `JOIN`. *Reason: S2.*

---

## 9. NOTES FOR A NEW AI SESSION

### Conventions
- **Packages:** `com.ludorooms.shared` (+ `.game`), `com.ludorooms.server` (+ `.game`), `com.ludorooms.client` (+ `.ui`). Anything both sides need, such as protocol constants and board geometry, goes in `shared`.
- **Protocol:**
  - Every wire command is a `public static final String CMD_*` in `Protocol.java`.
  - Messages are built by string concatenation with `Protocol.SEPARATOR`.
  - Lines are parsed with `split(Protocol.SEPARATOR_REGEX, -1)` and defensive `parts.length` checks.
  - To add a command, update **all four places**:
    1. `Protocol` constant.
    2. `ClientHandler.processCommandLine` switch (server) and/or the `GameRoom` broadcast.
    3. `ServerConnection.processIncomingMessage` (client).
    4. A new default method in `UiEventListener` plus the panels that need it.
- **Naming and style:**
  - Classes are PascalCase, methods camelCase, constants UPPER_SNAKE.
  - Server command handlers are named `handleXxx`.
  - Each class has a Javadoc header.
  - Loggers are declared as `private static final Logger logger = LoggerFactory.getLogger(X.class)`.
  - Utility classes are `final` with a private constructor.
- **Threading:**
  - Server: one virtual thread per client, and handlers use `synchronized`.
  - Client: network and audio run on daemon platform threads. **All Swing updates must go through `UiEventBus.post(...)`**, which hops onto the EDT. Never touch Swing components from the reader or audio threads.
- **UI:**
  - Each screen is a `JPanel` registered in `MainFrame` with a `CARD_*` constant and shown with `showCard` (or `returnToRoom()` to go back to the waiting room without resetting it).
  - Panels that react to server events implement `UiEventListener` and **must be added to the event bus in `MainFrame.connect()`**. Local UI events also go through the bus: `onVoiceStateChanged`, `onVoiceStatusChanged`, `onSoundChanged` (posted by `MainFrame`).
  - **All colors and fonts come from `UiTheme`** (dark theme). Use `UiTheme.card(panel)` for rounded cards (panel becomes non-opaque; the border paints the fill), `UiTheme.styleField`, `UiTheme.styleScroll`, `UiTheme.label`, `UiTheme.wrap` (escaped HTML wrapping), and `UiTheme.mix/lighten/darken/withAlpha`.
  - Buttons: create with `ThemedButtonUI.primary/success/danger/dangerSolid/secondary/link(...)` or `ThemedButtonUI.toggle(text, selectedVariant)`. `MainFrame` styles any leftover plain button as SECONDARY.
  - Dialogs: `ConfirmDialog.ask(...)` / `ConfirmDialog.inform(...)`, never `JOptionPane`. Destructive confirms default to Cancel.
  - Chat: `ChatView` (appendChat/appendSystem/appendError) and `ChatView.withCounter(field)`.
  - **No emoji in UI text** (they render as boxes on Windows Java). Use plain text or `Icons`.
  - Text on player colors uses `UiTheme.TEXT_ON_PLAYER` (dark): white fails contrast on yellow (1.8:1). Filled buttons use the `*_FILL` colors behind white text.
  - The look and feel is the **cross-platform** one on purpose: the Windows L&F ignores button and list colors.
  - The board's turn pulse repaints only the current yard (`GameBoardPanel.repaintTurnYard`); keep animations region-limited.
- **Tests:**
  - JUnit 5, with `@DisplayName` on most tests.
  - Server tests subclass `ClientHandler` anonymously (`new ClientHandler(new Socket(), null, null, null) { … }`) to capture `sendMessage` output without real sockets.
  - Use `Dice.setFixedRoll` for deterministic game tests.

### Important decisions and things to be careful about
- **The server is the source of truth for the game.** Never add client-side rule decisions. The client only renders `PAWN_MOVED` / `PAWN_CAPTURED` and sends intents.
- **Pawn ids (`RED-0`) and color order (RED, GREEN, YELLOW, BLUE) are part of the protocol.** The client derives pawn IDs from colors and draws positions with the shared `BoardGeometry`. Change both sides together.
- **The step model (0 / 1–51 / 52–57 / 58) and the `startOffset`s are shared** by `RuleEngine`, `Pawn` and the board renderer. If you change one, check all three and rerun `RuleEngineTest`.
- **Players are identified by nickname string** across `Room`, `GameRoom` and the UI, and comparisons are mostly case-insensitive (`equalsIgnoreCase`). Keep that consistent.
- **Host = `members.get(0)` after migration**, which is join order. Game colors are also assigned in join order.
- **The client detects "left room" by matching the `OK` message text** (`"left room"`) in `ServerConnection.java:146`. If you reword the server's `OK|Left room …` message, update the client too.
- **The GUI room capacity is 2–4** (`CreateRoomPanel`) and the server's is 2–8 (`Protocol.MAX_ROOM_CAPACITY`). Ludo supports only 4 colors.
- **Config lookup depends on the working directory.** Run the JARs from the folder that contains `config.properties`, or rely on the bundled defaults.
- **Voice is push-to-talk and starts automatically on `ROOM_JOINED`** (the client sends `VOICE_REGISTER` itself). The audio format must match on all clients (8 kHz / 16-bit / mono / LE). µ-law is detected on receive by payload length (160 bytes).
- **Don't commit build output.** `target/` is ignored, but existing tracked files keep reappearing in `git status` until they are removed from the index.
- The **README is not reliable** for game features. Trust the code and this file.
- Commit style so far: Conventional-Commit-like messages (`feat: …`). All work is on `main`.
