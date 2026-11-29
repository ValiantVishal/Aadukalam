# PROJECT_CONTEXT.md — Ludo Rooms (repo folder: `Aadukalam`)

> Written on 2026-11-22 after reading every source file, config file, POM, test, the README and the git history.
> The test suite was run (`mvn -B test`): **28 tests, 0 failures, BUILD SUCCESS**.
> Line numbers below refer to the code as of commit `9c7f79f`.
>
> **Updated 2026-11-28 after the `feature/frontend` branch** (Broken → Missing → Polish batches, one commit per item).
> The GUI was overhauled (dark theme, rematch, spectators, push-to-talk, sounds, many fixes) and the protocol changed in three places
> (`TURN_CHANGED`, `ROOM_JOINED`, new `GAME_STATE`). Sections 3–9 below reflect the branch; old line numbers may be off.
> Tests: **33, all passing** (8 shared, 22 server, 3 client).
>
> **Updated 2026-11-28 after `feature/game-ui` and `cleanup/game-ui`.** New game screen (player cards by the yards,
> clickable die, icon header, chat-only sidebar), diagonal seats for 2 players, rankings (`PLAYER_FINISHED`),
> 15 s turns, the own-token sharing rule, the `TEST_DICE` badge, and a cleanup pass (dead code removed, large
> panels split). Line numbers were removed where they had gone stale.
> Tests: **118, all passing** (8 shared, 91 server, 19 client).
>
> **Updated 2026-11-29 after `fix/server`** (server and shared only; no rule, UI or client change).
> Fixed: the lock-ordering deadlock (per-client outbound queue), join/start ordering, voice hijacking (S1),
> unbounded line reads (S3), unlimited/never-timed-out sockets (S4), voice token collisions (S5), NICK in a room (B9),
> case-insensitive nickname clashes, room-code guessing, kick without the target's lock, null races, silent
> failures (sweeper, turn timer, voice relay, disconnect), threads that were never stopped, virtual-thread pinning.
> Cleanup: socket IO split into `ClientConnection`, dead code removed, named constants, consistent logging,
> every socket test on free ports with no sleeps. Tests: **102, all passing** (8 shared, 91 server, 3 client).
>
> **Updated 2026-11-29 after `feature/lan-party`.** No cloud hosting: one app where a player clicks **Host a Game**
> (the server runs inside the app, `LanHost`) or **Join a Game** (LAN discovery on UDP 5002, or a typed IP).
> New: `ROOMS` command, app version check on `NICK`, host info in the waiting room, a dedicated-server window,
> jpackage builds with a jlink runtime (installer, portable zip, server zip), GitHub Actions CI and releases.
> The Lobby / Create Room / Join Room screens were removed. Tests: **160, all passing** (20 shared, 110 server, 30 client).

---

## 1. PROJECT OVERVIEW

### Name
**Aadukalam** (the app, window and installer name; Tamil for "playground" or "arena"), also called **Ludo Rooms** in the code. The Maven artifact is `com.ludorooms:ludo-rooms-parent`.

### Summary
Aadukalam is a desktop app, written in plain Java 21, for a **LAN party: Ludo with friends on the same Wi-Fi while talking over live voice chat**. Everyone installs the same download (no Java needed). One player clicks **Host a Game**: the server starts inside their app and they play too. The others click **Join a Game** and pick the host's game from a list found on the network (or type the host's IP). Inside the room, players can text chat, talk over push-to-talk voice (UDP), and the host can start a Ludo match for 2–4 players. The server enforces all game rules. The client draws the board with Java Swing. A standalone server (with a small window, or `--nogui`) and a terminal (CLI) client also exist; the CLI only covers chat and voice, not the game.

### Goal / audience
- **Problem it solves:** playing Ludo together with built-in voice, on a LAN or over a VPN such as Tailscale, with no accounts, no database and no third-party services.
- **Who it's for:** small groups of friends, and the author as a learning project. The README says it is a "hands-on learning project for Java socket programming, virtual threads, and UDP voice streaming".

### Current status
**Working LAN party app. Not hosted anywhere on purpose.**
- Host/Join from one app, LAN discovery, the server, the Swing GUI, chat, voice relay and the full Ludo match flow are implemented. The project builds and all tests pass.
- `packaging/build-windows.ps1` builds a Windows installer and a portable zip (plus a server zip), each with its own small jlink runtime. GitHub Actions tests every push and builds releases (Windows, Linux .deb, macOS .dmg) for `v*` tags.
- The README starts with a LAN Party Quick Start (download, Host, Join, firewall, SmartScreen, VPN, hotspot, privacy).

---

## 2. TECH STACK

| Area | Technology | Version (from POMs) | Why / where it's used |
|---|---|---|---|
| Language | Java | **21** (`maven.compiler.release=21`) | Uses virtual threads (`Thread.ofVirtual()`), switch expressions and text blocks. The dev machine currently has Java 25.0.2 installed. |
| Build | Apache Maven (multi-module) | Maven 3.9.9 via wrapper 3.3.4 | Parent POM plus `shared`, `server` and `client` modules. |
| Compiler plugin | maven-compiler-plugin | 3.13.0 | `release 21`. |
| Tests runner | maven-surefire-plugin | 3.2.5 | Runs the JUnit 5 tests. |
| Packaging | maven-shade-plugin | 3.5.3 | Builds runnable "uber" JARs for the server and the client (the client jar includes the server, for Host a Game). |
| Installers | jpackage + jlink + jdeps (JDK) | JDK 21+ | `packaging/`: Windows .exe (WiX 3) and portable zip, server zip; Linux .deb / macOS .dmg in CI. Runtime = only `java.base`, `java.desktop`, `java.prefs`, stripped and compressed. |
| | maven-jar-plugin | 3.4.1 | Declared in pluginManagement. |
| Logging | SLF4J API + slf4j-simple | 2.0.12 | `shared` uses only the API. `server` and `client` include `slf4j-simple`. |
| Testing | JUnit Jupiter | 5.10.2 | Unit tests and socket-level integration tests. |
| GUI | Java Swing / AWT (JDK built-in) | JDK | `client/ui/*`: CardLayout screens, Graphics2D board rendering. |
| Audio | `javax.sound.sampled` (JDK built-in) | JDK | Microphone capture (`TargetDataLine`) and speaker playback (`SourceDataLine`). |
| Networking | `java.net` sockets (JDK built-in) | JDK | TCP text protocol on port 5000, UDP voice relay on port 5001, UDP LAN discovery on port 5002. |
| Audio codec | Custom ITU-T G.711 µ-law | in-repo (`MuLawCodec`) | Optional. Halves voice bandwidth when `audio.mulaw.enabled=true`. |
| Database | **None** | — | All state lives in server memory and is lost when the server restarts. |
| Auth | **None** (guest nicknames only) | — | Nicknames are unique per server connection. |
| Hosting / deploy | **None, by design** | — | A player hosts from the app on their PC. Over the internet: Tailscale / Radmin VPN with a typed IP. |
| CI | GitHub Actions | — | `ci.yml`: `mvnw -B test` on every push/PR (Windows runner). `release.yml`: builds and attaches the downloads on `v*` tags. No Docker. |
| License | GNU AGPL v3 | — | `LICENSE`. |

The project deliberately uses no frameworks: there is no Spring, Netty, web server or JavaFX. The README calls it "built purely in Java 21 without any external frameworks".

---

## 3. ARCHITECTURE

### 3.1 Folder structure

```text
Aadukalam/
├── pom.xml                      Parent POM: modules, versions, plugin management
├── config.properties            External runtime config (ports, game, audio). Read from the *working directory*
├── README.md                    User docs: features, screenshots, build/run, how to play, limitations
├── LICENSE                      AGPL-3.0
├── mvnw, mvnw.cmd               Maven wrapper (downloads Maven 3.9.9)
├── mvn.cmd, mvn.ps1             Helper: use system mvn → ~/.maven/apache-maven-3.9.9 → wrapper
├── .mvn/wrapper/                Wrapper properties
├── docs/screenshots/            PNGs used by the README (docs/notes/ is git-ignored)
├── packaging/                   build-windows.ps1, build-unix.sh, icons/ (IconGen.java + PNGs + .ico), jpackage/
├── .github/workflows/           ci.yml (tests), release.yml (downloads on v* tags)
│
├── shared/                      Code used by both server and client
│   └── src/main/java/com/ludorooms/shared/
│       ├── Protocol.java        Wire command constants (CMD_*), limits, sanitizeText(), line-length check
│       ├── RoomCodeUtil.java    Nickname/room-code validation, SecureRandom room-code generation
│       ├── RoomSummary.java     One room in a ROOMS reply (code:host:members:capacity:playing) + which room a joiner picks
│       ├── Discovery.java       LAN discovery packets (query / reply with name, version, port, players, serverId, bestIp)
│       ├── LanAddresses.java    This PC's LAN IPv4 addresses, best first, virtual/VPN adapters skipped; isPrivate()
│       ├── AppVersion.java      App version from version.properties (Maven-filtered); compatible(), display()
│       ├── AppIcon.java         Window icons from resources/com/ludorooms/shared/icons
│       ├── ConfigLoader.java    Loads config.properties (working dir → classpath → defaults; -D overrides for some getters)
│       ├── MuLawCodec.java      G.711 µ-law encode/decode
│       └── game/
│           ├── PlayerColor.java   RED/GREEN/YELLOW/BLUE, track start offsets (0/13/26/39), seatsFor(n)
│           └── BoardGeometry.java 15×15 board coordinates, safe cells, home columns, yard spots
│
├── server/                      TCP chat/game server + UDP voice relay
│   └── src/main/java/com/ludorooms/server/
│       ├── ChatServer.java      Entry point (main: ServerWindow, or console with --nogui). bind() (clear error when a
│       │                        port is taken), accept loop with connection caps, one virtual thread per client,
│       │                        sweeper (silent clients, no-NICK sockets), game-timer scheduler, discoveryInfo(), shutdown
│       ├── LanHost.java         The server inside the app (Host a Game): next free port pair, discovery, clean stop()
│       ├── DiscoveryResponder.java Answers LAN discovery on UDP 5002 (private sources only, rate-limited)
│       ├── ServerWindow.java    Dedicated server window: LAN addresses, ports, players, log tail, Stop
│       ├── LogTail.java         Last log lines for the window (tees System.out/err)
│       ├── ClientHandler.java   One client session: nickname/room/voice state and the command handlers
│       ├── ClientConnection.java Socket side of a client: bounded reads, outbound queue + its writer thread
│       ├── BoundedLineReader.java UTF-8 line reader that never holds more than 512 bytes of a line
│       ├── ServerLimits.java    Connection, wrong-room-code and chat limits (config keys, defaults)
│       ├── JoinAttemptLimiter.java Wrong room codes per IP (sliding window)
│       ├── Room.java            Room model: members (join order), host, host migration, ordered join/start, broadcast
│       ├── RoomManager.java     ConcurrentHashMap registry of rooms; codes claimed atomically
│       ├── RateLimiter.java     Sliding-window chat limiter (5 msgs / 10 s by default, config)
│       ├── VoiceRelay.java      UDP loop: token check, address learning from the TCP host only, unique tokens,
│       │                        forwards audio with the sender's public speaker id
│       └── game/
│           ├── GameRoom.java    One Ludo match: seats, turns, dice, legal moves, 15 s turn timer, rankings, leavers
│           ├── GameTimers.java  The one scheduler thread that runs every game's turn timer
│           ├── RuleEngine.java  Pure Ludo rules (yard exit on 6, exact finish, captures, safe cells, own-token blocking, extra turns)
│           ├── Player.java      Nickname + color + 4 pawns
│           ├── Pawn.java        Pawn id "COLOR-i" + steps (0 yard, 1–51 track, 52–57 home column, 58 finished)
│           └── Dice.java        SecureRandom d6 with a test hook and the game.dice.fixed.value debug setting
│   └── src/test/java/...        Socket tests on free ports (TestServer/TestClient helpers), race/stress tests,
│                                unit tests, game/*Test (rules, seats, rankings, test dice, timer failure)
│
└── client/                      Desktop client (Swing GUI by default, CLI with --cli)
    └── src/main/java/com/ludorooms/client/
        ├── ChatClient.java      Entry point (main). Chooses GUI vs CLI; contains the CLI loop
        ├── ServerConnection.java TCP connection, reader thread, 10 s PING, parses server lines → UiEventBus events (console lines for the CLI)
        ├── CommandParser.java   CLI slash-command parser (/create, /join, /talk, …)
        ├── VoiceClient.java     UDP send/receive, hello packet, mute list, speaking detection, status
        ├── AudioCapture.java    Mic → 20 ms PCM frames (push-to-talk gate)
        ├── AudioPlayback.java   Per-speaker jitter buffer, mixing with clipping, speaker output
        ├── ClientPrefs.java     java.util.prefs: last host/port/nickname, sound on/off, reduce motion
        ├── DiscoveryBrowser.java Join a Game: broadcasts a discovery query every 2 s on every adapter, collects replies
        ├── GameList.java        Games heard from, one per server, dropped after 6 s of silence; version compatibility
        ├── SoundEffects.java    Generated tone game sounds (no audio files), own output line
        └── ui/
            ├── MainFrame.java       JFrame + CardLayout; owns ServerConnection, VoiceClient and the LanHost while hosting;
            │                        hostGame / joinGame (NICK → CREATE or ROOMS → JOIN), leaveRoom (host: confirm + stop),
            │                        room state, shared mic/deafen/voice-status/sound/motion state, returnToRoom (rematch)
            ├── UiEventBus.java      Posts network events onto the Swing EDT
            ├── UiEventListener.java Event interface (default no-op methods), incl. local UI events
            ├── UiTheme.java         Dark theme: every color/font, timings, contrast notes, card/field/scroll/paint helpers
            ├── ThemedButtonUI.java  Custom-painted buttons: PRIMARY/SUCCESS/DANGER/DANGER_SOLID/SECONDARY/LINK, toggles
            ├── CardBorder.java      Rounded card border (fills + outline); FieldBorder.java: rounded text fields
            ├── ThemedScrollBarUI.java Thin dark scrollbar
            ├── Icons.java           Painted icons (dot, star, eye, logo, player shapes/marks, home pips): no emoji
            ├── IconButton.java      Round header button with a painted glyph, slash for OFF, status dot
            ├── ChatView.java        Painted chat bubbles (avatars, grouping, hover/keyboard times, New messages button) + 200-char input counter
            ├── ChatInputRow.java    Chat input + Send, Enter/Esc focus keys (waiting room and game)
            ├── ConfirmDialog.java   Dark Yes/No and OK dialogs (replaces JOptionPane)
            ├── PushToTalk.java      Hold-Space key dispatcher (ignored while typing)
            ├── HomePanel.java       Screen 1: nickname, Host a Game / Join a Game tiles
            ├── JoinGamePanel.java   Screen 2: games found on the network (Join buttons, other versions greyed) + manual IP
            ├── WaitingRoomPanel.java Screen 3: Hosting on IP:port (+ other LAN IPs, Copy, players connected, firewall
            │                        hint) or Connected to; members, kick, mute, voice, chat, Start Game
            ├── MemberCellRenderer.java Member row: avatar in the seat color/shape, name, YOU/HOST/MUTED tags
            ├── ToastStrip.java      Event-message strip for the waiting room
            ├── GamePanel.java       Screen 4: wires board, cards, die, header and chat; game events; shortcuts
            ├── GameHeader.java      Game header: room code, SPECTATING / TEST DICE pills, sound/motion/mic/deafen/leave buttons
            ├── GameNotices.java     Server SYSTEM lines and captures → short messages above the board
            ├── BoardArea.java       Lays out the board, the 4 player cards beside their yards, and the die; turn timer tick
            ├── PlayerCard.java      Player card: shape, name, tags, pawns home, place pill, draining turn timer, mute menu
            ├── DiceView.java        Clickable die with a ~1.4 s roll animation (UiTheme.DICE_ROLL_MS); glow on your turn
            ├── GameBoardPanel.java  Pawns (walk/slide animation, fan-out, click-to-move), turn-yard pulse, event strip
            ├── BoardRenderer.java   Paints the static board (frame, yards, track, home columns, centre, stars)
            ├── BoardToasts.java     Short event messages (queue, fades) painted in a strip; shared by both strips
            └── GameOverDialog.java  Ranking 1st → 4th, "(left)" at the bottom → Back to Room (rematch) / Leave Room
    └── src/test/java/...        CommandParserTest, GameListTest, DiscoveryBrowserTest, ui/ (ChatView, DiceView,
                                 AnimationGate, AnimationTiming)
```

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

- **Hosting:** with Host a Game the whole server (`ChatServer`, `VoiceRelay`, `DiscoveryResponder`) runs on background threads inside the host's app (`LanHost`); the host connects to `127.0.0.1` like any player. A dedicated server is the same code started from the server jar.
- **Finding games:** Join a Game broadcasts `AADUKALAM_DISCOVER|1` on UDP 5002 every 2 s; each server answers the sender with its name, version, TCP port, players and state (`Discovery`). Broadcasts don't cross routers or VPNs, so a typed IP is always offered too.
- **Control, chat and game traffic** uses TCP. The protocol is text-based: one line per message, fields separated by `|`, and lines limited to 512 bytes.
- **Voice** uses UDP. The client gets a secret numeric `voiceToken` over TCP (`VOICE_READY`, only to that client), then sends an 8-byte "hello" packet so the relay learns its UDP address (accepted only from the IP of the client's TCP connection). After that it sends audio frames. The relay forwards each frame to every other voice-registered member of the same room, with the token replaced by the sender's public speaker id.
- **There is no database.** The server keeps everything in memory: `ChatServer.nicknameMap`, `RoomManager.activeRooms`, `Room.members`, `Room.activeGame` and `VoiceRelay.registeredClients`.
- The **server is authoritative** for all game logic. Clients only send `ROLL_DICE` and `MOVE_PAWN|<pawnId>` and then render whatever the server broadcasts.

### 3.3 Main data models (in-memory, server side)

| Model | Key fields | Relationships |
|---|---|---|
| `ClientHandler` | `nickname`, `currentRoom`, `voiceToken` (secret), `speakerId` (public), `lastActiveTime`, a `ClientConnection` | Registered in `ChatServer.nicknameMap` (lowercase nickname → handler) and `ChatServer.connections`. Belongs to at most 1 `Room`. |
| `Room` | `roomCode` (6 chars), `maxMembers` (2–8), `host`, `members` (CopyOnWriteArrayList in join order), `activeGame` | Has 1..8 `ClientHandler`s. Has 0..1 `GameRoom`. Stored in `RoomManager.activeRooms` (code → room). |
| `GameRoom` | `players` (seat order), `finishOrder`, `currentTurnIndex`, `consecutiveSixes`, `lastRoll`, legal moves, turn timer | Belongs to 1 `Room`. Has 2–4 `Player`s: the first 4 members, seated by `PlayerColor.seatsFor`. |
| `Player` | `nickname`, `color` | Has exactly 4 `Pawn`s. |
| `Pawn` | `id` (`RED-0`…`BLUE-3`), `color`, `index`, `steps` | `steps`: 0 = yard, 1–51 = shared track, 52–57 = home column, 58 = finished. |
| `VoiceRelay.VoiceClientInfo` | `speakerId`, `clientHandler`, learned `udpAddress` | Map key is the secret `voiceToken`. Points to a `ClientHandler`. |

Board math lives in `BoardGeometry`. A pawn's absolute track cell is `(color.startOffset + steps − 1) % 52`. The safe cells are `{0, 8, 13, 21, 26, 34, 39, 47}` (the four start squares and the four stars).

### 3.4 "API" — TCP protocol commands

There are no HTTP endpoints. The API is the line protocol defined in `shared/Protocol.java`.

**Client → Server**

| Command | Args | Purpose | Preconditions (server-checked) |
|---|---|---|---|
| `NICK` | `<nickname>[|appVersion]` | Register a guest nickname (`^[a-zA-Z0-9_-]{2,16}$`, unique ignoring case). A different app version gets `ERR|Version mismatch: host has X, you have Y...`; no version is accepted (tools, tests). | not in a room |
| `ROOMS` | — | List the open rooms (`ROOMS` reply); Join a Game uses it to go straight into the host's room | nickname set |
| `CREATE` | `[maxMembers]` | Create a room (clamped to 2–8, default 8) and auto-join it | nickname set, not in a room |
| `JOIN` | `<roomCode>` | Join a room by code (case-insensitive) | nickname set, not in a room, room exists and is not full; after 5 wrong codes in 30 s from one IP every JOIN is refused until the window passes |
| `LEAVE` | — | Leave the current room (host migrates, empty room deleted) | in a room |
| `CHAT` | `<text>` | Room chat. Sanitized and truncated to 200 chars, server adds a timestamp | in a room, rate limit 5 per 10 s |
| `KICK` | `<nickname>` | Remove a member | sender is host, target is in the room and is not self |
| `LIST` | — | Get the member list | in a room |
| `VOICE_REGISTER` | — | Get a voice token and the UDP port | in a room, voice relay running |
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
| `ROOMS` | `code:host:members:capacity:playing,…` (may be empty) | Reply to `ROOMS` (`RoomSummary`) |
| `VOICE_READY` | `token|udpPort` | Voice credentials. The token is secret: only this client gets it. |
| `VOICE_USERS` | `speakerId:nick,…` | Public speaker-id-to-nickname map for the room (no tokens) |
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

**UDP discovery** (`Discovery`, port 5002): query `AADUKALAM_DISCOVER|1`; reply `AADUKALAM_GAME|1|name|version|tcpPort|players|capacity|inProgress|serverId|bestIp`. Malformed or oversized packets (> 512 bytes) are ignored; servers answer only private/link-local/loopback sources, at most 4 replies per address and 50 in total per second.

**UDP voice packet** (`VoiceRelay`, `VoiceClient`):
Client → relay: `[int32 voiceToken][int32 seq][payload]`. Relay → listeners: `[int32 speakerId][int32 seq][payload]` (the relay swaps the secret token for the public speaker id). The payload is 320 bytes of 16-bit PCM, or 160 bytes of µ-law; bigger packets are dropped. `seq == 0` with total length 8 means a "hello" (address registration) packet.

### 3.5 Main user flows

**A. Host a Game (GUI)**
1. Launch the app (`ChatClient.main` opens `MainFrame` unless `--cli` is passed or the environment is headless). Home: type a nickname, click **Host a Game**.
2. `MainFrame.hostGame` starts `LanHost` on a worker thread: TCP 5000 / UDP 5001, or the next free pair (5010/5011, ...), plus discovery on UDP 5002. If nothing is free, Home shows the error.
3. The app connects to `127.0.0.1:<port>`, sends `NICK|name|version`, and on `OK` sends `CREATE|4`. `ROOM_CREATED` + `ROOM_JOINED` open the Waiting Room, which shows "Hosting on <best LAN IP>:<port>", the other LAN IPs, Copy, the players connected and the firewall hint. The client auto-sends `VOICE_REGISTER`; `VOICE_READY` starts `VoiceClient` (UDP hello, mic and speaker lines, receiver thread).

**B. Join a Game (GUI)**
1. Home: nickname, **Join a Game**. `JoinGamePanel` starts `DiscoveryBrowser` (query every 2 s) and lists the games found; games on another version are greyed out. Below: host IP + port typed by hand (saved in `ClientPrefs`).
2. Join → `MainFrame.joinGame`: connect, `NICK|name|version`, then `ROOMS`. The client joins the room `RoomSummary.pickToJoin` gives (`JOIN|code`), or `CREATE|4` on a dedicated server without rooms (that player becomes the room host), or shows "That game is full."
3. Existing members get `MEMBER_JOINED` and a `SYSTEM` message. The joiner gets `ROOM_JOINED` and the same voice setup as above. Any error (version mismatch, refused, no answer in 10 s) is shown on the Join screen.

**C. Joining a running match**
3. If a match is running, the joiner also gets `GAME_STATE` (and `TEST_DICE` if the dice are fixed) and goes straight to the board as a **spectator** (SPECTATING pill; the die can't be clicked). Members 5–8 at match start are spectators too.

**D. In the waiting room**
- Chat with `CHAT|text` (200-char counter). **Hold Space** to talk (or click Mic to latch it on); deafen; both local only and shared between the waiting room and game screens (`MainFrame`). Mute a member locally. The host can kick (themed confirm dialog) and press **Start Game** once there are ≥ 2 members; non-hosts see "Waiting for <host> to start the game."

**E. Play Ludo**
1. Host → `START_GAME`. The server seats the first 4 members by join order with `PlayerColor.seatsFor`: 2 players RED and YELLOW (diagonal), 3 players RED, GREEN, YELLOW, 4 players all. It broadcasts `GAME_STARTED` (then `TEST_DICE` if the dice are fixed) and `TURN_CHANGED`. Turns go clockwise RED → GREEN → YELLOW → BLUE, skipping unused colors.
2. All clients switch to the Game screen. Each player's card sits beside their yard; the die sits next to the current player's card.
3. On your turn, click the die (or press R) → `ROLL_DICE`. The server broadcasts `DICE_RESULT` and then `VALID_MOVES`. Every client plays the ~1.4 s roll animation and shows what follows only after the die lands.
4. If there are no legal moves, everyone sees the die land and "No moves – turn passes"; the server sends the next `TURN_CHANGED` 1.4 s + 2 s after the roll (same hold for three 6s and, without the 1.4 s, for a timeout), so the next player's timer starts only then. Otherwise, click a highlighted pawn (or press 1–4) → `MOVE_PAWN|RED-0`. The server broadcasts `PAWN_MOVED` and any `PAWN_CAPTURED`.
5. Rolling a 6, capturing, or finishing a pawn gives an extra turn. Three 6s in a row forfeit the turn. A pawn may not land on its own color's pawn except on a start or star square.
6. Each turn has a 15 s timer (`game.turn.timeout.seconds`). When it runs out, the turn is skipped: nothing is rolled or moved, an extra turn from a 6 is lost, and everyone sees "Time's up for <name>, turn skipped".
7. A player with all 4 pawns home gets the next place (`PLAYER_FINISHED`) and is skipped from then on. When one player is left (or leavers leave one), they get the last place and the server sends `GAME_OVER`. The dialog shows the ranking and offers **Back to Room** (default, also the window X: everyone stays in the room and the host can start a **rematch**) or **Leave Room** (sends `LEAVE`).

**F. Leave / kick / disconnect**
- A joiner's Leave sends `LEAVE` and goes back to Home: the server unregisters voice, removes the member (and migrates the host if needed), deletes the room if it is empty, and otherwise broadcasts `MEMBER_LEFT` / `HOST_CHANGED` / `VOICE_USERS`.
- The host's Leave (waiting room, game, game-over dialog) or closing the window asks "Stop hosting? Players will be disconnected" first, then stops `LanHost`: every connection closes, the ports are freed, the threads end. The others see "Connection lost" and go back to Home.
- Kicked players go back to Home. Closing the window sends `QUIT`. A server-side sweeper disconnects registered clients that have been silent for more than 30 s.

**G. CLI client (`--cli`)**
- Prompts for host, port and nickname, then accepts `/create`, `/join`, `/leave`, `/members`, `/kick`, `/talk`, `/stop`, `/mic on|off`, `/mute`, `/unmute`, `/deafen`, `/help`, `/quit`. Any other text is sent as chat. **The CLI has no game commands.**

---

## 4. HOW TO RUN IT

### Prerequisites
- **JDK 21 or newer.** Virtual threads require it.
- Maven is optional. The wrapper (`mvnw` / `mvnw.cmd`) downloads Maven 3.9.9. `mvn.cmd` and `mvn.ps1` prefer an installed `mvn`, then fall back to `%USERPROFILE%\.maven\apache-maven-3.9.9`, then to the wrapper.
- A microphone and speakers for voice. Headphones are recommended because there is no echo cancellation.
- Firewall: the host's PC must accept **TCP 5000**, **UDP 5001** and **UDP 5002** (discovery). The packaged app gets this from the Windows prompt "Allow Aadukalam on Private networks"; the waiting room repeats the hint.

### Configuration
There is no `.env` or `.env.example`. Configuration lives in `config.properties`. **No secrets are needed.**

`ConfigLoader` looks for configuration in this order:
1. `config.properties` in the **current working directory**.
2. Otherwise, a `/config.properties` on the classpath (none is bundled at the moment).
3. Otherwise, hard-coded defaults.

JVM `-Dkey=value` overrides work for `getString` and `getInt` only. `getBoolean` and `getFloat` ignore them.

Keys the code **actually reads**:

| Key | Default | Used by |
|---|---|---|
| `server.host` | `127.0.0.1` | Client default host field |
| `server.tcp.port` | `5000` | Server bind port, client default |
| `server.udp.port` | `5001` | Voice relay bind port |
| `server.discovery.port` | `5002` | LAN discovery: where servers answer and Join a Game asks |
| `server.max.connections` | `64` | Total open connections; more are refused with `ERR` |
| `server.max.connections.per.ip` | `8` | Per-IP cap; **loopback (127.0.0.1 / ::1) is exempt** for local testing |
| `server.nick.timeout.seconds` | `10` | A socket that hasn't sent `NICK` by then is closed |
| `server.join.max.failures` / `server.join.failure.window.seconds` | `5` / `30` | Wrong room codes per IP before `JOIN` is refused for the rest of the window |
| `server.chat.max.messages` / `server.chat.window.seconds` | `5` / `10` | Chat rate limit per client |
| `audio.sample.rate` / `audio.sample.size.bits` / `audio.channels` / `audio.signed` / `audio.big.endian` | 16000 / 16 / 1 / true / false | Audio format (wideband) |
| `audio.frame.bytes` | `640` | The relay's packet limit: one 20 ms frame (the client derives its frame size from the format) |
| `audio.mulaw.enabled` | `false` | Sender-side µ-law compression |
| `audio.noise.gate.dbfs` | `-48` | Mic frames quieter than this aren't sent (300 ms hangover after speech); `-90` = off |
| `-Dvoice.speaker.frames` | `2` | Speaker line in 20 ms frames (system property); 3 if a slow PC crackles |
| `game.turn.timeout.seconds` | `15` | Turn timer (`GameRoom.DEFAULT_TURN_TIMEOUT_SECONDS`) |
| `game.nomove.hold.ms` / `game.dice.animation.ms` | `2000` / `1400` | A turn without a move (no legal move, three 6s, time up) is held this long before `TURN_CHANGED`; after a roll the dice animation comes first (keep it equal to the client's `DICE_ROLL_MS`). Tests run with `0` (surefire) |
| `game.dice.fixed.value` | `0` (off) | **Debug:** forces every dice roll. A `-D` system property overrides the file. When set, the server prints a WARNING at startup and every client shows a "TEST DICE" badge. |

Room capacity, code length, chat length and the line length are constants in `Protocol`, not config keys.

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
- `server/target/server-1.0.2.jar` (main class `com.ludorooms.server.ChatServer`)
- `client/target/client-1.0.2.jar` (main class `com.ludorooms.client.ChatClient`; contains the server)

Downloads without Java: `.\packaginguild-windows.ps1 [-SkipTests] [-SkipInstaller] [-SkipServer]` → `packaging/out/`
(installer ≈ 33 MB, portable zip ≈ 31 MB, server zip ≈ 33 MB). See `packaging/README.md`.

### Run
```bash
java -jar client/target/client-1.0.2.jar          # the app: Host a Game / Join a Game
java -jar client/target/client-1.0.2.jar --cli    # terminal client (chat + voice only)
java -jar server/target/server-1.0.2.jar          # dedicated server with its window
java -jar server/target/server-1.0.2.jar --nogui  # dedicated server in the console
```
For a quick local test, start the app twice: Host in one, Join in the other (the list finds it, or type `127.0.0.1`).

The tests bind **free ports** (port 0, `TestServer`), so they run next to a real server on 5000/5001 and next to each other.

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
- **Runs inside the app** for Host a Game (`LanHost`): next free port pair when 5000/5001 are taken, clean stop (connections closed, ports freed, threads ended).
- **LAN discovery** answers on UDP 5002 (private sources only, rate-limited, malformed packets ignored); one game per server even when it answers through several adapters (`serverId`, `bestIp`).
- **Version check**: `NICK|name|version` with another app version is refused with both versions in the message.
- `ROOMS` lists the open rooms so joiners don't need a code.
- **Dedicated server window** (`ServerWindow`): LAN addresses, ports, connected players, log tail, Stop; `--nogui` keeps the console banner.
- Prints LAN IPv4 addresses on startup (console), best first, virtual/VPN adapters left out (`LanAddresses`).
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
  - 15 s turn timeout: the turn is skipped (no roll, no move, no extra turn).
  - **Rankings:** a player with all 4 pawns home gets the next place (`PLAYER_FINISHED`), gets no extra turn, and is skipped from then on. When one player is still playing, they get the last place and `GAME_OVER` is sent (with 2 players, at the first finish). If leavers bring the active count to one, the same happens.
- `Dice` test hook (`setFixedRoll`) and the `game.dice.fixed.value` debug setting, with a startup WARNING and `TEST_DICE` to clients when it is on.
- **Hardening (`fix/server`):**
  - Per-client outbound queue with its own writer thread: `sendMessage` never blocks and takes no lock (no deadlock; a stalled client can't freeze a room; a client 1024 messages behind is dropped).
  - Lock order is always handler → room → game; `ReentrantLock` everywhere (no virtual-thread pinning on Java 21). Kick changes the target under the target's own lock.
  - Join and START_GAME are ordered under the room lock: a joiner always gets `ROOM_JOINED` first, then either `GAME_STARTED` or `GAME_STATE`, never both.
  - Bounded line reader (512 bytes); connection caps (total and per IP, loopback exempt); sockets without `NICK` closed after 10 s; wrong room codes limited per IP.
  - Voice: secret tokens stay with their owner, public speaker ids everywhere else; UDP addresses learned only from the TCP host; unique tokens; the relay survives bad packets and send errors and says when it is down.
  - Failures don't go silent: sweeper, turn timer and disconnect catch and log; a failing turn timeout passes the turn.
  - One shared game-timer thread; `stop()` ends games and closes every connection; the shutdown hook is added in `main` only.

### Client: networking and voice
- `ServerConnection`: a reader thread, a 10 s ping, and parsing of every server command into `UiEventBus` events. The terminal client also gets a console line per event (`setConsoleOutput`).
- `VoiceClient`: UDP hello, push-to-talk transmit, receive loop, local mute by nickname, deafen, and "is speaking / stopped" detection (1 s of silence).
- `AudioCapture`: 20 ms frames from the mic.
- `AudioPlayback`: paced by the blocking write to a 40 ms speaker line (no sleep), one `JitterBuffer` per speaker, mixes speakers with clipping protection, cleans up idle streams.
- `JitterBuffer`: ordered by sequence number (late/out-of-order frames still play if in time), adaptive target 40–120 ms from the measured jitter, moves its play timing later when frames arrive just too late, trims a backlog, conceals a lost frame (last frame once, fading out).
- `AudioCapture`: 16 kHz 20 ms frames, noise gate (`NoiseGate`), fade in/out when talking starts and stops (`TalkFades`). Audio threads run at high priority; voice sockets ask for DSCP EF (`VoiceQos`).
- F3 overlay (`VoiceStatsOverlay`, `VoiceStats`): receiving delay, loss, jitter, buffer depths, line sizes, missing frames, line underruns, packets per second.
- Automatic µ-law decode when the payload is 160 bytes.

### Client: Swing GUI (default)
- Home → (Join a Game) → Waiting Room → Game screens, using CardLayout. Cross-platform look and feel with a **dark theme**; all colors, fonts and animation timings in `UiTheme`, text contrast checked against WCAG AA. No emoji anywhere (Java on Windows draws them as boxes); icons are painted (`Icons`, `IconButton`).
- Home: nickname (remembered) and two tiles, Host a Game / Join a Game; errors inline (e.g. no free port).
- Join a Game: the games found on the network (name, address, version, players, waiting/playing; other versions greyed out), refreshed every 0.5 s, and the manual IP + port (remembered). 5 s connect timeout, 10 s reply timeout.
- Window and taskbar icon (`AppIcon`), window title "Aadukalam".
- Waiting room: "Hosting on IP:port" with the other LAN IPs, Copy, players connected and the firewall hint (or "Connected to" for joiners), member rows with avatars in the color and shape they would play (`PlayerColor.seatsFor`), YOU/HOST/MUTED tags, speaking ring, kick (themed confirm), local mute, voice card with real status, Sound and Reduce motion toggles, chat as speech bubbles (grey avatars until there are seats; joins/leaves as small grey lines, other notices in a message strip), Start Game (double-click safe) or a waiting note for non-hosts, warning when > 4 members.
- Game screen:
  - Header: room code, SPECTATING and TEST DICE pills, round icon buttons for sound, reduce motion, mic (status dot), deafen and leave (confirmation). OFF shows as a slashed glyph.
  - Board: rounded pawns in each player's shape with their number, cell-by-cell walk (`UiTheme.PAWN_HOP_MS` per cell; slide with Reduce motion), captured pawns slide home a short pause (`CAPTURE_PAUSE_MS`) after the capturer lands, slow glow on the current player's yard (repaints only that yard).
  - Player cards beside each yard: shape, name, YOU/HOST/MUTED/LEFT tags, pawns home, a gold place pill once finished, the current player's glow and draining 15 s bar (red in the last 5 s, with a tick sound on your turn). Right-click, M or Shift+F10 on a card mutes that player.
  - The die sits next to the current player's card; on your turn it glows and you click it (or press R). ~1.4 s roll animation (`UiTheme.DICE_ROLL_MS`) seen by everyone, the tumble slowing down clearly before it lands; highlights, moves and the next turn wait for it to land, and the die moves on to the next player only after the pawn (and any captured pawn) has finished moving. Reduce motion shows the result at once.
  - Only the current player can click movable pawns (gold ring); others see a faint hint.
  - Event strip above the board for turns, extra turns, captures, timeouts, three 6s, places, joins/leaves and errors (red). The chat only shows what players type.
  - Taskbar flash + title change when it's your turn and the window is in the background.
  - Spectator mode for late joiners and members 5–8.
  - Sounds (dice, your turn, capture, pawn home, 1st place, member joined, low time) with a saved Sound toggle.
  - Keyboard: hold Space = talk, R / Ctrl+R = roll, 1–4 = move that pawn, Enter = go to chat / send, Esc = leave the chat box, M = mute the focused player card.
  - The chat sidebar takes about a quarter of the window (240–360 px).
- Game-over dialog with the full ranking (1st → 4th, players who left at the bottom as "(left)") → Back to Room (rematch) / Leave Room.
- Themed dialogs for kick, leave match, close-during-match, connection lost (with the real reason) and kicked.

### Client: CLI
- Full chat, room and voice command set (see 3.5 G), with help text.

### Tests (all passing, 160 total)
| Module | Test class | Covers |
|---|---|---|
| shared | `RoomSummaryTest` (2), `DiscoveryTest` (4) | ROOMS list and discovery packets round-trip; malformed, foreign or oversized packets ignored; which room a joiner picks |
| shared | `LanAddressesTest` (4), `AppVersionTest` (2) | Virtual/VPN adapters skipped, best address first, private sources; version from the build, compatibility |
| server | `LanHostTest` (3) | Stop frees both ports and ends the threads; busy port → next pair; all busy → clear error |
| server | `RoomsCommandTest` (2), `VersionCheckTest` (2) | ROOMS lists the host's room / empty / needs NICK; another version refused, same or no version accepted |
| server | `DiscoveryResponderTest` (3), `ServerWindowTest` (2) | Answers queries, ignores junk, rate limits; window vs --nogui, log tail |
| client | `GameListTest` (4), `DiscoveryBrowserTest` (1) | Games drop off after the timeout, one entry per server at its best address, other versions marked; the browser finds a real responder |
| shared | `MuLawCodecTest` (2) | Round-trip accuracy, buffer sizes |
| shared | `ProtocolTest` (2) | Sanitization, truncation |
| shared | `RoomCodeUtilTest` (3) | Code format and uniqueness, nickname rules |
| shared | `PlayerColorTest` (1) | `seatsFor` |
| server | `IntegrationTest` (9) | Real TCP: create, chat + kick, START_GAME rejected while running (racy start, sockets closed together), GAME_STATE on mid-game join, over-long line, NICK in a room, wrong-code limit, host migration + empty room deleted, VOICE_READY port / no token leak |
| server | `DisconnectStressTest` (1) | 4 players of a running game disconnect at once, 50 times; then a new client can create a room |
| server | `JoinOrderTest` (1) | JOIN racing START_GAME, 40 rounds: ROOM_JOINED first, one way into the game |
| server | `KickTest` (2), `KickRaceTest` (1) | Kick vs the target's own LEAVE; commands racing a kick never cause an internal error |
| server | `ConnectionLimitsTest` (3) | Refusal rules (loopback exempt), total cap over TCP, NICK timeout |
| server | `ShutdownTest` (2) | Games share one timer thread; `stop()` closes no-NICK sockets and ends games |
| server | `VoiceRelayTest` (9) | Speaker ids on forwarded audio, hello from another host ignored, packet errors, oversized packets, bind failure, re-register keeps the address, VOICE_USERS without tokens, unique tokens, same-host check |
| server | `BoundedLineReaderTest` (4) | LF/CRLF, 512-byte limit in bytes, a 50 MB line skipped without keeping it |
| server | `ClientHandlerOutboxTest` (1), `ClientHandlerFailureTest` (2), `SweeperTest` (1) | Non-blocking send, cleanup when leaving throws, sweeper survives a failing client |
| server | `NicknameTest` (1), `LocaleTest` (1), `JoinAttemptLimiterTest` (2), `NoMonitorLocksTest` (1) | Case-insensitive nicknames, Turkish locale, wrong-code window, no `synchronized` methods |
| server | `RoomManagerTest` (6) | Create, capacity, host transfer, empty-room removal, creator inside before the room is findable, 2000 concurrent creates |
| server | `RateLimiterTest` (1) | 6th message blocked |
| server | `RuleEngineTest` (6) | Yard exit, exact finish, safe cell, capture, no moves, win |
| server | `GameRoomTest` (15) | Start, auto-pass on no move, three-sixes forfeit, TURN_CHANGED millis, GAME_STATE snapshot, 15 s default, stale timeout ignored, auto-move of a single board pawn (5), timeout skips the turn before and after rolling, timeout clears the 6s in a row |
| server | `TurnTimerFailureTest` (2) | A failing timeout passes the turn; a stale failing timeout does nothing |
| server | `GameSeatingTest` (4) | Seats for 2/3/4 players, clockwise turns, 5th member watches |
| server | `GameRankingTest` (6) | Places, finished players skipped, last player ranked, leavers, places in GAME_STATE |
| server | `RuleAuditTest` (13) | One test per rule below that had no test |
| server | `TestDiceTest` (4) | Shipped config has random dice; TEST_DICE sent only when the dice are fixed |
| client | `CommandParserTest` (3) | Chat, room and voice command parsing |
| client | `ChatViewTest` (7) | Bubble wrapping (redone only when the width changes), grouping within a minute, left/right layout, 75% width in the narrow sidebar, no overlaps, chat color contrast |
| client | `AnimationTimingTest` (3) | 1.4 s roll and slower hops, the tumble slows down smoothly and clearly, one hop takes `PAWN_HOP_MS` |
| client | `DiceViewTest` (7) | Every DICE_RESULT animates (same value twice too, non-rollers too), the roller tumbles on click and lands on the result, late result, rejected roll, Reduce motion |
| client | `AnimationGateTest` (5) | The next turn waits for the die and the pawn walk (and a capture going home), order kept |

### Rule audit
| Rule | Where | Test |
|---|---|---|
| Need a 6 to leave the yard | `RuleEngine.isMoveLegal` | `RuleEngineTest.testLeavingYardNeedsSix` |
| Leaving lands on own start square | `RuleEngine.applyMove` + `PlayerColor.startOffset` | `RuleAuditTest.testLeavingYardLandsOnOwnStart` |
| Extra turn on 6 / capture / reaching home | `RuleEngine.applyMove` → `GameRoom.doMove` | `RuleEngineTest.testLeavingYardNeedsSix`, `testCaptureSendsPawnToYardAndGrantsExtraTurn`, `testExactRollRequiredToFinish` |
| Three 6s forfeit | `GameRoom.handleRoll` | `GameRoomTest.testThreeSixesForfeitsTurn`, `testTimeoutClearsTheSixesInARow` |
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
| Diagonal seats for 2 players, clockwise turns | `PlayerColor.seatsFor`, `GameRoom.startMatch` | `GameSeatingTest`, `PlayerColorTest` |
| Rankings: finished players sit out, last one ranked | `GameRoom.doMove`, `advanceTurn`, `endWithRanking` | `GameRankingTest` |
| 15 s turn timer | `GameRoom.DEFAULT_TURN_TIMEOUT_SECONDS`, `config.properties` | `GameRoomTest.testDefaultTurnIsFifteenSeconds` |
| Timeout skips the turn: no roll, no move, extra turn lost | `GameRoom.handleTurnTimeout` | `GameRoomTest.testTimeoutBeforeRollingSkipsTheTurn`, `testTimeoutAfterRollingSkipsTheMoveAndTheExtraTurn` |

---

## 6. WHAT IS NOT DONE / IN PROGRESS

### TODO / FIXME comments
- **None found.** A search for `TODO|FIXME|XXX|HACK` across all `.java` files returned nothing.

### Half-built or missing features
- **The CLI cannot play Ludo.** `CommandParser` has no `/start`, `/roll` or `/move`. CLI users see game events printed but cannot act on them.
- **No reconnect.** If a client drops, it cannot rejoin its game (joining mid-game only gives a spectator view).
- **`ConfigLoader.getBoolean` / `getFloat` ignore `-D` overrides**; `getString` and `getInt` honor them.

### Placeholder or dummy code
- `Dice` reads `game.dice.fixed.value` on every roll. This is a debug hook that lives in production code; when it is on, the server warns at startup and clients show a TEST DICE badge.
- ~~Hard-coded "Voice Ready" label~~ — **done** (`VoiceClient.Status`).

### Missing tests
- No tests for:
  - `START_GAME` by a non-host and joining a full room over the wire (leave, host migration, wrong codes and kick races are covered now).
  - `ServerConnection` message parsing.
  - `VoiceClient`, `AudioPlayback` mixing and jitter, or the Swing screens and the Host/Join flow in `MainFrame` (checked by hand and with a two-window script, not in the suite).
  - The packaging scripts and workflows (run by hand / on GitHub).

---

## 7. PROBLEMS AND RISKS

### Security
| # | Issue | Where | Impact |
|---|---|---|---|
| S1 | **Fixed on `fix/server`** (public speaker ids; tokens only to their owner; hello accepted only from the TCP host). *Original:* **Voice tokens are broadcast to every room member, and a "hello" packet re-learns the sender address with no other proof.** Any member can send `[victimToken][0]` from their own socket. The relay then forwards the victim's incoming audio to the attacker, and the attacker can speak as the victim. | `Room.getVoiceUsersMapString` (`Room.java`), `VoiceRelay.java` | Voice hijacking and impersonation inside a room |
| S2 | **No encryption or authentication.** TCP and UDP are plaintext, there are no passwords, and anyone who can reach port 5000 can connect. Room codes no longer keep anyone out: `ROOMS` lists them and LAN discovery advertises the game. | whole design | Fine for a LAN party or over a VPN with friends. Unsafe if exposed directly to the internet. The README says so. |
| S7 | **LAN discovery could be abused** to bounce traffic. Mitigated: replies only to private/link-local/loopback sources, ≤ 4 per address and ≤ 50 in total per second, packets > 512 bytes ignored, replies smaller than queries can trigger only a little. | `DiscoveryResponder` | Low |
| S8 | **The app isn't code-signed.** Windows SmartScreen warns on first start; the README explains "More info → Run anyway". The WiX 3.14 binaries used to build the installer are pinned by SHA-256 (the main tools in that official zip aren't Authenticode-signed). | `packaging/` | Users must trust the download source |
| S3 | **Fixed** (`BoundedLineReader`). *Original:* **Unbounded line read.** `BufferedReader.readLine()` reads the whole line into memory *before* the 512-byte check runs. | `ClientHandler.java` | Memory denial of service from a single client |
| S4 | **Fixed** (10 s NICK timeout, `server.max.connections`, per-IP cap with loopback exempt). *Original:* **Unregistered sockets are never timed out.** The inactivity sweeper only checks clients in `nicknameMap`, so a client that never sends `NICK` holds a socket forever. There is also no connection limit. | `ChatServer.java` | Resource exhaustion |
| S5 | **Fixed** (the relay hands out tokens with `putIfAbsent`). *Original:* Voice tokens are random but not checked for collisions (`10000000 + nextInt(89999999)`). Collisions are unlikely but possible. | `ClientHandler.java` | Mixed-up voice routing (rare) |
| S6 | `game.dice.fixed.value` lets whoever runs the server fix every roll. This is only a risk if someone else hosts. | `Dice.java` | Cheating by the server host |

There are **no hardcoded secrets**: the repo has no keys, passwords or tokens.

### Bugs (confirmed by reading the code)
| # | Bug | Where |
|---|---|---|
| B1 | **Fixed on `feature/frontend`:** `START_GAME` is rejected while a game runs, and a finished game is stopped before being replaced. *Original:* **`START_GAME` is accepted while a game is already running.** A new `GameRoom` replaces the old one, but the old game's timer thread and its pending turn timeout are never stopped. The stale timer can still fire and broadcast old `DICE_RESULT` / `PAWN_MOVED` messages into the room. | `ClientHandler.java` |
| B2 | **Mostly fixed:** the previous game is now stopped when a new one starts (rematch) and when the room empties; a finished game's thread still lives until then. *Original:* **Every finished game leaks a thread.** Each `GameRoom` creates its own `ScheduledExecutorService`, and `stop()` is only called when the room becomes empty, not on `GAME_OVER`. | `GameRoom.java` |
| B3 | **Client side fixed** (only the current player can click; others see a faint hint). The server still broadcasts. *Original:* **`VALID_MOVES` is broadcast to all players**, so every client highlights the current player's pawns and lets others click them. The server rejects those clicks with "Not your turn", but the UI is misleading. | `GameRoom.java` → `GamePanel.java` |
| B4 | **Fixed.** *Original:* **Spurious "Connection Lost" dialog on intentional disconnect.** The Lobby "Disconnect" button calls `connection.close()` on the EDT, which dispatches `onDisconnected` synchronously while `currentCard` is still LOBBY. | `MainFrame.java` |
| B5 | **Fixed** (one state in `MainFrame`, `VoiceClient.setDeafened`). *Original:* **Mic and deafen toggles are separate per screen.** The waiting room and the game panel each keep their own toggle state, and deafen uses `toggleDeafen()` instead of setting an explicit value. Switching screens can show "OFF" while the mic is actually on, or flip deafen the wrong way. | `WaitingRoomPanel.java`, `GamePanel.java` |
| B6 | **CLI chat drops text after a `|`.** The CLI sends raw text, and the server only reads `parts[1]`. The GUI is not affected because it sanitizes first. | `CommandParser.java`, `ClientHandler.java` |
| B7 | **Fixed.** *Original:* log spam while deafened (a line per dropped packet). | `AudioPlayback.java` |
| B8 | **Fixed** (X = Back to Room). *Original:* Closing `GameOverDialog` with the window "X" skips the callback. The user stays on a dead game screen without having sent `LEAVE`. | `GameOverDialog.java` |
| B9 | **Fixed** (`NICK` refused while in a room). *Original:* Changing nickname (`NICK`) while in a room or game is allowed. The game identifies players by nickname string, so turn checks would break. The GUI never does this, but the protocol permits it. | `ClientHandler.java` |
| B11 | **Fixed:** nicknames were unique only case-sensitively, while games and kicks compare ignoring case (`Alice` could act for `alice`). | `ClientHandler` |
| B12 | **Fixed:** a joiner racing START_GAME could get `GAME_STARTED` and then `GAME_STATE`, or game messages before `ROOM_JOINED`. | `Room.join`, `Room.startGame` |
| B13 | **Fixed:** silent failures. One exception stopped the sweeper for good, froze a match (turn timer), ended voice for every room (relay) or leaked a nickname and socket (disconnect). Also null races on `currentRoom` during a kick. | `ChatServer`, `GameRoom`, `VoiceRelay`, `ClientHandler` |
| B10 | **Fixed** (`TURN_CHANGED` carries millis left). *Original:* The turn countdown uses the **server's** epoch time compared with the **client's** clock, so clock skew between machines shows the wrong remaining time. | `GameRoom.java` (and the old `TurnIndicatorPanel`, since removed) |

### Concurrency (fixed on `fix/server`)
- **Deadlock (lock-ordering): fixed.** It was seen in thread dumps (two players disconnecting at once; START_GAME racing a JOIN) and reproduced by `DisconnectStressTest`, which hung the old code. Cause: `sendMessage` was `synchronized` on the *receiving* handler and was called while holding another handler's lock, the room's and the game's.
  - Now each client has an outbound queue drained by its own writer thread (`ClientConnection`); `sendMessage` never blocks and takes no lock.
  - Lock order is always handler → room → game. The game never takes the room lock; a kick takes only the target's lock (`onKicked`).
  - The integration tests are back to the racy timing (sockets closed together, START_GAME without waiting for the joiner).
- **Thread pinning on Java 21: fixed.** `ReentrantLock` instead of `synchronized` (guarded by `NoMonitorLocksTest`). JDK 24+ doesn't pin either way.
- **Kick without the target's lock: fixed** (`ClientHandler.onKicked`).

### Performance and quality concerns
- In `VoiceRelay`, each forwarded packet does an O(members × registeredClients) search. This is fine at the current scale.
- The microphone line opens as soon as voice starts, even when push-to-talk is off. The OS mic indicator stays on, and the frames are read and thrown away (`AudioCapture.java`).
- Playback timing uses `Thread.sleep` with `currentTimeMillis`. On Windows, sleep granularity is about 15 ms, which may cause small gaps or drift.

---

## 8. NEXT STEPS (prioritized)

### Next task (after the frontend work)
0. ~~Fix the lock-ordering deadlock~~ — **done on `fix/server`** (see §7 Concurrency). *Original:* **Fix the lock-ordering deadlock on a separate `fix/deadlock` branch** (see §7 Concurrency). Stop calling `sendMessage` on other clients while holding locks (per-client outbound queue with its own writer, or collect messages and broadcast after releasing locks). **When it's fixed, put the integration tests back to the racy timing:** the "START_GAME is rejected while a game is running" test should close both sockets at the same time again, and both game tests should send `START_GAME` without waiting for the joiner's `ROOM_JOINED`. *Reason: the server can hang in normal play.*

### High
1. ~~Fix voice hijacking (S1)~~ — done. *Original:* **Fix voice hijacking (S1).** Stop sending secret tokens in `VOICE_USERS`: send a separate public speaker id, or send nicknames only and add the sender's nickname or id when forwarding. Only accept an address change on hello when it comes from the same IP as the client's TCP connection, or require a per-client secret. *Reason: this is a real security hole between room members.*
2. **Guard `START_GAME` and clean up game timers (B1, B2).** Reject starting while a game is active. Call `game.stop()` on game over and before replacing a game. Consider one shared scheduler for all games. *Reason: stale timers can corrupt the next match, and each game leaks a thread.*
3. ~~Remove the lock-ordering deadlock risk~~ — moved up to **Next task** (step 0).
4. ~~Harden input handling (S3, S4)~~ — done. *Original:* **Harden input handling (S3, S4).** Read lines with a bounded reader that fails beyond 512 bytes. Time out sockets that have not sent `NICK` within N seconds. Cap the total number of connections. *Reason: one client can currently crash or exhaust the server.*
5. **Send `VALID_MOVES` only to the current player** (B3). The client already ignores it unless it's your turn; the server change is optional now (spectators use it as a hint).

### Medium
6. ~~Add a rematch flow~~ — done. *Original:* **Add a rematch flow.** After `GAME_OVER`, return everyone to the waiting room instead of forcing `LEAVE`. *Reason: right now the room breaks up after every match.*
7. ~~Handle join during an active game~~ — done (`GAME_STATE`). *Original:* **Handle join during an active game.** Either reject it with an error or add a `GAME_STATE` snapshot message so the joiner can spectate. *Reason: today the joiner gets a silently broken experience.*
8. ~~Move mic and deafen state into one place~~ — done. *Original:* **Move mic and deafen state into one place** (`MainFrame`/`VoiceClient`) and sync both panels from it (B5). Use an explicit `setDeafened(boolean)` instead of `toggleDeafen()`. *Reason: the toggles currently show the wrong state.*
9. ~~Fix the spurious disconnect dialog (B4), the GameOverDialog close path (B8), add onSystemMessage to GamePanel~~ — done. *Reason: these are visible UI annoyances.*
10. **Make `getBoolean`/`getFloat` honor `-D` overrides** like the other `ConfigLoader` getters. *Reason: consistency; today only some settings can be overridden on the command line.*

### Low
14. **Add tests** for leave and host migration over TCP, `START_GAME` permissions, `ServerConnection` parsing, and the CLI chat-with-pipe case. *Reason: these code paths currently have no tests.*
15. **Add CLI game commands** (`/start`, `/roll`, `/move <id>`) or clearly document that the CLI is chat-only. Sanitize CLI chat on the client side (B6). *Reason: CLI users see game events but cannot play.*
16. ~~Send the remaining turn time in milliseconds (B10)~~ — done. *Reason: clock skew currently breaks the countdown.*
17. **Open the mic only while transmitting.** Use nanoTime-based pacing for playback. *Reason: privacy, because the OS mic indicator stays on, and smoother audio.*
18. ~~Use a `ReentrantLock` instead of `synchronized`~~ — done.
19. If internet play without a VPN is ever a goal, add **TLS for TCP** and an optional room password (rate-limiting on `JOIN` is done). *Reason: S2.*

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
    2. `ClientHandler.processCommandLine` switch (server; wrap it in `locked(...)` if it changes the client's nickname/room/voice state) and/or the `GameRoom` broadcast.
    3. `ServerConnection.processIncomingMessage` (client).
    4. A new default method in `UiEventListener` plus the panels that need it.
- **Naming and style:**
  - Classes are PascalCase, methods camelCase, constants UPPER_SNAKE.
  - Server command handlers are named `handleXxx`.
  - Each class has a Javadoc header.
  - Loggers are declared as `private static final Logger logger = LoggerFactory.getLogger(X.class)`.
  - Utility classes are `final` with a private constructor.
- **Threading:**
  - Server: one virtual thread per client (plus a writer thread per client in `ClientConnection`). Locks are `ReentrantLock`, never `synchronized`, always taken in the order handler → room → game. **`sendMessage` only queues**: it's safe under any lock, so never add blocking I/O there. A thread changes another client's state only through that client's own lock (see `onKicked`).
  - Client: network and audio run on daemon platform threads. **All Swing updates must go through `UiEventBus.post(...)`**, which hops onto the EDT. Never touch Swing components from the reader or audio threads.
- **UI:**
  - Each screen is a `JPanel` registered in `MainFrame` with a `CARD_*` constant and shown with `showCard` (or `returnToRoom()` to go back to the waiting room without resetting it).
  - Panels that react to server events implement `UiEventListener` and **must be added to the event bus in `MainFrame.connect()`**. Local UI events also go through the bus: `onVoiceStateChanged`, `onVoiceStatusChanged`, `onSoundChanged`, `onMotionChanged` (posted by `MainFrame`).
  - **All colors and fonts come from `UiTheme`** (dark theme). Use `UiTheme.card(panel)` for rounded cards (panel becomes non-opaque; the border paints the fill), `UiTheme.styleField`, `UiTheme.styleScroll`, `UiTheme.label`, `UiTheme.wrap` (escaped HTML wrapping), and `UiTheme.mix/lighten/darken/withAlpha`.
  - Painting: start with `UiTheme.antialias(g2)` (or `antialiasWithText`), centre text with `UiTheme.centeredBaseline`, and use `UiTheme.FRAME_MS` / `PULSE_FRAME_MS` for animation timers. Player colors come from `UiTheme.colorOf(PlayerColor)` and shapes from `Icons.playerShape`.
  - Buttons: create with `ThemedButtonUI.primary/success/danger/dangerSolid/secondary/link(...)` or `ThemedButtonUI.toggle(text, selectedVariant)`. `MainFrame` styles any leftover plain button as SECONDARY.
  - Dialogs: `ConfirmDialog.ask(...)` / `ConfirmDialog.inform(...)`, never `JOptionPane`. Destructive confirms default to Cancel.
  - Chat: `ChatView` (appendChat with the sender's seat color or null, appendNotice; colors and sizes in `UiTheme.CHAT_*`) and `ChatInputRow` (input, Send, Enter/Esc focus keys).
  - Game events that arrive while the die rolls are queued in `GamePanel.afterDice` and run when it lands; new game handlers should go through it too.
  - **No emoji in UI text** (they render as boxes on Windows Java). Use plain text or `Icons`.
  - Text on player colors uses `UiTheme.TEXT_ON_PLAYER` (dark): white fails contrast on yellow (1.8:1). Filled buttons use the `*_FILL` colors behind white text.
  - The look and feel is the **cross-platform** one on purpose: the Windows L&F ignores button and list colors.
  - The board's turn pulse repaints only the current yard (`GameBoardPanel.repaintTurnYard`); keep animations region-limited.
- **Tests:**
  - JUnit 5, with `@DisplayName` on most tests.
  - Server tests subclass `ClientHandler` anonymously (`new ClientHandler(new Socket(), null, null, null) { … }`) to capture `sendMessage` output without real sockets.
  - Socket tests use `TestServer` (TCP and UDP port 0) and `TestClient` (`readUntil`, `nick`, `create`, `join`, 5 s read timeout). Wait for a specific message or use `TestClient.await` (2 ms polling with a deadline); no `Thread.sleep`.
  - Use `Dice.setFixedRoll` for deterministic game tests.

### Important decisions and things to be careful about
- **The server is the source of truth for the game.** Never add client-side rule decisions. The client only renders `PAWN_MOVED` / `PAWN_CAPTURED` and sends intents.
- **Pawn ids (`RED-0`) and color order (RED, GREEN, YELLOW, BLUE) are part of the protocol.** The client derives pawn IDs from colors and draws positions with the shared `BoardGeometry`. Change both sides together.
- **The step model (0 / 1–51 / 52–57 / 58) and the `startOffset`s are shared** by `RuleEngine`, `Pawn` and the board renderer. If you change one, check all three and rerun `RuleEngineTest`.
- **Players are identified by nickname string** across `Room`, `GameRoom` and the UI, and comparisons are mostly case-insensitive (`equalsIgnoreCase`). Keep that consistent.
- **Host = `members.get(0)` after migration**, which is join order. Game colors follow join order through `PlayerColor.seatsFor` (two players are RED and YELLOW).
- **The client detects "left room" by matching the `OK` message text** (`"left room"`) in `ServerConnection.java`. If you reword the server's `OK|Left room …` message, update the client too.
- **Hosted rooms hold 4** (`MainFrame.HOSTED_ROOM_CAPACITY`, Ludo has 4 colors); the server allows 2–8 (`Protocol.MAX_ROOM_CAPACITY`, the CLI can make bigger rooms where the rest watch).
- **Host a Game runs the server in the app.** `MainFrame.lanHost` is non-null while hosting; every way out (Leave, game-over Leave, window close, failed join) goes through `disconnect()` / `stopHosting()`, which must stay that way so ports are freed. The host's leave always confirms first.
- **Discovery format and the app version are compatibility contracts.** Changing `Discovery` fields means bumping its format number; players must run the same `AppVersion` (the server refuses others).
- **Config lookup depends on the working directory.** Run the JARs from the folder that contains `config.properties`, or rely on the bundled defaults.
- **Voice is push-to-talk and starts automatically on `ROOM_JOINED`** (the client sends `VOICE_REGISTER` itself). The audio format must match on all clients (16 kHz / 16-bit / mono / LE, 640-byte frames; the version check keeps clients in step). µ-law is detected on receive by payload length (half a frame, 320 bytes).
- **Don't commit build output.** `target/` is ignored. `.agents/` and `skills-lock.json` are ignored too.
- `GameNotices` matches the server's SYSTEM wording (extra turn, timeout, forfeit, join/leave, host, kick). If you reword those messages in `GameRoom`/`ClientHandler`, update it.
- Commit style: short lowercase messages (`rules: …`, `ui: …`). Work happens on feature branches (`feature/frontend`, `feature/game-ui`, `cleanup/game-ui`) and merges into `main`.
