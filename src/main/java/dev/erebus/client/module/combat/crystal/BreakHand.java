package dev.erebus.client.module.combat.crystal;

/**
 * Which hand Crystal Aura breaks with so the break and the next crystal's place can go out in one tick. Pure, so the
 * choice is testable without a client.
 *
 * <p>The game handles a tick's hotbar keys before its attack and use clicks, so a slot picked after the break click
 * cannot be in hand for the use click of that same tick. With crystals in the offhand (or already in the main hand)
 * the place needs no swap and a weapon can make the break. With crystals only in the hotbar, the break can be made
 * with the crystal stack itself instead: a crystal breaks on any hit with positive damage, so the use click that
 * follows in the same key step places the next crystal from the same hand.
 */
public final class BreakHand {
    private BreakHand() {
    }

    /**
     * The hotbar slot to hold for the break, or -1 to keep the main hand.
     *
     * @param mainHandBreaks     whether the item in the main hand can break a crystal
     * @param mainHandIsCrystal  whether the main hand already holds end crystals
     * @param placeKeepsMainHand whether the place click after the break can be made from the main hand or offhand
     *                           without a hotbar swap
     * @param crystalSlot        the hotbar slot holding end crystals, or -1
     * @param crystalBreaks      whether the crystal stack itself can break a crystal (Weakness can stop it)
     * @param sameTickPlace      whether a break and its place are made in the same tick (Settle time 0 and Remove on
     *                           hit active)
     * @return the crystal stack's slot when breaking with it keeps the place click in the same tick and the main hand
     *         cannot do the same; otherwise -1 to keep the current hand
     */
    public static int slot(boolean mainHandBreaks, boolean mainHandIsCrystal, boolean placeKeepsMainHand,
                           int crystalSlot, boolean crystalBreaks, boolean sameTickPlace) {
        if (!mainHandBreaks || mainHandIsCrystal || placeKeepsMainHand || !sameTickPlace) return -1;
        return crystalSlot >= 0 && crystalBreaks ? crystalSlot : -1;
    }
}
