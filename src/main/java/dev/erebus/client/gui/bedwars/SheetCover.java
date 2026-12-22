package dev.erebus.client.gui.bedwars;

/** Which places of the Bedwars sheet lie under an open view. Rectangles are {x, y, width, height}, null for none. */
final class SheetCover {
    private SheetCover() {
    }

    /** Whether a point is in a rectangle. */
    static boolean inside(int mx, int my, int[] r) {
        return r != null && mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    /** Whether one of the open views is over a point, so that nothing below may answer the mouse there. */
    static boolean covers(int mx, int my, int[]... views) {
        for (int[] view : views) {
            if (inside(mx, my, view)) return true;
        }
        return false;
    }
}
