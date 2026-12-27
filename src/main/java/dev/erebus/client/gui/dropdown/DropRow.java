package dev.erebus.client.gui.dropdown;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.gui.MenuState;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.module.Module;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;

/**
 * A module in a panel, filled with the accent while it is on. Left click toggles it, right click or the dots open its
 * settings, middle click stars it.
 */
final class DropRow extends Widget {
    /** How much of the right end belongs to the dots. */
    private static final int DOTS = 22;

    private final Module module;
    private final boolean open;
    private final Runnable expand;
    private final Runnable starred;
    private final Anim hover = new Anim(0f, 20f);
    private final Anim lit;

    DropRow(int y, Module module, boolean open, Runnable expand, Runnable starred) {
        bounds(0, y, DragPanel.WIDTH, DropItem.HEIGHT);
        this.module = module;
        this.open = open;
        this.expand = expand;
        this.starred = starred;
        this.lit = new Anim(module.isEnabled() ? 1f : 0f, 16f);
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        boolean hot = contains(mx, my), onDots = hot && mx >= right() - DOTS;
        String warn = module.warning();
        if (hot) {
            ui.cursor(CursorTypes.POINTING_HAND);
            if (!onDots) ui.tooltip(module, warn == null ? module.description : module.description + "  " + warn);
        }
        hover.target(hot ? 1f : 0f);
        lit.target(module.isEnabled() ? 1f : 0f);
        float h = hover.update(ui.dt), on = lit.update(ui.dt);
        ui.rect(x, y, width, height, Colors.mulAlpha(DragPanel.lift(ui.theme), open ? 1f : h));
        if (on > 0.01f) ui.rect(x, y, width, height, Colors.mulAlpha(ui.theme.accent(), on));
        int color = Colors.lerp(Colors.lerp(ui.theme.dim(), ui.theme.text(), h), ui.theme.onAccent(), on);
        int dots = Colors.mulAlpha(color, onDots || open ? 1f : 0.6f);
        for (int i = -1; i <= 1; i++) ui.round(right() - 13, y + height / 2 - 1 + i * 5, 2, 2, 1, dots);
        int rightX = right() - DOTS;
        if (MenuState.favorite(module.name)) {
            rightX -= 9;
            ui.icon(Icon.STAR, rightX, y + (height - 8) / 2f, 7, Colors.mulAlpha(color, 0.7f));
        }
        if (warn != null) {
            rightX -= 12;
            ui.warningSign(rightX, Ui.centerY(y, height), Theme.WARN);
        }
        ui.text(ui.ellipsize(module.label(), rightX - x - 11), x + 8, Ui.centerY(y, height), color);
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        if (!contains(mx, my)) return false;
        switch (button) {
            case 0 -> {
                if (mx >= right() - DOTS) expand.run();
                else module.toggle();
            }
            case 1 -> expand.run();
            case 2 -> {
                MenuState.toggleFavorite(module.name);
                starred.run();
            }
            default -> {
                return false;
            }
        }
        return true;
    }
}
