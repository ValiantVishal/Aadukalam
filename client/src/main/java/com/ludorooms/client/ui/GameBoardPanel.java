package com.ludorooms.client.ui;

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

    private final Map<String, PawnState> pawns = new ConcurrentHashMap<>();
    private final Set<String> validPawnIds = Collections.synchronizedSet(new HashSet<>());
    // false when it's someone else's turn: their movable pawns get a faint hint but can't be clicked
    private boolean movesClickable = false;
    private Consumer<String> pawnClickListener;
    private String hoveredPawnId = null;
    private Timer animTimer;

    // whose turn it is: their yard gets a pulsing outline
    private PlayerColor turnColor = null;
    private final Timer pulseTimer = new Timer(50, e -> repaint());

    // recomputed on every paint
    private float boardOriginX;
    private float boardOriginY;
    private float boardSize;
    private float cellSize;

    public GameBoardPanel() {
        setBackground(new Color(241, 245, 249));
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

            for (PawnState p : pawns.values()) {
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

    public void setTurnColor(PlayerColor color) {
        this.turnColor = color;
        if (color != null) {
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
            p.steps = newSteps;
            Point2D.Float target = BoardGeometry.getCoordinates(p.color, p.pawnIndex, newSteps);
            p.targetX = target.x;
            p.targetY = target.y;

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

                if (count > 1 && p.steps > 0) {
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


    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);

        int w = getWidth();
        int h = getHeight();
        int minDim = Math.min(w, h) - 24;
        if (minDim <= 0) {
            g2.dispose();
            return;
        }

        boardSize = minDim;
        cellSize = boardSize / BoardGeometry.GRID_SIZE;
        boardOriginX = (w - boardSize) / 2f;
        boardOriginY = (h - boardSize) / 2f;

        g2.setColor(new Color(226, 232, 240));
        g2.fill(new RoundRectangle2D.Float(boardOriginX - 4, boardOriginY - 4, boardSize + 8, boardSize + 8, 16, 16));
        g2.setColor(Color.WHITE);
        g2.fill(new RoundRectangle2D.Float(boardOriginX, boardOriginY, boardSize, boardSize, 12, 12));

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

        g2.dispose();
    }

    private void drawTurnHighlight(Graphics2D g2) {
        if (turnColor == null) {
            return;
        }
        Point yard = switch (turnColor) {
            case RED -> new Point(0, 0);
            case GREEN -> new Point(9, 0);
            case YELLOW -> new Point(9, 9);
            case BLUE -> new Point(0, 9);
        };
        // 0..1 and back, about once a second
        double pulse = (Math.sin(System.currentTimeMillis() / 1000.0 * 2 * Math.PI) + 1) / 2;
        float inset = 2f;
        float x = boardOriginX + yard.x * cellSize + inset;
        float y = boardOriginY + yard.y * cellSize + inset;
        float size = 6 * cellSize - inset * 2;

        g2.setStroke(new BasicStroke(3f + (float) pulse * 3f));
        // dark outline: shows up on all four yard colors (gold vanishes on yellow)
        Color base = UiTheme.TEXT_PRIMARY;
        g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), (int) (90 + pulse * 140)));
        g2.draw(new RoundRectangle2D.Float(x, y, size, size, 14, 14));
    }

    private void drawYard(Graphics2D g2, int gridX, int gridY, PlayerColor color) {
        float x = boardOriginX + gridX * cellSize;
        float y = boardOriginY + gridY * cellSize;
        float size = 6 * cellSize;

        Color baseColor = UiTheme.colorOf(color);

        g2.setColor(baseColor);
        g2.fillRect((int) x, (int) y, (int) size, (int) size);

        float margin = cellSize * 0.9f;
        float innerSize = size - (margin * 2);
        g2.setColor(Color.WHITE);
        g2.fill(new RoundRectangle2D.Float(x + margin, y + margin, innerSize, innerSize, 20, 20));

        Point2D.Float[] spots = BoardGeometry.YARD_POSITIONS.get(color);
        for (Point2D.Float spot : spots) {
            float spotCenterX = boardOriginX + spot.x * cellSize + cellSize / 2f;
            float spotCenterY = boardOriginY + spot.y * cellSize + cellSize / 2f;
            float r = cellSize * 0.42f;

            g2.setColor(new Color(241, 245, 249));
            g2.fill(new Ellipse2D.Float(spotCenterX - r, spotCenterY - r, r * 2, r * 2));
            g2.setColor(baseColor);
            g2.setStroke(new BasicStroke(2.0f));
            g2.draw(new Ellipse2D.Float(spotCenterX - r, spotCenterY - r, r * 2, r * 2));
        }
    }

    private void drawTrackCells(Graphics2D g2) {
        for (int i = 0; i < BoardGeometry.TRACK_CELL_COUNT; i++) {
            Point2D.Float pt = BoardGeometry.TRACK_COORDINATES[i];
            float cx = boardOriginX + pt.x * cellSize;
            float cy = boardOriginY + pt.y * cellSize;

            // start cells are filled with their color
            if (i == 0) {
                g2.setColor(UiTheme.colorOf(PlayerColor.RED));
                g2.fillRect((int) cx, (int) cy, (int) cellSize, (int) cellSize);
            } else if (i == 13) {
                g2.setColor(UiTheme.colorOf(PlayerColor.GREEN));
                g2.fillRect((int) cx, (int) cy, (int) cellSize, (int) cellSize);
            } else if (i == 26) {
                g2.setColor(UiTheme.colorOf(PlayerColor.YELLOW));
                g2.fillRect((int) cx, (int) cy, (int) cellSize, (int) cellSize);
            } else if (i == 39) {
                g2.setColor(UiTheme.colorOf(PlayerColor.BLUE));
                g2.fillRect((int) cx, (int) cy, (int) cellSize, (int) cellSize);
            } else {
                g2.setColor(Color.WHITE);
                g2.fillRect((int) cx, (int) cy, (int) cellSize, (int) cellSize);
            }
        }
    }

    private void drawHomeColumns(Graphics2D g2) {
        for (PlayerColor color : PlayerColor.values()) {
            Color c = UiTheme.colorOf(color);
            Point2D.Float[] col = BoardGeometry.HOME_COLUMNS.get(color);
            for (Point2D.Float pt : col) {
                float cx = boardOriginX + pt.x * cellSize;
                float cy = boardOriginY + pt.y * cellSize;
                g2.setColor(c);
                g2.fillRect((int) cx, (int) cy, (int) cellSize, (int) cellSize);
            }
        }
    }

    private void drawCenterFinish(Graphics2D g2) {
        float cx = boardOriginX + 6 * cellSize;
        float cy = boardOriginY + 6 * cellSize;
        float centerSize = 3 * cellSize;
        float midX = cx + centerSize / 2f;
        float midY = cy + centerSize / 2f;

        // RED left triangle
        Path2D.Float redTri = new Path2D.Float();
        redTri.moveTo(cx, cy);
        redTri.lineTo(midX, midY);
        redTri.lineTo(cx, cy + centerSize);
        redTri.closePath();
        g2.setColor(UiTheme.colorOf(PlayerColor.RED));
        g2.fill(redTri);

        // GREEN top triangle
        Path2D.Float greenTri = new Path2D.Float();
        greenTri.moveTo(cx, cy);
        greenTri.lineTo(midX, midY);
        greenTri.lineTo(cx + centerSize, cy);
        greenTri.closePath();
        g2.setColor(UiTheme.colorOf(PlayerColor.GREEN));
        g2.fill(greenTri);

        // YELLOW right triangle
        Path2D.Float yellowTri = new Path2D.Float();
        yellowTri.moveTo(cx + centerSize, cy);
        yellowTri.lineTo(midX, midY);
        yellowTri.lineTo(cx + centerSize, cy + centerSize);
        yellowTri.closePath();
        g2.setColor(UiTheme.colorOf(PlayerColor.YELLOW));
        g2.fill(yellowTri);

        // BLUE bottom triangle
        Path2D.Float blueTri = new Path2D.Float();
        blueTri.moveTo(cx, cy + centerSize);
        blueTri.lineTo(midX, midY);
        blueTri.lineTo(cx + centerSize, cy + centerSize);
        blueTri.closePath();
        g2.setColor(UiTheme.colorOf(PlayerColor.BLUE));
        g2.fill(blueTri);

        float cr = cellSize * 0.45f;
        g2.setColor(new Color(254, 240, 138));
        g2.fill(new Ellipse2D.Float(midX - cr, midY - cr, cr * 2, cr * 2));
        g2.setColor(new Color(217, 119, 6));
        g2.setStroke(new BasicStroke(1.5f));
        g2.draw(new Ellipse2D.Float(midX - cr, midY - cr, cr * 2, cr * 2));

        g2.setFont(new Font("Segoe UI Emoji", Font.BOLD, (int) (cellSize * 0.45f)));
        drawCenteredString(g2, "⭐", midX, midY, new Color(180, 83, 9));
    }

    private void drawGridLines(Graphics2D g2) {
        g2.setColor(new Color(203, 213, 225));
        g2.setStroke(new BasicStroke(1.0f));

        for (int i = 0; i < BoardGeometry.TRACK_CELL_COUNT; i++) {
            Point2D.Float pt = BoardGeometry.TRACK_COORDINATES[i];
            float cx = boardOriginX + pt.x * cellSize;
            float cy = boardOriginY + pt.y * cellSize;
            g2.drawRect((int) cx, (int) cy, (int) cellSize, (int) cellSize);
        }

        for (PlayerColor color : PlayerColor.values()) {
            Point2D.Float[] col = BoardGeometry.HOME_COLUMNS.get(color);
            for (Point2D.Float pt : col) {
                float cx = boardOriginX + pt.x * cellSize;
                float cy = boardOriginY + pt.y * cellSize;
                g2.drawRect((int) cx, (int) cy, (int) cellSize, (int) cellSize);
            }
        }

        g2.setColor(new Color(148, 163, 184));
        g2.setStroke(new BasicStroke(1.5f));
        g2.drawRect((int) boardOriginX, (int) boardOriginY, (int) (6 * cellSize), (int) (6 * cellSize));
        g2.drawRect((int) (boardOriginX + 9 * cellSize), (int) boardOriginY, (int) (6 * cellSize), (int) (6 * cellSize));
        g2.drawRect((int) (boardOriginX + 9 * cellSize), (int) (boardOriginY + 9 * cellSize), (int) (6 * cellSize), (int) (6 * cellSize));
        g2.drawRect((int) boardOriginX, (int) (boardOriginY + 9 * cellSize), (int) (6 * cellSize), (int) (6 * cellSize));
        g2.drawRect((int) (boardOriginX + 6 * cellSize), (int) (boardOriginY + 6 * cellSize), (int) (3 * cellSize), (int) (3 * cellSize));
    }

    private void drawSafeStars(Graphics2D g2) {
        for (int safeIndex : BoardGeometry.SAFE_CELLS) {
            // white star on the colored start cells, gold on the others
            Point2D.Float pt = BoardGeometry.TRACK_COORDINATES[safeIndex];
            float cx = boardOriginX + pt.x * cellSize + cellSize / 2f;
            float cy = boardOriginY + pt.y * cellSize + cellSize / 2f;

            boolean isStartCell = (safeIndex == 0 || safeIndex == 13 || safeIndex == 26 || safeIndex == 39);
            g2.setFont(new Font("Segoe UI", Font.BOLD, (int) (cellSize * 0.52f)));

            if (isStartCell) {
                drawCenteredString(g2, "★", cx, cy, Color.WHITE);
            } else {
                drawCenteredString(g2, "★", cx, cy, new Color(217, 119, 6));
            }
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

    private void drawPawn(Graphics2D g2, PawnState p, float px, float py) {
        boolean isHint = !movesClickable && validPawnIds.contains(p.id);
        boolean isValid = movesClickable && validPawnIds.contains(p.id);
        boolean isHovered = p.id.equals(hoveredPawnId);

        float radius = cellSize * 0.36f;
        if (isValid || isHovered) {
            radius = cellSize * 0.40f;
        }

        Color pawnColor = UiTheme.colorOf(p.color);

        // thin faint ring = the current player could move this one
        if (isHint) {
            g2.setStroke(new BasicStroke(1.5f));
            g2.setColor(new Color(251, 191, 36, 110));
            float ringRadius = radius + 4.0f;
            g2.draw(new Ellipse2D.Float(px - ringRadius, py - ringRadius, ringRadius * 2, ringRadius * 2));
        }

        // gold ring = movable
        if (isValid) {
            g2.setStroke(new BasicStroke(isHovered ? 4.0f : 3.0f));
            g2.setColor(new Color(251, 191, 36, isHovered ? 255 : 200));
            float ringRadius = radius + 6.0f;
            g2.draw(new Ellipse2D.Float(px - ringRadius, py - ringRadius, ringRadius * 2, ringRadius * 2));

            g2.setColor(new Color(251, 191, 36, 60));
            g2.fill(new Ellipse2D.Float(px - ringRadius, py - ringRadius, ringRadius * 2, ringRadius * 2));
        }

        g2.setColor(new Color(0, 0, 0, 45));
        g2.fill(new Ellipse2D.Float(px - radius + 2, py - radius + 3, radius * 2, radius * 2));

        g2.setColor(Color.WHITE);
        g2.fill(new Ellipse2D.Float(px - radius, py - radius, radius * 2, radius * 2));

        float innerRadius = radius - 2.5f;
        g2.setColor(pawnColor);
        g2.fill(new Ellipse2D.Float(px - innerRadius, py - innerRadius, innerRadius * 2, innerRadius * 2));

        g2.setColor(new Color(255, 255, 255, 110));
        g2.fill(new Ellipse2D.Float(px - innerRadius + 2, py - innerRadius + 2, innerRadius * 1.1f, innerRadius * 0.7f));

        g2.setFont(new Font("Segoe UI", Font.BOLD, (int) (radius * 0.95f)));
        drawCenteredString(g2, String.valueOf(p.pawnIndex + 1), px, py + 1, Color.WHITE);
    }

    private void drawCenteredString(Graphics2D g2, String text, float cx, float cy, Color color) {
        FontMetrics fm = g2.getFontMetrics();
        int textWidth = fm.stringWidth(text);
        int textHeight = fm.getAscent() - fm.getDescent();
        g2.setColor(color);
        g2.drawString(text, cx - textWidth / 2f, cy + textHeight / 2f);
    }

}
