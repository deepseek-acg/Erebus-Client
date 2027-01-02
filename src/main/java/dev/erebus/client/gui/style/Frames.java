package dev.erebus.client.gui.style;

import dev.erebus.client.gui.MenuState;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.Widget;

import java.util.List;

/**
 * Windows that can lie over each other. Only the top one under the mouse sees it, and a press brings it to the front.
 * The order is kept in a list of the menu's, the front one last.
 */
final class Frames extends Container {
    private final List<String> order;
    private final Runnable changed;

    /** {@code changed} is called after a window was dragged to another place. */
    Frames(int w, int h, List<String> order, Runnable changed) {
        bounds(0, 0, w, h);
        this.order = order;
        this.changed = changed;
    }

    /** Sorts what was added by the order kept. Windows it doesn't know go to the back. */
    void sort() {
        children.sort((a, b) -> Integer.compare(order.indexOf(((Frame) a).id), order.indexOf(((Frame) b).id)));
    }

    /** The window at a place, or null. */
    private Frame at(double mx, double my) {
        for (int i = children.size() - 1; i >= 0; i--) {
            if (children.get(i) instanceof Frame f && f.contains(mx, my)) return f;
        }
        return null;
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        Frame top = at(mx, my);
        for (Widget w : children) w.render(ui, w == top ? mx : -10000, w == top ? my : -10000);
    }

    @Override
    public boolean drags(double mx, double my, boolean sideways) {
        Frame f = at(mx, my);
        return f != null && f.drags(mx, my, sideways);
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        Frame f = at(mx, my);
        if (f == null) return false;
        order.remove(f.id);
        order.add(f.id);
        children.remove(f);
        children.add(f);
        f.mouseClicked(ui, mx, my, button);
        return true; // a press between two rows is still a press on this window, not on one behind it
    }

    @Override
    public boolean mouseScrolled(Ui ui, double mx, double my, double amount) {
        Frame f = at(mx, my);
        if (f == null) return false;
        f.mouseScrolled(ui, mx, my, amount);
        return true;
    }

    /** A window that is dragged by its title bar. Where it was left is saved. */
    abstract class Frame extends Container {
        final String id;
        private final int head;
        private double grabX, grabY;
        private boolean dragged;

        /** At (x, y) unless it was dragged somewhere else before; {@code head} is how tall its title bar is. */
        Frame(String id, int x, int y, int w, int h, int head) {
            this.id = id;
            this.head = head;
            MenuState.Spot spot = MenuState.spot(id);
            // it may have been left there in a bigger window: the title bar stays in reach
            int left = spot == null ? x : Math.clamp(spot.x(), 0, Math.max(0, Frames.this.width - w));
            int top = spot == null ? y : Math.clamp(spot.y(), 0, Math.max(0, Frames.this.height - head));
            bounds(left, top, w, h);
        }

        boolean onHead(double mx, double my) {
            return contains(mx, my) && my < y + head;
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (super.mouseClicked(ui, mx, my, button)) return true;
            if (!onHead(mx, my) || button != 0) return false;
            grabX = mx - x;
            grabY = my - y;
            dragged = false;
            ui.capture(this);
            return true;
        }

        @Override
        public boolean drags(double mx, double my, boolean sideways) {
            return super.drags(mx, my, sideways) || onHead(mx, my);
        }

        @Override
        public void mouseDragged(Ui ui, double mx, double my, int button) {
            int dx = Math.clamp(Math.round(mx - grabX), 0, Math.max(0, Frames.this.width - width)) - x;
            int dy = Math.clamp(Math.round(my - grabY), 0, Math.max(0, Frames.this.height - head)) - y;
            if (dx == 0 && dy == 0) return;
            dragged = true;
            shift(this, dx, dy);
        }

        @Override
        public void mouseReleased(Ui ui, double mx, double my, int button) {
            if (!dragged) return;
            MenuState.spot(id, x, y);
            changed.run();
        }

        private static void shift(Widget w, int dx, int dy) {
            w.x += dx;
            w.y += dy;
            if (w instanceof Container c) for (Widget child : c.children()) shift(child, dx, dy);
        }
    }
}
