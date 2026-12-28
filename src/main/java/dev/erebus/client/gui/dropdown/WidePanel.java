package dev.erebus.client.gui.dropdown;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.dashboard.Page;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.util.Colors;

/**
 * A Client page that needs more room than a panel of rows has, such as the terminal or the messages. It takes the place
 * of the open panels until it is closed.
 */
final class WidePanel extends DragPanel {
    static final String ID = "page";
    static final int WIDE = 540, TALL = 366;

    private final Page page;
    private final Icon icon;
    private final int listWidth;
    private final Runnable close;

    /** The page is built where the panel already is, as some pages keep the places of what they made. */
    WidePanel(Page page, Icon icon, int listWidth, int x, int y, int w, int h, int areaW, int areaH, Runnable changed,
              Runnable close) {
        super(ID, areaW, areaH, changed);
        bounds(x, y, w, h);
        this.page = page;
        this.icon = icon;
        this.listWidth = listWidth;
        this.close = close;
        Container content = add(new Content());
        content.bounds(x, y + HEAD, w, h - HEAD);
        page.build(content, content.x, content.y, w, h - HEAD);
    }

    @Override
    int wanted() {
        return height;
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        shell(ui);
        ui.icon(icon, x + 8, y + (HEAD - 9) / 2f, 9, ui.theme.text());
        ui.text(page.label(), x + 22, Ui.centerY(y, HEAD), ui.theme.text());
        boolean onEnd = onHead(mx, my) && mx >= right() - 20;
        if (onEnd) ui.cursor(CursorTypes.POINTING_HAND);
        ui.icon(Icon.CLOSE, right() - 14, y + (HEAD - 6) / 2f, 6, Colors.mulAlpha(ui.theme.dim(), onEnd ? 1f : 0.6f));
        ui.rect(x, y + HEAD, width, 1, ui.theme.header());
        if (!page.fullWidth() && !page.emptyContent()) {
            ui.rect(x + listWidth, y + HEAD, 1, height - HEAD, ui.theme.header());
        }
        super.render(ui, mx, my);
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        if (!contains(mx, my)) return false;
        if (!onHead(mx, my)) super.mouseClicked(ui, mx, my, button);
        else if (button == 0 && mx >= right() - 20) close.run();
        else if (button == 0) grab(ui, mx, my);
        return true; // nothing behind it sees the press
    }

    @Override
    public boolean mouseScrolled(Ui ui, double mx, double my, double amount) {
        if (!contains(mx, my)) return false;
        super.mouseScrolled(ui, mx, my, amount);
        return true;
    }

    /** What the page adds, cut off at the panel's edges. */
    private static final class Content extends Container {
        @Override
        public void render(Ui ui, int mx, int my) {
            ui.g.enableScissor(x, y, right(), bottom());
            try {
                super.render(ui, mx, my);
            } finally {
                ui.g.disableScissor();
            }
        }
    }
}
