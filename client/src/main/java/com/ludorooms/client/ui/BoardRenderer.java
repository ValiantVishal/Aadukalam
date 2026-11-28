package com.ludorooms.client.ui;

import com.ludorooms.shared.game.BoardGeometry;
import com.ludorooms.shared.game.PlayerColor;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/**
 * Paints the board itself (frame, yards, track, home columns, centre, stars). Pawns, the turn
 * glow and the event strip stay in GameBoardPanel because they change during play.
 */
final class BoardRenderer {

    static final int FRAME = 12;          // dark frame around the light board
    static final int YARD_CELLS = 6;      // each yard is 6x6 cells
    private static final float FRAME_ARC = 22;
    private static final float BOARD_ARC = 10;

    private final float originX;
    private final float originY;
    private final float cell;

    private BoardRenderer(float originX, float originY, float cell) {
        this.originX = originX;
        this.originY = originY;
        this.cell = cell;
    }

    static void paint(Graphics2D g2, float originX, float originY, float boardSize) {
        new BoardRenderer(originX, originY, boardSize / BoardGeometry.GRID_SIZE).paintAll(g2, boardSize);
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

    private void paintAll(Graphics2D g2, float boardSize) {
        // dark rounded frame, light board inside
        RoundRectangle2D.Float frame = new RoundRectangle2D.Float(originX - FRAME, originY - FRAME,
                boardSize + FRAME * 2, boardSize + FRAME * 2, FRAME_ARC, FRAME_ARC);
        g2.setColor(UiTheme.BOARD_FRAME);
        g2.fill(frame);
        g2.setColor(UiTheme.BORDER_COLOR);
        g2.draw(frame);
        g2.setColor(UiTheme.BOARD_CELL);
        g2.fill(new RoundRectangle2D.Float(originX, originY, boardSize, boardSize, BOARD_ARC, BOARD_ARC));

        for (PlayerColor color : PlayerColor.values()) {
            drawYard(g2, color);
        }
        drawTrackCells(g2);
        drawHomeColumns(g2);
        drawCenterFinish(g2);
        drawGridLines(g2);
        drawSafeStars(g2);
    }

    private Rectangle2D.Float cellRect(Point2D.Float gridPos) {
        return new Rectangle2D.Float(originX + gridPos.x * cell, originY + gridPos.y * cell, cell, cell);
    }

    private void drawYard(Graphics2D g2, PlayerColor color) {
        Point grid = yardOrigin(color);
        float x = originX + grid.x * cell;
        float y = originY + grid.y * cell;
        float size = YARD_CELLS * cell;
        Color base = UiTheme.colorOf(color);

        g2.setColor(base);
        g2.fill(new Rectangle2D.Float(x, y, size, size));

        float margin = cell * 0.85f;
        float innerSize = size - margin * 2;
        g2.setColor(UiTheme.BOARD_YARD_INNER);
        g2.fill(new RoundRectangle2D.Float(x + margin, y + margin, innerSize, innerSize, cell * 0.8f, cell * 0.8f));

        // soft spots where the pawns wait, in the player's shape
        Color spot = UiTheme.lighten(base, 0.75);
        for (Point2D.Float pos : BoardGeometry.YARD_POSITIONS.get(color)) {
            float cx = originX + pos.x * cell + cell / 2f;
            float cy = originY + pos.y * cell + cell / 2f;
            g2.setColor(spot);
            g2.fill(Icons.playerShape(color, cx, cy, cell * 0.42f));
        }
    }

    private void drawTrackCells(Graphics2D g2) {
        for (int i = 0; i < BoardGeometry.TRACK_CELL_COUNT; i++) {
            // start cells are filled with their color
            PlayerColor start = startColorAt(i);
            g2.setColor(start != null ? UiTheme.colorOf(start) : UiTheme.BOARD_CELL);
            g2.fill(cellRect(BoardGeometry.TRACK_COORDINATES[i]));
        }
    }

    private void drawHomeColumns(Graphics2D g2) {
        for (PlayerColor color : PlayerColor.values()) {
            // a lighter tint so pawns on the column stand out
            g2.setColor(UiTheme.lighten(UiTheme.colorOf(color), 0.25));
            for (Point2D.Float pt : BoardGeometry.HOME_COLUMNS.get(color)) {
                g2.fill(cellRect(pt));
            }
        }
    }

    private void drawCenterFinish(Graphics2D g2) {
        float cx = originX + 6 * cell;
        float cy = originY + 6 * cell;
        float centerSize = 3 * cell;
        float midX = cx + centerSize / 2f;
        float midY = cy + centerSize / 2f;

        // one triangle per color (enum order), pointing at the middle from that color's home column
        float[][] corners = {
                {cx, cy, cx, cy + centerSize},                              // RED: left
                {cx, cy, cx + centerSize, cy},                              // GREEN: top
                {cx + centerSize, cy, cx + centerSize, cy + centerSize},    // YELLOW: right
                {cx, cy + centerSize, cx + centerSize, cy + centerSize}     // BLUE: bottom
        };
        PlayerColor[] colors = PlayerColor.values();
        for (int i = 0; i < colors.length; i++) {
            Path2D.Float tri = new Path2D.Float();
            tri.moveTo(corners[i][0], corners[i][1]);
            tri.lineTo(midX, midY);
            tri.lineTo(corners[i][2], corners[i][3]);
            tri.closePath();
            g2.setColor(UiTheme.colorOf(colors[i]));
            g2.fill(tri);
        }

        float cr = cell * 0.42f;
        g2.setColor(UiTheme.BOARD_YARD_INNER);
        g2.fill(new Ellipse2D.Float(midX - cr, midY - cr, cr * 2, cr * 2));
        Icons.fillStar(g2, midX, midY, cell * 0.28f, UiTheme.BOARD_STAR);
    }

    private void drawGridLines(Graphics2D g2) {
        g2.setColor(UiTheme.BOARD_GRID);
        g2.setStroke(new BasicStroke(0.8f));
        for (Point2D.Float pt : BoardGeometry.TRACK_COORDINATES) {
            g2.draw(cellRect(pt));
        }
        for (PlayerColor color : PlayerColor.values()) {
            for (Point2D.Float pt : BoardGeometry.HOME_COLUMNS.get(color)) {
                g2.draw(cellRect(pt));
            }
        }
    }

    private void drawSafeStars(Graphics2D g2) {
        for (int safeIndex : BoardGeometry.SAFE_CELLS) {
            Point2D.Float pt = BoardGeometry.TRACK_COORDINATES[safeIndex];
            float cx = originX + pt.x * cell + cell / 2f;
            float cy = originY + pt.y * cell + cell / 2f;
            // white star on the colored start cells, amber on the others
            Color star = startColorAt(safeIndex) != null ? UiTheme.STAR_ON_COLOR : UiTheme.BOARD_STAR;
            Icons.fillStar(g2, cx, cy, cell * 0.3f, star);
        }
    }
}
