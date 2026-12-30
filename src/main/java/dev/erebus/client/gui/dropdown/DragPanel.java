package dev.erebus.client.gui.dropdown;

import dev.erebus.client.gui.MenuState;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.theme.Theme;

/**
 * A panel of the dropdown menu that is moved by its title bar. It is filled at (0, 0) first and moved to its place once
 * its height is known.
 */
abstract class DragPanel extends Container {
    static final int WIDTH = 140, HEAD = 24;

    final String id;
    private final int areaW, areaH;
    /** Called after it was dragged, to lay the menu out again. */
    protected final Runnable changed;
    private double grabX, grabY;
    private boolean dragged;

    DragPanel(String id, int areaW, int areaH, Runnable changed) {
        this.id = id;
        this.areaW = areaW;
        this.areaH = areaH;
        this.changed = changed;
        bounds(0, 0, WIDTH, HEAD);
    }

    /** How tall it is with everything in view. */
    abstract int wanted();

    void place(int toX, int toY, int tall) {
        height = tall;
        moveTo(toX, toY);
    }

    private void moveTo(int toX, int toY) {
        shift(this, toX - x, toY - y);
    }

    private static void shift(Widget w, int dx, int dy) {
        w.x += dx;
        w.y += dy;
        if (w instanceof Container c) for (Widget child : c.children()) shift(child, dx, dy);
    }

    /** The flat body with a soft shadow under it. */
    protected void shell(Ui ui) {
        int r = ui.rowRadius();
        if (ui.theme.shadow) Render2D.shadow(ui.g, x, y, width, height, r, 5, ui.fade(0x90000000));
        ui.round(x, y, width, height, r, ui.theme.background());
        if (ui.theme.square) ui.border(x, y, width, height, r, ui.theme.border());
    }

    /** What a row under the mouse, or one whose panel is open, is lifted by: a shade you notice but don't see. */
    static int lift(Theme t) {
        return t.onLight() ? 0x0F000000 : 0x07FFFFFF;
    }

    protected boolean onHead(double mx, double my) {
        return mx >= x && mx < right() && my >= y && my < y + HEAD;
    }

    /** Starts a drag from a press on the title bar. */
    protected void grab(Ui ui, double mx, double my) {
        grabX = mx - x;
        grabY = my - y;
        dragged = false;
        ui.capture(this);
    }

    @Override
    public boolean drags(double mx, double my, boolean sideways) {
        return onHead(mx, my) || super.drags(mx, my, sideways);
    }

    @Override
    public void mouseDragged(Ui ui, double mx, double my, int button) {
        int toX = (int) Math.round(Math.max(0, Math.min(areaW - width, mx - grabX)));
        int toY = (int) Math.round(Math.max(0, Math.min(areaH - HEAD, my - grabY)));
        if (toX == x && toY == y) return;
        dragged = true;
        moveTo(toX, toY);
    }

    @Override
    public void mouseReleased(Ui ui, double mx, double my, int button) {
        if (!dragged) return;
        MenuState.spot(id, x, y);
        changed.run();
    }
}
