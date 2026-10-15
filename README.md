# Ludo Rooms - Terminal Multiplayer Room & Live Voice System

A lightweight, terminal-based multiplayer private room application built purely in Java 21 without any external frameworks or GUI. Designed as a hands-on learning project for Java socket programming, virtual threads, and UDP voice streaming.

---

## Features

- **Guest Mode**: Instant connection by choosing a 2–16 character nickname. No registration or database required.
- **Private Rooms**: Generate unique, cryptographically secure 6-character room codes (excluding ambiguous letters/digits like `0, O, 1, I`).
- **Configurable Room Capacity**: Set room capacity from 2 to 8 members (default 8).
- **Dynamic Host Transfer**: When the host leaves or disconnects, room ownership automatically transfers to the longest-present member. Rooms are automatically deleted when empty.
- **Host Controls**: Kick misbehaving room members with `/kick <nickname>`.
- **Text Chat**: Rate-limited (max 5 messages per 10 seconds), with server-side timestamps (`HH:mm:ss`), UTF-8 line protocol injection sanitization, and room-level broadcasts.
- **Live Voice Chat**:
  - Plain UDP sockets for low-latency voice streaming.
  - 8000 Hz, 16-bit signed mono PCM audio (20 ms frames, 320 bytes).
  - Optional ITU-T G.711 µ-law compression to cut audio bandwidth in half.
  - Push-to-talk toggle (`/talk` or `/mic on`, `/stop` or `/mic off`).
  - Local controls: `/mute <nickname>`, `/unmute <nickname>`, and `/deafen` (toggle hearing everyone).
  - Audio jitter buffer (~60–100 ms) with out-of-order packet dropping and multi-speaker sample summing with clipping protection.
  - Dynamic speaking notices: shows `[voice] alice is speaking` and `[voice] alice stopped` (after 1s of silence).
- **Concurrency & Virtual Threads**:
  - TCP server spawns **one Java 21 Virtual Thread** per client connection (`Thread.ofVirtual()`).
  - Heartbeat monitor (`PING`/`PONG`) automatically disconnects clients silent for >30 seconds.
  - Dedicated UDP Voice Relay thread with fast packet routing.

---

## Module Layout

```text
Aadukalam/
  pom.xml                  Parent Maven configuration
  config.properties        Global application settings
  mvn.cmd / mvn.ps1        Local Maven wrapper scripts
  shared/                  Shared protocol definitions, codecs, and utilities
    Protocol.java          Line protocol command constants and sanitization
    RoomCodeUtil.java      Room code generation and nickname validation
    ConfigLoader.java      Hierarchical configuration loader
    MuLawCodec.java        ITU-T G.711 µ-law audio encoder/decoder
  server/                  TCP Chat & UDP Voice Relay Server
    ChatServer.java        Main server entry point (TCP Virtual Threads + UDP Relay)
    ClientHandler.java     Virtual thread worker for client TCP command processing
    Room.java              Room model with members and host migration
    RoomManager.java       Concurrent room registry
    VoiceRelay.java        UDP audio packet router & address learner
    RateLimiter.java       Sliding-window chat rate limiter
  client/                  Interactive Terminal Client
    ChatClient.java        Terminal UI loop & lifecycle coordinator
    ServerConnection.java  Async TCP reader thread & heartbeat pings
    CommandParser.java     Slash command and chat input parser
    VoiceClient.java       UDP voice transmitter & receiver
    AudioCapture.java      Microphone capture (TargetDataLine)
    AudioPlayback.java     Jitter buffer & speaker mixer (SourceDataLine)
```

---

## Prerequisites

- **Java Development Kit (JDK) 21** or higher.
  Verify with:
  ```powershell
  java -version
  ```
- **Apache Maven 3.8+** (a local wrapper `.\mvn` is included in the project root).

---

## Building the Project

Compile and package all three modules into standalone shaded JARs:

```powershell
# Using the local wrapper in PowerShell:
.\mvn clean package

# Or if maven is installed globally:
mvn clean package
```

This generates executable shaded JARs:
- `server/target/server-1.0.0-SNAPSHOT.jar`
- `client/target/client-1.0.0-SNAPSHOT.jar`

---

## Running the Application

### 1. Start the Server
In a terminal window:
```powershell
java -jar server/target/server-1.0.0-SNAPSHOT.jar
```
*The server will bind to TCP port `5000` for control/chat and UDP port `5001` for voice relay.*

### 2. Start the Terminal Client(s)
Open one or more new terminal windows:
```powershell
java -jar client/target/client-1.0.0-SNAPSHOT.jar
```

Follow the prompts:
1. **Server host**: Press Enter to accept `127.0.0.1` (or specify LAN IP).
2. **Server TCP port**: Press Enter to accept `5000`.
3. **Nickname**: Type a guest nickname (e.g. `alice`).

---

## Available Terminal Commands

| Command | Description |
| :--- | :--- |
| `/create [max]` | Create a private room (capacity 2 to 8, default 8). Generates a 6-character code. |
| `/join <CODE>` | Join an existing room with its 6-character room code. |
| `/leave` | Leave the current room. Host will pass to the oldest remaining member. |
| `/members` | List nicknames of all members currently in the room. |
| `/kick <name>` | *(Host only)* Kick a member from the room. |
| `/talk` or `/mic on` | Turn microphone ON (push-to-talk). |
| `/stop` or `/mic off` | Turn microphone OFF. |
| `/mute <name>` | Mute a specific member locally. |
| `/unmute <name>` | Unmute a previously muted member. |
| `/deafen` | Toggle hearing everyone (silence all incoming room audio). |
| `/help` | Display list of available commands. |
| `/quit` | Leave the room, unregister nickname, and exit the program. |
| `<text>` | Any line not starting with `/` is sent as a text chat message to your room. |

---

## Manual Testing Guide

### Scenario A: Testing Locally on One Machine (3 Terminals)
1. **Terminal 1 (Server)**:
   ```powershell
   java -jar server/target/server-1.0.0-SNAPSHOT.jar
   ```
2. **Terminal 2 (Client 1 - Alice)**:
   ```powershell
   java -jar client/target/client-1.0.0-SNAPSHOT.jar
   # Enter: alice
   # Type: /create 4
   # Terminal will show: [Room] Room created! Code: ABCXYZ
   ```
3. **Terminal 3 (Client 2 - Bob)**:
   ```powershell
   java -jar client/target/client-1.0.0-SNAPSHOT.jar
   # Enter: bob
   # Type: /join ABCXYZ
   ```
4. **Chat & Voice Testing**:
   - Bob types `Hello Alice!` -> Alice receives `[12:00:00] bob: Hello Alice!`.
   - Bob types `/talk` -> Alice's terminal prints `[voice] bob is speaking`.
   - Bob speaks into the microphone -> Alice hears Bob through the speaker.
   - Bob types `/stop` -> Alice's terminal prints `[voice] bob stopped`.
   - Alice types `/mute bob` -> Alice no longer hears Bob's voice.
   - Alice types `/unmute bob` -> Voice reception resumes.

---

### Scenario B: Testing Across Two Computers on the Same Local Network (LAN)
1. **Find Server IP**:
   On the host machine running the server, check its local IP address (e.g. `ipconfig` on Windows or `ifconfig` on Linux/macOS, e.g. `192.168.1.150`).
2. **Firewall Setup**:
   Ensure firewall allows inbound traffic on:
   - **TCP Port 5000** (Chat and Control)
   - **UDP Port 5001** (Live Voice Relay)
3. **Run Server**:
   ```powershell
   java -jar server/target/server-1.0.0-SNAPSHOT.jar
   ```
4. **Connect from Client Machine**:
   ```powershell
   java -jar client/target/client-1.0.0-SNAPSHOT.jar
   # Enter server host: 192.168.1.150
   # Enter server TCP port: 5000
   ```
   Both clients can now join the room code, exchange chat messages, and speak live.

---

## Known Limitations

- **Headphones Recommended**: Standard Java SE audio (`javax.sound.sampled`) does not include hardware acoustic echo cancellation (AEC). Using headphones prevents microphone feedback.
- **Unencrypted Audio & Text**: Control and audio packets are transferred in plaintext for educational simplicity.
- **Guest Nicknames**: Nicknames are ephemeral and exist only while connected; they are not authenticated against an identity provider.
