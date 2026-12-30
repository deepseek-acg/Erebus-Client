package dev.erebus.client.module.combat.clicker;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The pure decisions behind Auto Clicker, free of game state so they can be tested: how fast an opponent is closing
 * the gap, the ticks until they come into reach, whether a click may go out now, and when to clear an attack lockout.
 */
public final class ClickerMath {
    private static final long TICK = 50_000_000L;

    /** The latest a click is held for someone, in ticks before they arrive (see {@link #loads}). */
    private static final double LAST_TICK = 1.5;

    private ClickerMath() {
    }

    /**
     * How fast the gap to an opponent is closing, in blocks a tick: their velocity relative to yours along the line from
     * your eyes to them ({@code to} is that line, {@code rel} the relative velocity). Positive when the gap is
     * shrinking, 0 or less when they are not coming any closer.
     */
    public static double closing(double toX, double toY, double toZ, double relX, double relY, double relZ) {
        double len = Math.sqrt(toX * toX + toY * toY + toZ * toZ);
        if (len < 1e-6) return 0; // standing inside them: no direction to close along
        return -(relX * toX + relY * toY + relZ * toZ) / len;
    }

    /**
     * Ticks until a gap of {@code gap} blocks closes at {@code closing} blocks a tick: 0 when they are already inside
     * reach, infinite when they are not closing at all (or NaN, which the caller's window check rejects).
     */
    public static double ticksToClose(double gap, double closing) {
        if (gap <= 0) return 0;
        if (!(closing > 0)) return Double.POSITIVE_INFINITY;
        return gap / closing;
    }

    /**
     * Ticks until an opponent comes into reach while you look at them: infinite for one the crosshair is not on the
     * line of, one who isn't closing in, one farther than {@code maxGap} outside reach, or one already inside it.
     *
     * <p>The gap is measured along the crosshair, because that is how the game measures reach. Below eye height the
     * nearest point of the body is inside reach a tick or two before the point under the crosshair is, and calling
     * them arrived by then let a swing go at the air on the tick before the first hit.
     *
     * @param body the box the game picks them by
     * @param rel  their movement over the last tick relative to yours
     */
    public static double arrival(AABB body, Vec3 eye, Vec3 view, double reach, double maxGap, Vec3 rel) {
        if (body.contains(eye)) return Double.POSITIVE_INFINITY; // in reach already
        Vec3 seen = body.clip(eye, eye.add(view.scale(reach + maxGap))).orElse(null);
        if (seen == null) return Double.POSITIVE_INFINITY;
        double gap = seen.distanceTo(eye) - reach;
        Vec3 to = body.getCenter().subtract(eye);
        double closing = closing(to.x, to.y, to.z, rel.x, rel.y, rel.z);
        if (gap < 0 || !(closing > 0)) return Double.POSITIVE_INFINITY; // at exactly reach the game has no hit yet
        return ticksToClose(gap, closing);
    }

    /**
     * Whether someone {@code ticks} away is close enough to hold a click for. A look ahead of 0 still means "ready on
     * the tick before they arrive". Half a tick is on top of that, as the closing speed is only an estimate.
     */
    public static boolean loads(double ticks, double lookAheadMs) {
        return ticks <= Math.max(LAST_TICK, lookAheadMs / 50.0);
    }

    /** What the crosshair is on, inside reach. */
    public enum Aim {
        /** Air, or a block or an entity past reach. */
        NOTHING,
        BLOCK,
        ENTITY
    }

    /** What Auto Clicker should do with the attack key before timing a click. */
    public enum Action {
        /** Not on a block in reach and no lockout: run the rhythm and click when due. */
        CLICK,
        /** Leave the held key to break a block in reach. */
        PAUSE,
        /** Let go of the key for one tick so the game clears its post-miss lockout. */
        LIFT,
        /** Nobody in reach yet, but someone is about to be: keep the click for them instead of swinging at air. */
        HOLD
    }

    /**
     * What Auto Clicker should do with the attack key this tick. A pending post-miss lockout goes first: the game
     * neither attacks nor breaks while it is on, so it is cleared even with a break begun. Then a block inside reach
     * pauses the clicks, because the held key breaks it, and a click {@code armed} for someone about to arrive is not
     * spent on air: that swing would lock attacks on the very tick they come into reach.
     *
     * <p>Whether the game still has a break going is not asked. It says so for one tick too long (the break ends in the
     * game's own input step, after this), so a click waiting for that went out a tick late when the crosshair went from
     * a block to an opponent.
     */
    public static Action action(Aim aim, boolean locked, boolean armed) {
        if (locked) return Action.LIFT;
        return switch (aim) {
            case BLOCK -> Action.PAUSE;
            case ENTITY -> Action.CLICK;
            case NOTHING -> armed ? Action.HOLD : Action.CLICK;
        };
    }

    /**
     * Whether the button is let go of in the same tick as a click with the crosshair on {@code aim}. A swing at nothing
     * starts the game's 10-tick lockout, which only a released key clears. Cleared on the tick after the swing, that
     * tick could not attack either, so an opponent the crosshair crossed just then was missed. Let go of together
     * with the click, as a finger tapping the button does, the lockout is over before the tick is.
     */
    public static boolean tap(Aim aim) {
        return aim == Aim.NOTHING;
    }

    /**
     * Where on the rhythm's own timeline a click sent on tick {@code now} belongs, for the gap to the next one to start
     * from: the moment it was due, since a click can only go out on the first tick after it. Measured from the tick
     * itself, every gap would be rounded up to whole ticks, and every speed from 11 to 19 would come out as 10. Only the
     * wait for that one tick is made up for, so a stall is not followed by a burst.
     */
    public static long slot(long due, long now) {
        return due == 0 || due > now ? now : Math.max(due, now - TICK);
    }

    /** The earliest another rhythm click may go out: one click at {@code fastestCps} after the last one's {@link #slot}. */
    public static long earliest(long lastClick, long now, double fastestCps) {
        if (lastClick == 0) return now;
        long gap = (long) (1000.0 / Math.max(1, fastestCps) * 1_000_000L);
        return Math.max(now, lastClick + gap);
    }

    /**
     * When the next rhythm click is due after a tick on which clicks were held back: one that came due meanwhile is
     * due now, so it isn't made up for with faster clicks afterwards. 0 (no rhythm yet) stays 0.
     */
    public static long heldBack(long due, long now) {
        return due == 0 ? 0 : Math.max(due, now);
    }

    /**
     * Whether a click may go out now. A {@code loaded} click was held for an opponent coming into reach: it goes out the
     * moment the game can attack and the crosshair is on them, whatever the rhythm or the set speed says, so an early
     * or late arrival can never make it wait (the game can only send one attack a tick, which is the 20 CPS ceiling
     * anyway). Otherwise the click has to be on the rhythm, or be the first of a hold ({@code due} 0), and past the
     * floor.
     */
    public static boolean dueNow(boolean loaded, long due, long now, long floor) {
        if (loaded) return true;
        return now >= Math.max(due == 0 ? now : due, floor);
    }
}
