# Architecture

A short map of the code for contributors. For building, running and playing, see the
[README](../README.md).

Plain Java 21 and Maven, no frameworks. The server keeps everything in memory; the client is
Swing. There's no cloud part: one player's app runs the server (Host a Game) and the others
connect to it over the LAN.

## Modules

| Module | Package | What's in it |
|---|---|---|
| `shared/` | `com.ludorooms.shared` (+ `.game`) | Anything both sides need: `Protocol` (commands, limits, `sanitizeText`), `RoomCodeUtil`, `RoomSummary`, `Discovery` (UDP packets), `LanAddresses`, `AppVersion`, `AppIcon`, `ConfigLoader`, `MuLawCodec`, `VoiceQos`, `PlayerColor`, `BoardGeometry` |
| `server/` | `com.ludorooms.server` (+ `.game`) | `ChatServer` (main: window, or `--nogui`), `LanHost` (the server inside the app), `DiscoveryResponder`, `ServerWindow`, `ClientHandler` (one session and its commands), `ClientConnection` (socket IO, outbound queue), `Room`, `RoomManager`, `VoiceRelay`, `ServerLimits`; game logic in `game/` (`GameRoom`, `RuleEngine`, `GameTimers`, `Dice`) |
| `client/` | `com.ludorooms.client` (+ `.ui`) | `ChatClient` (main: GUI, or `--cli`), `ServerConnection`, `DiscoveryBrowser` + `GameList`, `VoiceClient` and audio; the Swing screens (Home, Join a Game, Waiting Room, Game) and the board painting in `ui/` |

The client module depends on the server module, because Host a Game runs the server in the
same process.

## How the parts connect

```text
 Client (each player)                                   Server (host's app or dedicated)
 ---------------------                                  --------------------------------
 Swing panels <- UiEventBus <- ServerConnection  --TCP 5000, "CMD|a|b" lines-->  ChatServer
                                                                                  ClientHandler (1 per client)
 MainFrame -> VoiceClient --UDP 5001 [token|seq|audio]-->  VoiceRelay            Room -> GameRoom -> RuleEngine
 JoinGamePanel -> DiscoveryBrowser --UDP 5002 broadcast--> DiscoveryResponder
```

- **Host a Game:** `MainFrame.hostGame` starts `LanHost` (TCP 5000 / UDP 5001, else 5010/5011
  and so on; discovery on UDP 5002) and connects to `127.0.0.1` like any other player.
- **Join a Game:** `DiscoveryBrowser` broadcasts a query every 2 s and lists the replies; a
  typed IP works too. Then `NICK|name|version`, `ROOMS`, and `JOIN|code` (or `CREATE|4` on an
  empty dedicated server). Players must run the same `AppVersion`.
- **The server decides everything about the game.** Clients send `ROLL_DICE` and
  `MOVE_PAWN|<pawnId>` and draw what the server broadcasts. No rule decisions on the client.
- **Voice:** the client gets a secret token over TCP (`VOICE_READY`), sends a "hello" so the
  relay learns its UDP address (only from the IP of its TCP connection), then audio frames.
  The relay forwards each frame to the other voice members of the room, with the token
  swapped for the sender's public speaker id.

## Protocol

One UTF-8 line per message, at most 512 bytes, fields separated by `|`
(`Protocol.SEPARATOR`). Parse with `split(Protocol.SEPARATOR_REGEX, -1)` and check the length.
User text goes through `Protocol.sanitizeText` (no `|` or newlines, chat cut to 200 chars).
All commands and their formats are in `shared/.../Protocol.java`.

| Client to server | |
|---|---|
| `NICK\|name[\|version]` | Register a nickname (2-16 of `a-z A-Z 0-9 _ -`, unique ignoring case) |
| `ROOMS`, `CREATE[\|max]`, `JOIN\|code`, `LEAVE`, `LIST`, `KICK\|nick` | Rooms |
| `CHAT\|text` | Room chat (rate-limited) |
| `VOICE_REGISTER` | Ask for a voice token and the UDP port |
| `START_GAME`, `ROLL_DICE`, `MOVE_PAWN\|pawnId` | Game |
| `PING`, `QUIT` | Connection |

| Server to client | |
|---|---|
| `OK`, `ERR`, `SYSTEM` | Replies and notices (the client's `GameNotices` matches the `SYSTEM` wording) |
| `ROOMS`, `ROOM_CREATED`, `ROOM_JOINED`, `MEMBER_JOINED`, `MEMBER_LEFT`, `HOST_CHANGED`, `KICKED`, `MEMBERS` | Rooms |
| `CHAT\|nick\|HH:mm:ss\|text` | Chat |
| `VOICE_READY\|token\|udpPort`, `VOICE_USERS\|speakerId:nick,...` | Voice |
| `GAME_STARTED`, `TURN_CHANGED`, `DICE_RESULT`, `VALID_MOVES`, `PAWN_MOVED`, `PAWN_CAPTURED`, `PLAYER_FINISHED`, `GAME_OVER`, `TEST_DICE` | Game events |
| `GAME_STATE` | Full snapshot for someone who joins during a match (they watch) |
| `PONG` | Heartbeat reply |

**Adding a command touches 4 places:**
1. A `CMD_*` constant in `Protocol`, with a comment showing its format.
2. The `ClientHandler` switch (server) and/or the `GameRoom` broadcast.
3. `ServerConnection.processIncomingMessage` (client).
4. A default method in `UiEventListener`, plus the panels that need it.

## Threading

Server:
- One virtual thread per client, plus a writer thread per client (`ClientConnection`).
- Locks are `ReentrantLock`, never `synchronized`: virtual threads get pinned on monitors.
  `NoMonitorLocksTest` checks this.
- Lock order is always handler, then room, then game. `sendMessage` only queues, so it's safe
  under any lock; never add blocking IO to it.
- Another client's state is only changed under that client's own lock (see
  `ClientHandler.onKicked`).
- Every game's turn timer runs on one scheduler, `GameTimers`, owned by `ChatServer`.

Client:
- Network and audio run on their own threads. **All Swing updates go through
  `UiEventBus.post(...)`**; never touch Swing from those threads.
- Panels that react to server events implement `UiEventListener` and are added to the bus in
  `MainFrame.connect()`.
- Game events that arrive while the die is rolling wait in `GamePanel.afterDice`.

## Game model

These must stay the same in shared, server and client code:

- Colors in order RED, GREEN, YELLOW, BLUE, clockwise; track start offsets 0 / 13 / 26 / 39.
- Seats come from `PlayerColor.seatsFor`: 2 players are RED and YELLOW (opposite corners).
- Pawn ids are `COLOR-i` (`RED-0` to `BLUE-3`) and are part of the protocol.
- Steps: 0 = yard, 1-51 = track, 52-57 = home column, 58 = finished.
- Track cell = `(startOffset + steps - 1) % 52`.
- Safe squares `{0, 8, 13, 21, 26, 34, 39, 47}` (starts and stars): no capture there, and
  only there may two of your own pawns share a square.

### Rule audit

Keep this table and its tests up to date when a rule changes.

| Rule | Where | Test |
|---|---|---|
| Need a 6 to leave the yard | `RuleEngine.isMoveLegal` | `RuleEngineTest.testLeavingYardNeedsSix` |
| Leaving lands on own start square | `RuleEngine.applyMove`, `PlayerColor.startOffset` | `RuleAuditTest.testLeavingYardLandsOnOwnStart` |
| Extra turn on 6 / capture / reaching home | `RuleEngine.applyMove`, `GameRoom.doMove` | `RuleEngineTest.testLeavingYardNeedsSix`, `testCaptureSendsPawnToYardAndGrantsExtraTurn`, `testExactRollRequiredToFinish` |
| Three 6s lose the turn | `GameRoom.handleRoll` | `GameRoomTest.testThreeSixesForfeitsTurn`, `testTimeoutClearsTheSixesInARow` |
| Clockwise along own path into own home column | `BoardGeometry` | `RuleAuditTest.testPathIsClockwiseIntoOwnHomeColumn` |
| Exact roll to finish | `RuleEngine.isMoveLegal` | `RuleEngineTest.testExactRollRequiredToFinish` |
| Finished pawns can't be moved | `RuleEngine.isMoveLegal` | `RuleAuditTest.testFinishedTokenCannotMove` |
| Capture only on non-safe squares; captured pawn to its yard | `RuleEngine.applyMove` | `RuleEngineTest.testCaptureSendsPawnToYardAndGrantsExtraTurn`, `testSafeCellBlocksCapture` |
| Start and star squares are safe | `BoardGeometry.SAFE_CELLS` | `RuleAuditTest.testStartsAndStarsAreSafe` |
| Two opponent pawns on a normal square: both captured | `RuleEngine.applyMove` | `RuleAuditTest.testTwoOpponentTokensBothCaptured` |
| Own pawn blocks a normal square | `RuleEngine.isBlockedByOwnToken` | `RuleAuditTest.testOwnTokenBlocksNormalSquare` |
| Own pawns may share a star | same | `RuleAuditTest.testOwnTokensShareStar` |
| Own pawns may share a start square | same | `RuleAuditTest.testOwnTokensShareStart` |
| Own pawn blocks a home column square | same | `RuleAuditTest.testOwnTokenBlocksHomeColumn` |
| Final home holds all 4 | same | `RuleAuditTest.testFinalHomeHoldsFour` |
| Opponents still captured on normal squares, share safe ones | `RuleEngine.applyMove` | `RuleAuditTest.testOpponentsStillCapturedAndShareSafe` |
| Only the current player can roll and move | `GameRoom.handleRoll`, `handleMove` | `RuleAuditTest.testServerRejectsOutOfTurnActions` |
| Blocked move rejected; no legal move passes the turn | `GameRoom.handleMove`, `handleRoll` | `RuleAuditTest.testBlockedMoveRejectedAndAutoPass`, `GameRoomTest.testNoLegalMovesAutoPassesTurn` |
| Opposite seats for 2 players, clockwise turns | `PlayerColor.seatsFor`, `GameRoom.startMatch` | `GameSeatingTest`, `PlayerColorTest` |
| Rankings: finished players sit out, last one ranked | `GameRoom.doMove`, `advanceTurn`, `endWithRanking` | `GameRankingTest` |
| 15 s turn timer | `GameRoom.DEFAULT_TURN_TIMEOUT_SECONDS`, `config.properties` | `GameRoomTest.testDefaultTurnIsFifteenSeconds` |
| Time up skips the turn: no roll, no move, extra turn lost | `GameRoom.handleTurnTimeout` | `GameRoomTest.testTimeoutBeforeRollingSkipsTheTurn`, `testTimeoutAfterRollingSkipsTheMoveAndTheExtraTurn` |

## UI conventions

- Colors, fonts and animation timings come from `UiTheme`. No emoji: they render as boxes on
  Windows. Icons are painted in `Icons`.
- Use `ThemedButtonUI`, `ConfirmDialog` (never `JOptionPane`), `ChatView` / `ChatInputRow`.
- Dark text (`UiTheme.TEXT_ON_PLAYER`) on player colors.

## Tests

```bash
./mvnw clean test          # Windows: .\mvnw.cmd clean test
```

- Socket tests use `TestServer` (a real server on a free port, so they run next to a server
  on 5000) and `TestClient`. Wait for a specific message or use `TestClient.await`; never
  `Thread.sleep`.
- Connection, wrong-room-code and chat limits are config keys (`ServerLimits`); the per-IP
  connection cap skips loopback.
- CI (`.github/workflows/ci.yml`) runs the tests on Windows for every push and pull request.
  `release.yml` builds the downloads for `v*` tags.
