package com.ludorooms.client.ui;

import com.ludorooms.shared.game.BoardGeometry;
import com.ludorooms.shared.game.PlayerColor;

import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;

/**
 * Paints the 3D perspective wooden Ludo board (cast shadow, 3D slab thickness,
 * beveled wood frame, yards, track, home columns, centre, stars).
 */
final class BoardRenderer {

    static final int FRAME = 12;          // legacy 2D frame constant kept for layout compatibility
    static final int YARD_CELLS = 6;      // each yard is 6x6 cells
    static final float FRAME_CELLS = 0.72f;
    static final float SLAB_Z = 0.58f;

    private static final Color WOOD_BASE = new Color(214, 168, 112);
    private static final Color WOOD_LIGHT = new Color(234, 194, 142);
    private static final Color WOOD_SIDE_LEFT = new Color(168, 122, 74);
    private static final Color WOOD_SIDE_RIGHT = new Color(134, 94, 54);
    private static final Color WOOD_FRONT = new Color(152, 108, 64);
    private static final Color WOOD_INLAY = new Color(62, 42, 26);
    private static final Color WOOD_SURFACE = new Color(247, 239, 222);
    private static final Color WOOD_YARD_INNER = new Color(252, 248, 238);
    private static final Color WOOD_GRID = new Color(92, 68, 46, 170);

    private final BoardProjection proj;

    private BoardRenderer(BoardProjection proj) {
        this.proj = proj;
    }

    static void paint(Graphics2D g2, BoardProjection proj) {
        new BoardRenderer(proj).paintAll(g2);
    }

    // grid position of each color's yard
    static Point yardOrigin(PlayerColor color) {
        return switch (color) {
            case RED -> new Point(0, 0);
            case GREEN -> new Point(9, 0);
            case YELLOW -> new Point(9, 9);
            case BLUE -> new Point(0, 9);
        };
    }

    // the color whose start square this track cell is, or null
    private static PlayerColor startColorAt(int trackIndex) {
        for (PlayerColor color : PlayerColor.values()) {
            if (color.getStartOffset() == trackIndex) {
                return color;
            }
        }
        return null;
    }

    private void paintAll(Graphics2D g2) {
        float fMin = -FRAME_CELLS;
        float fSize = BoardGeometry.GRID_SIZE + FRAME_CELLS * 2;
        float fMax = fMin + fSize;

        // 1. Cast shadows onto the tabletop plane (z = -SLAB_Z)
        g2.setColor(new Color(0, 0, 0, 50));
        g2.fill(proj.roundedQuad(fMin - 0.15f, fMin + 0.25f, fSize + 0.55f, fSize + 0.55f, 0.8f, -SLAB_Z));
        g2.setColor(new Color(0, 0, 0, 95));
        g2.fill(proj.roundedQuad(fMin - 0.05f, fMin + 0.12f, fSize + 0.28f, fSize + 0.28f, 0.65f, -SLAB_Z));
        g2.setColor(new Color(0, 0, 0, 145));
        g2.fill(proj.roundedQuad(fMin, fMin, fSize, fSize, 0.55f, -SLAB_Z));

        // 2. 3D wooden slab thickness (left, right, and front faces)
        drawSlabSide(g2, fMin, fMin, fMin, fMax, WOOD_SIDE_LEFT);
        drawSlabSide(g2, fMax, fMin, fMax, fMax, WOOD_SIDE_RIGHT);
        drawSlabSide(g2, fMin, fMax, fMax, fMax, WOOD_FRONT);

        // 3. Top wooden board frame (z = 0)
        Path2D.Float frameTop = proj.roundedQuad(fMin, fMin, fSize, fSize, 0.45f, 0f);
        Point2D.Float topPt = proj.project(0, fMin, 0);
        Point2D.Float botPt = proj.project(0, fMax, 0);
        g2.setPaint(new GradientPaint(topPt.x, topPt.y, WOOD_LIGHT, botPt.x, botPt.y, WOOD_BASE));
        g2.fill(frameTop);

        // Subtle wooden highlight bevel along the top-front edge
        g2.setStroke(new BasicStroke(1.6f));
        g2.setColor(new Color(255, 240, 210, 120));
        g2.draw(frameTop);

        // Decorative dark wood inlay border around the 15x15 grid
        g2.setColor(WOOD_INLAY);
        g2.setStroke(new BasicStroke(1.8f));
        g2.draw(proj.roundedQuad(-0.28f, -0.28f, BoardGeometry.GRID_SIZE + 0.56f, BoardGeometry.GRID_SIZE + 0.56f, 0.22f, 0f));

        // 4. Playing surface (natural warm maple wood)
        g2.setColor(WOOD_SURFACE);
        g2.fill(proj.quad(0, 0, BoardGeometry.GRID_SIZE, BoardGeometry.GRID_SIZE, 0f));

        for (PlayerColor color : PlayerColor.values()) {
            drawYard(g2, color);
        }
        drawTrackCells(g2);
        drawHomeColumns(g2);
        drawCenterFinish(g2);
        drawGridLines(g2);
        drawSafeStars(g2);

        // Outer crisp edge of the 15x15 grid
        g2.setColor(WOOD_INLAY);
        g2.setStroke(new BasicStroke(1.3f));
        g2.draw(proj.quad(0, 0, BoardGeometry.GRID_SIZE, BoardGeometry.GRID_SIZE, 0f));
    }

    private void drawSlabSide(Graphics2D g2, float x1, float y1, float x2, float y2, Color color) {
        Point2D.Float t1 = proj.project(x1, y1, 0f);
        Point2D.Float t2 = proj.project(x2, y2, 0f);
        Point2D.Float b2 = proj.project(x2, y2, -SLAB_Z);
        Point2D.Float b1 = proj.project(x1, y1, -SLAB_Z);

        Path2D.Float face = new Path2D.Float();
        face.moveTo(t1.x, t1.y);
        face.lineTo(t2.x, t2.y);
        face.lineTo(b2.x, b2.y);
        face.lineTo(b1.x, b1.y);
        face.closePath();

        g2.setColor(color);
        g2.fill(face);
        g2.setColor(new Color(45, 28, 14, 150));
        g2.setStroke(new BasicStroke(1.0f));
        g2.draw(face);
    }

    private void drawYard(Graphics2D g2, PlayerColor color) {
        Point grid = yardOrigin(color);
        float x = grid.x;
        float y = grid.y;
        float size = YARD_CELLS;
        Color base = UiTheme.colorOf(color);

        g2.setColor(base);
        g2.fill(proj.quad(x, y, size, size, 0f));

        float margin = 0.85f;
        float innerSize = size - margin * 2;
        g2.setColor(WOOD_YARD_INNER);
        g2.fill(proj.roundedQuad(x + margin, y + margin, innerSize, innerSize, 0.65f, 0f));

        g2.setColor(new Color(0, 0, 0, 35));
        g2.setStroke(new BasicStroke(1.0f));
        g2.draw(proj.roundedQuad(x + margin, y + margin, innerSize, innerSize, 0.65f, 0f));

        // Soft recessed sockets where the 3D pawns rest
        Color spot = UiTheme.mix(base, WOOD_YARD_INNER, 0.55);
        for (Point2D.Float pos : BoardGeometry.YARD_POSITIONS.get(color)) {
            drawProjectedCircle(g2, pos.x + 0.5f, pos.y + 0.5f, 0.44f, spot, new Color(0, 0, 0, 45));
        }
    }

    private void drawProjectedCircle(Graphics2D g2, float cx, float cy, float radiusCells, Color fill, Color rim) {
        Path2D.Float oval = new Path2D.Float();
        int segs = 20;
        for (int i = 0; i < segs; i++) {
            double ang = (2 * Math.PI * i) / segs;
            Point2D.Float pt = proj.project(cx + (float) Math.cos(ang) * radiusCells,
                    cy + (float) Math.sin(ang) * radiusCells, 0f);
            if (i == 0) {
                oval.moveTo(pt.x, pt.y);
            } else {
                oval.lineTo(pt.x, pt.y);
            }
        }
        oval.closePath();
        g2.setColor(fill);
        g2.fill(oval);
        if (rim != null) {
            g2.setColor(rim);
            g2.setStroke(new BasicStroke(1.0f));
            g2.draw(oval);
        }
    }

    private void drawTrackCells(Graphics2D g2) {
        for (int i = 0; i < BoardGeometry.TRACK_CELL_COUNT; i++) {
            PlayerColor start = startColorAt(i);
            Point2D.Float pt = BoardGeometry.TRACK_COORDINATES[i];
            g2.setColor(start != null ? UiTheme.colorOf(start) : WOOD_SURFACE);
            g2.fill(proj.quad(pt.x, pt.y, 1f, 1f, 0f));
        }
    }

    private void drawHomeColumns(Graphics2D g2) {
        for (PlayerColor color : PlayerColor.values()) {
            g2.setColor(UiTheme.lighten(UiTheme.colorOf(color), 0.22));
            for (Point2D.Float pt : BoardGeometry.HOME_COLUMNS.get(color)) {
                g2.fill(proj.quad(pt.x, pt.y, 1f, 1f, 0f));
            }
        }
    }

    private void drawCenterFinish(Graphics2D g2) {
        float cx = 6f;
        float cy = 6f;
        float centerSize = 3f;
        float midX = cx + centerSize / 2f;
        float midY = cy + centerSize / 2f;

        float[][] corners = {
                {cx, cy, cx, cy + centerSize},                              // RED: left
                {cx, cy, cx + centerSize, cy},                              // GREEN: top
                {cx + centerSize, cy, cx + centerSize, cy + centerSize},    // YELLOW: right
                {cx, cy + centerSize, cx + centerSize, cy + centerSize}     // BLUE: bottom
        };
        Point2D.Float mid = proj.project(midX, midY, 0f);
        PlayerColor[] colors = PlayerColor.values();
        for (int i = 0; i < colors.length; i++) {
            Point2D.Float p1 = proj.project(corners[i][0], corners[i][1], 0f);
            Point2D.Float p2 = proj.project(corners[i][2], corners[i][3], 0f);
            Path2D.Float tri = new Path2D.Float();
            tri.moveTo(p1.x, p1.y);
            tri.lineTo(mid.x, mid.y);
            tri.lineTo(p2.x, p2.y);
            tri.closePath();
            g2.setColor(UiTheme.colorOf(colors[i]));
            g2.fill(tri);
            g2.setColor(WOOD_GRID);
            g2.setStroke(new BasicStroke(0.8f));
            g2.draw(tri);
        }

        drawProjectedCircle(g2, midX, midY, 0.44f, WOOD_YARD_INNER, WOOD_GRID);
        drawProjectedStar(g2, midX, midY, 0.30f, UiTheme.BOARD_STAR);
    }

    private void drawGridLines(Graphics2D g2) {
        g2.setColor(WOOD_GRID);
        g2.setStroke(new BasicStroke(0.85f));
        for (Point2D.Float pt : BoardGeometry.TRACK_COORDINATES) {
            g2.draw(proj.quad(pt.x, pt.y, 1f, 1f, 0f));
        }
        for (PlayerColor color : PlayerColor.values()) {
            for (Point2D.Float pt : BoardGeometry.HOME_COLUMNS.get(color)) {
                g2.draw(proj.quad(pt.x, pt.y, 1f, 1f, 0f));
            }
        }
    }

    private void drawSafeStars(Graphics2D g2) {
        for (int safeIndex : BoardGeometry.SAFE_CELLS) {
            Point2D.Float pt = BoardGeometry.TRACK_COORDINATES[safeIndex];
            Color star = startColorAt(safeIndex) != null ? UiTheme.STAR_ON_COLOR : UiTheme.BOARD_STAR;
            drawProjectedStar(g2, pt.x + 0.5f, pt.y + 0.5f, 0.32f, star);
        }
    }

    private void drawProjectedStar(Graphics2D g2, float gx, float gy, float outerCells, Color color) {
        float innerCells = outerCells * 0.45f;
        Path2D.Float star = new Path2D.Float();
        for (int i = 0; i < 10; i++) {
            double ang = -Math.PI / 2 + (Math.PI * i) / 5.0;
            float r = (i % 2 == 0) ? outerCells : innerCells;
            Point2D.Float pt = proj.project(gx + (float) Math.cos(ang) * r, gy + (float) Math.sin(ang) * r, 0f);
            if (i == 0) {
                star.moveTo(pt.x, pt.y);
            } else {
                star.lineTo(pt.x, pt.y);
            }
        }
        star.closePath();
        g2.setColor(color);
        g2.fill(star);
    }
}
