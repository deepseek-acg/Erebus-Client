package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputSim;
import net.minecraft.client.Minecraft;

/** A hotbar slot borrowed for one action and given back after it, unless the player picked another one meanwhile. */
final class SlotLoan {
    private int own = -1, borrowed = -1;

    /** Selects {@code slot}, remembering the one you had. The pick counts for a use click queued in the same tick. */
    void take(int slot) {
        if (own < 0) own = InputSim.selectedSlot();
        borrowed = slot;
        InputSim.selectSlot(slot);
    }

    /** Goes back to the slot you had, if the borrowed one is still selected. */
    void giveBack() {
        Minecraft mc = Minecraft.getInstance();
        if (own >= 0 && mc.player != null && InputSim.selectedSlot() == borrowed) {
            if (mc.gui.screen() == null) InputSim.selectSlot(own);
            else mc.player.getInventory().setSelectedSlot(own); // no key works in a screen; the game sends the change
        }
        drop();
    }

    /** Forgets the loan and leaves the selection alone: the player reached for something else. */
    void drop() {
        own = borrowed = -1;
    }
}
