package dev.erebus.client.bot;

import dev.erebus.client.module.combat.pearl.PearlAim;
import dev.erebus.client.module.combat.pearl.PearlAim.Throw;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Whether a pearl beats staying, why, and where to. There are three reasons to throw, tried in turn: to come down when
 * they knocked us up, to take their hit into hurt time, and to get close. No game state: {@link Ask} answers what
 * needs the world.
 *
 * <p>Ticks count from now. A landing comes after the lead and the flight.
 */
public final class PearlMoves {
    /**
     * A throw and back is a full recharge, so in reach of them one is only worth it while the sword has little to lose.
     * Out of reach there is nothing to hit.
     */
    private static final float SPENT = 0.35f;
    /** A landing never leaves this little health or less. */
    private static final double KEPT = 6;
    /** A spot with this many half hearts more waiting than here is never taken. */
    private static final float WORSE = 4;

    /** Blocks over the floor from which a throw down can be worth it. */
    private static final double KNOCKED_UP = 0.5;
    /** Ticks a throw down has to be quicker than falling. */
    private static final int SOONER = 3;
    /** What an entity in the air loses of its upward speed a tick, and then keeps of it. */
    private static final double GRAVITY = 0.08, DRAG = 0.98;

    /** How far off their hit is still to be expected: their reach and a step. */
    private static final double SHIELD_RANGE = 3.6;
    /** Swords both charge fully in this many ticks. */
    private static final double CHARGE_TICKS = 12.5;
    /** How charged a sword has to be for its hit to count. */
    private static final double CHARGED = 0.9;
    /** Ticks after a landing within which their hit does no knockback. */
    private static final int SHIELDED = 8;
    /** How far from our feet the other spots to shield at lie: enough to leave a bad place. */
    private static final double ASIDE = 1.5;

    /** From this far walking leaves us open too long, and beyond the far end a pearl doesn't get there. */
    private static final double NEAR = 4.5, FAR = 40;
    /** How far in front of them to come out: in reach after a step. */
    private static final double SHORT = 2.5;
    /** How far off our feet, counted flat, a pearl to them has to bring us: somebody running at us gets here alone. */
    private static final double GAIN = 2;
    /** How far under their ground the floor of a pearl to them may be: a jump gets that high. */
    private static final double LOWER = 1.25;

    private PearlMoves() {
    }

    /** What a throw is for. */
    public enum Why {
        DOWN, SHIELD, CLOSE,
        /** To get away from them ({@link AwaySpots}). {@link #choose} never gives this one. */
        AWAY
    }

    /**
     * The fight right now.
     *
     * @param myCharge    our sword's charge, 0 to 1
     * @param foeCharge   theirs, with whatever they hold
     * @param foeArmed    they hold something whose hit counts
     * @param me          our feet
     * @param velocity    how far we move a tick
     * @param floor       the height of the ground under us
     * @param health      ours, in half hearts
     * @param cost        half hearts a landing takes off us now, outside hurt time
     * @param foe         their feet
     * @param foeVelocity how far they move a tick
     * @param foeFloor    the height of the ground under them, also while they are in the air
     * @param lead        ticks of turning and ping before a pearl leaves
     * @param hurtLeft    ticks left of our hurt time
     * @param cooldown    ticks before a pearl can be thrown again
     */
    public record Scene(float myCharge, float foeCharge, boolean foeArmed, Vec3 me, Vec3 velocity, boolean onGround,
                        double floor, float health, double cost, Vec3 foe, Vec3 foeVelocity,
                        double foeFloor, int lead, int hurtLeft, int cooldown) {
    }

    /** What only the world can tell. */
    public interface Ask {
        /**
         * The throw that comes out at a spot: at most {@link PearlAim#MISS} beside it, counted flat, and hardly above
         * it. Null when there is none or the landing is unsafe.
         */
        @Nullable Throw to(Vec3 spot);

        /** The quickest way down out of the air; null likewise. */
        @Nullable Throw down();

        /**
         * The height of the ground somebody could stand on there, from a few blocks above our feet to a few below; the
         * highest if there is more than one, and NaN for none.
         */
        double ground(double x, double z);

        /** The height of the floor we stand on in the end when a throw lands there. */
        double floor(Vec3 lands);

        /** The damage waiting at a place. Dear. */
        float ready(Vec3 feet);
    }

    /** Which reasons are switched on. */
    public record Weights(boolean down, boolean shield, boolean close) {
    }

    /** The throw to make and what for. */
    public record Move(Why why, Throw toss) {
    }

    /** The throw that beats staying, or null to stay. */
    public static @Nullable Move choose(Scene s, Ask ask, Weights w) {
        if (s.cooldown() > 0) return null;
        boolean spent = s.myCharge() < SPENT;
        Places places = new Places(s.me(), ask);
        Move move = w.down() && spent ? down(s, ask, places) : null;
        if (move == null && w.shield() && spent) move = shield(s, ask, places);
        if (move == null && w.close()) move = close(s, ask, places);
        return move;
    }

    private static @Nullable Move down(Scene s, Ask ask, Places places) {
        if (s.onGround() || s.me().y - s.floor() <= KNOCKED_UP) return null;
        Throw toss = ask.down();
        if (toss == null || !healthAllows(s, toss) || !stillFalling(s, landing(s, toss) + SOONER - 1)) return null;
        return places.tooBad(places.ready(toss.lands())) ? null : new Move(Why.DOWN, toss);
    }

    /**
     * Their charged hit is due just after we could have landed: land, and it does no knockback. Our hurt time has to be
     * over a tick before that, as a landing within it starts none of its own. Without a weapon in hand they have no
     * such hit coming: their charge then is the other item's, and it empties when the weapon comes back.
     */
    private static @Nullable Move shield(Scene s, Ask ask, Places places) {
        if (!s.foeArmed() || s.me().distanceTo(s.foe()) > SHIELD_RANGE) return null;
        // the first tick their charge counts; the allowance keeps float charges from rounding up a tick
        int due = (int) Math.max(0, Math.ceil((CHARGED - s.foeCharge()) * CHARGE_TICKS - 1e-4));
        if (due <= s.lead()) return null;
        Vec3 me = s.me();
        double y = s.floor();
        // our own feet first, so that they win a tie
        List<Vec3> spots = List.of(me, new Vec3(me.x + ASIDE, y, me.z), new Vec3(me.x - ASIDE, y, me.z),
                new Vec3(me.x, y, me.z + ASIDE), new Vec3(me.x, y, me.z - ASIDE));
        Throw best = null;
        float least = Float.POSITIVE_INFINITY;
        for (Vec3 spot : spots) {
            Throw toss = ask.to(spot);
            if (toss == null) continue;
            int landing = landing(s, toss);
            if (s.hurtLeft() >= landing || due <= landing || due - landing > SHIELDED || !healthAllows(s, toss)) {
                continue;
            }
            float ready = places.ready(toss.lands());
            if (ready < least) {
                best = toss;
                least = ready;
            }
        }
        return best == null || places.tooBad(least) ? null : new Move(Why.SHIELD, best);
    }

    private static @Nullable Move close(Scene s, Ask ask, Places places) {
        double distance = flat(s.foe(), s.me());
        if (distance < NEAR || distance > FAR) return null;
        // aimed at where they are, to learn how long it takes, then once more at where they will be by then
        Throw first = ask.to(inFront(s.foe(), s.me()));
        if (first == null) return null;
        Vec3 there = s.foe().add(s.foeVelocity().multiply(1, 0, 1).scale(landing(s, first)));
        Throw toss = ask.to(inFront(there, s.me()));
        if (toss == null || flat(toss.lands(), s.me()) < GAIN || !healthAllows(s, toss)) return null;
        if (!highEnough(s, ask.floor(toss.lands()))) return null;
        return places.tooBad(places.ready(toss.lands())) ? null : new Move(Why.CLOSE, toss);
    }

    /** Whether a pearl to them may end on a floor that high, and not at the foot of their hill or in our own crater. */
    static boolean highEnough(Scene s, double floor) {
        return floor >= s.foeFloor() - LOWER;
    }

    /** The spot short of them on the line to us, at their height. */
    private static Vec3 inFront(Vec3 foe, Vec3 me) {
        return foe.add(me.subtract(foe).multiply(1, 0, 1).normalize().scale(SHORT));
    }

    private static double flat(Vec3 a, Vec3 b) {
        return Math.hypot(a.x - b.x, a.z - b.z);
    }

    private static int landing(Scene s, Throw toss) {
        return s.lead() + toss.ticks();
    }

    private static boolean healthAllows(Scene s, Throw toss) {
        double cost = s.hurtLeft() > landing(s, toss) ? 0 : s.cost();
        return s.health() - cost > KEPT;
    }

    /** Whether falling without a pearl, we are still above the floor after that many ticks. */
    private static boolean stillFalling(Scene s, int ticks) {
        double y = s.me().y, speed = s.velocity().y;
        for (int tick = 0; tick < ticks; tick++) {
            y += speed;
            if (y <= s.floor()) return false;
            speed = (speed - GRAVITY) * DRAG;
        }
        return true;
    }

    /** What stands ready at places, asking about our own only once. */
    private static final class Places {
        private final Vec3 me;
        private final Ask ask;
        private @Nullable Float here;

        Places(Vec3 me, Ask ask) {
            this.me = me;
            this.ask = ask;
        }

        float ready(Vec3 feet) {
            if (!feet.equals(me)) return ask.ready(feet);
            if (here == null) here = ask.ready(me);
            return here;
        }

        /** Whether that much waiting at a spot rules it out against staying. */
        boolean tooBad(float there) {
            return there - ready(me) > WORSE;
        }
    }
}
