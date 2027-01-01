package dev.erebus.client.gui.widget;

import dev.erebus.client.gui.Ui;
import dev.erebus.client.module.player.layout.Layout;
import dev.erebus.client.module.player.layout.LayoutItems;
import dev.erebus.client.module.player.layout.LayoutPlan;
import dev.erebus.client.setting.LayoutSetting;
import dev.erebus.client.util.Colors;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/**
 * A saved inventory about the way the game lays it out: what you wear down the left, three rows, the hotbar under them,
 * and the offhand beside that.
 */
public final class LayoutGrid extends Widget {
    /** Between the inventory and what is around it: the armor, the hotbar and the offhand. */
    private static final int GAP = 3;
    private static final int COLUMNS = 11; // the armor, the nine of the inventory and the offhand
    /** The widest a place gets: the game's own size, an item with a pixel around it. */
    private static final int MAX_CELL = 18;

    private static final int HEAD = 39; // the chest, the legs and the feet are the three before it

    private final LayoutSetting setting;
    private final int cell;
    private Layout shown;
    private final Map<Integer, ItemStack> icons = new HashMap<>();

    public LayoutGrid(int x, int y, int w, LayoutSetting setting) {
        this.setting = setting;
        this.cell = Math.min(MAX_CELL, (w - 2 * GAP) / COLUMNS);
        bounds(x, y, cell * COLUMNS + 2 * GAP, cell * 4 + GAP);
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        Layout layout = setting.get();
        if (layout != shown) {
            shown = layout;
            icons.clear();
            layout.stacks().forEach((place, stack) -> icons.put(place, LayoutItems.icon(stack)));
        }
        int left = x + cell + GAP;
        for (int place = 0; place < 36; place++) {
            place(ui, place, left + place % 9 * cell, rowY(place < 9 ? 3 : place / 9 - 1), mx, my);
        }
        for (int row = 0; row < 4; row++) place(ui, HEAD - row, x, rowY(row), mx, my);
        place(ui, LayoutPlan.OFFHAND, left + 9 * cell + GAP, rowY(3), mx, my);
    }

    private int rowY(int row) {
        return y + row * cell + (row == 3 ? GAP : 0);
    }

    private void place(Ui ui, int place, int px, int py, int mx, int my) {
        boolean hot = contains(mx, my) && mx >= px && mx < px + cell && my >= py && my < py + cell;
        ui.round(px, py, cell - 1, cell - 1, 2, hot ? Colors.withAlpha(ui.theme.accent(), 0x40) : ui.theme.track());
        ItemStack icon = icons.get(place);
        if (icon == null) return;
        float scale = (cell - 2) / 16f;
        ui.g.pose().pushMatrix();
        ui.g.pose().translate(px + 0.5f, py + 0.5f);
        ui.g.pose().scale(scale, scale);
        ui.g.item(icon, 0, 0);
        ui.g.pose().popMatrix();
        if (!hot) return;
        var saved = shown.stacks().get(place);
        String variant = saved.variant().replace("minecraft:", "").replace('_', ' ');
        ui.tooltip("layout " + setting.id + place, LayoutItems.name(saved) + (variant.isEmpty() ? "" : ": " + variant));
    }
}
