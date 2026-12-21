package dev.erebus.client.gui.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class TacticalMapViewTest {
    private static final double EPS = 0.0001;

    @Test
    void emptyPointsGiveAUsableLocalMap() {
        TacticalMapView.Base b = TacticalMapView.fit(List.of(), 400, 300, 12, 48);
        assertEquals(0, b.cx(), EPS);
        assertEquals(0, b.cz(), EPS);
        assertTrue(b.scale() > 0);
        double sx = TacticalMapView.sx(b, 16, 10, 400, 0, 1);
        assertTrue(sx > 10 && sx < 410);
    }

    @Test
    void fitCentresAndKeepsEveryPointInside() {
        List<TacticalMapView.Point> pts = List.of(new TacticalMapView.Point(-40, 10),
                new TacticalMapView.Point(60, 50), new TacticalMapView.Point(10, 30));
        TacticalMapView.Base b = TacticalMapView.fit(pts, 500, 320, 16, 48);
        assertEquals(10, b.cx(), EPS);
        assertEquals(30, b.cz(), EPS);
        for (TacticalMapView.Point p : pts) {
            double sx = TacticalMapView.sx(b, p.x(), 0, 500, 0, 1);
            double sy = TacticalMapView.sy(b, p.z(), 0, 320, 0, 1);
            assertTrue(sx >= 0 && sx <= 500, "x inside: " + sx);
            assertTrue(sy >= 0 && sy <= 320, "z inside: " + sy);
        }
        // equal world distances stay equal on both axes (no stretching)
        double dx = TacticalMapView.sx(b, 30, 0, 500, 0, 1) - TacticalMapView.sx(b, 10, 0, 500, 0, 1);
        double dz = TacticalMapView.sy(b, 50, 0, 320, 0, 1) - TacticalMapView.sy(b, 30, 0, 320, 0, 1);
        assertEquals(dx, dz, EPS);
    }

    @Test
    void screenToWorldRoundTrips() {
        TacticalMapView.Base b = TacticalMapView.fit(List.of(new TacticalMapView.Point(100, -200)), 640, 480, 12, 48);
        double sx = TacticalMapView.sx(b, 130, 20, 500, 14, 1.7);
        double sy = TacticalMapView.sy(b, -170, 20, 500, -8, 1.7);
        TacticalMapView.Point w = TacticalMapView.worldAt(b, sx, sy, 20, 20, 500, 500, 14, -8, 1.7);
        assertEquals(130, w.x(), EPS);
        assertEquals(-170, w.z(), EPS);
    }

    @Test
    void zoomAroundKeepsTheWorldPointUnderTheCursor() {
        TacticalMapView.Base b = TacticalMapView.fit(List.of(new TacticalMapView.Point(0, 0),
                new TacticalMapView.Point(80, 0), new TacticalMapView.Point(0, 80)), 400, 300, 10, 48);
        double mx = 250, my = 180;
        TacticalMapView.Point before = TacticalMapView.worldAt(b, mx, my, 0, 0, 400, 300, 12, -6, 1.0);
        double[] pan = TacticalMapView.zoomAround(b, mx, my, 0, 0, 400, 300, 12, -6, 1.0, 2.0);
        TacticalMapView.Point after = TacticalMapView.worldAt(b, mx, my, 0, 0, 400, 300, pan[0], pan[1], 2.0);
        assertEquals(before.x(), after.x(), EPS);
        assertEquals(before.z(), after.z(), EPS);
        // the point that was under the cursor is still drawn under it
        double sx = TacticalMapView.sx(b, before.x(), 0, 400, pan[0], 2.0);
        double sy = TacticalMapView.sy(b, before.z(), 0, 300, pan[1], 2.0);
        assertEquals(mx, sx, EPS);
        assertEquals(my, sy, EPS);
    }

    @Test
    void zoomIsClamped() {
        assertEquals(TacticalMapView.MIN_ZOOM, TacticalMapView.clampZoom(0.01), EPS);
        assertEquals(TacticalMapView.MAX_ZOOM, TacticalMapView.clampZoom(50), EPS);
        assertEquals(1.5, TacticalMapView.clampZoom(1.5), EPS);
    }
}
