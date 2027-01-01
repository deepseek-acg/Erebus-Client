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

/** A saved inventory the way the game lays it out: three rows, the hotbar under them, and the offhand beside that. */
public final class LayoutGrid extends Widget {
    private static final int HOTBAR_GAP = 3;
    /** The widest a place gets: the game's own size, an item with a pixel around it. */
    private static final int MAX_CELL = 18;

    private final LayoutSetting setting;
    private final int cell;
    private Layout shown;
    private final Map<Integer, ItemStack> icons = new HashMap<>();

    public LayoutGrid(int x, int y, int w, LayoutSetting setting) {
        this.setting = setting;
        this.cell = Math.min(MAX_CELL, (w - HOTBAR_GAP) / 10); // the tenth column is the offhand's
        bounds(x, y, cell * 10 + HOTBAR_GAP, cell * 4 + HOTBAR_GAP);
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        Layout layout = setting.get();
        if (layout != shown) {
            shown = layout;
            icons.clear();
            layout.stacks().forEach((place, stack) -> icons.put(place, LayoutItems.icon(stack)));
        }
        for (int place = 0; place < 36; place++) {
            int row = place < 9 ? 3 : place / 9 - 1;
            place(ui, place, x + place % 9 * cell, y + row * cell + (row == 3 ? HOTBAR_GAP : 0), mx, my);
        }
        place(ui, LayoutPlan.OFFHAND, x + 9 * cell + HOTBAR_GAP, y + 3 * cell + HOTBAR_GAP, mx, my);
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
