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
import java.awt.geom.Point2D;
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
        // a captured pawn waits until the capturing pawn has landed, then a short pause, then slides home
        boolean waitForOthers = false;
        long releaseAt = 0;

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

    private static final long MAX_FRAME_STEP_MS = 50; // after a stall, don't jump more than this
    private static final float SLIDE_EASE = 0.25f; // a sliding pawn covers 25% of the remaining way each frame

    private final Map<String, PawnState> pawns = new ConcurrentHashMap<>();
    private final Set<String> validPawnIds = Collections.synchronizedSet(new HashSet<>());
    // false when it's someone else's turn: their movable pawns get a faint hint but can't be clicked
    private boolean movesClickable = false;
    private Consumer<String> pawnClickListener;
    private String hoveredPawnId = null;
    private Timer animTimer;
    private long lastFrameAt;
    private Runnable onSettled = () -> { }; // every pawn has stopped (walks, capture pause and slide)

    // whose turn it is: their yard gets a slow pulse; the timer repaints only that yard
    private static final int PULSE_PERIOD_MS = 2400;
    private PlayerColor turnColor = null;
    private final Timer pulseTimer = new Timer(UiTheme.PULSE_FRAME_MS, e -> repaintTurnYard());

    // event messages in a strip above the board (never over pawns); only the strip is repainted
    private final BoardToasts toasts = new BoardToasts(() -> repaint(toastStripBounds()));
    private boolean reduceMotion = ClientPrefs.isReduceMotion();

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
        animTimer = new Timer(UiTheme.FRAME_MS, e -> {
            long now = System.currentTimeMillis();
            // real elapsed time, so a hop takes PAWN_HOP_MS however often the timer fires
            long dt = Math.min(MAX_FRAME_STEP_MS, Math.max(0, now - lastFrameAt));
            lastFrameAt = now;
            boolean stillMoving = false;
            boolean anyWalking = pawns.values().stream().anyMatch(p -> !p.waypoints.isEmpty());

            for (PawnState p : pawns.values()) {
                if (!p.waypoints.isEmpty()) {
                    walkStep(p, dt);
                    stillMoving = true;
                    continue;
                }
                if (p.waitForOthers) {
                    if (anyWalking) {
                        stillMoving = true;
                        continue;
                    }
                    if (p.releaseAt == 0 && !reduceMotion) {
                        p.releaseAt = now + UiTheme.CAPTURE_PAUSE_MS;
                    }
                    if (now < p.releaseAt) {
                        stillMoving = true;
                        continue;
                    }
                    p.waitForOthers = false;
                    p.releaseAt = 0;
                }
                float dx = p.targetX - p.animX;
                float dy = p.targetY - p.animY;
                if (Math.abs(dx) > 0.01f || Math.abs(dy) > 0.01f) {
                    p.animX += dx * SLIDE_EASE;
                    p.animY += dy * SLIDE_EASE;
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
                onSettled.run();
            }
        });
    }

    // a pawn is still walking, waiting after a capture, or sliding home
    public boolean isAnimating() {
        return animTimer.isRunning();
    }

    public void setOnSettled(Runnable onSettled) {
        this.onSettled = onSettled != null ? onSettled : () -> { };
    }

    // dtMs further along the hop toward the next cell; one cell takes UiTheme.PAWN_HOP_MS
    static void walkStep(PawnState p, long dtMs) {
        if (p.segT == 0) {
            p.segFromX = p.animX;
            p.segFromY = p.animY;
        }
        Point2D.Float next = p.waypoints.peekFirst();
        p.segT = Math.min(1f, p.segT + Math.max(0.001f, dtMs / (float) UiTheme.PAWN_HOP_MS));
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
                lastFrameAt = System.currentTimeMillis();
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
            p.releaseAt = 0;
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
            p.releaseAt = 0;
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


    // Where the board's dark frame sits inside a panel of this size. BoardArea uses the same
    // numbers to line the player cards up with the yards. The event strip is reserved on top.
    public static Rectangle frameBounds(int panelWidth, int panelHeight) {
        int strip = BoardToasts.stripHeight();
        int h = panelHeight - strip;
        int boardSize = Math.max(0, Math.min(panelWidth, h) - 32);
        int x = (panelWidth - boardSize) / 2 - BoardRenderer.FRAME;
        int y = strip + (h - boardSize) / 2 - BoardRenderer.FRAME;
        return new Rectangle(x, y, boardSize + BoardRenderer.FRAME * 2, boardSize + BoardRenderer.FRAME * 2);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        UiTheme.antialiasWithText(g2);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        Rectangle frame = frameBounds(getWidth(), getHeight());
        if (frame.width <= BoardRenderer.FRAME * 2) {
            g2.dispose();
            return;
        }

        boardSize = frame.width - BoardRenderer.FRAME * 2;
        cellSize = boardSize / BoardGeometry.GRID_SIZE;
        boardOriginX = frame.x + BoardRenderer.FRAME;
        boardOriginY = frame.y + BoardRenderer.FRAME;

        BoardRenderer.paint(g2, boardOriginX, boardOriginY, boardSize);
        drawTurnHighlight(g2);
        drawPawns(g2);
        // the strip lines up with the frame's left edge, just above it
        float stripX = boardOriginX - BoardRenderer.FRAME;
        float stripY = Math.max(2f, boardOriginY - BoardRenderer.FRAME - BoardToasts.stripHeight() + 2);
        toasts.paint(g2, stripX, stripY, boardSize + BoardRenderer.FRAME * 2);

        g2.dispose();
    }

    // pixel bounds of a yard, a little padded so the glow is fully repainted
    private Rectangle yardBounds(PlayerColor color) {
        Point p = BoardRenderer.yardOrigin(color);
        int pad = 4;
        return new Rectangle(
                (int) (boardOriginX + p.x * cellSize) - pad,
                (int) (boardOriginY + p.y * cellSize) - pad,
                (int) (BoardRenderer.YARD_CELLS * cellSize) + pad * 2,
                (int) (BoardRenderer.YARD_CELLS * cellSize) + pad * 2);
    }

    // slow, subtle glow inside the current player's yard (only this area is repainted by the pulse timer)
    private void drawTurnHighlight(Graphics2D g2) {
        if (turnColor == null) {
            return;
        }
        Point yard = BoardRenderer.yardOrigin(turnColor);
        double phase = (System.currentTimeMillis() % PULSE_PERIOD_MS) / (double) PULSE_PERIOD_MS;
        // Reduce motion: a steady outline at mid strength instead of the pulse
        double pulse = reduceMotion ? 0.6 : (Math.sin(phase * 2 * Math.PI) + 1) / 2; // 0..1..0

        float x = boardOriginX + yard.x * cellSize;
        float y = boardOriginY + yard.y * cellSize;
        float size = BoardRenderer.YARD_CELLS * cellSize;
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
        g2.setColor(color);
        g2.drawString(text, cx - fm.stringWidth(text) / 2f, UiTheme.centeredBaseline(fm, cy));
    }

}
