package dev.erebus.client.module.combat.crystal;

/**
 * Pure rules for when Crystal Aura's Manual mode is asked for, and for Manual override, which makes only manual mode
 * work: normal activation and chained hit crystals (including Auto Pearl's chain planning) are ignored. Turning the
 * override on also turns on manual behaviour, so it is never a dead toggle. What a manual session then does is in
 * {@link ManualCrystals}.
 */
public final class ManualRules {
    private ManualRules() {
    }

    /**
     * Whether the player asks for a manual session right now. Manual override implies manual behaviour, so Manual mode
     * does not need to be on separately. The sword is judged from the player's own hand, which stays the sword while
     * the aura briefly holds obsidian or a crystal.
     */
    public static boolean manualHeld(boolean manualMode, boolean manualOverride, boolean useHeld, boolean swordInHand) {
        return (manualMode || manualOverride) && useHeld && swordInHand;
    }

    /**
     * What an activation mode means right now.
     *
     * <p>With Manual override on no mode is active: normal activation and chained hit crystals are ignored. Otherwise
     * a chained hit crystal (or a borrowed aura) runs as "After a hit", and a normal aura follows its Activation
     * setting. A manual session asks for no activation at all.
     *
     * @param requested       the activation mode being asked about ("After a hit", "Always" or "Hold key")
     * @param manualOverride  whether Manual override is on
     * @param activation      the module's Activation setting
     * @param chainLive       whether a chained hit crystal is running
     * @param borrowed        whether the aura was switched on only for another module's hit
     * @return whether {@code requested} is the active mode
     */
    public static boolean act(String requested, boolean manualOverride, String activation, boolean chainLive,
                              boolean borrowed) {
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
     * would not start on the next hold).
     */
    public static boolean ownSwap(boolean hasOwnSlot, boolean hasOriginalSlot, boolean selectedIsOwn) {
        return hasOwnSlot && hasOriginalSlot && selectedIsOwn;
    }
}
