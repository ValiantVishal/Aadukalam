# Ludo Rooms - Terminal Multiplayer Room & Live Voice System

A lightweight, terminal-based multiplayer private room application built purely in Java 21 without any external frameworks, web servers, or GUI dependencies. Designed as a hands-on learning project for Java socket programming, virtual threads, and UDP voice streaming.

---

## Features

- **Guest Mode**: Instant connection by choosing a 2–16 character nickname. No registration, accounts, or database required.
- **Private Rooms**: Generate unique, cryptographically secure 6-character room codes (excluding ambiguous letters/digits like `0, O, 1, I`).
- **Configurable Room Capacity**: Set room capacity from 2 to 8 members (default 8).
- **Dynamic Host Transfer**: When the host leaves or disconnects, room ownership automatically transfers to the longest-present member. Rooms are automatically pruned when empty.
- **Host Controls**: Kick misbehaving room members with `/kick <nickname>`.
- **Text Chat**: Rate-limited (max 5 messages per 10 seconds), with server-side timestamps (`HH:mm:ss`), UTF-8 line protocol injection sanitization, and room-level broadcasts.
- **Live Voice Chat**:
  - Plain UDP sockets for ultra-low latency voice streaming.
  - 8000 Hz, 16-bit signed mono PCM audio (20 ms frames, 320 bytes).
  - Optional ITU-T G.711 µ-law compression to cut audio bandwidth in half.
  - Push-to-talk toggle (`/talk` or `/mic on`, `/stop` or `/mic off`).
  - Local controls: `/mute <nickname>`, `/unmute <nickname>`, and `/deafen` (toggle hearing everyone).
  - Audio jitter buffer (~60–100 ms) with out-of-order packet dropping, idle-stream retention during speech pauses, and multi-speaker sample summing with clipping protection.
  - Dynamic speaking notices: shows `[voice] alice is speaking` and `[voice] alice stopped` (after 1s of silence).
- **Concurrency & Virtual Threads**:
  - TCP server spawns **one Java 21 Virtual Thread** per client connection (`Thread.ofVirtual()`).
  - Heartbeat monitor (`PING`/`PONG`) automatically disconnects clients silent for >30 seconds.
  - Dedicated UDP Voice Relay thread with automatic client socket address learning and forwarding.

---

## Module Layout

```text
Aadukalam/
  pom.xml                  Parent Maven configuration
  config.properties        Global application settings (ports, audio format)
  mvnw / mvnw.cmd          Cross-platform Maven Wrappers (no local Maven install needed)
  mvn.cmd / mvn.ps1        Local PowerShell / Batch wrapper helpers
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

## Prerequisites (Any Computer)

### 1. Java 21 or Higher
Because this project utilizes Java 21 Virtual Threads (`Thread.ofVirtual()`), Java 21 or later is strictly required.

Verify your Java version:
```bash
java -version
```
Expected output should indicate version `21` or higher (e.g., `openjdk version "21.0.x"` or `java version "25.x"`).

#### Installing Java 21 if needed:
- **Windows**:
  ```powershell
  winget install EclipseAdoptium.Temurin.21.JDK
  # or download from https://adoptium.net/
  ```
- **macOS**:
  ```bash
  brew install openjdk@21
  ```
- **Linux (Ubuntu / Debian)**:
  ```bash
  sudo apt update && sudo apt install openjdk-21-jdk -y
  ```
- **Linux (Fedora / RHEL)**:
  ```bash
  sudo dnf install java-21-openjdk-devel -y
  ```

### 2. Audio Hardware
- A functioning microphone (input) and speakers/headphones (output).
- **Tip**: Headphones are strongly recommended to prevent microphone acoustic echo/feedback, as standard Java SE (`javax.sound.sampled`) does not implement hardware echo cancellation.

---

## Building the Project

You do **not** need to manually install Apache Maven. This repository includes the official Maven Wrapper (`mvnw` and `mvnw.cmd`), which will automatically download and configure the exact Maven version required on first run.

### Option A: Building on Windows (PowerShell or Command Prompt)
Open PowerShell or Command Prompt in the project root folder:
```powershell
# Using the Maven wrapper:
.\mvnw.cmd clean package

# Or using the included powershell script:
.\mvn clean package

# (Optional: skip tests for faster build)
.\mvnw.cmd package -DskipTests
```

### Option B: Building on macOS or Linux
Open your terminal in the project root folder:
```bash
# Ensure the wrapper script has execute permissions:
chmod +x mvnw

# Build and package all modules:
./mvnw clean package

# (Optional: skip tests for faster build)
./mvnw package -DskipTests
```

### Build Artifacts
Upon a successful build, two standalone "uber/shaded" JAR files will be created containing all runtime classes and dependencies:
- **Server JAR**: `server/target/server-1.0.0-SNAPSHOT.jar`
- **Client JAR**: `client/target/client-1.0.0-SNAPSHOT.jar`

---

## Distributing to Another Computer Without Building

If the target computer already has Java 21 installed, you do not even need to install Maven or build the source code on it! You can simply copy these files to the target machine:
```text
dist-folder/
  ├── client-1.0.0-SNAPSHOT.jar   (from client/target/client-1.0.0-SNAPSHOT.jar)
  ├── server-1.0.0-SNAPSHOT.jar   (from server/target/server-1.0.0-SNAPSHOT.jar)
  └── config.properties           (from repository root, optional)
```
Then run the JAR files directly using `java -jar ...`.

---

### 1. Launching the Client (Swing GUI vs Terminal CLI)

- **Swing GUI Mode (Default)**:
  ```bash
  java -jar client/target/client-1.0.0-SNAPSHOT.jar
  ```
  *Launches the modern Java Swing GUI window with visual rooms, member list, host controls, chat, and voice toggles.*

- **Terminal CLI Mode**:
  ```bash
  java -jar client/target/client-1.0.0-SNAPSHOT.jar --cli
  ```
  *(Or `--terminal`)* Launches the interactive command-line terminal interface.

---

### 2. Single-Computer Local Testing (Quick Test)

#### Step 1: Start Server
Open Terminal 1:
```bash
java -jar server/target/server-1.0.0-SNAPSHOT.jar
```
*The server will bind to TCP port `5000` (chat/control) and UDP port `5001` (voice relay), and automatically print its local network IP addresses.*

#### Step 2: Start Client 1 (Room Host)
Open Terminal 2:
```bash
java -jar client/target/client-1.0.0-SNAPSHOT.jar
```
1. Server host `127.0.0.1`, port `5000`.
2. Enter nickname: `val`. Click **Connect to Server**.
3. In the Lobby, click **Create Private Room** and choose capacity (e.g. 4).
4. The Waiting Room will display your room code (e.g., `4MD46U`) with a **Copy Code** button.

#### Step 3: Start Client 2 (Peer)
Open Terminal 3:
```bash
java -jar client/target/client-1.0.0-SNAPSHOT.jar
```
1. Server host `127.0.0.1`, port `5000`.
2. Enter nickname: `sol`. Click **Connect to Server**.
3. In the Lobby, click **Join Existing Room** and enter code `4MD46U`.
4. Both users see live updates in the room member list, can chat, and can toggle **Mic** to talk!

---

### 2. Multi-Computer Network Testing (LAN / WiFi)

To connect between two different laptops or PCs on the same Wi-Fi / Local Network:

#### Step 1: Find the Server Machine's Local IP
On the computer running the server:
- **Windows**: Run `ipconfig` in PowerShell. Look for `IPv4 Address` under your active Wi-Fi or Ethernet adapter (e.g., `192.168.1.50`).
- **macOS**: Run `ipconfig getifaddr en0` (or `en1`).
- **Linux**: Run `hostname -I` or `ip a`.

#### Step 2: Configure Firewall on Server Machine
Ensure incoming connections to the server computer are allowed through the firewall:
- **TCP Port 5000** (Chat and room control)
- **UDP Port 5001** (Live voice relay)

*On Windows PowerShell (Run as Administrator):*
```powershell
New-NetFirewallRule -DisplayName "LudoRooms TCP" -Direction Inbound -LocalPort 5000 -Protocol TCP -Action Allow
New-NetFirewallRule -DisplayName "LudoRooms UDP" -Direction Inbound -LocalPort 5001 -Protocol UDP -Action Allow
```

#### Step 3: Start Server on Host Computer
```bash
java -jar server/target/server-1.0.0-SNAPSHOT.jar
```

#### Step 4: Connect from the Other Computer
On the second computer, start the client:
```bash
java -jar client/target/client-1.0.0-SNAPSHOT.jar
```
1. **Enter server host**: Type the Server Machine's local IP (e.g., `192.168.1.50`).
2. **Enter server TCP port**: Press Enter for `5000`.
3. Enter a nickname and join the room with `/join <CODE>`.

---

### 3. Remote / Over the Internet (e.g. Tailscale VPN)

To connect computers across different physical locations or networks without complex router port forwarding:
1. Install [Tailscale](https://tailscale.com/) (free peer-to-peer VPN) on both computers.
2. Connect both machines to the same Tailscale account.
3. Start the server on Machine A.
4. On Machine B, run the client and enter Machine A's Tailscale IP (e.g., `100.x.y.z`).

---

## Available Terminal Commands

| Command | Description |
| :--- | :--- |
| `/create [max]` | Create a private room (capacity 2 to 8, default 8). Generates a 6-character code. |
| `/join <CODE>` | Join an existing room with its 6-character room code. |
| `/leave` | Leave the current room. Host will pass to the oldest remaining member. |
| `/members` | List nicknames of all members currently in the room. |
| `/kick <name>` | *(Host only)* Kick a member from the room. |
| `/talk` or `/mic on` | Turn microphone ON (transmit voice). |
| `/stop` or `/mic off` | Turn microphone OFF (stop transmitting). |
| `/mute <name>` | Mute a specific member locally (their audio will not play). |
| `/unmute <name>` | Unmute a previously muted member. |
| `/deafen` | Toggle hearing everyone (silence all incoming room audio). |
| `/help` | Display list of available commands. |
| `/quit` | Leave room, unregister nickname, and exit the client. |
| `<text>` | Any line not starting with `/` is sent as a text chat message to your room. |

---

## Troubleshooting & FAQ

#### 1. "Microphone not accessible / Line unavailable"
- **Windows**: Go to **Settings > Privacy & security > Microphone** and ensure **"Let desktop apps access your microphone"** is turned ON.
- **macOS**: Ensure your terminal app (Terminal, iTerm2) has microphone access under **System Settings > Privacy & Security > Microphone**.
- **Linux**: Ensure your user belongs to the `audio` group (`sudo usermod -aG audio $USER`), and that PulseAudio or PipeWire ALSA plugin (`pipewire-alsa` or `pulseaudio`) is active.

#### 2. "Address already in use: bind"
- If the server crashes with this error on startup, an existing instance is already using TCP port 5000 or UDP port 5001.
- Terminate previous Java instances:
  - **Windows**: `Stop-Process -Name java -Force`
  - **macOS/Linux**: `pkill -f server-1.0.0-SNAPSHOT.jar`

#### 3. Client connects to TCP but voice cannot be heard
- Voice travels over **UDP Port 5001**. Verify that UDP port 5001 is not blocked by router isolation or firewall.
- Make sure push-to-talk is toggled ON with `/talk` (check terminal output for `[Voice] Microphone ON`).
- Check that the receiving user has not toggled `/deafen` or `/mute <speaker>`.

---

## License

This project is licensed under the terms described in the [LICENSE](file:///c:/Users/visha/OneDrive/Documents/Aadukalam/LICENSE) file.
