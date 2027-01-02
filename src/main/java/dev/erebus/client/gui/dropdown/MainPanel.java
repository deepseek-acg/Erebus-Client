package dev.erebus.client.gui.dropdown;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.Erebus;
import dev.erebus.client.LegacyMode;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.render.brand.ErebusLogo;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.util.Colors;

import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;

/**
 * The first panel of the dropdown menu, which is always there: the logo and a gear, a row for each category, a few rows
 * under Misc, and a strip of buttons along the bottom. A row opens and closes its panel.
 */
final class MainPanel extends DragPanel {
    static final String ID = "main";
    private static final int BAND = 16, FOOT = 25;

    /** Screen pixels per unit of the menu, for the logo's edges. */
    private final DoubleSupplier deviceScale;
    private int next = HEAD;
    private int foot;

    MainPanel(int areaW, int areaH, Runnable changed, DoubleSupplier deviceScale) {
        super(ID, areaW, areaH, changed);
        this.deviceScale = deviceScale;
    }

    /** The button at the right end of the title bar. */
    void corner(Icon icon, String tip, BooleanSupplier on, Runnable run) {
        add(new Spot(WIDTH - 20, 2, HEAD - 4, icon, 10, tip, on, run));
    }

    /** Adds a row under the ones there are. */
    void row(DropItem item) {
        item.y = next;
        item.height = DropItem.LOW;
        next = add(item).bottom();
    }

    /** A dark band with a small heading, between two groups of rows. */
    void band(String text) {
        add(new Drawable(0, next, WIDTH, BAND, (ui, self, mx, my) -> {
            ui.rect(self.x, self.y, self.width, self.height, ui.theme.header());
            small(ui, text.toUpperCase(java.util.Locale.ROOT), self.x + 9, self.y + 5,
                    Colors.mulAlpha(ui.theme.dim(), 0.45f));
        }));
        next += BAND;
    }

    /** Ends the rows; the buttons after this go in the strip at the bottom. */
    void foot() {
        foot = next;
        next += FOOT;
    }

    /** A button of the strip at the bottom, {@code left} from its left edge. */
    void footButton(int left, Icon icon, String tip, BooleanSupplier on, Runnable run) {
        add(new Spot(left, foot + 3, 18, icon, 8, tip, on, run));
    }

    @Override
    int wanted() {
        return next;
    }

    /** Text a size down from the rows'. */
    static void small(Ui ui, String text, int x, int y, int color) {
        ui.g.pose().pushMatrix();
        ui.g.pose().translate(x, y);
        ui.g.pose().scale(0.8f, 0.8f);
        ui.text(text, 0, 0, color);
        ui.g.pose().popMatrix();
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        shell(ui);
        int r = ui.rowRadius();
        Render2D.roundRect(ui.g, x, y, width, HEAD, r, ui.fade(ui.theme.header()), true, false);
        float cap = 8f;
        int white = Colors.lighten(ui.theme.text(), 0.8f);
        ErebusLogo.wordmark(ui.g, x + 9, y + HEAD / 2f + cap / 2f, cap, white, white, ui.alpha, 0f, 1f,
                (float) deviceScale.getAsDouble());
        // the side the client is on, in the place of a version tag
        String tag = LegacyMode.active() ? "1.8" : "v" + Erebus.VERSION.split("\\.")[0];
        int tx = x + 9 + (int) Math.ceil(ErebusLogo.wordmarkWidth(cap)) + 4;
        int tw = Math.round(ui.width(tag) * 0.8f) + 7;
        ui.border(tx, y + 7, tw, 10, Math.min(2, r), ui.theme.accent());
        small(ui, tag, tx + 4, y + 9, ui.theme.accent());
        ui.rect(x, y + foot, width, 1, lift(ui.theme));
        super.render(ui, mx, my);
    }

    @Override
    public boolean drags(double mx, double my, boolean sideways) {
        return contains(mx, my) && my >= y + foot || super.drags(mx, my, sideways);
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        if (!contains(mx, my)) return false;
        if (!super.mouseClicked(ui, mx, my, button) && button == 0 && (onHead(mx, my) || my >= y + foot)) {
            grab(ui, mx, my);
        }
        return true;
    }

    /** A bare icon that is a button; in the accent color while what it opens is open. */
    private static final class Spot extends Widget {
        private final Icon icon;
        private final int size;
        private final String tip;
        private final BooleanSupplier on;
        private final Runnable run;

        Spot(int x, int y, int side, Icon icon, int size, String tip, BooleanSupplier on, Runnable run) {
            bounds(x, y, 18, side);
            this.icon = icon;
            this.size = size;
            this.tip = tip;
            this.on = on;
            this.run = run;
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            boolean hot = contains(mx, my);
            if (hot) {
                ui.cursor(CursorTypes.POINTING_HAND);
                ui.tooltip(tip, tip);
            }
            int color = on.getAsBoolean() ? ui.theme.accent() : Colors.mulAlpha(ui.theme.dim(), hot ? 1f : 0.72f);
            ui.icon(icon, x + (width - size) / 2f, y + (height - size) / 2f, size, color);
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (button != 0 || !contains(mx, my)) return false;
            run.run();
            return true;
        }
    }
}
