package dev.erebus.client.module.movement.antivoid;

/**
 * When Anti Void throws: pure rules from what the module sees each tick.
 *
 * <p>Block Clutch gets the first go. While it is catching, a throw waits until the last ticks a pearl can still land
 * before the void (the landing needs {@code throwTicks}: the turn, the round trip and the pearl's flight): the void
 * is worse than a half-built bridge, so at that deadline Anti Void throws anyway. Without a void fall, a pearl, or
 * while the pearl is on cooldown, nothing is attempted and the reason is kept for the module list.
 */
public final class DeferRules {
    public enum Act { WAIT, THROW, NONE }

    /** What to do this tick, with the reason shown in the module list (null when there is nothing to say). */
    public record Decision(Act act, String why) {
    }

    private DeferRules() {
    }

    /**
     * Decides this tick.
     *
     * @param voidAhead      the fall forecast ends below the kill height
     * @param havePearl      an ender pearl is in the hotbar
     * @param onCooldown     the pearl is on cooldown
     * @param screenOpen     a screen is open (no click can go out)
     * @param clutchCatching Block Clutch is catching the fall now
     * @param ticksLeft      ticks until the feet pass the kill height
     * @param throwTicks     ticks from now until the planned pearl lands (turn, round trip and flight)
     * @param planReady      a throw has been found and is ready
     */
    public static Decision decide(boolean voidAhead, boolean havePearl, boolean onCooldown, boolean screenOpen,
                                  boolean clutchCatching, int ticksLeft, int throwTicks, boolean planReady) {
        if (!voidAhead) return new Decision(Act.NONE, null);
        if (screenOpen) return new Decision(Act.NONE, "screen open");
        if (!havePearl) return new Decision(Act.NONE, "no pearl");
        if (onCooldown) return new Decision(Act.NONE, "pearl cooldown");
        if (!planReady) return new Decision(Act.WAIT, "planning");
        if (clutchCatching && ticksLeft > throwTicks + 2) return new Decision(Act.WAIT, "waiting for clutch");
        return new Decision(Act.THROW, null);
    }
}
