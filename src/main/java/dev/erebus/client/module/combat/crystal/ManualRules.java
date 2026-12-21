package dev.erebus.client.module.combat.crystal;

/**
 * Pure rules for Crystal Aura's Manual mode and Manual override. Manual mode lets the player drive the same spot
 * engine as "Always" while they hold right-click with a sword: an existing base or crystal is spammed with crystals,
 * and a spot with neither gets obsidian then a crystal. Manual override makes only manual mode work, ignoring normal
 * activation and chained hit crystals (including Auto Pearl's chain planning), and turning it on also enables manual
 * behaviour so it is never a dead toggle.
 */
public final class ManualRules {
    private ManualRules() {
    }

    /**
     * Whether manual mode is driving right now. Manual override implies manual behaviour, so Manual mode does not
     * need to be on separately. The sword is judged from the player's own hand, which stays the sword while the aura
     * briefly holds obsidian or a crystal.
     */
    public static boolean manualHeld(boolean manualMode, boolean manualOverride, boolean useHeld, boolean swordInHand) {
        return (manualMode || manualOverride) && useHeld && swordInHand;
    }

    /**
     * Whether Crystal Aura should hold back the game's held-use repeat right now. While the player is using an item
     * (eating, shielding, drawing a bow), clearing the use key would make the game release that item, so manual mode
     * leaves the key alone until the item use ends.
     */
    public static boolean suppressUse(boolean manualMode, boolean manualOverride, boolean useHeld,
                                      boolean swordInHand, boolean usingItem) {
        return !usingItem && manualHeld(manualMode, manualOverride, useHeld, swordInHand);
    }

    /**
     * What an activation mode means right now.
     *
     * <p>While manual is held, it runs as "Always" so any target may be chosen and no hit window is needed. With
     * Manual override on and manual not held, no mode is active: normal activation and chained hit crystals are
     * ignored. Otherwise a chained hit crystal (or a borrowed aura) runs as "After a hit", and a normal aura follows
     * its Activation setting.
     *
     * @param requested       the activation mode being asked about ("After a hit", "Always" or "Hold key")
     * @param manualHeld      whether manual mode is driving right now (see {@link #manualHeld})
     * @param manualOverride  whether Manual override is on
     * @param activation      the module's Activation setting
     * @param chainLive       whether a chained hit crystal is running
     * @param borrowed        whether the aura was switched on only for another module's hit
     * @return whether {@code requested} is the active mode
     */
    public static boolean act(String requested, boolean manualHeld, boolean manualOverride, String activation,
                              boolean chainLive, boolean borrowed) {
        if (manualHeld) return "Always".equals(requested);
        if (manualOverride) return false;
        if (chainLive || borrowed) return "After a hit".equals(requested);
        return requested != null && requested.equals(activation);
    }

    /**
     * Whether another module may arm a chained hit crystal right now. Manual override allows only manual mode, so
     * chained hits are refused instead of pretending the aura will place a crystal the player never asked for.
     */
    public static boolean chainAllowed(boolean manualOverride) {
        return !manualOverride;
    }

    /**
     * Whether the item in hand is the aura's own hotbar swap: it picked that slot, the player's own slot is still
     * known, and the picked slot is still selected. Without the recorded player slot the swap cannot be told from the
     * player's pick, and the hand would be read as obsidian or a crystal instead of the player's sword (Manual mode
     * would stop driving on the next hold).
     */
    public static boolean ownSwap(boolean hasOwnSlot, boolean hasOriginalSlot, boolean selectedIsOwn) {
        return hasOwnSlot && hasOriginalSlot && selectedIsOwn;
    }
}
