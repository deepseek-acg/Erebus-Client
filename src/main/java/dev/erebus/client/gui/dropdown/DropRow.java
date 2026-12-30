package dev.erebus.client.gui.dropdown;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.Erebus;
import dev.erebus.client.gui.MenuState;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.hud.HudElement;
import dev.erebus.client.module.Module;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;

import java.util.function.BooleanSupplier;

/**
 * A module or a HUD element in a panel, filled with the accent while it is on. Left click toggles it, right click or the
 * dots open its
 * settings, middle click stars a module.
 */
final class DropRow extends Widget {
    /** How much of the right end belongs to the dots. */
    private static final int DOTS = 22;

    private final String label;
    private final String tip;
    private final String warning;
    private final BooleanSupplier isOn;
    private final Runnable toggle;
    private final boolean open;
    private final Runnable expand;
    /** The module's name and what follows starring it, or null for a HUD element, which can't be starred. */
    private String star;
    private Runnable starred;
    private final Anim hover = new Anim(0f, 20f);
    private final Anim lit;

    private DropRow(int y, String label, String tip, String warning, BooleanSupplier isOn, Runnable toggle,
                    boolean open, Runnable expand) {
        bounds(0, y, DragPanel.WIDTH, DropItem.rowHeight());
        this.label = label;
        this.tip = warning == null ? tip : tip + "  " + warning;
        this.warning = warning;
        this.isOn = isOn;
        this.toggle = toggle;
        this.open = open;
        this.expand = expand;
        this.lit = new Anim(isOn.getAsBoolean() ? 1f : 0f, 16f);
    }

    static DropRow of(int y, Module m, boolean open, Runnable expand, Runnable starred) {
        DropRow row = new DropRow(y, m.label(), m.description, m.warning(), m::isEnabled, m::toggle, open, expand);
        row.star = m.name;
        row.starred = starred;
        return row;
    }

    static DropRow of(int y, HudElement e, boolean open, Runnable expand) {
        return new DropRow(y, e.name, e.description, null, e::isEnabled,
                () -> Erebus.hud().setEnabled(e, !e.isEnabled()), open, expand);
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        boolean hot = contains(mx, my), onDots = hot && mx >= right() - DOTS;
        if (hot) {
            ui.cursor(CursorTypes.POINTING_HAND);
            if (!onDots) ui.tooltip(label, tip);
        }
        hover.target(hot ? 1f : 0f);
        lit.target(isOn.getAsBoolean() ? 1f : 0f);
        float h = hover.update(ui.dt), on = lit.update(ui.dt);
        ui.rect(x, y, width, height, Colors.mulAlpha(DragPanel.lift(ui.theme), open ? 1f : h));
        if (on > 0.01f) ui.rect(x, y, width, height, Colors.mulAlpha(ui.theme.accent(), on));
        int color = Colors.lerp(Colors.lerp(ui.theme.dim(), ui.theme.text(), h), ui.theme.onAccent(), on);
        int dots = Colors.mulAlpha(color, onDots || open ? 1f : 0.6f);
        for (int i = -1; i <= 1; i++) ui.round(right() - 13, y + height / 2 - 1 + i * 5, 2, 2, 1, dots);
        int rightX = right() - DOTS;
        if (star != null && MenuState.favorite(star)) {
            rightX -= 9;
            ui.icon(Icon.STAR, rightX, y + (height - 8) / 2f, 7, Colors.mulAlpha(color, 0.7f));
        }
        if (warning != null) {
            rightX -= 12;
            ui.warningSign(rightX, Ui.centerY(y, height), Theme.WARN);
        }
        ui.text(ui.ellipsize(label, rightX - x - 11), x + 8, Ui.centerY(y, height), color);
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        if (!contains(mx, my)) return false;
        switch (button) {
            case 0 -> {
                if (mx >= right() - DOTS) expand.run();
                else toggle.run();
            }
            case 1 -> expand.run();
            case 2 -> {
                if (star == null) return false;
                MenuState.toggleFavorite(star);
                starred.run();
            }
            default -> {
                return false;
            }
        }
        return true;
    }
}
