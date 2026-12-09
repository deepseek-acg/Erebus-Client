package dev.erebus.client.hud.elements;

import dev.erebus.client.gui.Ui;
import dev.erebus.client.hud.HudElement;
import dev.erebus.client.hud.HudStyle;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.theme.Theme;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Worn armor as a card: how much of it is left across the four pieces, then each piece with its own wear bar.
 */
public final class ArmorElement extends HudElement {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET};
    private static final int CELL = 18;
    private static final int GAP = 2;

    private final BoolSetting background = add(new BoolSetting("Background", true));
    private final ItemStack[] stacks = new ItemStack[4];
    private final float[] left = new float[4];
    private ItemStack[] previewStacks;

    public ArmorElement() {
        super("armor", "Armor", "Your armor pieces and how much durability is left, as bars.", true,
                HAnchor.RIGHT, VAnchor.BOTTOM, 4, 46);
    }

    private ItemStack[] preview() {
        if (previewStacks == null) {
            previewStacks = new ItemStack[]{new ItemStack(Items.NETHERITE_HELMET), new ItemStack(Items.NETHERITE_CHESTPLATE),
                    new ItemStack(Items.NETHERITE_LEGGINGS), new ItemStack(Items.NETHERITE_BOOTS)};
            float[] wear = {0.08f, 0.12f, 0.36f, 0.59f};
            for (int i = 0; i < 4; i++) previewStacks[i].setDamageValue(Math.round(previewStacks[i].getMaxDamage() * wear[i]));
        }
        return previewStacks;
    }

    private int naturalW() {
        return 4 * CELL + 3 * GAP + HudStyle.PAD * 2;
    }

    private int naturalH() {
        return HudStyle.PAD * 2 + HudStyle.STAT_H + 4 + CELL;
    }

    @Override
    protected int[] measure(Ui ui, boolean preview) {
        LocalPlayer p = ui.mc.player;
        boolean any = false;
        for (int i = 0; i < 4; i++) {
            stacks[i] = p != null ? p.getItemBySlot(SLOTS[i]) : preview ? preview()[i] : ItemStack.EMPTY;
            left[i] = stacks[i].isEmpty() || !stacks[i].isDamageableItem() ? (stacks[i].isEmpty() ? -1f : 1f)
                    : 1f - stacks[i].getDamageValue() / (float) stacks[i].getMaxDamage();
            if (!stacks[i].isEmpty()) any = true;
        }
        if (!any && !preview) return new int[]{0, 0};
        if (!background.get()) return new int[]{naturalW() - HudStyle.PAD * 2, naturalH() - HudStyle.PAD * 2};
        return new int[]{naturalW(), naturalH()};
    }

    @Override
    protected void draw(Ui ui, int x, int y, boolean preview) {
        int pad = background.get() ? HudStyle.PAD : 0;
        if (background.get()) HudStyle.panel(ui, x, y, width, height);
        float average = 0;
        int worn = 0;
        for (float f : left) {
            if (f < 0) continue;
            average += f;
            worn++;
        }
        average = worn == 0 ? 0 : average / worn;
        int color = average > 0.5f ? Theme.GOOD : average > 0.25f ? Theme.WARN : Theme.BAD;
        int bx = x + pad, by = y + pad, bw = width - pad * 2;
        HudStyle.stat(ui, bx, by, bw, "Armor", Math.round(average * 100) + "%", average, color);
        int iy = by + HudStyle.STAT_H + 4;
        for (int i = 0; i < 4; i++) {
            ItemStack s = stacks[i];
            int ix = bx + i * (CELL + GAP);
            if (s.isEmpty()) {
                ui.round(ix + 1, iy + 1, CELL - 2, CELL - 2, HudStyle.radius(ui, 3), ui.theme.tile());
                continue;
            }
            ui.g.renderItem(s, ix + 1, iy);
            int barW = CELL - 2;
            float f = Math.max(0f, Math.min(1f, left[i]));
            int wear = f > 0.5f ? Theme.GOOD : f > 0.25f ? Theme.WARN : Theme.BAD;
            ui.rect(ix + 1, iy + CELL - 2, barW, 1, ui.theme.track());
            ui.rect(ix + 1, iy + CELL - 2, Math.max(1, Math.round(barW * f)), 1, wear);
        }
    }
}
