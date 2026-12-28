package dev.erebus.client.gui.dropdown;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.gui.MenuState;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.util.Colors;

/**
 * An open panel of the dropdown menu: a title bar over a list that scrolls when it is too long. Drag the title bar to
 * move it; right click it, or press its arrow, to fold it.
 */
final class DropPanel extends DragPanel {
    private final String title;
    private final Icon icon;
    final ScrollPanel body;
    /** Closes the panel. When set, the title bar has a cross in place of the fold arrow. */
    Runnable close;

    DropPanel(String id, String title, Icon icon, int areaW, int areaH, Runnable changed) {
        super(id, areaW, areaH, changed);
        this.title = title;
        this.icon = icon;
        body = add(new ScrollPanel(0, HEAD, WIDTH, 0));
        body.key = "drop:" + id;
        body.paddingBottom = 0;
        body.bleed = 1;
    }

    private boolean folded() {
        return close == null && MenuState.folded(id);
    }

    @Override
    int wanted() {
        return folded() ? HEAD : body.contentBottom() + body.paddingBottom;
    }

    @Override
    void place(int toX, int toY, int tall) {
        body.visible = !folded();
        body.height = Math.max(0, tall - HEAD);
        super.place(toX, toY, tall);
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        shell(ui);
        ui.icon(icon, x + 8, y + (HEAD - 9) / 2f, 9, ui.theme.text());
        ui.text(title, x + 22, Ui.centerY(y, HEAD), ui.theme.text());
        boolean onEnd = onHead(mx, my) && mx >= right() - 20;
        if (onEnd) ui.cursor(CursorTypes.POINTING_HAND);
        Icon end = close != null ? Icon.CLOSE : folded() ? Icon.CHEVRON_DOWN : Icon.CHEVRON_UP;
        ui.icon(end, right() - 14, y + (HEAD - 6) / 2f, 6, Colors.mulAlpha(ui.theme.dim(), onEnd ? 1f : 0.6f));
        super.render(ui, mx, my);
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        if (!contains(mx, my)) return false;
        if (!onHead(mx, my)) {
            super.mouseClicked(ui, mx, my, button);
            return true; // a press between two rows is still a press on this panel, not on one behind it
        }
        boolean onEnd = button == 0 && mx >= right() - 20;
        if (close != null && onEnd) {
            close.run();
        } else if (close == null && (button == 1 || onEnd)) {
            MenuState.toggleFolded(id);
            changed.run();
        } else if (button == 0) {
            grab(ui, mx, my);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(Ui ui, double mx, double my, double amount) {
        if (!contains(mx, my)) return false;
        super.mouseScrolled(ui, mx, my, amount);
        return true;
    }
}
