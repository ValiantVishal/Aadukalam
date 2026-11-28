# Ludo Rooms

I built this to learn socket programming in Java: a TCP server, virtual threads,
and sending live voice over UDP. It turned into a small Ludo game you can play
with friends on the same network, with text chat and push-to-talk voice in each room.

It's plain Java 21 with Maven and no frameworks. The server keeps everything in
memory (no database, no accounts), and the client is a Swing app.

## What works

- Pick a nickname and connect, no sign-up.
- Create a private room and share its 6-character code, or join one with a code.
- Room chat and push-to-talk voice. You can mute people locally or deafen yourself.
- The host can kick people and start a game once 2-4 people are in the room.
- Ludo for 2-4 players. The server checks every move: you need a 6 to leave the
  yard, the exact roll to finish, captures send a pawn home, safe cells, extra
  turns, and three 6s in a row lose your turn. Two of your own pawns can only
  share a square if it's a start or star square. Each turn has a 15 second timer.
  If it runs out, the server rolls and moves for you.
- A terminal client (`--cli`) for rooms, chat and voice. It can't play the game.

## Screenshots

![Game screen](docs/screenshots/game.png)

| | |
| --- | --- |
| ![Home](docs/screenshots/home.png) Home | ![Lobby](docs/screenshots/lobby.png) Lobby |
| ![Create a room](docs/screenshots/create-room.png) Create a room | ![Join a room](docs/screenshots/join-room.png) Join a room |
| ![Waiting room](docs/screenshots/waiting-room.png) Waiting room | ![Kick confirmation](docs/screenshots/kick-confirm.png) Kick confirmation |
| ![Spectating](docs/screenshots/spectator.png) Spectating a match | ![Game over](docs/screenshots/game-over.png) Game over and standings |
| ![Low time](docs/screenshots/game-low-time.png) Last 5 seconds of a turn | ![Reduce motion](docs/screenshots/game-reduced-motion.png) Reduce motion on |

## Building

You need JDK 21 or newer. Maven is optional because the repo includes the wrapper.

```bash
./mvnw clean package        # macOS / Linux (run chmod +x mvnw first if needed)
.\mvnw.cmd clean package    # Windows
```

This runs the tests and builds two runnable jars:

- `server/target/server-1.0.0-SNAPSHOT.jar`
- `client/target/client-1.0.0-SNAPSHOT.jar`

Add `-DskipTests` if you just want the jars.

## Running

Start the server on one machine:

```bash
java -jar server/target/server-1.0.0-SNAPSHOT.jar
```

It listens on TCP 5000 (rooms, chat, game) and UDP 5001 (voice). It also prints
the machine's LAN addresses so you know what to type on the other computers.

Then start a client on each player's machine:

```bash
java -jar client/target/client-1.0.0-SNAPSHOT.jar          # GUI
java -jar client/target/client-1.0.0-SNAPSHOT.jar --cli    # terminal
```

To test on a single machine, start the server and two clients, and point both
clients at `127.0.0.1`.

For other machines on your network, open TCP 5000 and UDP 5001 in the server's
firewall. On Windows (run as admin):

```powershell
New-NetFirewallRule -DisplayName "LudoRooms TCP" -Direction Inbound -LocalPort 5000 -Protocol TCP -Action Allow
New-NetFirewallRule -DisplayName "LudoRooms UDP" -Direction Inbound -LocalPort 5001 -Protocol UDP -Action Allow
```

To play over the internet, I've used [Tailscale](https://tailscale.com/). Put both
machines on it and connect to the server's Tailscale IP. I wouldn't expose the
ports directly, because nothing is encrypted.

### Config

The server and client read `config.properties` from the directory you run them in.
It holds the ports, the default server host, the turn timer and the audio format.
If the file isn't there, the same values are used as defaults.

## How to play

1. Enter the server address and a nickname (2-16 letters, digits, `_` or `-`).
2. Create a room (2-4 players) or join one with a code. The host can copy the code
   from the room screen.
3. Chat, turn your mic on to talk, and wait for everyone.
4. The host presses **Start Game**. Colors go out in join order: red, green, yellow, blue.
5. On your turn, press **Roll Dice**. If you can move, the pawns you can move get a
   gold ring, so click one. If you have no legal move, the turn passes on its own.
6. The first player to get all 4 pawns home wins.

Use headphones for voice. Java's sound API has no echo cancellation.

### Terminal commands

| Command | What it does |
| --- | --- |
| `/create [max]` | Create a room (2-8, default 8) |
| `/join <code>` | Join a room |
| `/leave` | Leave the room |
| `/members` | List who's in the room |
| `/kick <name>` | Kick someone (host only) |
| `/talk`, `/mic on` | Start sending voice |
| `/stop`, `/mic off` | Stop sending voice |
| `/mute <name>`, `/unmute <name>` | Mute or unmute someone locally |
| `/deafen` | Toggle hearing everyone |
| `/help` | Show the commands |
| `/quit` | Exit |

Anything that doesn't start with `/` is sent as chat.

## Project layout

- `shared/`: protocol constants, room codes and nicknames, the µ-law codec, and
  the board layout.
- `server/`: TCP server, rooms, the UDP voice relay, and the game rules (`game/`).
- `client/`: connection and voice code, plus the Swing screens (`ui/`).

The protocol is one text line per message, with fields separated by `|`, for
example `CHAT|alice|12:00:00|hi`. All the commands are in `shared/.../Protocol.java`.

## Known limitations

- No accounts and no encryption. Anyone who can reach the server can connect,
  and the room code is the only thing keeping people out.
- Everything is in memory. Restarting the server ends all rooms and games, and
  a dropped client can't rejoin its game.
- After a game ends, everyone goes back to the lobby. There's no rematch yet.
- Someone who joins a room mid-game doesn't get the game state.
- Rooms created from the terminal client can hold up to 8 people, but only the
  first 4 get to play.
- Every player sees the current player's movable pawns highlighted. Only the
  current player's clicks count, but it's confusing.
- The microphone stays open while you're in a room, even with push-to-talk off.
  Audio is only sent while it's on.
- Voice tokens are visible to everyone in the room. Someone in your room could
  use yours to hijack your voice stream. That's fine with friends, but it's the
  first thing I'd fix.
- Voice is 8 kHz mono, so it sounds like a phone call.

## License

AGPL-3.0, see [LICENSE](LICENSE).
