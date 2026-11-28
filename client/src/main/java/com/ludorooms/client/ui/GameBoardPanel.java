package com.ludorooms.client.ui;

import com.ludorooms.client.ClientPrefs;
import com.ludorooms.shared.game.BoardGeometry;
import com.ludorooms.shared.game.PlayerColor;

import javax.swing.*;
import javax.swing.Timer;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Draws the 15x15 board and the pawns. Movable pawns get a gold ring and can be clicked.
 */
public class GameBoardPanel extends JPanel {

    public static class PawnState {
        public final String id;
        public final PlayerColor color;
        public final int pawnIndex;
        public int steps;
        public float animX; // where it's drawn right now (grid units)
        public float animY;
        public float targetX;
        public float targetY;

        // walking along the track: one waypoint per cell, with a small hop between cells
        final Deque<Point2D.Float> waypoints = new ArrayDeque<>();
        float segFromX;
        float segFromY;
        float segT = 0; // 0..1 through the current hop
        // a captured pawn waits until the capturing pawn has landed, then slides home
        boolean waitForOthers = false;

        public PawnState(String id, PlayerColor color, int pawnIndex, int steps) {
            this.id = id;
            this.color = color;
            this.pawnIndex = pawnIndex;
            this.steps = steps;
            Point2D.Float pt = BoardGeometry.getCoordinates(color, pawnIndex, steps);
            this.animX = pt.x;
            this.animY = pt.y;
            this.targetX = pt.x;
            this.targetY = pt.y;
        }
    }

    private static final float HOP_SPEED = 0.2f; // fraction of a cell per 16 ms frame

    private final Map<String, PawnState> pawns = new ConcurrentHashMap<>();
    private final Set<String> validPawnIds = Collections.synchronizedSet(new HashSet<>());
    // false when it's someone else's turn: their movable pawns get a faint hint but can't be clicked
    private boolean movesClickable = false;
    private Consumer<String> pawnClickListener;
    private String hoveredPawnId = null;
    private Timer animTimer;

    // whose turn it is: their yard gets a slow pulse; the timer repaints only that yard
    private static final int PULSE_PERIOD_MS = 2400;
    private PlayerColor turnColor = null;
    private final Timer pulseTimer = new Timer(60, e -> repaintTurnYard());

    // event messages in a strip above the board (never over pawns); only the strip is repainted
    private final BoardToasts toasts = new BoardToasts();
    private boolean reduceMotion = ClientPrefs.isReduceMotion();
    private final Timer toastTimer = new Timer(40, e -> {
        boolean active = toasts.tick();
        repaint(toastStripBounds());
        if (!active) {
            ((Timer) e.getSource()).stop();
        }
    });

    // recomputed on every paint
    private float boardOriginX;
    private float boardOriginY;
    private float boardSize;
    private float cellSize;

    public GameBoardPanel() {
        setBackground(UiTheme.BG_MAIN);
        setDoubleBuffered(true);

        MouseAdapter mouseHandler = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                handleMouseMove(e.getPoint());
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                handleMouseClick(e.getPoint());
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (hoveredPawnId != null) {
                    hoveredPawnId = null;
                    setCursor(Cursor.getDefaultCursor());
                    repaint();
                }
            }
        };

        addMouseListener(mouseHandler);
        addMouseMotionListener(mouseHandler);

        initAnimationTimer();
    }

    private void initAnimationTimer() {
        animTimer = new Timer(16, e -> {
            boolean stillMoving = false;
            float stepSpeed = 0.25f; // ease 25% of the way each frame
            boolean anyWalking = pawns.values().stream().anyMatch(p -> !p.waypoints.isEmpty());

            for (PawnState p : pawns.values()) {
                if (!p.waypoints.isEmpty()) {
                    walkStep(p);
                    stillMoving = true;
                    continue;
                }
                if (p.waitForOthers) {
                    if (anyWalking) {
                        stillMoving = true;
                        continue;
                    }
                    p.waitForOthers = false;
                }
                float dx = p.targetX - p.animX;
                float dy = p.targetY - p.animY;
                if (Math.abs(dx) > 0.01f || Math.abs(dy) > 0.01f) {
                    p.animX += dx * stepSpeed;
                    p.animY += dy * stepSpeed;
                    stillMoving = true;
                } else {
                    p.animX = p.targetX;
                    p.animY = p.targetY;
                }
            }

            if (stillMoving) {
                repaint();
            } else {
                animTimer.stop();
                repaint();
            }
        });
    }

    // one hop toward the next cell; about 85 ms per cell
    private static void walkStep(PawnState p) {
        if (p.segT == 0) {
            p.segFromX = p.animX;
            p.segFromY = p.animY;
        }
        Point2D.Float next = p.waypoints.peekFirst();
        p.segT = Math.min(1f, p.segT + HOP_SPEED);
        float t = (float) (0.5 - Math.cos(p.segT * Math.PI) / 2); // ease in and out
        p.animX = p.segFromX + (next.x - p.segFromX) * t;
        p.animY = p.segFromY + (next.y - p.segFromY) * t;
        if (p.segT >= 1f) {
            p.animX = next.x;
            p.animY = next.y;
            p.waypoints.pollFirst();
            p.segT = 0;
        }
    }

    public void setOnPawnClickListener(Consumer<String> listener) {
        this.pawnClickListener = listener;
    }

    public void setupGame(Map<String, PlayerColor> playerColors) {
        pawns.clear();
        validPawnIds.clear();
        hoveredPawnId = null;

        for (Map.Entry<String, PlayerColor> entry : playerColors.entrySet()) {
            PlayerColor color = entry.getValue();
            for (int i = 0; i < 4; i++) {
                String id = color.name() + "-" + i;
                pawns.put(id, new PawnState(id, color, i, 0));
            }
        }
        repaint();
    }

    public void setReduceMotion(boolean reduce) {
        this.reduceMotion = reduce;
        toasts.setFades(!reduce);
        if (reduce) {
            pulseTimer.stop();
        } else if (turnColor != null) {
            pulseTimer.start();
        }
        repaint();
    }

    public void showToast(String text, Color accent, boolean priority) {
        toasts.add(text, accent, priority);
        toasts.tick();
        if (!toastTimer.isRunning()) {
            toastTimer.start();
        }
        repaint(toastStripBounds());
    }

    public void clearToasts() {
        toasts.clear();
        repaint(toastStripBounds());
    }

    private Rectangle toastStripBounds() {
        return new Rectangle(0, 0, getWidth(), BoardToasts.stripHeight() + 2);
    }

    private void repaintTurnYard() {
        if (turnColor != null && cellSize > 0) {
            repaint(yardBounds(turnColor));
        }
    }

    public void setTurnColor(PlayerColor color) {
        this.turnColor = color;
        if (color != null && !reduceMotion) {
            pulseTimer.start();
        } else {
            pulseTimer.stop();
        }
        repaint();
    }

    public void setValidMoves(List<String> validIds, boolean clickable) {
        movesClickable = clickable;
        hoveredPawnId = null;
        setCursor(Cursor.getDefaultCursor());
        validPawnIds.clear();
        if (validIds != null) {
            validPawnIds.addAll(validIds);
        }
        repaint();
    }

    public void updatePawnPosition(String pawnId, int newSteps) {
        PawnState p = pawns.get(pawnId);
        if (p != null) {
            int oldSteps = p.steps;
            p.steps = newSteps;
            Point2D.Float target = BoardGeometry.getCoordinates(p.color, p.pawnIndex, newSteps);
            p.targetX = target.x;
            p.targetY = target.y;

            // forward moves walk cell by cell (leaving the yard is one hop); anything else slides
            p.waypoints.clear();
            p.segT = 0;
            // Reduce motion: no hops, the pawn slides straight to its cell
            if (newSteps > oldSteps && !reduceMotion) {
                int from = oldSteps == 0 ? newSteps : oldSteps + 1;
                for (int step = from; step <= newSteps; step++) {
                    p.waypoints.addLast(BoardGeometry.getCoordinates(p.color, p.pawnIndex, step));
                }
            }

            if (!animTimer.isRunning()) {
                animTimer.start();
            }
        }
        repaint();
    }

    // jump straight to a position (state snapshot), no animation
    public void placePawn(String pawnId, int steps) {
        PawnState p = pawns.get(pawnId);
        if (p != null) {
            p.steps = steps;
            p.waypoints.clear();
            p.segT = 0;
            p.waitForOthers = false;
            Point2D.Float pt = BoardGeometry.getCoordinates(p.color, p.pawnIndex, steps);
            p.animX = p.targetX = pt.x;
            p.animY = p.targetY = pt.y;
            repaint();
        }
    }

    // the server drops a player's pawns when they leave mid-game, so we do too
    public void removePawnsOf(PlayerColor color) {
        pawns.values().removeIf(p -> p.color == color);
        validPawnIds.removeIf(id -> id.startsWith(color.name() + "-"));
        hoveredPawnId = null;
        repaint();
    }

    public void capturePawn(String capturedPawnId) {
        PawnState p = pawns.get(capturedPawnId);
        if (p != null) {
            p.waitForOthers = true; // let the capturing pawn land first
        }
        updatePawnPosition(capturedPawnId, 0);
    }

    public void clearValidMoves() {
        validPawnIds.clear();
        hoveredPawnId = null;
        setCursor(Cursor.getDefaultCursor());
        repaint();
    }


    private void handleMouseMove(Point pt) {
        String found = findValidPawnAt(pt);
        if (!Objects.equals(found, hoveredPawnId)) {
            hoveredPawnId = found;
            setCursor(hoveredPawnId != null ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
            repaint();
        }
    }

    private void handleMouseClick(Point pt) {
        String clickedPawnId = findValidPawnAt(pt);
        if (clickedPawnId != null && pawnClickListener != null) {
            // clear highlights right away so it can't be clicked twice
            validPawnIds.clear();
            hoveredPawnId = null;
            setCursor(Cursor.getDefaultCursor());
            repaint();
            pawnClickListener.accept(clickedPawnId);
        }
    }

    // nearest clickable pawn under the cursor, using the same fanned-out positions we draw
    private String findValidPawnAt(Point pt) {
        if (cellSize <= 0 || !movesClickable || validPawnIds.isEmpty()) {
            return null;
        }

        float radius = cellSize * 0.42f;
        Map<String, Point2D.Float> positions = computeDrawPositions();

        String best = null;
        double bestDist = Double.MAX_VALUE;
        for (String id : validPawnIds) {
            Point2D.Float pos = positions.get(id);
            if (pos != null) {
                double dist = pt.distance(pos.x, pos.y);
                if (dist <= radius && dist < bestDist) {
                    best = id;
                    bestDist = dist;
                }
            }
        }
        return best;
    }

    // pixel centre of every pawn; pawns sharing a cell are fanned out in a small circle
    private Map<String, Point2D.Float> computeDrawPositions() {
        Map<String, List<PawnState>> cellGroups = new HashMap<>();
        for (PawnState p : pawns.values()) {
            String key = Math.round(p.animX * 10) + "_" + Math.round(p.animY * 10);
            cellGroups.computeIfAbsent(key, k -> new ArrayList<>()).add(p);
        }

        Map<String, Point2D.Float> positions = new HashMap<>();
        for (List<PawnState> group : cellGroups.values()) {
            group.sort(Comparator.comparing(p -> p.id)); // stable order so pawns don't swap places
            int count = group.size();
            for (int i = 0; i < count; i++) {
                PawnState p = group.get(i);
                float px = boardOriginX + p.animX * cellSize + cellSize / 2f;
                float py = boardOriginY + p.animY * cellSize + cellSize / 2f;

                if (!p.waypoints.isEmpty()) {
                    py -= (float) (Math.sin(p.segT * Math.PI) * cellSize * 0.2f);
                }

                if (count > 1 && p.steps > 0 && p.waypoints.isEmpty()) {
                    double angle = (2 * Math.PI / count) * i;
                    float offsetR = cellSize * 0.22f;
                    px += (float) (Math.cos(angle) * offsetR);
                    py += (float) (Math.sin(angle) * offsetR);
                }
                positions.put(p.id, new Point2D.Float(px, py));
            }
        }
        return positions;
    }


    private static final int FRAME = 12; // dark frame around the light board

    // Where the board's dark frame sits inside a panel of this size. BoardArea uses the same
    // numbers to line the player cards up with the yards. The event strip is reserved on top.
    public static Rectangle frameBounds(int panelWidth, int panelHeight) {
        int strip = BoardToasts.stripHeight();
        int h = panelHeight - strip;
        int boardSize = Math.max(0, Math.min(panelWidth, h) - 32);
        int x = (panelWidth - boardSize) / 2 - FRAME;
        int y = strip + (h - boardSize) / 2 - FRAME;
        return new Rectangle(x, y, boardSize + FRAME * 2, boardSize + FRAME * 2);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        Rectangle frame = frameBounds(getWidth(), getHeight());
        if (frame.width <= FRAME * 2) {
            g2.dispose();
            return;
        }

        boardSize = frame.width - FRAME * 2;
        cellSize = boardSize / BoardGeometry.GRID_SIZE;
        boardOriginX = frame.x + FRAME;
        boardOriginY = frame.y + FRAME;

        // dark rounded frame, light board inside
        g2.setColor(UiTheme.BOARD_FRAME);
        g2.fill(new RoundRectangle2D.Float(boardOriginX - 12, boardOriginY - 12, boardSize + 24, boardSize + 24, 22, 22));
        g2.setColor(UiTheme.BORDER_COLOR);
        g2.draw(new RoundRectangle2D.Float(boardOriginX - 12, boardOriginY - 12, boardSize + 24, boardSize + 24, 22, 22));
        g2.setColor(UiTheme.BOARD_CELL);
        g2.fill(new RoundRectangle2D.Float(boardOriginX, boardOriginY, boardSize, boardSize, 10, 10));

        drawYard(g2, 0, 0, PlayerColor.RED);
        drawYard(g2, 9, 0, PlayerColor.GREEN);
        drawYard(g2, 9, 9, PlayerColor.YELLOW);
        drawYard(g2, 0, 9, PlayerColor.BLUE);

        drawTrackCells(g2);
        drawHomeColumns(g2);
        drawCenterFinish(g2);
        drawGridLines(g2);
        drawSafeStars(g2);
        drawTurnHighlight(g2);
        drawPawns(g2);
        toasts.paint(g2, boardOriginX - 12, Math.max(2f, boardOriginY - 12 - BoardToasts.stripHeight() + 2), boardSize + 24);

        g2.dispose();
    }

    // grid position of each color's 6x6 yard
    private static Point yardOrigin(PlayerColor color) {
        return switch (color) {
            case RED -> new Point(0, 0);
            case GREEN -> new Point(9, 0);
            case YELLOW -> new Point(9, 9);
            case BLUE -> new Point(0, 9);
        };
    }

    // pixel bounds of a yard, a little padded so the glow is fully repainted
    private Rectangle yardBounds(PlayerColor color) {
        Point p = yardOrigin(color);
        int pad = 4;
        return new Rectangle(
                (int) (boardOriginX + p.x * cellSize) - pad,
                (int) (boardOriginY + p.y * cellSize) - pad,
                (int) (6 * cellSize) + pad * 2,
                (int) (6 * cellSize) + pad * 2);
    }

    private void drawYard(Graphics2D g2, int gridX, int gridY, PlayerColor color) {
        float x = boardOriginX + gridX * cellSize;
        float y = boardOriginY + gridY * cellSize;
        float size = 6 * cellSize;
        Color base = UiTheme.colorOf(color);

        g2.setColor(base);
        g2.fill(new Rectangle2D.Float(x, y, size, size));

        float margin = cellSize * 0.85f;
        float innerSize = size - margin * 2;
        g2.setColor(UiTheme.BOARD_YARD_INNER);
        g2.fill(new RoundRectangle2D.Float(x + margin, y + margin, innerSize, innerSize, cellSize * 0.8f, cellSize * 0.8f));

        // soft spots where the pawns wait, in the player's shape
        Color spot = UiTheme.lighten(base, 0.75);
        for (Point2D.Float pos : BoardGeometry.YARD_POSITIONS.get(color)) {
            float cx = boardOriginX + pos.x * cellSize + cellSize / 2f;
            float cy = boardOriginY + pos.y * cellSize + cellSize / 2f;
            g2.setColor(spot);
            g2.fill(Icons.playerShape(color, cx, cy, cellSize * 0.42f));
        }
    }

    private void drawTrackCells(Graphics2D g2) {
        for (int i = 0; i < BoardGeometry.TRACK_CELL_COUNT; i++) {
            Point2D.Float pt = BoardGeometry.TRACK_COORDINATES[i];
            float cx = boardOriginX + pt.x * cellSize;
            float cy = boardOriginY + pt.y * cellSize;
            // start cells are filled with their color
            Color fill = switch (i) {
                case 0 -> UiTheme.colorOf(PlayerColor.RED);
                case 13 -> UiTheme.colorOf(PlayerColor.GREEN);
                case 26 -> UiTheme.colorOf(PlayerColor.YELLOW);
                case 39 -> UiTheme.colorOf(PlayerColor.BLUE);
                default -> UiTheme.BOARD_CELL;
            };
            g2.setColor(fill);
            g2.fill(new Rectangle2D.Float(cx, cy, cellSize, cellSize));
        }
    }

    private void drawHomeColumns(Graphics2D g2) {
        for (PlayerColor color : PlayerColor.values()) {
            // a lighter tint so pawns on the column stand out
            g2.setColor(UiTheme.lighten(UiTheme.colorOf(color), 0.25));
            for (Point2D.Float pt : BoardGeometry.HOME_COLUMNS.get(color)) {
                g2.fill(new Rectangle2D.Float(boardOriginX + pt.x * cellSize, boardOriginY + pt.y * cellSize, cellSize, cellSize));
            }
        }
    }

    private void drawCenterFinish(Graphics2D g2) {
        float cx = boardOriginX + 6 * cellSize;
        float cy = boardOriginY + 6 * cellSize;
        float centerSize = 3 * cellSize;
        float midX = cx + centerSize / 2f;
        float midY = cy + centerSize / 2f;

        // one triangle per color, pointing at the middle from that color's home column
        float[][] corners = {
                {cx, cy, cx, cy + centerSize},                              // RED: left
                {cx, cy, cx + centerSize, cy},                              // GREEN: top
                {cx + centerSize, cy, cx + centerSize, cy + centerSize},    // YELLOW: right
                {cx, cy + centerSize, cx + centerSize, cy + centerSize}     // BLUE: bottom
        };
        PlayerColor[] order = {PlayerColor.RED, PlayerColor.GREEN, PlayerColor.YELLOW, PlayerColor.BLUE};
        for (int i = 0; i < 4; i++) {
            Path2D.Float tri = new Path2D.Float();
            tri.moveTo(corners[i][0], corners[i][1]);
            tri.lineTo(midX, midY);
            tri.lineTo(corners[i][2], corners[i][3]);
            tri.closePath();
            g2.setColor(UiTheme.colorOf(order[i]));
            g2.fill(tri);
        }

        float cr = cellSize * 0.42f;
        g2.setColor(UiTheme.BOARD_YARD_INNER);
        g2.fill(new Ellipse2D.Float(midX - cr, midY - cr, cr * 2, cr * 2));
        Icons.fillStar(g2, midX, midY, cellSize * 0.28f, UiTheme.BOARD_STAR);
    }

    private void drawGridLines(Graphics2D g2) {
        g2.setColor(UiTheme.BOARD_GRID);
        g2.setStroke(new BasicStroke(0.8f));
        for (int i = 0; i < BoardGeometry.TRACK_CELL_COUNT; i++) {
            Point2D.Float pt = BoardGeometry.TRACK_COORDINATES[i];
            g2.draw(new Rectangle2D.Float(boardOriginX + pt.x * cellSize, boardOriginY + pt.y * cellSize, cellSize, cellSize));
        }
        for (PlayerColor color : PlayerColor.values()) {
            for (Point2D.Float pt : BoardGeometry.HOME_COLUMNS.get(color)) {
                g2.draw(new Rectangle2D.Float(boardOriginX + pt.x * cellSize, boardOriginY + pt.y * cellSize, cellSize, cellSize));
            }
        }
    }

    private void drawSafeStars(Graphics2D g2) {
        for (int safeIndex : BoardGeometry.SAFE_CELLS) {
            Point2D.Float pt = BoardGeometry.TRACK_COORDINATES[safeIndex];
            float cx = boardOriginX + pt.x * cellSize + cellSize / 2f;
            float cy = boardOriginY + pt.y * cellSize + cellSize / 2f;
            // white star on the colored start cells, amber on the others
            boolean isStartCell = (safeIndex == 0 || safeIndex == 13 || safeIndex == 26 || safeIndex == 39);
            Icons.fillStar(g2, cx, cy, cellSize * 0.3f, isStartCell ? UiTheme.STAR_ON_COLOR : UiTheme.BOARD_STAR);
        }
    }

    // slow, subtle glow inside the current player's yard (only this area is repainted by the pulse timer)
    private void drawTurnHighlight(Graphics2D g2) {
        if (turnColor == null) {
            return;
        }
        Point yard = yardOrigin(turnColor);
        double phase = (System.currentTimeMillis() % PULSE_PERIOD_MS) / (double) PULSE_PERIOD_MS;
        // Reduce motion: a steady outline at mid strength instead of the pulse
        double pulse = reduceMotion ? 0.6 : (Math.sin(phase * 2 * Math.PI) + 1) / 2; // 0..1..0

        float x = boardOriginX + yard.x * cellSize;
        float y = boardOriginY + yard.y * cellSize;
        float size = 6 * cellSize;
        // white rim reads on every yard color
        for (int i = 0; i < 3; i++) {
            int alpha = (int) ((50 + pulse * 70) / (i + 1));
            g2.setColor(UiTheme.withAlpha(UiTheme.TURN_GLOW, alpha));
            g2.setStroke(new BasicStroke(3f));
            float inset = 2f + i * 3f;
            g2.draw(new RoundRectangle2D.Float(x + inset, y + inset, size - inset * 2, size - inset * 2, 10, 10));
        }
    }

    private void drawPawns(Graphics2D g2) {
        if (pawns.isEmpty()) {
            return;
        }

        Map<String, Point2D.Float> positions = computeDrawPositions();
        List<String> order = new ArrayList<>(positions.keySet());
        Collections.sort(order);
        for (String id : order) {
            Point2D.Float pos = positions.get(id);
            drawPawn(g2, pawns.get(id), pos.x, pos.y);
        }
    }

    // token in the player's shape: soft shadow, white rim, colored face with a highlight, pawn number
    private void drawPawn(Graphics2D g2, PawnState p, float px, float py) {
        boolean isHint = !movesClickable && validPawnIds.contains(p.id);
        boolean isValid = movesClickable && validPawnIds.contains(p.id);
        boolean isHovered = p.id.equals(hoveredPawnId);

        float radius = cellSize * (isValid || isHovered ? 0.40f : 0.36f);
        Color pawnColor = UiTheme.colorOf(p.color);

        // the current player's movable pawns: faint ring for others to see
        if (isHint) {
            g2.setStroke(new BasicStroke(1.5f));
            g2.setColor(UiTheme.withAlpha(UiTheme.MOVE_RING, 120));
            float ringRadius = radius + 4.0f;
            g2.draw(new Ellipse2D.Float(px - ringRadius, py - ringRadius, ringRadius * 2, ringRadius * 2));
        }

        // your movable pawns: gold ring
        if (isValid) {
            float ringRadius = radius + 6.0f;
            g2.setColor(UiTheme.withAlpha(UiTheme.MOVE_RING, 70));
            g2.fill(new Ellipse2D.Float(px - ringRadius, py - ringRadius, ringRadius * 2, ringRadius * 2));
            g2.setStroke(new BasicStroke(isHovered ? 3.5f : 2.5f));
            g2.setColor(UiTheme.MOVE_RING);
            g2.draw(new Ellipse2D.Float(px - ringRadius, py - ringRadius, ringRadius * 2, ringRadius * 2));
        }

        // soft shadow: the same shape a few times, slightly larger and lower
        for (int i = 3; i >= 1; i--) {
            g2.setColor(UiTheme.withAlpha(UiTheme.SHADOW, 22));
            g2.fill(Icons.playerShape(p.color, px, py + 2.5f, radius + i * 0.6f));
        }

        g2.setColor(UiTheme.PAWN_RIM);
        g2.fill(Icons.playerShape(p.color, px, py, radius));

        float inner = radius - Math.max(2f, radius * 0.16f);
        Point2D.Float center = new Point2D.Float(px - inner * 0.3f, py - inner * 0.35f);
        Paint face = new RadialGradientPaint(center, inner * 1.4f, new float[]{0f, 1f},
                new Color[]{UiTheme.lighten(pawnColor, 0.35), pawnColor});
        g2.setPaint(face);
        g2.fill(Icons.playerShape(p.color, px, py, inner));

        // the number stays on every token so stacked pawns can be told apart;
        // dark text because white fails contrast on yellow
        g2.setFont(UiTheme.FONT_BODY_BOLD.deriveFont(Math.max(9f, radius * 0.95f)));
        drawCenteredString(g2, String.valueOf(p.pawnIndex + 1), px, py, UiTheme.TEXT_ON_PLAYER);
    }

    private void drawCenteredString(Graphics2D g2, String text, float cx, float cy, Color color) {
        FontMetrics fm = g2.getFontMetrics();
        int textWidth = fm.stringWidth(text);
        int textHeight = fm.getAscent() - fm.getDescent();
        g2.setColor(color);
        g2.drawString(text, cx - textWidth / 2f, cy + textHeight / 2f);
    }

}
