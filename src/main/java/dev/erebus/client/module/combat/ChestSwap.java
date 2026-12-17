package dev.erebus.client.module.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Set;

/**
 * Moves a chestplate and an elytra between the chest slot and a hotbar slot with one inventory click: the swap a
 * player makes in their inventory by pressing a hotbar number over the chest slot.
 *
 * <p>An elytra only glides, and the game refuses a smash while gliding, so an elytra mace has to take the elytra
 * off for the hit. Nothing in the world's key bindings does that (the "start gliding" key only starts), which leaves
 * the inventory swap. One click, the same one a player makes, and no screen: a screen mid-dive would cost the ticks
 * the fall doesn't have.
 */
final class ChestSwap {
    /** The chest slot in {@code InventoryMenu}: its armor slots start at the helmet. */
    static final int CHEST_SLOT = 6;

    private static final Set<Item> CHESTPLATES = Set.of(
            Items.LEATHER_CHESTPLATE, Items.COPPER_CHESTPLATE, Items.CHAINMAIL_CHESTPLATE, Items.IRON_CHESTPLATE,
            Items.GOLDEN_CHESTPLATE, Items.DIAMOND_CHESTPLATE, Items.NETHERITE_CHESTPLATE);

    private ChestSwap() {
    }

    /**
     * The hotbar slot to put the elytra into: one holding a chestplate (so the chest slot is never left with
     * something that isn't armor), else an empty one. Never the mace's slot or the one being held, whose item would
     * end up on the player's chest. With {@code anyFiller} (the elytra is put back afterwards), a slot holding
     * anything that isn't a totem, a shield or another elytra will do as the temporary chest item, so a full hotbar
     * with no chestplate doesn't leave the whole feature waiting. -1 when there is nowhere safe.
     */
    static int slotFor(Player p, int maceSlot, boolean anyFiller) {
        int empty = -1;
        int any = -1;
        for (int i = 0; i < 9; i++) {
            if (i == maceSlot || i == p.getInventory().getSelectedSlot()) continue;
            ItemStack stack = p.getInventory().getItem(i);
            if (CHESTPLATES.contains(stack.getItem())) return i;
            if (empty < 0 && stack.isEmpty()) empty = i;
            if (any < 0 && !stack.isEmpty() && !stack.is(Items.TOTEM_OF_UNDYING)
                    && !stack.is(Items.SHIELD) && !stack.is(Items.ELYTRA)) {
                any = i;
            }
        }
        if (empty >= 0) return empty;
        return anyFiller ? any : -1;
    }

    /**
     * Clicks the chest slot with that hotbar slot, exactly as pressing its number key over the chest slot in the
     * inventory screen does. False when another menu is open (a chest, a crafting table: the click would land in
     * that one) or the slot is out of the hotbar. A screen that isn't a container (the dashboard, chat) is fine: the
     * click still goes to the inventory menu, which is the one the check above insists on.
     */
    static boolean swap(Player p, int hotbar) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null) return false;
        if (p.containerMenu == null || p.containerMenu.containerId != 0) return false;
        if (hotbar < 0 || hotbar > 8) return false;
        mc.gameMode.handleInventoryMouseClick(0, CHEST_SLOT, hotbar, ClickType.SWAP, p);
        return true;
    }
}
