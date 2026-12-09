package dev.erebus.client.hud.elements;

import dev.erebus.client.gui.Ui;
import dev.erebus.client.hud.HudElement;
import dev.erebus.client.hud.HudStyle;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.theme.Theme;
import dev.erebus.client.util.Colors;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Your inventory at a glance: the 27 storage slots in a 9×3 grid, with counts and a durability bar on what's worn, and
 * the hotbar as a row underneath with the slot you're holding marked. Items stay where they are in your inventory
 * rather than being packed into the corner, so the HUD mirrors what you'd see in the inventory screen.
 */
public final class InventoryElement extends HudElement {
    private static final int CELL = 18;
    private static final int HOTBAR_GAP = 4;

    private final BoolSetting hotbar = add(new BoolSetting("Hotbar", "Show the hotbar as a row under the storage slots.",
            true));
    private final BoolSetting durability = add(new BoolSetting("Durability", "A bar under each worn item.", true));
    private final BoolSetting held = add(new BoolSetting("Mark held slot", "Outline the hotbar slot you're holding.", true));
    private final BoolSetting background = add(new BoolSetting("Background", true));

    private final ItemStack[] stacks = new ItemStack[36];
    private int selected = -1;
    private ItemStack[] sampleStacks;

    public InventoryElement() {
        super("inventory", "Inventory", "Your 27 storage slots with counts and durability, and the hotbar row with the slot "
                + "you're holding marked.", false, HAnchor.RIGHT, VAnchor.BOTTOM, 4, 100);
    }

    private int rows() {
        return hotbar.get() ? 4 : 3;
    }

    private int naturalW() {
        return 9 * CELL + HudStyle.PAD * 2;
    }

    private int naturalH() {
        return 3 * CELL + (hotbar.get() ? HOTBAR_GAP + CELL : 0) + HudStyle.PAD * 2;
    }

    /** One item in the sample inventory: its slot, what it is, how many, and how worn (0 for undamaged). */
    private record Sample(int slot, Item item, int count, int damage) {
    }

    /** Built on first use, not when the class loads, so no item is touched before the game has its registries. */
    private static Sample[] sampleItems() {
        if (SAMPLE_ITEMS == null) {
            SAMPLE_ITEMS = new Sample[]{
                    new Sample(9, Items.DIAMOND_SWORD, 1, 900), new Sample(10, Items.BOW, 1, 200),
                    new Sample(11, Items.ARROW, 64, 0), new Sample(12, Items.ENDER_PEARL, 16, 0),
                    new Sample(13, Items.OBSIDIAN, 64, 0), new Sample(14, Items.TOTEM_OF_UNDYING, 1, 0),
                    new Sample(15, Items.GOLDEN_APPLE, 64, 0), new Sample(16, Items.END_CRYSTAL, 32, 0),
                    new Sample(17, Items.EXPERIENCE_BOTTLE, 64, 0), new Sample(18, Items.NETHERITE_PICKAXE, 1, 1200),
                    new Sample(19, Items.SHIELD, 1, 0), new Sample(20, Items.WATER_BUCKET, 1, 0),
                    new Sample(21, Items.ENCHANTED_GOLDEN_APPLE, 3, 0), new Sample(22, Items.ENDER_CHEST, 1, 0),
                    new Sample(23, Items.FIREWORK_ROCKET, 64, 0), new Sample(24, Items.COBWEB, 12, 0),
                    new Sample(25, Items.GOLDEN_CARROT, 64, 0), new Sample(26, Items.LAVA_BUCKET, 1, 0),
                    new Sample(0, Items.DIAMOND_SWORD, 1, 0), new Sample(1, Items.NETHERITE_PICKAXE, 1, 0),
                    new Sample(2, Items.OBSIDIAN, 64, 0), new Sample(3, Items.END_CRYSTAL, 64, 0),
                    new Sample(4, Items.TOTEM_OF_UNDYING, 1, 0), new Sample(5, Items.GOLDEN_APPLE, 64, 0),
                    new Sample(6, Items.WATER_BUCKET, 1, 0), new Sample(7, Items.ENDER_PEARL, 16, 0),
                    new Sample(8, Items.ARROW, 64, 0)};
        }
        return SAMPLE_ITEMS;
    }

    private static Sample[] SAMPLE_ITEMS;

    /** Sample items for the editor opened from the title screen, where there is no inventory to read. */
    private ItemStack[] samples() {
        if (sampleStacks == null) {
            sampleStacks = new ItemStack[36];
            for (int i = 0; i < sampleStacks.length; i++) sampleStacks[i] = ItemStack.EMPTY;
            for (Sample s : sampleItems()) {
                ItemStack stack = new ItemStack(s.item, s.count);
                if (s.damage > 0) stack.setDamageValue(s.damage);
                sampleStacks[s.slot] = stack;
            }
        }
        return sampleStacks;
    }

    @Override
    protected int[] measure(Ui ui, boolean preview) {
        LocalPlayer p = ui.mc.player;
        if (p == null && !preview) return new int[]{0, 0};
        ItemStack[] from = p != null ? null : samples();
        for (int i = 0; i < 36; i++) stacks[i] = p != null ? p.getInventory().getItem(i) : from[i];
        selected = p != null ? p.getInventory().getSelectedSlot() : 4;
        if (!background.get()) return new int[]{naturalW() - HudStyle.PAD * 2, naturalH() - HudStyle.PAD * 2};
        return new int[]{naturalW(), naturalH()};
    }

    @Override
    protected void draw(Ui ui, int x, int y, boolean preview) {
        int pad = background.get() ? HudStyle.PAD : 0;
        if (background.get()) HudStyle.panel(ui, x, y, width, height);
        int rows = rows();
        for (int r = 0; r < rows; r++) {
            boolean bar = r == 3;
            int rowY = y + pad + r * CELL + (bar ? HOTBAR_GAP : 0);
            for (int c = 0; c < 9; c++) {
                int slot = bar ? c : 9 + r * 9 + c;
                int cx = x + pad + c * CELL;
                if (bar && held.get() && slot == selected) {
                    ui.round(cx, rowY, CELL, CELL, 3, Colors.withAlpha(ui.theme.accent(), 0x30));
                    ui.border(cx, rowY, CELL, CELL, 3, Colors.withAlpha(ui.theme.accent(), 0xA0));
                }
                ItemStack s = stacks[slot];
                if (s == null || s.isEmpty()) continue;
                ui.g.renderItem(s, cx + 1, rowY + 1);
                if (s.getCount() > 1) {
                    String n = Integer.toString(s.getCount());
                    ui.textShadowed(n, cx + CELL - 2 - ui.widthBold(n), rowY + CELL - 10, 0xFFFFFFFF, true);
                }
                if (durability.get() && s.isDamageableItem() && s.getDamageValue() > 0) {
                    float left = 1f - s.getDamageValue() / (float) s.getMaxDamage();
                    int color = left > 0.5f ? Theme.GOOD : left > 0.25f ? Theme.WARN : Theme.BAD;
                    int bw = CELL - 4;
                    ui.rect(cx + 2, rowY + CELL - 3, bw, 1, ui.theme.track());
                    ui.rect(cx + 2, rowY + CELL - 3, Math.max(1, Math.round(bw * left)), 1, color);
                }
            }
            if (r == 2 && hotbar.get()) {
                ui.rect(x + pad, rowY + CELL + 1, 9 * CELL, 1, Colors.withAlpha(ui.theme.accent(), 0x28));
            }
        }
    }
}
