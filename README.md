# Aadukalam (Ludo Rooms)

## LAN Party Quick Start

Play Ludo with friends on the same Wi-Fi, with text chat and push-to-talk voice.
Nobody needs Java installed.

1. **Download** the latest version:
   - Windows installer: [Aadukalam-windows-setup.exe](https://github.com/ValiantVishal/Aadukalam/releases/latest/download/Aadukalam-windows-setup.exe)
   - Windows portable, no install: [Aadukalam-windows-portable.zip](https://github.com/ValiantVishal/Aadukalam/releases/latest/download/Aadukalam-windows-portable.zip).
     Unzip it and run `Aadukalam\Aadukalam.exe`.
   - Linux (Debian/Ubuntu): [Aadukalam-linux.deb](https://github.com/ValiantVishal/Aadukalam/releases/latest/download/Aadukalam-linux.deb)
   - Optional dedicated server: [Aadukalam-server.zip](https://github.com/ValiantVishal/Aadukalam/releases/latest/download/Aadukalam-server.zip)

   Older versions, and macOS when its build succeeded, are on the
   [Releases page](https://github.com/ValiantVishal/Aadukalam/releases).
2. **Windows SmartScreen:** the app isn't code-signed, so Windows may say "Windows protected
   your PC". Click **More info**, then **Run anyway**.
3. **One person clicks Host a Game** and plays too. The game runs on their PC, and their
   waiting room shows the address it's hosting on, like `192.168.1.20:5000`.
4. **Windows Firewall:** the first time you host, Windows asks whether Aadukalam may use the
   network. Tick **Private networks** and click **Allow access**. If you closed that window,
   go to Windows Security, then *Firewall & network protection*, then *Allow an app through
   firewall*, and tick Aadukalam under Private.
5. **Everyone else clicks Join a Game**, picks the host's game from the list and clicks
   **Join**. If the list stays empty, type the host's address under *Or enter the IP
   manually*.
6. The host presses **Start Game** once everyone is in.

![Home](docs/screenshots/home.png)

| | |
| --- | --- |
| ![Join a Game](docs/screenshots/join-list.png) Join a Game: games on your network | ![Waiting room](docs/screenshots/waiting-room.png) Hosting: the address, players connected, the firewall hint |

**Over the internet:** use a VPN that puts everyone on one virtual network, such as
[Tailscale](https://tailscale.com/) or [Radmin VPN](https://www.radmin-vpn.com/). The host
gives friends their VPN address (Tailscale shows `100.x.x.x`, Radmin `26.x.x.x`), and they
type it under *Or enter the IP manually* with port 5000. The list of games can't find
anything over a VPN, because broadcasts don't cross it. The waiting room shows only Wi-Fi
and Ethernet addresses, so read the VPN address from the VPN app. If friends can't connect,
check which network profile Windows gave the VPN adapter, and allow Aadukalam for that profile.

**Some Wi-Fi blocks devices from seeing each other.** College, hotel and other public
networks often do. Then neither the list nor typing the address works. Use a phone hotspot
that everyone joins.

**Privacy:** chat and voice are not encrypted. Anyone on the same network who can reach the
host can join the game. Play on networks you trust.

## What works

- **Host a Game** runs the server inside the app; the host plays, chats and talks like
  everyone else. Leaving or closing asks first, because it ends the game for everyone. If
  ports 5000/5001 are busy, it uses the next free pair (5010/5011, ...) and shows them.
- **Join a Game** finds games on your network by itself (UDP broadcast on port 5002, every
  2 s) and lists their players, version and whether a match is running. Games on another app
  version are greyed out. You can always type an address instead.
- Room chat and push-to-talk voice. You can mute people locally or deafen yourself.
- The host can kick people and start a game once 2-4 people are in the room.
- Ludo for 2-4 players. The server checks every move: you need a 6 to leave the
  yard, the exact roll to finish, captures send a pawn home, safe cells, extra
  turns, and three 6s in a row lose your turn. Two of your own pawns can only
  share a square if it's a start or star square. Each turn has a 15 second timer.
  If it runs out, the turn is skipped.
- Rankings: when someone gets all 4 pawns home they take the next place and sit
  out, and the game goes on until one player is left. With 2 players it ends at
  the first finish.
- An optional dedicated server (`AadukalamServer` zip or the server jar) with a small window:
  addresses, ports, connected players, a log and a Stop button. `--nogui` keeps it in the
  console.
- A terminal client (`--cli`) for rooms, chat and voice. It can't play the game.

## Screenshots

![Game screen](docs/screenshots/game.png)

| | |
| --- | --- |
| ![Server window](docs/screenshots/server-window.png) Dedicated server window | ![Kick confirmation](docs/screenshots/kick-confirm.png) Kick confirmation |
| ![Spectating](docs/screenshots/spectator.png) Spectating a match | ![Game over](docs/screenshots/game-over.png) Game over and ranking |
| ![Low time](docs/screenshots/game-low-time.png) Last 5 seconds of a turn | ![Reduce motion](docs/screenshots/game-reduced-motion.png) Reduce motion on |

## Building

You need JDK 21 or newer. Maven is optional because the repo includes the wrapper.

```bash
./mvnw clean package        # macOS / Linux
.\mvnw.cmd clean package    # Windows
```

This runs the tests and builds two runnable jars, named after the version in `pom.xml`
(1.0.3 here; the number changes with each release):

- `client/target/client-1.0.3.jar`: the app (it contains the server for Host a Game)
- `server/target/server-1.0.3.jar`: the standalone server

Add `-DskipTests` if you just want the jars. A running server locks its jar, so stop it
before `clean`.

The downloads (installer, portable zip, server zip, each with its own small Java runtime)
come from `packaging/build-windows.ps1`; see [packaging/README.md](packaging/README.md).
GitHub Actions runs the tests on every push and builds a release (Windows, plus a Linux
`.deb` and a macOS `.dmg`) for every `v*` tag.

## Running from the jars

```bash
java -jar client/target/client-1.0.3.jar          # the app: Host or Join
java -jar client/target/client-1.0.3.jar --cli    # terminal client
java -jar server/target/server-1.0.3.jar          # dedicated server, with its window
java -jar server/target/server-1.0.3.jar --nogui  # dedicated server, console only
```

To test on one machine, start the app twice: Host in one, Join in the other.

Ports: TCP 5000 (rooms, chat, game), UDP 5001 (voice) and UDP 5002 (finding games). The
dedicated server prints or shows this machine's LAN addresses. Joining a dedicated server
opens a room on it if there isn't one yet, and whoever opens it is the room host.

### Config

The app and the server read `config.properties` from the directory you run them in. It
holds the ports, the turn timer and the audio format. If the file isn't there, the same
values are used as defaults.

`game.dice.fixed.value` (default `0`) makes every roll the same number, for
testing. When it's set, the server prints a warning at startup and every player
sees a "TEST DICE" badge in the game, so keep it at `0` for real games. A
`-Dgame.dice.fixed.value=6` on the command line overrides the file.

## How to play

1. Type a nickname (2-16 letters, digits, `_` or `-`), then **Host a Game** or **Join a Game**.
2. Chat, turn your mic on to talk, and wait for everyone.
3. The host presses **Start Game**. The first 4 members play, seated in join order:
   2 players are red and yellow (opposite corners), 3 are red, green and yellow,
   4 use every color. Turns go clockwise. Anyone else watches.
4. Each player's card sits next to their yard. On your turn the die next to your
   card glows: click it (or press R). When it lands, the pawns you can move get a
   gold ring, so click one (or press 1-4). If you have no legal move, the turn
   passes on its own.
5. Getting all 4 pawns home gives you a place (1st, 2nd, ...). The game ends when
   only one player is left, and the last screen shows the full ranking. **Back to
   Room** keeps everyone together for a rematch.

Keyboard: hold Space to talk, R to roll, 1-4 to move a pawn, Enter to chat, Esc to
leave the chat box, M to mute the player card that has focus.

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

- `shared/`: protocol constants, room codes and nicknames, LAN discovery packets, the
  app version, the µ-law codec, and the board layout.
- `server/`: TCP server, rooms, the UDP voice relay, LAN discovery, the server window,
  `LanHost` (the server inside the app) and the game rules (`game/`).
- `client/`: connection, discovery and voice code, plus the Swing screens (`ui/`).
- `packaging/`: app icon, jpackage settings and the build scripts.

The protocol is one text line per message, with fields separated by `|`, for
example `CHAT|alice|12:00:00|hi`. All the commands are in `shared/.../Protocol.java`.
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) explains how the parts fit together, the
threading rules and the game model.

## Known limitations

- No accounts and no encryption (see Privacy above).
- Everything is in memory. When the host leaves, the game ends for everyone, and a
  dropped player can't rejoin their game.
- Someone who joins mid-game watches until the next match.
- The app isn't code-signed, hence the SmartScreen step.
- The microphone stays open while you're in a room, even with push-to-talk off.
  Audio is only sent while it's on.
- Voice is 16 kHz mono PCM (about 270 kbit/s per talking player; `audio.mulaw.enabled=true`
  halves it). Press **F3** in the app to see live voice numbers: delay, loss, jitter, buffers.

## License

© 2026 Aadukalam team. AGPL-3.0, see [LICENSE](LICENSE). The sound files are licensed
separately, see Sound credits.

## Sound credits

- Sound effects from [Pixabay](https://pixabay.com), used under the
  [Pixabay Content License](https://pixabay.com/service/license-summary/). Credit to the
  original creators.
- The sound files in `client/src/main/resources/sounds/` are **not** covered by this
  project's AGPL-3.0 license. They may only be used as part of Aadukalam, not extracted and
  redistributed on their own.
