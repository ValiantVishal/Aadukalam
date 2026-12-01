package com.ludorooms.client.ui;

import com.ludorooms.client.ClientPrefs;
import com.ludorooms.client.GameLocation;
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
import java.awt.image.BufferedImage;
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
    private BoardProjection projection;

    private GameLocation gameLocation = ClientPrefs.getSelectedLocation();

    public GameLocation getGameLocation() {
        return gameLocation;
    }

    public void setGameLocation(GameLocation location) {
        if (location != null) {
            this.gameLocation = location;
            repaint();
        }
    }

    public GameBoardPanel() {
        setOpaque(false);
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

    // nearest clickable 3D pawn under the cursor, using the same fanned-out 3D positions we draw
    private String findValidPawnAt(Point pt) {
        if (projection == null || cellSize <= 0 || !movesClickable || validPawnIds.isEmpty()) {
            return null;
        }

        Map<String, float[]> gridPositions = computeGridPositions();
        String best = null;
        double bestDist = Double.MAX_VALUE;
        for (String id : validPawnIds) {
            float[] gp = gridPositions.get(id);
            if (gp == null) {
                continue;
            }
            float localCell = projection.cellSizeAt(gp[0], gp[1]);
            Point2D.Float base = projection.project(gp[0], gp[1], gp[2]);
            float midY = base.y - localCell * 0.42f;
            float hitRadius = localCell * 0.56f;
            double dist = Math.min(pt.distance(base.x, base.y), pt.distance(base.x, midY));
            if (dist <= hitRadius && dist < bestDist) {
                best = id;
                bestDist = dist;
            }
        }
        return best;
    }

    // grid centre (gx, gy, zHop) of every pawn; pawns sharing a cell are fanned out in a small circle
    private Map<String, float[]> computeGridPositions() {
        Map<String, List<PawnState>> cellGroups = new HashMap<>();
        for (PawnState p : pawns.values()) {
            String key = Math.round(p.animX * 10) + "_" + Math.round(p.animY * 10);
            cellGroups.computeIfAbsent(key, k -> new ArrayList<>()).add(p);
        }

        Map<String, float[]> positions = new HashMap<>();
        for (List<PawnState> group : cellGroups.values()) {
            group.sort(Comparator.comparing(p -> p.id)); // stable order so pawns don't swap places
            int count = group.size();
            for (int i = 0; i < count; i++) {
                PawnState p = group.get(i);
                float gx = p.animX + 0.5f;
                float gy = p.animY + 0.5f;
                float zHop = 0f;

                if (!p.waypoints.isEmpty()) {
                    zHop = (float) (Math.sin(p.segT * Math.PI) * 0.55f);
                }

                if (count > 1 && p.steps > 0 && p.waypoints.isEmpty()) {
                    double angle = (2 * Math.PI / count) * i;
                    float offsetR = 0.22f;
                    gx += (float) (Math.cos(angle) * offsetR);
                    gy += (float) (Math.sin(angle) * offsetR);
                }
                positions.put(p.id, new float[]{gx, gy, zHop});
            }
        }
        return positions;
    }

    public static BoardProjection projectionFor(int panelWidth, int panelHeight) {
        return projectionFor(panelWidth, panelHeight, ClientPrefs.getSelectedLocation());
    }

    public static BoardProjection projectionFor(int panelWidth, int panelHeight, GameLocation location) {
        int strip = BoardToasts.stripHeight();
        int h = Math.max(0, panelHeight - strip);
        GameLocation loc = location != null ? location : GameLocation.CAFE;
        int basePx = Math.max(0, Math.min((int) (panelWidth * 0.86f), (int) (h * 0.96f)) - 24);
        int boardPx = Math.round(basePx * loc.getBoardScale());
        float cx = panelWidth / 2f;
        float cy = strip + h * loc.getBoardCenterY();
        return new BoardProjection(cx, cy, boardPx, loc.getBoardTiltDeg());
    }

    public static Rectangle frameBounds(int panelWidth, int panelHeight) {
        return frameBounds(panelWidth, panelHeight, ClientPrefs.getSelectedLocation());
    }

    // Bounding box of the projected 3D board inside a panel of this size.
    // BoardArea uses these numbers to line the player cards up with the board.
    public static Rectangle frameBounds(int panelWidth, int panelHeight, GameLocation location) {
        BoardProjection proj = projectionFor(panelWidth, panelHeight, location);
        if (proj.boardPx <= 24) {
            return new Rectangle(panelWidth / 2, panelHeight / 2, 0, 0);
        }
        float fMin = -BoardRenderer.FRAME_CELLS;
        float fMax = BoardGeometry.GRID_SIZE + BoardRenderer.FRAME_CELLS;
        Point2D.Float tl = proj.project(fMin, fMin, 0f);
        Point2D.Float tr = proj.project(fMax, fMin, 0f);
        Point2D.Float bl = proj.project(fMin, fMax, -BoardRenderer.SLAB_Z);
        Point2D.Float br = proj.project(fMax, fMax, -BoardRenderer.SLAB_Z);

        float minX = Math.min(Math.min(tl.x, tr.x), Math.min(bl.x, br.x));
        float maxX = Math.max(Math.max(tl.x, tr.x), Math.max(bl.x, br.x));
        float minY = Math.min(Math.min(tl.y, tr.y), Math.min(bl.y, br.y));
        float maxY = Math.max(Math.max(tl.y, tr.y), Math.max(bl.y, br.y));
        return new Rectangle(Math.round(minX), Math.round(minY), Math.round(maxX - minX), Math.round(maxY - minY));
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        UiTheme.antialiasWithText(g2);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        int panelW = getWidth();
        int panelH = getHeight();

        projection = projectionFor(panelW, panelH, gameLocation);
        if (projection.boardPx <= 24) {
            g2.dispose();
            return;
        }

        boardSize = projection.boardPx;
        cellSize = boardSize / BoardGeometry.GRID_SIZE;
        Rectangle frame = frameBounds(panelW, panelH, gameLocation);
        boardOriginX = frame.x;
        boardOriginY = frame.y;

        BoardRenderer.paint(g2, projection);
        drawTurnHighlight(g2);
        drawPawns(g2);

        // Event strip centred neatly above the top edge of the 3D board
        float stripW = Math.min(frame.width, panelW - 16f);
        float stripX = (panelW - stripW) / 2f;
        float stripY = Math.max(2f, frame.y - BoardToasts.stripHeight() - 4f);
        toasts.paint(g2, stripX, stripY, stripW);

        g2.dispose();
    }

    // pixel bounds of a yard, a little padded so the glow is fully repainted
    private Rectangle yardBounds(PlayerColor color) {
        if (projection == null) {
            return new Rectangle(0, 0, getWidth(), getHeight());
        }
        Point p = BoardRenderer.yardOrigin(color);
        Rectangle2D b = projection.quad(p.x - 0.2f, p.y - 0.2f, BoardRenderer.YARD_CELLS + 0.4f, BoardRenderer.YARD_CELLS + 0.4f, 0f).getBounds2D();
        return new Rectangle((int) b.getX() - 6, (int) b.getY() - 6, (int) b.getWidth() + 12, (int) b.getHeight() + 12);
    }

    // slow, subtle glow inside the current player's yard (projected onto the 3D board)
    private void drawTurnHighlight(Graphics2D g2) {
        if (turnColor == null || projection == null) {
            return;
        }
        Point yard = BoardRenderer.yardOrigin(turnColor);
        double phase = (System.currentTimeMillis() % PULSE_PERIOD_MS) / (double) PULSE_PERIOD_MS;
        double pulse = reduceMotion ? 0.6 : (Math.sin(phase * 2 * Math.PI) + 1) / 2; // 0..1..0

        float size = BoardRenderer.YARD_CELLS;
        for (int i = 0; i < 3; i++) {
            int alpha = (int) ((65 + pulse * 85) / (i + 1));
            g2.setColor(UiTheme.withAlpha(UiTheme.TURN_GLOW, alpha));
            g2.setStroke(new BasicStroke(2.8f));
            float inset = 0.08f + i * 0.11f;
            g2.draw(projection.roundedQuad(yard.x + inset, yard.y + inset, size - inset * 2, size - inset * 2, 0.35f, 0.02f));
        }
    }

    private void drawPawns(Graphics2D g2) {
        if (pawns.isEmpty() || projection == null) {
            return;
        }

        Map<String, float[]> positions = computeGridPositions();
        List<String> order = new ArrayList<>(positions.keySet());
        // Painter's algorithm: back-to-front by gridY, then height, then id
        order.sort((a, b) -> {
            float[] pa = positions.get(a);
            float[] pb = positions.get(b);
            int cmpY = Float.compare(pa[1], pb[1]);
            if (cmpY != 0) {
                return cmpY;
            }
            int cmpZ = Float.compare(pa[2], pb[2]);
            return cmpZ != 0 ? cmpZ : a.compareTo(b);
        });
        for (String id : order) {
            float[] gp = positions.get(id);
            drawPawn3D(g2, pawns.get(id), gp[0], gp[1], gp[2]);
        }
    }

    // 3D standing wooden conical pawn with ground shadow, specular shading, and crisp number
    private void drawPawn3D(Graphics2D g2, PawnState p, float gx, float gy, float zHop) {
        boolean isHint = !movesClickable && validPawnIds.contains(p.id);
        boolean isValid = movesClickable && validPawnIds.contains(p.id);
        boolean isHovered = p.id.equals(hoveredPawnId);

        float localCell = projection.cellSizeAt(gx, gy);
        Color pawnColor = UiTheme.colorOf(p.color);

        // 1. Projected ground ring & shadow on the board plane (z = 0)
        Point2D.Float groundPt = projection.project(gx, gy, 0f);
        if (isHint) {
            drawBoardRing(g2, gx, gy, 0.48f, UiTheme.withAlpha(UiTheme.MOVE_RING, 130), 1.6f, false);
        }
        if (isValid) {
            drawBoardRing(g2, gx, gy, 0.52f, UiTheme.withAlpha(UiTheme.MOVE_RING, 75), 1.0f, true);
            drawBoardRing(g2, gx, gy, 0.52f, UiTheme.MOVE_RING, isHovered ? 3.2f : 2.3f, false);
        }

        float shadowScale = Math.max(0.55f, 1f - zHop * 0.45f);
        float shRx = localCell * 0.36f * shadowScale;
        float shRy = localCell * 0.21f * shadowScale;
        g2.setColor(new Color(0, 0, 0, (int) (95 * shadowScale)));
        g2.fill(new Ellipse2D.Float(groundPt.x - shRx + localCell * 0.07f,
                groundPt.y - shRy + localCell * 0.05f, shRx * 2, shRy * 2));

        // 2. 3D standing body anchored at (gx, gy, zHop)
        Point2D.Float base = projection.project(gx, gy, zHop);
        float px = base.x;
        float py = base.y;

        float scaleBoost = (isValid || isHovered) ? 1.08f : 1.0f;
        float rBase = localCell * 0.33f * scaleBoost;
        float rBaseY = rBase * 0.56f;
        float rNeck = rBase * 0.44f;
        float hBody = localCell * 0.72f * scaleBoost;
        float yNeck = py - hBody;

        // Base rim (darkened bottom thickness)
        g2.setColor(UiTheme.darken(pawnColor, 0.42));
        g2.fill(new Ellipse2D.Float(px - rBase, py - rBaseY + 2.0f, rBase * 2, rBaseY * 2));

        // Tapered 3D cone silhouette
        Path2D.Float cone = new Path2D.Float();
        cone.moveTo(px - rBase, py);
        cone.curveTo(px - rBase * 0.82f, py - hBody * 0.35f, px - rNeck * 1.15f, yNeck + hBody * 0.2f, px - rNeck, yNeck);
        cone.lineTo(px + rNeck, yNeck);
        cone.curveTo(px + rNeck * 1.15f, yNeck + hBody * 0.2f, px + rBase * 0.82f, py - hBody * 0.35f, px + rBase, py);
        cone.quadTo(px, py + rBaseY * 1.15f, px - rBase, py);
        cone.closePath();

        Paint bodyGrad = new LinearGradientPaint(
                px - rBase, py, px + rBase, py,
                new float[]{0.0f, 0.30f, 0.72f, 1.0f},
                new Color[]{
                        UiTheme.lighten(pawnColor, 0.25),
                        UiTheme.lighten(pawnColor, 0.45),
                        pawnColor,
                        UiTheme.darken(pawnColor, 0.38)
                }
        );
        g2.setPaint(bodyGrad);
        g2.fill(cone);

        // Crisp subtle rim around cone
        g2.setColor(UiTheme.darken(pawnColor, 0.48));
        g2.setStroke(new BasicStroke(0.9f));
        g2.draw(cone);

        // 3. 3D spherical wooden head knob
        float rHead = rBase * 0.62f;
        float hy = yNeck - rHead * 0.35f;
        Point2D.Float lightCenter = new Point2D.Float(px - rHead * 0.35f, hy - rHead * 0.35f);
        Paint headGrad = new RadialGradientPaint(
                lightCenter, rHead * 1.45f,
                new float[]{0.0f, 0.55f, 1.0f},
                new Color[]{
                        UiTheme.lighten(pawnColor, 0.55),
                        pawnColor,
                        UiTheme.darken(pawnColor, 0.36)
                }
        );
        Ellipse2D.Float head = new Ellipse2D.Float(px - rHead, hy - rHead, rHead * 2, rHead * 2);
        g2.setPaint(headGrad);
        g2.fill(head);
        g2.setColor(UiTheme.darken(pawnColor, 0.45));
        g2.setStroke(new BasicStroke(0.9f));
        g2.draw(head);

        // 4. Pawn number on the front face (high contrast)
        float numY = py - hBody * 0.22f;
        g2.setFont(UiTheme.FONT_BODY_BOLD.deriveFont(Math.max(9f, localCell * 0.34f)));
        Color textCol = (p.color == PlayerColor.YELLOW) ? new Color(32, 24, 10) : Color.WHITE;
        drawCenteredString(g2, String.valueOf(p.pawnIndex + 1), px, numY, textCol);
    }

    private void drawBoardRing(Graphics2D g2, float gx, float gy, float radiusCells, Color color, float stroke, boolean fill) {
        Path2D.Float oval = new Path2D.Float();
        int segs = 22;
        for (int i = 0; i < segs; i++) {
            double ang = (2 * Math.PI * i) / segs;
            Point2D.Float pt = projection.project(gx + (float) Math.cos(ang) * radiusCells,
                    gy + (float) Math.sin(ang) * radiusCells, 0.01f);
            if (i == 0) {
                oval.moveTo(pt.x, pt.y);
            } else {
                oval.lineTo(pt.x, pt.y);
            }
        }
        oval.closePath();
        g2.setColor(color);
        if (fill) {
            g2.fill(oval);
        } else {
            g2.setStroke(new BasicStroke(stroke));
            g2.draw(oval);
        }
    }

    private void drawCenteredString(Graphics2D g2, String text, float cx, float cy, Color color) {
        FontMetrics fm = g2.getFontMetrics();
        g2.setColor(color);
        g2.drawString(text, cx - fm.stringWidth(text) / 2f, UiTheme.centeredBaseline(fm, cy));
    }

}
