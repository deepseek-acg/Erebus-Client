package dev.erebus.client.module.combat.crystal;

/**
 * Pure rules for Crystal Aura's manual session: while the player holds right-click with a sword, whatever their own
 * crosshair is on gets the one click that keeps crystals going there. A crystal is broken, obsidian or bedrock gets a
 * crystal, another solid block gets obsidian. There is no opponent, no rating and no aiming in here: where the player
 * looks is the whole decision.
 */
public final class ManualCrystals {
    /** A tick long before any other: what hasn't happened yet. */
    public static final int NEVER = -100_000;
    /**
     * Ticks the crosshair has to be off every base, after the session's last click, before a new obsidian block. The
     * player's own blasts knock the crosshair about, and each block it crossed would get obsidian without this.
     */
    static final int OBSIDIAN_REST = 5;

    private ManualCrystals() {
    }

    /** What the crosshair asks for this tick. */
    public enum Action { NONE, OBSIDIAN, CRYSTAL, BREAK }

    /**
     * What the player's crosshair is on, within the game's own reach.
     *
     * @param crystal      an end crystal
     * @param base         obsidian or bedrock
     * @param crystalFits  a crystal can go on that base right now
     * @param obsidianFits obsidian can go into the cell a click on this block fills
     * @param usable       a block whose right-click does something of its own (a chest, a door)
     */
    public record Look(boolean crystal, boolean base, boolean crystalFits, boolean obsidianFits, boolean usable) {
        /** The air, or an entity that isn't a crystal. */
        public static final Look NOTHING = new Look(false, false, false, false, false);
    }

    /**
     * The click for this tick. A crystal is broken even with none left to place, so the last one placed doesn't stay
     * standing beside the player.
     *
     * @param obsidianRested see {@link #obsidianRested}
     */
    public static Action decide(Look look, boolean hasCrystals, boolean hasObsidian, boolean obsidianRested) {
        if (look.crystal()) return Action.BREAK;
        if (look.usable() || !hasCrystals) return Action.NONE;
        if (look.base()) return look.crystalFits() ? Action.CRYSTAL : Action.NONE;
        return look.obsidianFits() && hasObsidian && obsidianRested ? Action.OBSIDIAN : Action.NONE;
    }

    /**
     * Whether a new obsidian block may go down at {@code now}: {@link #OBSIDIAN_REST} ticks after both the last click
     * and the last tick the crosshair was on a base or a crystal ({@link #NEVER} for neither yet).
     */
    public static boolean obsidianRested(int now, int lastClick, int lastOnBase) {
        return now - Math.max(lastClick, lastOnBase) >= OBSIDIAN_REST;
    }

    /**
     * Whether what the crosshair is on may start a session. A chest never does, and neither does a bare block with no
     * obsidian to put there: the session could do nothing, and the player's right-click (a shield, food) would be gone.
     *
     * @param onBlock the crosshair is on a block, whatever fits there
     */
    public static boolean starts(boolean onBlock, Look look, boolean hasCrystals, boolean hasObsidian) {
        if (!hasCrystals || look.usable()) return false;
        return look.crystal() || look.base() || onBlock && hasObsidian;
    }

    /**
     * Whether the session runs this tick. Once started it goes on wherever the crosshair wanders, until right-click is
     * let go or the sword leaves the player's hand ({@link ManualRules#manualHeld}), an item is in use, a screen opens
     * or the crystals are gone.
     *
     * @param running  whether it was running already
     * @param held     right-click is held with a sword, and the settings ask for a session
     * @param crystals the player carries crystals, or the last one is still to be broken
     * @param mayStart {@link #starts}, and nothing else is in the way; only asked when it isn't running
     */
    public static boolean runs(boolean running, boolean held, boolean usingItem, boolean screenOpen, boolean crystals,
                               boolean mayStart) {
        return held && !usingItem && !screenOpen && crystals && (running || mayStart);
    }

    /**
     * Whether the game's own right-click is held back this tick: only during a session, never over an item in use.
     * While another module has the hands it may need the use key (a shield), so then only as long as the session's own
     * obsidian or crystal is still in hand, which the game would go on placing.
     */
    public static boolean suppressUse(boolean session, boolean usingItem, boolean othersHands, boolean ownItemInHand) {
        return session && !usingItem && (!othersHands || ownItemInHand);
    }
}
