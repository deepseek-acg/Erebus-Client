package dev.erebus.client.gui.bedwars;

import java.util.List;

/**
 * Pure projection for the Bedwars Intel tactical map: fits a set of world points into a rectangular viewport, maps
 * world to screen and back, pans, and zooms around the cursor keeping the world point under it still. North is up:
 * larger Z is down the screen. All screen values are in GUI units.
 */
public final class TacticalMapView {
    public static final double MIN_ZOOM = 0.45;
    public static final double MAX_ZOOM = 5.0;
    /** Default span in blocks when there is nothing to frame yet. */
    public static final double DEFAULT_SPAN = 96;

    private TacticalMapView() {
    }

    /** A world point on the ground plane. */
    public record Point(double x, double z) {
    }

    /** The fitted frame before zoom and pan: world centre and screen units per block. */
    public record Base(double cx, double cz, double scale) {
    }

    /**
     * Fits every point into the viewport with a margin, keeping the world square so the map never stretches. The
     * framed world span is at least {@code minSpan} blocks, so one point still gives a usable local map.
     */
    public static Base fit(List<Point> points, int viewW, int viewH, double padding, double minSpan) {
        int w = Math.max(1, viewW);
        int h = Math.max(1, viewH);
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        if (points != null) {
            for (Point p : points) {
                if (p == null) continue;
                minX = Math.min(minX, p.x());
                maxX = Math.max(maxX, p.x());
                minZ = Math.min(minZ, p.z());
                maxZ = Math.max(maxZ, p.z());
            }
        }
        if (minX == Double.POSITIVE_INFINITY) {
            minX = -DEFAULT_SPAN / 2;
            maxX = DEFAULT_SPAN / 2;
            minZ = -DEFAULT_SPAN / 2;
            maxZ = DEFAULT_SPAN / 2;
        }
        double cx = (minX + maxX) / 2;
        double cz = (minZ + maxZ) / 2;
        double spanX = Math.max(minSpan, maxX - minX);
        double spanZ = Math.max(minSpan, maxZ - minZ);
        double margin = Math.max(10, Math.max(spanX, spanZ) * 0.12);
        double usableW = Math.max(16, w - padding * 2);
        double usableH = Math.max(16, h - padding * 2);
        double scale = Math.min(usableW / (spanX + margin * 2), usableH / (spanZ + margin * 2));
        return new Base(cx, cz, Math.max(0.001, scale));
    }

    public static double sx(Base b, double wx, int viewX, int viewW, double panX, double zoom) {
        return viewX + viewW / 2.0 + panX + (wx - b.cx()) * b.scale() * zoom;
    }

    public static double sy(Base b, double wz, int viewY, int viewH, double panY, double zoom) {
        return viewY + viewH / 2.0 + panY + (wz - b.cz()) * b.scale() * zoom;
    }

    public static Point worldAt(Base b, double mx, double my, int viewX, int viewY, int viewW, int viewH,
                                double panX, double panY, double zoom) {
        double s = b.scale() * Math.max(0.0001, zoom);
        double wx = b.cx() + (mx - (viewX + viewW / 2.0 + panX)) / s;
        double wz = b.cz() + (my - (viewY + viewH / 2.0 + panY)) / s;
        return new Point(wx, wz);
    }

    /**
     * New pan for a zoom change around the cursor at ({@code mx}, {@code my}): the world point under the cursor
     * stays under it. Returns {panX, panY}.
     */
    public static double[] zoomAround(Base b, double mx, double my, int viewX, int viewY, int viewW, int viewH,
                                      double panX, double panY, double oldZoom, double newZoom) {
        Point under = worldAt(b, mx, my, viewX, viewY, viewW, viewH, panX, panY, oldZoom);
        double s = b.scale() * Math.max(0.0001, newZoom);
        double nx = mx - (viewX + viewW / 2.0) - (under.x() - b.cx()) * s;
        double ny = my - (viewY + viewH / 2.0) - (under.z() - b.cz()) * s;
        return new double[]{nx, ny};
    }

    public static double clampZoom(double zoom) {
        return Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom));
    }
}
