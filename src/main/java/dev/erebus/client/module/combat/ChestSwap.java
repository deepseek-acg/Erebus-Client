package dev.erebus.client.module.combat;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputSim;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.Set;

/**
 * Moves a chestplate and an elytra between the chest slot and a hotbar slot.
 *
 * <p>An elytra only glides, and the game refuses a smash while gliding, so an elytra mace has to take the elytra
 * off for the hit. The way players do it is a right-click with the chestplate in hand, which swaps it with what is worn
 * ({@code Equippable.swapWithEquipmentSlot}), and the elytra goes back on the same way ({@link #wear}). Without a
 * chestplate there is only the inventory swap ({@link #swap}): a hotbar number pressed over the chest slot, with no
 * screen, as a screen mid-dive would cost the ticks the fall doesn't have. Grim flags that click as MultiActionsC
 * while you sprint, sneak or hold a movement key, which a dive nearly always does, and drops it.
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

    /** Whether this is a real chestplate, not a filler that only took the elytra's place. */
    static boolean chestplate(ItemStack stack) {
        return CHESTPLATES.contains(stack.getItem());
    }

    /**
     * Whether a right-click from the hotbar puts this on your chest: a chestplate, or the elytra. A chestplate with
     * Curse of Binding worn would refuse, but then no swap of any kind gets it off.
     */
    static boolean wornByUse(ItemStack stack) {
        return CHESTPLATES.contains(stack.getItem()) || stack.is(Items.ELYTRA);
    }

    /**
     * Whether a right-click now would reach the item instead of something under the crosshair: a door, a chest, a
     * villager, an armor stand or an item frame takes the click itself. A player under it doesn't, and the item gets
     * it. The game also drops the click while you use an item or break a block.
     */
    static boolean useClear(Player p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null || mc.level == null || p.isUsingItem() || mc.gameMode.isDestroying()) return false;
        HitResult hit = Crosshair.current();
        if (hit instanceof EntityHitResult e) return e.getEntity() instanceof Player;
        return !(hit instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && AutoPot.clickable(mc.level.getBlockState(b.getBlockPos())));
    }

    /**
     * Picks the hotbar slot and right-clicks it, putting what it holds on and what was worn into that slot. The game
     * reads the number key before the use key, so both go out on one tick. False when the click couldn't be queued.
     */
    static boolean wear(int hotbar) {
        if (hotbar < 0 || hotbar > 8) return false;
        InputSim.selectSlot(hotbar);
        return InputSim.use();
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
        mc.gameMode.handleContainerInput(0, CHEST_SLOT, hotbar, ContainerInput.SWAP, p);
        return true;
    }
}
