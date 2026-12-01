import os
import sys
from reportlab.lib.pagesizes import A4
from reportlab.lib import colors
from reportlab.platypus import (
    SimpleDocTemplate, Paragraph, Spacer, Table, TableStyle, PageBreak, KeepTogether, HRFlowable, Image as RLImage
)
from reportlab.lib.styles import getSampleStyleSheet, ParagraphStyle
from reportlab.pdfgen import canvas

class NumberedCanvas(canvas.Canvas):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        self._saved_page_states = []

    def showPage(self):
        self._saved_page_states.append(dict(self.__dict__))
        self._startPage()

    def save(self):
        num_pages = len(self._saved_page_states)
        for state in self._saved_page_states:
            self.__dict__.update(state)
            self.draw_page_decorations(num_pages)
            super().showPage()
        super().save()

    def draw_page_decorations(self, page_count):
        if self._pageNumber > 1:
            self.saveState()
            # Header
            self.setFont('Helvetica-Bold', 8)
            self.setFillColor(colors.HexColor('#1F4E79'))
            self.drawString(40, 815, "AADUKALAM (LUDO ROOMS)")
            self.setFont('Helvetica', 8)
            self.setFillColor(colors.HexColor('#555555'))
            self.drawRightString(595 - 40, 815, "Client-Side Architecture Revision Guide")
            self.setStrokeColor(colors.HexColor('#D0D7DE'))
            self.setLineWidth(0.75)
            self.line(40, 807, 595 - 40, 807)

            # Footer
            self.line(40, 38, 595 - 40, 38)
            self.drawString(40, 26, "Java 21 | Swing GUI | Sockets TCP 5000 & UDP 5001/5002")
            self.drawRightString(595 - 40, 26, f"Page {self._pageNumber} of {page_count}")
            self.restoreState()

def create_client_pdf(output_pdf_path):
    doc = SimpleDocTemplate(
        output_pdf_path,
        pagesize=A4,
        leftMargin=40,
        rightMargin=40,
        topMargin=46,
        bottomMargin=46
    )

    styles = getSampleStyleSheet()

    # Custom styles
    primary = colors.HexColor('#1F4E79')    # Deep Navy
    secondary = colors.HexColor('#2E75B6')  # Steel Blue
    dark_neutral = colors.HexColor('#24292F')
    light_bg = colors.HexColor('#F6F8FA')
    border_color = colors.HexColor('#D0D7DE')
    accent_green = colors.HexColor('#1A7F37')
    accent_gold = colors.HexColor('#B5720A')

    styles.add(ParagraphStyle(
        name='CoverInst',
        fontName='Helvetica-Bold',
        fontSize=15,
        leading=18,
        textColor=primary,
        alignment=1
    ))
    styles.add(ParagraphStyle(
        name='CoverInstSub',
        fontName='Helvetica',
        fontSize=11,
        leading=14,
        textColor=colors.HexColor('#57606A'),
        alignment=1
    ))
    styles.add(ParagraphStyle(
        name='CoverTitle',
        fontName='Helvetica-Bold',
        fontSize=28,
        leading=32,
        textColor=primary,
        alignment=1
    ))
    styles.add(ParagraphStyle(
        name='CoverSub',
        fontName='Helvetica-Bold',
        fontSize=14,
        leading=18,
        textColor=secondary,
        alignment=1
    ))
    styles.add(ParagraphStyle(
        name='CoverDesc',
        fontName='Helvetica',
        fontSize=11,
        leading=15,
        textColor=colors.HexColor('#333333'),
        alignment=1
    ))

    styles.add(ParagraphStyle(
        name='SecHeading',
        fontName='Helvetica-Bold',
        fontSize=16,
        leading=20,
        textColor=primary,
        spaceBefore=14,
        spaceAfter=6,
        keepWithNext=True
    ))
    styles.add(ParagraphStyle(
        name='SubHeading',
        fontName='Helvetica-Bold',
        fontSize=12,
        leading=15,
        textColor=secondary,
        spaceBefore=10,
        spaceAfter=4,
        keepWithNext=True
    ))
    styles.add(ParagraphStyle(
        name='BodyCustom',
        fontName='Helvetica',
        fontSize=9.5,
        leading=13,
        textColor=dark_neutral,
        spaceAfter=5
    ))
    styles.add(ParagraphStyle(
        name='BodyBold',
        fontName='Helvetica-Bold',
        fontSize=9.5,
        leading=13,
        textColor=dark_neutral,
        spaceAfter=5
    ))
    styles.add(ParagraphStyle(
        name='BulletItem',
        fontName='Helvetica',
        fontSize=9.5,
        leading=13,
        textColor=dark_neutral,
        leftIndent=12,
        firstLineIndent=-8,
        spaceAfter=3
    ))
    styles.add(ParagraphStyle(
        name='CodeInline',
        fontName='Courier-Bold',
        fontSize=8.5,
        leading=11,
        textColor=colors.HexColor('#9A0515')
    ))
    styles.add(ParagraphStyle(
        name='TableHdr',
        fontName='Helvetica-Bold',
        fontSize=9,
        leading=11,
        textColor=colors.white
    ))
    styles.add(ParagraphStyle(
        name='TableTxt',
        fontName='Helvetica',
        fontSize=8.5,
        leading=11,
        textColor=dark_neutral
    ))
    styles.add(ParagraphStyle(
        name='TableTxtBold',
        fontName='Helvetica-Bold',
        fontSize=8.5,
        leading=11,
        textColor=primary
    ))
    styles.add(ParagraphStyle(
        name='CalloutText',
        fontName='Helvetica-Oblique',
        fontSize=9.5,
        leading=13,
        textColor=colors.HexColor('#0550AE')
    ))

    story = []

    # ================= COVER PAGE =================
    story.append(Spacer(1, 20))
    story.append(Paragraph("PONDICHERRY UNIVERSITY", styles['CoverInst']))
    story.append(Paragraph("School of Engineering and Technology", styles['CoverInstSub']))
    story.append(Spacer(1, 40))

    story.append(Paragraph("AADUKALAM", styles['CoverTitle']))
    story.append(Spacer(1, 6))
    story.append(Paragraph("LAN MULTIPLAYER LUDO PLATFORM", styles['CoverSub']))
    story.append(Spacer(1, 15))

    # Decorative line
    story.append(HRFlowable(width="60%", thickness=2, color=secondary, spaceAfter=20, spaceBefore=5))

    story.append(Paragraph("CLIENT-SIDE ARCHITECTURE REVISION GUIDE", styles['CoverSub']))
    story.append(Spacer(1, 8))
    story.append(Paragraph("Comprehensive Technical Breakdown for Project Presentation & Viva Voce", styles['CoverDesc']))
    story.append(Spacer(1, 12))
    story.append(Paragraph("<b>Version:</b> 1.0.3 &nbsp;|&nbsp; <b>Tech:</b> Java 21, Swing GUI, Custom Sockets, UDP Voice", styles['CoverDesc']))

    story.append(Spacer(1, 50))

    # Presentation Summary Card
    cheat_data = [
        [Paragraph("<b>QUICK PRESENTATION ELEVATOR PITCH</b>", styles['TableHdr'])],
        [Paragraph(
            "<i>\"Aadukalam is a pure Java 21 desktop multiplayer Ludo application. On the client side, it features an "
            "authoritative event-driven architecture with zero heavy frameworks. It uses Swing for custom hardware-accelerated "
            "graphics, a multi-threaded TCP client (Port 5000) for synchronized room and game events, a UDP voice engine "
            "(Port 5001) for low-latency push-to-talk voice, and local UDP broadcast discovery (Port 5002) for frictionless "
            "LAN room joining without requiring cloud infrastructure.\"</i>", styles['TableTxt']
        )]
    ]
    t_cheat = Table(cheat_data, colWidths=[515])
    t_cheat.setStyle(TableStyle([
        ('BACKGROUND', (0, 0), (-1, 0), primary),
        ('BACKGROUND', (0, 1), (-1, 1), light_bg),
        ('BOX', (0, 0), (-1, -1), 1, primary),
        ('TOPPADDING', (0, 0), (-1, -1), 8),
        ('BOTTOMPADDING', (0, 0), (-1, -1), 8),
        ('LEFTPADDING', (0, 0), (-1, -1), 12),
        ('RIGHTPADDING', (0, 0), (-1, -1), 12),
    ]))
    story.append(t_cheat)

    story.append(Spacer(1, 40))
    story.append(Paragraph("Submitted as Project Presentation & Technical Reference<br/>Academic Year 2026", styles['CoverDesc']))
    story.append(PageBreak())

    # ================= TOP 5 VIVA QUESTIONS =================
    story.append(Paragraph("1. Top 5 Presentation / Viva Questions & Winning Answers", styles['SecHeading']))
    story.append(HRFlowable(width="100%", thickness=1, color=border_color, spaceAfter=10))

    q_data = [
        [
            Paragraph("<b>#</b>", styles['TableHdr']),
            Paragraph("<b>Presentation / Viva Question</b>", styles['TableHdr']),
            Paragraph("<b>Exact Technical Answer to Give</b>", styles['TableHdr'])
        ],
        [
            Paragraph("<b>Q1</b>", styles['TableTxtBold']),
            Paragraph("<b>How does the client ensure thread safety between network events and Swing UI?</b>", styles['TableTxtBold']),
            Paragraph("Swing components must only be modified on the Event Dispatch Thread (EDT). The client uses <b>UiEventBus</b>. When background socket threads receive events, they post through <code>SwingUtilities.invokeLater()</code>, preventing race conditions and UI freezes.", styles['TableTxt'])
        ],
        [
            Paragraph("<b>Q2</b>", styles['TableTxtBold']),
            Paragraph("<b>Is game logic validated on the client or server?</b>", styles['TableTxtBold']),
            Paragraph("<b>100% Server-Authoritative.</b> The client never computes pawn moves, dice numbers, or captures. The client merely presents legal choices highlighted by the server (<code>VALID_MOVES</code>) and displays confirmed animations (<code>PAWN_MOVED</code>).", styles['TableTxt'])
        ],
        [
            Paragraph("<b>Q3</b>", styles['TableTxtBold']),
            Paragraph("<b>How does 'Host a Game' work if there is no cloud server?</b>", styles['TableTxtBold']),
            Paragraph("The client embeds the server via <b>LanHost</b>. When the user clicks 'Host', an in-process server is launched in the background, and the host's client connects to <code>127.0.0.1:5000</code> just like a remote player.", styles['TableTxt'])
        ],
        [
            Paragraph("<b>Q4</b>", styles['TableTxtBold']),
            Paragraph("<b>How does push-to-talk voice work without high network lag?</b>", styles['TableTxtBold']),
            Paragraph("Voice bypasses TCP and runs over <b>UDP (Port 5001)</b>. <code>AudioCapture</code> samples 16 kHz PCM in 20 ms frames (640 bytes). The server's <code>VoiceRelay</code> forwards frames, and client <code>JitterBuffer</code> buffers packets to eliminate jitter.", styles['TableTxt'])
        ],
        [
            Paragraph("<b>Q5</b>", styles['TableTxtBold']),
            Paragraph("<b>How do friends discover LAN games without typing IP addresses?</b>", styles['TableTxtBold']),
            Paragraph("<code>DiscoveryBrowser</code> sends UDP broadcast queries on <b>Port 5002</b> every 2 seconds. Any hosting machine responds with room code, host nickname, and player count, auto-populating the 'Join Game' list.", styles['TableTxt'])
        ],
    ]
    t_q = Table(q_data, colWidths=[25, 180, 310])
    t_q.setStyle(TableStyle([
        ('BACKGROUND', (0, 0), (-1, 0), primary),
        ('GRID', (0, 0), (-1, -1), 0.5, border_color),
        ('TOPPADDING', (0, 0), (-1, -1), 5),
        ('BOTTOMPADDING', (0, 0), (-1, -1), 5),
        ('LEFTPADDING', (0, 0), (-1, -1), 6),
        ('RIGHTPADDING', (0, 0), (-1, -1), 6),
        ('ROWBACKGROUNDS', (0, 1), (-1, -1), [colors.white, light_bg]),
        ('VALIGN', (0, 0), (-1, -1), 'TOP'),
    ]))
    story.append(t_q)

    story.append(Spacer(1, 14))

    # ================= ARCHITECTURE DIAGRAM =================
    story.append(Paragraph("2. Client Architecture Overview Diagram", styles['SecHeading']))
    story.append(HRFlowable(width="100%", thickness=1, color=border_color, spaceAfter=8))

    img_path = 'docs/architecture.png'
    if os.path.exists(img_path):
        story.append(RLImage(img_path, width=515, height=263))
        story.append(Spacer(1, 4))
        story.append(Paragraph("<i>Figure 1: Full System Architecture — Client Layer (Blue), Network Ports (Orange), Server Layer (Green).</i>", styles['BodyCustom']))

    story.append(PageBreak())

    # ================= COMPLETE DIRECTORY BREAKDOWN =================
    story.append(Paragraph("3. Complete Catalog of All 47 Client-Side Files", styles['SecHeading']))
    story.append(Paragraph("Every single file in <code>client/src/main/java</code> categorized by subsystem:", styles['BodyCustom']))
    story.append(HRFlowable(width="100%", thickness=1, color=border_color, spaceAfter=8))

    # Helper function for tables
    def build_file_table(file_list):
        data = [[Paragraph("<b>File Name</b>", styles['TableHdr']), Paragraph("<b>Core Purpose & Role in Application</b>", styles['TableHdr'])]]
        for name, desc in file_list:
            data.append([
                Paragraph(f"<b>{name}</b>", styles['TableTxtBold']),
                Paragraph(desc, styles['TableTxt'])
            ])
        t = Table(data, colWidths=[150, 365])
        t.setStyle(TableStyle([
            ('BACKGROUND', (0, 0), (-1, 0), primary),
            ('GRID', (0, 0), (-1, -1), 0.5, border_color),
            ('TOPPADDING', (0, 0), (-1, -1), 4),
            ('BOTTOMPADDING', (0, 0), (-1, -1), 4),
            ('LEFTPADDING', (0, 0), (-1, -1), 6),
            ('RIGHTPADDING', (0, 0), (-1, -1), 6),
            ('ROWBACKGROUNDS', (0, 1), (-1, -1), [colors.white, light_bg]),
            ('VALIGN', (0, 0), (-1, -1), 'TOP'),
        ]))
        return t

    # Group A
    story.append(Paragraph("Group A: Application Bootstrap & Terminal Mode", styles['SubHeading']))
    group_a = [
        ("ChatClient.java", "Main entry point (<code>main()</code>). Determines whether to launch the Swing desktop window or the terminal console client based on the <code>--cli</code> command-line argument."),
        ("CommandParser.java", "Translates slash commands in terminal mode (e.g., <code>/create</code>, <code>/join</code>, <code>/kick</code>, <code>/mic on</code>) into standard wire protocol commands for the server.")
    ]
    story.append(build_file_table(group_a))
    story.append(Spacer(1, 8))

    # Group B
    story.append(Paragraph("Group B: Preferences & Sound Synthesis", styles['SubHeading']))
    group_b = [
        ("ClientPrefs.java", "Saves local user preferences (last used nickname, reduced motion setting, mute/deafen states) persistently using Java's built-in Preferences API."),
        ("SoundEffects.java", "Procedural sound generator. Generates mathematical sine/square audio waveforms in memory for dice rolls, pawn moves, captures, victory fanfare, and turn notifications without external audio assets.")
    ]
    story.append(build_file_table(group_b))
    story.append(Spacer(1, 8))

    # Group C
    story.append(Paragraph("Group C: Network Sockets & LAN Discovery", styles['SubHeading']))
    group_c = [
        ("ServerConnection.java", "TCP Socket manager (Port 5000). Runs a dedicated reader thread for incoming server events, sends client requests, and emits a periodic PING heartbeat every 10 seconds."),
        ("DiscoveryBrowser.java", "UDP Broadcast discovery client (Port 5002). Periodically broadcasts query packets every 2s to detect active LAN games on the local Wi-Fi subnet."),
        ("GameList.java", "Thread-safe cache of discovered active games. Automatically expires and removes stale rooms if they stop responding after 4–5 seconds.")
    ]
    story.append(build_file_table(group_c))
    story.append(Spacer(1, 8))

    # Group D
    story.append(Paragraph("Group D: Real-Time Voice Engine (UDP 5001)", styles['SubHeading']))
    group_d = [
        ("VoiceClient.java", "Top-level voice orchestrator. Coordinates audio capture, UDP packet transmission to VoiceRelay, packet reception, and jitter-buffered speaker playback."),
        ("AudioCapture.java", "Microphone reader. Opens Java TargetDataLine at 16 kHz 16-bit mono PCM and slices audio into 20 ms frames (640 bytes)."),
        ("AudioPlayback.java", "Speaker output. Mixes audio frames from multiple active speakers received through the jitter buffer and outputs to SourceDataLine."),
        ("JitterBuffer.java", "Network jitter smoothing queue. Reorders out-of-sequence UDP packets and provides a 40–60 ms cushion against Wi-Fi delays."),
        ("NoiseGate.java", "Suppresses background microphone hiss/fan noise by checking dBFS volume thresholds (-48 dBFS default)."),
        ("TalkFades.java", "Applies smooth volume fade-in and fade-out curves to push-to-talk transitions to prevent audible clicks/pops."),
        ("Pcm.java", "Low-level audio byte math utility for converting between byte arrays and 16-bit PCM samples with saturation clipping."),
        ("VoiceStats.java", "Calculates network audio diagnostics including round-trip latency, jitter, buffer depth, and dropped packet count.")
    ]
    story.append(build_file_table(group_d))

    story.append(PageBreak())

    # Group E
    story.append(Paragraph("Group E: UI Foundations, Event Bus & Theming", styles['SubHeading']))
    group_e = [
        ("UiEventBus.java", "Critical thread-bridge. Safely dispatches background socket events onto the Swing Event Dispatch Thread (EDT) via <code>SwingUtilities.invokeLater()</code>."),
        ("UiEventListener.java", "Interface defining all client UI event callbacks (<code>onTurnChanged</code>, <code>onDiceRolled</code>, <code>onPawnMoved</code>, <code>onPawnCaptured</code>, etc.)."),
        ("UiTheme.java", "Central design system constants: Dark Slate color palette (#0F172A, #1E293B), Accent Gold (#F59E0B), pawn colors, typography, borders, and margins."),
        ("AnimationGate.java", "Accessibility and performance controller. Skips or simplifies heavy animations when 'Reduced Motion' is enabled in preferences."),
        ("CardBorder.java", "Custom Swing border rendering modern rounded corners and drop shadows for cards."),
        ("FieldBorder.java", "Custom input field border that illuminates with an accent ring when the text box receives focus."),
        ("ThemedButtonUI.java", "Custom button UI replacing default grey OS styling with sleek pill-shaped hover and click animations."),
        ("ThemedScrollBarUI.java", "Modern translucent scrollbar styling for the chat and game list."),
        ("Icons.java", "Pure Java2D vector icon generator (mic, speaker, crown, kick, stars) requiring zero image files."),
        ("IconButton.java", "Compact button widget combining Icons.java vector paths with hover effects and tooltips.")
    ]
    story.append(build_file_table(group_e))
    story.append(Spacer(1, 8))

    # Group F
    story.append(Paragraph("Group F: Top-Level Window & Major Screens", styles['SubHeading']))
    group_f = [
        ("MainFrame.java", "Primary JFrame window holding a CardLayout with 4 screens: HOME, JOIN, WAITING, and GAME. Manages server lifecycle for Host-a-Game."),
        ("HomePanel.java", "Welcome screen. Allows the user to enter their nickname and choose between 'Host a Game' and 'Join a Game'."),
        ("JoinGamePanel.java", "Lobby browser screen. Lists LAN games discovered on UDP 5002 with player count, room code, and a manual IP input fallback."),
        ("WaitingRoomPanel.java", "Pre-game staging room. Shows connected members, kick controls for host, chat panel, push-to-talk, and host 'Start Game' button."),
        ("GamePanel.java", "Main match screen. Coordinates the board area, player status cards, dice roller view, and live in-game chat drawer.")
    ]
    story.append(build_file_table(group_f))
    story.append(Spacer(1, 8))

    # Group G
    story.append(Paragraph("Group G: Ludo Board & Gameplay Components", styles['SubHeading']))
    group_g = [
        ("GameBoardPanel.java", "Composite container layout placing BoardArea in the center with 4 PlayerCards positioned at their respective color corners."),
        ("BoardArea.java", "Interactive canvas handling mouse clicks on pawns, key shortcuts (1–4), and highlighting valid pawns with gold rings."),
        ("BoardRenderer.java", "Graphics2D rendering engine. Paints the 15x15 board, safe star tiles, home columns, finish triangles, and smooth pawn movement animations."),
        ("PlayerCard.java", "Player status card showing nickname, turn timer bar, speaking audio waves, finish placement badge, and local mute button."),
        ("DiceView.java", "Interactive 3D-styled dice component that glows on your turn, triggers roll on click or 'R', and animates the 1.4-second tumbling roll.")
    ]
    story.append(build_file_table(group_g))

    story.append(PageBreak())

    # Group H
    story.append(Paragraph("Group H: Chat, Dialogs, Overlays & Notifications", styles['SubHeading']))
    group_h = [
        ("ChatView.java", "Scrollable text chat container displaying timestamps, sender badges, and room chat history."),
        ("ChatInputRow.java", "Message input bar with character counter (max 200 chars). Pressing Enter transmits message to TCP server."),
        ("BoardToasts.java", "Floating animated overlay banners above the board announcing rolls, captures, and triple-six forfeits."),
        ("ToastStrip.java", "Bottom-anchored notification strip for system warnings (e.g., 'Connection lost')."),
        ("GameNotices.java", "Header status bar displaying current game phase (e.g., 'Waiting for Bob to roll...', 'TEST DICE ACTIVE')."),
        ("GameHeader.java", "Top navigation bar during gameplay containing room code, connection indicator, audio controls, and chat drawer toggle."),
        ("GameOverDialog.java", "Podium modal displayed at match completion showing 1st, 2nd, 3rd places and the 'Back to Room' rematch button."),
        ("ConfirmDialog.java", "Modal confirmation dialog warning the user before leaving a room or ending a hosted match."),
        ("PushToTalk.java", "Global keyboard hook intercepting Spacebar to activate/deactivate VoiceClient audio streaming."),
        ("VoiceStatsOverlay.java", "Debug HUD overlay (toggled with F3) displaying live round-trip latency, packet loss, and jitter buffer health."),
        ("MemberCellRenderer.java", "Custom Swing cell renderer for player rows in the waiting room list showing host crowns and kick icons."),
        ("HeaderBrand.java", "Vector brand bar displaying the styled Aadukalam title banner.")
    ]
    story.append(build_file_table(group_h))

    story.append(Spacer(1, 14))

    # ================= END-TO-END EXECUTION FLOW =================
    story.append(Paragraph("4. End-to-End Client Execution Flow (Step-by-Step)", styles['SecHeading']))
    story.append(HRFlowable(width="100%", thickness=1, color=border_color, spaceAfter=8))

    steps_data = [
        [Paragraph("<b>Step</b>", styles['TableHdr']), Paragraph("<b>Phase</b>", styles['TableHdr']), Paragraph("<b>What Happens Behind the Scenes</b>", styles['TableHdr'])],
        [
            Paragraph("<b>1</b>", styles['TableTxtBold']),
            Paragraph("<b>Startup</b>", styles['TableTxtBold']),
            Paragraph("<code>ChatClient.main()</code> runs. Loads preferences via <code>ClientPrefs</code>. Dispatches <code>MainFrame</code> onto Swing EDT via <code>SwingUtilities.invokeLater()</code>.", styles['TableTxt'])
        ],
        [
            Paragraph("<b>2</b>", styles['TableTxtBold']),
            Paragraph("<b>Home Screen</b>", styles['TableTxtBold']),
            Paragraph("<code>MainFrame</code> displays <code>HomePanel</code>. User types nickname (2–16 characters). Clicks <b>Host a Game</b> or <b>Join a Game</b>.", styles['TableTxt'])
        ],
        [
            Paragraph("<b>3A</b>", styles['TableTxtBold']),
            Paragraph("<b>Host Path</b>", styles['TableTxtBold']),
            Paragraph("<code>LanHost</code> starts the embedded server in the background. <code>ServerConnection</code> connects to <code>127.0.0.1:5000</code>. Automatically sends <code>NICK</code> & <code>CREATE</code>. Switches to <code>WaitingRoomPanel</code>.", styles['TableTxt'])
        ],
        [
            Paragraph("<b>3B</b>", styles['TableTxtBold']),
            Paragraph("<b>Join Path</b>", styles['TableTxtBold']),
            Paragraph("Switches to <code>JoinGamePanel</code>. <code>DiscoveryBrowser</code> pings UDP 5002. Discovered games populate the list. Clicking 'Join' opens <code>ServerConnection</code> to host IP. Sends <code>NICK</code> & <code>JOIN</code>.", styles['TableTxt'])
        ],
        [
            Paragraph("<b>4</b>", styles['TableTxtBold']),
            Paragraph("<b>Waiting Room</b>", styles['TableTxtBold']),
            Paragraph("Players chat, test mic with <code>PushToTalk</code>. When 2–4 players join, host clicks 'Start Game'. Sends <code>START_GAME</code> to server.", styles['TableTxt'])
        ],
        [
            Paragraph("<b>5</b>", styles['TableTxtBold']),
            Paragraph("<b>Active Match</b>", styles['TableTxtBold']),
            Paragraph("Server sends <code>GAME_STARTED</code>. <code>MainFrame</code> switches to <code>GamePanel</code>. Server authoritatively broadcasts turns, rolls, and valid moves. Pawns are clicked and animated by <code>BoardRenderer</code>.", styles['TableTxt'])
        ],
        [
            Paragraph("<b>6</b>", styles['TableTxtBold']),
            Paragraph("<b>Game Over</b>", styles['TableTxtBold']),
            Paragraph("When players finish, server sends <code>GAME_OVER</code>. <code>GameOverDialog</code> shows final rankings. 'Back to Room' resets everyone to <code>WaitingRoomPanel</code> for a rematch.", styles['TableTxt'])
        ]
    ]
    t_steps = Table(steps_data, colWidths=[30, 85, 400])
    t_steps.setStyle(TableStyle([
        ('BACKGROUND', (0, 0), (-1, 0), primary),
        ('GRID', (0, 0), (-1, -1), 0.5, border_color),
        ('TOPPADDING', (0, 0), (-1, -1), 4),
        ('BOTTOMPADDING', (0, 0), (-1, -1), 4),
        ('LEFTPADDING', (0, 0), (-1, -1), 6),
        ('RIGHTPADDING', (0, 0), (-1, -1), 6),
        ('ROWBACKGROUNDS', (0, 1), (-1, -1), [colors.white, light_bg]),
        ('VALIGN', (0, 0), (-1, -1), 'TOP'),
    ]))
    story.append(t_steps)

    story.append(PageBreak())

    # ================= DATA FLOW & PROTOCOL EXAMPLES =================
    story.append(Paragraph("5. Client-Server Communication & Data Flow", styles['SecHeading']))
    story.append(HRFlowable(width="100%", thickness=1, color=border_color, spaceAfter=8))

    story.append(Paragraph("<b>Network Port Allocation:</b>", styles['BodyBold']))
    port_data = [
        [Paragraph("<b>Port</b>", styles['TableHdr']), Paragraph("<b>Protocol</b>", styles['TableHdr']), Paragraph("<b>Direction</b>", styles['TableHdr']), Paragraph("<b>Data Payload & Handling</b>", styles['TableHdr'])],
        [
            Paragraph("<b>5000</b>", styles['TableTxtBold']),
            Paragraph("TCP", styles['TableTxt']),
            Paragraph("Bidirectional", styles['TableTxt']),
            Paragraph("Room management, chat, and authoritative game events. Format: <code>COMMAND|param1|param2\\n</code>", styles['TableTxt'])
        ],
        [
            Paragraph("<b>5001</b>", styles['TableTxtBold']),
            Paragraph("UDP", styles['TableTxt']),
            Paragraph("Bidirectional", styles['TableTxt']),
            Paragraph("Push-to-talk voice frames (20 ms, 16 kHz mono PCM, 640 bytes). Prepend secret token on send, speakerId on receive.", styles['TableTxt'])
        ],
        [
            Paragraph("<b>5002</b>", styles['TableTxtBold']),
            Paragraph("UDP", styles['TableTxt']),
            Paragraph("Broadcast", styles['TableTxt']),
            Paragraph("LAN room discovery queries every 2s; host replies with room metadata.", styles['TableTxt'])
        ]
    ]
    t_ports = Table(port_data, colWidths=[40, 55, 75, 345])
    t_ports.setStyle(TableStyle([
        ('BACKGROUND', (0, 0), (-1, 0), primary),
        ('GRID', (0, 0), (-1, -1), 0.5, border_color),
        ('TOPPADDING', (0, 0), (-1, -1), 4),
        ('BOTTOMPADDING', (0, 0), (-1, -1), 4),
        ('LEFTPADDING', (0, 0), (-1, -1), 6),
        ('RIGHTPADDING', (0, 0), (-1, -1), 6),
        ('ROWBACKGROUNDS', (0, 1), (-1, -1), [colors.white, light_bg]),
        ('VALIGN', (0, 0), (-1, -1), 'TOP'),
    ]))
    story.append(t_ports)

    story.append(Spacer(1, 12))

    story.append(Paragraph("<b>Interactive Data Sequence: Rolling Dice & Moving Pawn</b>", styles['BodyBold']))
    seq_data = [
        [Paragraph("<b>Step</b>", styles['TableHdr']), Paragraph("<b>Actor</b>", styles['TableHdr']), Paragraph("<b>Network Action / Command</b>", styles['TableHdr']), Paragraph("<b>Client-Side Reaction</b>", styles['TableHdr'])],
        [
            Paragraph("1", styles['TableTxtBold']),
            Paragraph("Player", styles['TableTxt']),
            Paragraph("Clicks glowing die or presses 'R'", styles['TableTxt']),
            Paragraph("<code>DiceView</code> calls <code>ServerConnection.send(\"ROLL_DICE\")</code>.", styles['TableTxt'])
        ],
        [
            Paragraph("2", styles['TableTxtBold']),
            Paragraph("Server", styles['TableTxt']),
            Paragraph("<code>DICE_RESULT|alice|5\\n</code>", styles['TableTxt']),
            Paragraph("<code>UiEventBus</code> triggers <code>DiceView.animateRoll(5)</code>. SoundEffects plays tumbling sound.", styles['TableTxt'])
        ],
        [
            Paragraph("3", styles['TableTxtBold']),
            Paragraph("Server", styles['TableTxt']),
            Paragraph("<code>VALID_MOVES|RED-0,RED-2\\n</code>", styles['TableTxt']),
            Paragraph("<code>BoardArea</code> draws pulsating gold selection rings around RED-0 and RED-2 pawns.", styles['TableTxt'])
        ],
        [
            Paragraph("4", styles['TableTxtBold']),
            Paragraph("Player", styles['TableTxt']),
            Paragraph("Clicks pawn RED-0 (or presses '1')", styles['TableTxt']),
            Paragraph("<code>BoardArea</code> calls <code>ServerConnection.send(\"MOVE_PAWN|RED-0\")</code>.", styles['TableTxt'])
        ],
        [
            Paragraph("5", styles['TableTxtBold']),
            Paragraph("Server", styles['TableTxt']),
            Paragraph("<code>PAWN_MOVED|RED-0|15|alice\\n</code>", styles['TableTxt']),
            Paragraph("<code>BoardRenderer</code> smoothly steps pawn RED-0 across cells to step 15. SoundEffects plays wooden step.", styles['TableTxt'])
        ],
        [
            Paragraph("6", styles['TableTxtBold']),
            Paragraph("Server", styles['TableTxt']),
            Paragraph("<code>PAWN_CAPTURED|YELLOW-1|bob\\n</code>", styles['TableTxt']),
            Paragraph("YELLOW-1 animates back to yard. <code>BoardToasts</code> displays 'Captured! Extra roll for Alice!'.", styles['TableTxt'])
        ],
        [
            Paragraph("7", styles['TableTxtBold']),
            Paragraph("Server", styles['TableTxt']),
            Paragraph("<code>TURN_CHANGED|alice|15000\\n</code>", styles['TableTxt']),
            Paragraph("Alice's card countdown resets; die illuminates for extra roll.", styles['TableTxt'])
        ]
    ]
    t_seq = Table(seq_data, colWidths=[25, 55, 185, 250])
    t_seq.setStyle(TableStyle([
        ('BACKGROUND', (0, 0), (-1, 0), primary),
        ('GRID', (0, 0), (-1, -1), 0.5, border_color),
        ('TOPPADDING', (0, 0), (-1, -1), 4),
        ('BOTTOMPADDING', (0, 0), (-1, -1), 4),
        ('LEFTPADDING', (0, 0), (-1, -1), 6),
        ('RIGHTPADDING', (0, 0), (-1, -1), 6),
        ('ROWBACKGROUNDS', (0, 1), (-1, -1), [colors.white, light_bg]),
        ('VALIGN', (0, 0), (-1, -1), 'TOP'),
    ]))
    story.append(t_seq)

    story.append(Spacer(1, 16))

    # ================= CONCLUSION SUMMARY CARD =================
    final_card = [
        [Paragraph("<b>KEY TAKEAWAYS TO REMEMBER FOR YOUR PRESENTATION</b>", styles['TableHdr'])],
        [Paragraph(
            "<b>1. Strict Separation of Concerns:</b> Presentation lives in <code>ui/</code>, Networking/Audio in <code>client/</code>, Shared Geometry in <code>shared/</code>.<br/>"
            "<b>2. Zero Third-Party UI Frameworks:</b> Everything is handcrafted pure Java2D, Swing, and standard socket I/O.<br/>"
            "<b>3. Thread Boundary Integrity:</b> Sockets live on background virtual threads; UI lives exclusively on the Swing EDT via <code>UiEventBus</code>.<br/>"
            "<b>4. Complete Server Authority:</b> The client never computes game rules or dice values, making client-side tampering impossible.<br/>"
            "<b>5. Embedded Host Feature:</b> The client can seamlessly host matches locally via <code>LanHost</code> without a dedicated server process.",
            styles['TableTxt']
        )]
    ]
    t_final = Table(final_card, colWidths=[515])
    t_final.setStyle(TableStyle([
        ('BACKGROUND', (0, 0), (-1, 0), secondary),
        ('BACKGROUND', (0, 1), (-1, 1), light_bg),
        ('BOX', (0, 0), (-1, -1), 1, secondary),
        ('TOPPADDING', (0, 0), (-1, -1), 8),
        ('BOTTOMPADDING', (0, 0), (-1, -1), 8),
        ('LEFTPADDING', (0, 0), (-1, -1), 10),
        ('RIGHTPADDING', (0, 0), (-1, -1), 10),
    ]))
    story.append(t_final)

    doc.build(story, canvasmaker=NumberedCanvas)
    print("Successfully generated PDF:", output_pdf_path)

if __name__ == '__main__':
    out_pdf = 'docs/Aadukalam_Client_Architecture_Revision_Guide.pdf'
    create_client_pdf(out_pdf)
