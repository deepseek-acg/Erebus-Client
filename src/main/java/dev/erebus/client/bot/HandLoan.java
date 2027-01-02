package dev.erebus.client.bot;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.mixin.KeyMappingAccess;
import dev.erebus.client.module.combat.AutoPearl;
import dev.erebus.client.module.combat.CrystalAura;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;

import java.util.function.Predicate;

/**
 * The hands, borrowed for one pearl ({@link Toss}) or one apple ({@link Meal}): puts the item in hand by its number key
 * and brings the sword back after it, also when another module took the hands in between ({@link SlotDebt}).
 */
final class HandLoan {
    private final Minecraft mc = Minecraft.getInstance();
    private final Object borrower;
    /** The hotbar slot picked for the item, -1 before that, and the one that was held when it began. */
    private int picked, before;

    /** @param borrower who holds the {@link InputLock} meanwhile */
    HandLoan(Object borrower) {
        this.borrower = borrower;
    }

    /**
     * Whether the hands may be taken: free ones, or Crystal Aura's, which waits for them. Whatever else holds them is
     * better not cut off in the middle, Auto Totem and Anti D-Tap above all.
     */
    static boolean free(LocalPlayer p) {
        // Anti D-Tap keeps its totem in hand without the lock after another module had the hands
        if (p.getMainHandItem().is(Items.TOTEM_OF_UNDYING)) return false;
        return InputLock.holder() == null || InputLock.holder() instanceof CrystalAura;
    }

    /**
     * Whether what is under the crosshair takes a use click for itself. A crystal doesn't, and in a crystal fight there
     * often is one.
     */
    static boolean clickTaken() {
        boolean crystal = Crosshair.current() instanceof EntityHitResult e && e.getEntity() instanceof EndCrystal;
        return !crystal && AutoPearl.clickTaken();
    }

    /** Takes the hands, and notes what to give back. */
    void take() {
        picked = -1;
        before = InputSim.slotToGiveBack(InputLock.heldByOther(borrower));
        InputLock.take(borrower);
    }

    /**
     * Puts the item in hand. Not while a press is still to be read: a module may have clicked this very tick, before
     * the hands were taken from it, and that click would use the item wherever we look.
     */
    void pick(int slot) {
        if (InputSim.selectedSlot() != slot && InputSim.clickOrSlotQueued()) return;
        InputSim.selectSlot(slot);
        picked = slot;
    }

    /** Back to the sword, unless something else than the item was picked meanwhile. */
    void giveSlotBack() {
        if (picked < 0) return;
        if (InputSim.selectedSlot() != picked) {
            unpress(mc.options.keyHotbarSlots[picked]); // pressed on this tick, so not in hand yet
        } else if (!InputSim.slotKeyQueued()) {
            InputSim.returnSlot(swordSlot());
        }
    }

    /**
     * Brings the sword back once whoever took the hands is done with them, or forgets it.
     *
     * @return whether that is over
     */
    boolean settle() {
        SlotDebt.Act act = SlotDebt.next(InputSim.selectedSlot(), picked, InputLock.holder() == null,
                mc.gui.screen() != null, InputSim.clickOrSlotQueued());
        if (act == SlotDebt.Act.PAY) InputSim.returnSlot(swordSlot());
        return act != SlotDebt.Act.WAIT;
    }

    /** Takes back a press the game hasn't read yet. */
    static void unpress(KeyMapping key) {
        ((KeyMappingAccess) key).erebus$setClickCount(0);
    }

    /** The slot held before, or a sword's when that one was something else: a module's crystal, say. */
    private int swordSlot() {
        return slotOf(s -> s.is(ItemTags.SWORDS), before, before);
    }

    /** A hotbar slot with such an item, {@code first} if it has one, or {@code none}. */
    static int slotOf(Predicate<ItemStack> wanted, int first, int none) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return none;
        if (wanted.test(p.getInventory().getItem(first))) return first;
        for (int i = 0; i < 9; i++) if (wanted.test(p.getInventory().getItem(i))) return i;
        return none;
    }
}
