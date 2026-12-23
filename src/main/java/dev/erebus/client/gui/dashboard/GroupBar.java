package dev.erebus.client.gui.dashboard;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.module.ModuleGroup;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.util.Colors;

import java.util.List;
import java.util.function.Consumer;

/**
 * The strip above a long module list: a button for each group that shows only that one, and one that shows only what is
 * on. Pressing a lit button puts everything back.
 */
final class GroupBar extends Widget {
    static final int HEIGHT = 20;
    private static final int CHIP = 25, GAP = 3;

    private final List<ModuleGroup> groups;
    private final ModuleGroup only;
    private final boolean onOnly;
    private final Consumer<ModuleGroup> pick;
    private final Runnable toggleOn;

    GroupBar(int x, int y, int w, List<ModuleGroup> groups, ModuleGroup only, boolean onOnly,
             Consumer<ModuleGroup> pick, Runnable toggleOn) {
        bounds(x, y, w, HEIGHT);
        this.groups = groups;
        this.only = only;
        this.onOnly = onOnly;
        this.pick = pick;
        this.toggleOn = toggleOn;
    }

    /** The chip's left edge; the last one, for what is on, sits at the right end of the strip. */
    private int chipX(int i) {
        return i == groups.size() ? right() - CHIP : x + i * (CHIP + GAP);
    }

    private int chipAt(double mx, double my) {
        if (!contains(mx, my)) return -1;
        for (int i = 0; i <= groups.size(); i++) if (mx >= chipX(i) && mx < chipX(i) + CHIP) return i;
        return -1;
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        int hot = chipAt(mx, my);
        for (int i = 0; i <= groups.size(); i++) {
            boolean last = i == groups.size();
            boolean lit = last ? onOnly : groups.get(i) == only;
            int cx = chipX(i), r = ui.smallRadius();
            ui.round(cx, y, CHIP, HEIGHT, r, lit ? Colors.withAlpha(ui.theme.accent(), 0x30)
                    : i == hot ? ui.theme.surfaceHover() : ui.theme.surface());
            ui.border(cx, y, CHIP, HEIGHT, r, lit ? ui.theme.selectedBorder() : ui.theme.surfaceBorder());
            ui.icon(last ? Icon.POWER : groups.get(i).icon, cx + (CHIP - 11) / 2f, y + (HEIGHT - 11) / 2f, 11,
                    lit ? ui.theme.accent() : i == hot ? ui.theme.text() : ui.theme.dim());
        }
        if (hot < 0) return;
        ui.cursor(CursorTypes.POINTING_HAND);
        boolean lit = hot == groups.size() ? onOnly : groups.get(hot) == only;
        ui.tooltip(this, lit ? "Show everything again" : hot == groups.size() ? "Only modules that are on"
                : groups.get(hot).label);
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        int i = chipAt(mx, my);
        if (button != 0 || i < 0) return false;
        if (i == groups.size()) toggleOn.run();
        else pick.accept(groups.get(i) == only ? null : groups.get(i));
        return true;
    }
}
