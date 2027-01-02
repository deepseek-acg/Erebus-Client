package dev.erebus.client.gui.dropdown;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.gui.Touch;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * A row of the dropdown menu that isn't a module: one of the main panel that opens another panel, or an entry of a
 * list, such as a module set, a friend or a page.
 */
final class DropItem extends Widget {
    /** The height that lets the whole main panel fit, in Touch mode too. */
    static final int LOW = 25;

    private final String label;
    private final Runnable run;
    private Icon icon;
    private Icon end;
    private String tip;
    private Supplier<String> chip = () -> null;
    private BooleanSupplier on = () -> false;
    private boolean filled;
    private final Anim hover = new Anim(0f, 20f);
    private final Anim slide = new Anim(0f, 18f);

    /** The height of a row of the menu, also a module's. */
    static int rowHeight() {
        return Touch.size(LOW, 30);
    }


    DropItem(int y, String label, Runnable run) {
        bounds(0, y, DragPanel.WIDTH, rowHeight());
        this.label = label;
        this.run = run;
    }

    DropItem icon(Icon icon) {
        this.icon = icon;
        return this;
    }

    /** Moves it down to {@code y}. */
    DropItem at(int y) {
        this.y = y;
        return this;
    }

    /** The small sign at the right end. */
    DropItem end(Icon end) {
        this.end = end;
        return this;
    }

    DropItem tip(String tip) {
        this.tip = tip;
        return this;
    }

    /** A word in a small box before the end sign, or null for none. */
    DropItem chip(Supplier<String> chip) {
        this.chip = chip;
        return this;
    }

    /** Lit while the panel it opens is open: accent text on a lifted row. */
    DropItem lit(BooleanSupplier on) {
        this.on = on;
        slide.snap(on.getAsBoolean() ? 1f : 0f);
        return this;
    }

    /** Filled with the accent while it is the one in use, like a module that is on. */
    DropItem filled(BooleanSupplier on) {
        this.on = on;
        this.filled = true;
        return this;
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        boolean hot = contains(mx, my), active = on.getAsBoolean();
        if (hot) {
            ui.cursor(CursorTypes.POINTING_HAND);
            if (tip != null) ui.tooltip(this, tip);
        }
        hover.target(hot ? 1f : 0f);
        slide.target(active || hot ? 1f : 0f);
        float h = hover.update(ui.dt), s = slide.update(ui.dt);
        boolean full = active && filled;
        if (full) ui.rect(x, y, width, height, ui.theme.accent());
        else if (active) ui.rect(x, y, width, height, DragPanel.lift(ui.theme));
        else ui.rect(x, y, width, height, Colors.mulAlpha(DragPanel.lift(ui.theme), h));
        int color = full ? ui.theme.onAccent() : active ? ui.theme.accent()
                : Colors.lerp(ui.theme.dim(), ui.theme.text(), h);
        int left = x + 9;
        if (icon != null) {
            ui.icon(icon, left, y + (height - 10) / 2f, 9, color);
            left += 16;
        }
        int rightX = right() - 8;
        if (end != null) {
            rightX -= 9;
            float move = end == Icon.CHEVRON_RIGHT ? 3f * s : 0f;
            ui.icon(end, rightX + 2 + move, y + (height - 7) / 2f, 6,
                    full ? color : Colors.mulAlpha(ui.theme.dim(), 0.55f + 0.45f * h));
        }
        String word = chip.get();
        if (word != null) {
            word = ui.ellipsize(word, 60);
            int w = Math.round(ui.width(word) * 0.8f) + 10;
            rightX -= w + 3;
            ui.round(rightX, y + (height - 15) / 2, w, 15, Math.min(2, ui.rowRadius()), DragPanel.lift(ui.theme));
            MainPanel.small(ui, word, rightX + 5, y + (height - 15) / 2 + 4, Colors.mulAlpha(ui.theme.dim(), 0.75f));
        }
        ui.text(ui.ellipsize(label, rightX - left - 4), left, Ui.centerY(y, height), color);
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        if (button != 0 || !contains(mx, my)) return false;
        run.run();
        return true;
    }
}
