package com.ludorooms.client.ui;

import com.ludorooms.shared.game.BoardGeometry;

import java.awt.geom.Path2D;
import java.awt.geom.Point2D;

/**
 * 3D perspective projection for the tabletop Ludo board.
 * Maps 2D board grid coordinates (0..15, 0..15) and vertical height z (in grid-cell units)
 * onto screen pixels, creating a natural angled tabletop view with foreshortening and depth.
 */
final class BoardProjection {

    private static final float CAM_DIST = 2.6f;

    final float centerX;
    final float centerY;
    final float boardPx;
    private final float cosTilt;
    private final float sinTilt;

    BoardProjection(float centerX, float centerY, float boardPx, float tiltDegrees) {
        this.centerX = centerX;
        this.centerY = centerY;
        this.boardPx = boardPx;
        double rad = Math.toRadians(tiltDegrees);
        this.cosTilt = (float) Math.cos(rad);
        this.sinTilt = (float) Math.sin(rad);
    }

    /**
     * Projects a point in board grid space (gx, gy in 0..15, z in grid cells above board)
     * to screen pixel coordinates.
     */
    Point2D.Float project(float gx, float gy, float z) {
        float nx = gx / BoardGeometry.GRID_SIZE - 0.5f;
        float ny = gy / BoardGeometry.GRID_SIZE - 0.5f;
        float nz = z / BoardGeometry.GRID_SIZE;

        float denom = Math.max(0.25f, CAM_DIST - ny * sinTilt - nz * cosTilt);
        float perspective = CAM_DIST / denom;

        float sx = centerX + nx * boardPx * perspective;
        float sy = centerY + (ny * cosTilt - nz * sinTilt) * boardPx * perspective;
        return new Point2D.Float(sx, sy);
    }

    /**
     * Local perspective scale factor at grid position (gx, gy) on the board surface (z = 0).
     */
    float scaleAt(float gx, float gy) {
        float ny = gy / BoardGeometry.GRID_SIZE - 0.5f;
        float denom = Math.max(0.25f, CAM_DIST - ny * sinTilt);
        return CAM_DIST / denom;
    }

    /**
     * Approximate screen pixel size of 1 grid cell at (gx, gy).
     */
    float cellSizeAt(float gx, float gy) {
        return (boardPx / BoardGeometry.GRID_SIZE) * scaleAt(gx, gy);
    }

    /**
     * Inverse projects a screen coordinate back onto the board surface (z = 0) in grid units.
     */
    Point2D.Float unproject(float sx, float sy) {
        if (boardPx <= 0) {
            return new Point2D.Float(-1, -1);
        }
        float dy = (sy - centerY) / (boardPx * CAM_DIST);
        float denomY = cosTilt + dy * sinTilt;
        if (Math.abs(denomY) < 1e-4f) {
            return new Point2D.Float(-1, -1);
        }
        float ny = (dy * CAM_DIST) / denomY;
        float camDenom = Math.max(0.25f, CAM_DIST - ny * sinTilt);
        float nx = ((sx - centerX) / boardPx) * (camDenom / CAM_DIST);

        return new Point2D.Float((nx + 0.5f) * BoardGeometry.GRID_SIZE, (ny + 0.5f) * BoardGeometry.GRID_SIZE);
    }

    /**
     * Builds a projected quadrilateral on the z-plane from grid rectangle (gx, gy, gw, gh).
     */
    Path2D.Float quad(float gx, float gy, float gw, float gh, float z) {
        Point2D.Float p0 = project(gx, gy, z);
        Point2D.Float p1 = project(gx + gw, gy, z);
        Point2D.Float p2 = project(gx + gw, gy + gh, z);
        Point2D.Float p3 = project(gx, gy + gh, z);
        Path2D.Float path = new Path2D.Float();
        path.moveTo(p0.x, p0.y);
        path.lineTo(p1.x, p1.y);
        path.lineTo(p2.x, p2.y);
        path.lineTo(p3.x, p3.y);
        path.closePath();
        return path;
    }

    /**
     * Builds a projected rounded-corner polygon on z = 0 for yards/frames.
     */
    Path2D.Float roundedQuad(float gx, float gy, float gw, float gh, float radiusCells, float z) {
        float r = Math.min(radiusCells, Math.min(gw, gh) * 0.45f);
        if (r <= 0.01f) {
            return quad(gx, gy, gw, gh, z);
        }
        Path2D.Float path = new Path2D.Float();
        int segs = 5;
        // Top-left, top-right, bottom-right, bottom-left corner arcs
        float[][] corners = {
                {gx + r, gy + r, 180f, 270f},
                {gx + gw - r, gy + r, 270f, 360f},
                {gx + gw - r, gy + gh - r, 0f, 90f},
                {gx + r, gy + gh - r, 90f, 180f}
        };
        boolean first = true;
        for (float[] c : corners) {
            for (int i = 0; i <= segs; i++) {
                double ang = Math.toRadians(c[2] + (c[3] - c[2]) * i / (double) segs);
                float px = c[0] + (float) Math.cos(ang) * r;
                float py = c[1] + (float) Math.sin(ang) * r;
                Point2D.Float pt = project(px, py, z);
                if (first) {
                    path.moveTo(pt.x, pt.y);
                    first = false;
                } else {
                    path.lineTo(pt.x, pt.y);
                }
            }
        }
        path.closePath();
        return path;
    }
}
