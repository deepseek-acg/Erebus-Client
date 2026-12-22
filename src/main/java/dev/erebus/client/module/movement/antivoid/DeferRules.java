package dev.erebus.client.module.movement.antivoid;

/**
 * When Anti Void throws: pure rules from what the module sees each tick.
 *
 * <p>Whatever else can still save the fall gets the first go: Block Clutch, or your own movement keys. The wait ends
 * while the pearl still reaches. What runs out first is not the time to the void but the pearl's way back up to the
 * ground you fell from, a few ticks into the fall, so a throw waits only while one that starts a moment later would
 * still land you somewhere. Without a void fall, a pearl, or while the pearl is on cooldown, nothing is attempted and
 * the reason is kept for the module list.
 */
public final class DeferRules {
    /** LET_GO: no pearl, only the movement keys up until you stand, as the fall lands without them. */
    public enum Act { WAIT, THROW, LET_GO, NONE }

    /** The reason for waiting while a movement key could still save you. */
    static final String CAN_LAND = "you can still land";

    /** What to do this tick, with the reason shown in the module list (null when there is nothing to say). */
    public record Decision(Act act, String why) {
    }

    private DeferRules() {
    }

    /**
     * Decides this tick.
     *
     * @param voidAhead  the fall forecast ends below the kill height
     * @param havePearl  an ender pearl is in the hotbar
     * @param onCooldown the pearl is on cooldown
     * @param screenOpen a screen is open (no click can go out)
     * @param clutch     Block Clutch is catching the fall, or still has a save to come
     * @param steerable  some use of the movement keys would still land you
     * @param landsLater a throw that starts a few ticks from now would still land you somewhere
     * @param planReady  a throw has been found and is ready
     */
    public static Decision decide(boolean voidAhead, boolean havePearl, boolean onCooldown, boolean screenOpen,
                                  boolean clutch, boolean steerable, boolean landsLater, boolean planReady) {
        if (!voidAhead) return new Decision(Act.NONE, null);
        if (screenOpen) return new Decision(Act.NONE, "screen open");
        if (!havePearl) return new Decision(Act.NONE, "no pearl");
        if (onCooldown) return new Decision(Act.NONE, "pearl cooldown");
        if (!planReady) return new Decision(Act.WAIT, "planning");
        if (clutch && landsLater) return new Decision(Act.WAIT, "waiting for clutch");
        if (steerable && landsLater) return new Decision(Act.WAIT, CAN_LAND);
        return new Decision(Act.THROW, null);
    }
}
