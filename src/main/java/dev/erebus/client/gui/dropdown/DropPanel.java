package dev.erebus.client.gui.dropdown;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.gui.MenuState;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.util.Colors;

import java.util.function.Supplier;

/**
 * One panel of the dropdown menu: a title bar over a list that scrolls when it is too long. Drag the title bar to move
 * it, right click it to fold it. It is filled at (0, 0) first and moved to its place once its height is known.
 */
final class DropPanel extends Container {
    static final int WIDTH = 130, HEAD = 20;

    final String id;
    private final String title;
    private final Icon icon;
    private final Supplier<String> badge;
    private final Runnable changed;
    private final int areaW, areaH;
    final ScrollPanel body;
    /** Shows its list even when it is folded: what a search found must not be hidden. */
    boolean showAll;
    private double grabX, grabY;
    private boolean dragged;

    /** @param changed called after it was folded or dragged, to lay the menu out again */
    DropPanel(String id, String title, Icon icon, Supplier<String> badge, int areaW, int areaH, Runnable changed) {
        this.id = id;
        this.title = title;
        this.icon = icon;
        this.badge = badge;
        this.areaW = areaW;
        this.areaH = areaH;
        this.changed = changed;
        bounds(0, 0, WIDTH, HEAD);
        body = add(new ScrollPanel(0, HEAD, WIDTH, 0));
        body.key = "drop:" + id;
        body.paddingBottom = 3;
    }

    boolean folded() {
        return !showAll && MenuState.folded(id);
    }

    /** How tall it is with everything in view. */
    int wanted() {
        return folded() ? HEAD : body.contentBottom() + body.paddingBottom;
    }

    void place(int toX, int toY, int tall) {
        body.visible = !folded();
        body.height = Math.max(0, tall - HEAD);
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

    @Override
    public void render(Ui ui, int mx, int my) {
        int r = ui.rowRadius();
        if (ui.theme.shadow) Render2D.shadow(ui.g, x, y, width, height, r, 6, ui.fade(0x80000000));
        ui.round(x, y, width, height, r, Colors.withAlpha(ui.theme.background(), 0xF2));
        ui.round(x, y, width, HEAD, r, ui.theme.header());
        ui.icon(icon, x + 7, y + (HEAD - 10) / 2f, 10, ui.theme.accent());
        ui.textBold(title, x + 22, Ui.centerY(y, HEAD), ui.theme.text());
        boolean onHead = mx >= x && mx < right() && my >= y && my < y + HEAD;
        if (onHead) ui.cursor(CursorTypes.POINTING_HAND);
        String count = badge == null ? null : badge.get();
        if (count != null) ui.textRight(count, right() - 18, Ui.centerY(y, HEAD), ui.theme.dim());
        Icon fold = folded() ? Icon.CHEVRON_RIGHT : Icon.CHEVRON_DOWN;
        ui.icon(fold, right() - 14, y + (HEAD - 7) / 2f, 7, ui.theme.dim());
        super.render(ui, mx, my);
        ui.border(x, y, width, height, r, ui.theme.border());
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        if (!contains(mx, my)) return false;
        if (my >= y + HEAD) {
            super.mouseClicked(ui, mx, my, button);
            return true; // a press between two rows is still a press on this panel, not on one behind it
        }
        if (button == 1 || button == 0 && mx >= right() - 18) {
            MenuState.toggleFolded(id);
            changed.run();
        } else if (button == 0) {
            grabX = mx - x;
            grabY = my - y;
            dragged = false;
            ui.capture(this);
        }
        return true;
    }

    @Override
    public void mouseDragged(Ui ui, double mx, double my, int button) {
        int toX = (int) Math.round(Math.max(0, Math.min(areaW - WIDTH, mx - grabX)));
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

    @Override
    public boolean mouseScrolled(Ui ui, double mx, double my, double amount) {
        if (!contains(mx, my)) return false;
        super.mouseScrolled(ui, mx, my, amount);
        return true;
    }
}
