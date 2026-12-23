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

/** A module in a dropdown panel: left click toggles it, right click opens its settings, middle click stars it. */
final class DropRow extends Widget {
    static final int HEIGHT = 16;

    private final Module module;
    private final boolean open;
    private final Runnable expand;
    private final Runnable starred;
    private final Anim hover = new Anim(0f, 20f);
    private final Anim lit;

    DropRow(int y, Module module, boolean open, Runnable expand, Runnable starred) {
        bounds(1, y, DropPanel.WIDTH - 2, HEIGHT);
        this.module = module;
        this.open = open;
        this.expand = expand;
        this.starred = starred;
        this.lit = new Anim(module.isEnabled() ? 1f : 0f, 16f);
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        boolean hot = contains(mx, my);
        String warn = module.warning();
        if (hot) {
            ui.cursor(CursorTypes.POINTING_HAND);
            ui.tooltip(module, warn == null ? module.description : module.description + "  " + warn);
        }
        hover.target(hot ? 1f : 0f);
        lit.target(module.isEnabled() ? 1f : 0f);
        float h = hover.update(ui.dt), on = lit.update(ui.dt);
        if (h > 0.01f) ui.rect(x, y, width, height, ui.fade(Colors.mulAlpha(ui.theme.hover(), h)));
        if (on > 0.01f) {
            ui.rect(x, y, width, height, ui.fade(Colors.withAlpha(ui.theme.accent(), Math.round(0x2E * on))));
            ui.rect(x, y, 2, height, ui.fade(Colors.mulAlpha(ui.theme.accent(), on)));
        }
        ui.icon(module.icon(), x + 7, y + (height - 9) / 2f, 9, Colors.lerp(ui.theme.dim(), ui.theme.accent(), on));
        int rightX = right() - 13;
        ui.icon(open ? Icon.CHEVRON_DOWN : Icon.CHEVRON_RIGHT, rightX + 3, y + (height - 6) / 2f, 6,
                Colors.mulAlpha(ui.theme.dim(), open ? 1f : 0.3f + 0.6f * h));
        if (MenuState.favorite(module.name)) {
            rightX -= 9;
            ui.icon(Icon.STAR, rightX, y + (height - 7) / 2f, 7, ui.theme.accent2());
        }
        if (warn != null) {
            rightX -= 12;
            ui.warningSign(rightX, Ui.centerY(y, height), Theme.WARN);
        }
        ui.text(ui.ellipsize(module.label(), rightX - x - 24), x + 21, Ui.centerY(y, height),
                Colors.lerp(ui.theme.dim(), ui.theme.text(), Math.max(on, 0.45f + 0.55f * h)));
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        if (!contains(mx, my)) return false;
        switch (button) {
            case 0 -> module.toggle();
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
