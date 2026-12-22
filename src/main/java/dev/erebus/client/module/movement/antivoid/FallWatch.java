package dev.erebus.client.module.movement.antivoid;

import dev.erebus.client.module.movement.BridgeMath;
import dev.erebus.client.module.movement.antivoid.VoidPearlPlanner.Landing;
import java.util.function.Predicate;

/**
 * What Anti Void makes of one tick in the air, before any throw: whether the fall ends in the void, whether anything
 * but a pearl can still save it, and whether the throw has to start now. The module and its tests go by this one class.
 *
 * <p>No fall that lands with the keys as you hold them counts as one into the void. While any other use of the movement
 * keys could still land you ({@link VoidFall#reaches}), letting go of them included, or Block Clutch is saving you, the
 * throw waits, but only as long as a pearl is known that would still land you as surely as now {@value #MARGIN_TICKS}
 * ticks later. The keys stay yours until then. A fall that nothing but a pearl can save is thrown as soon as a throw is
 * found, unless that one may miss and a surer one is known to come.
 */
public final class FallWatch {
    /**
     * How many ticks later a pearl must still land for the throw to wait: one, as the next look is a tick from now, and
     * two for a camera or a push that isn't quite as forecast. The turn, the click after it and what you drop meanwhile
     * and during the pearl's flight are part of the throw judged, so they need no room here.
     */
    public static final int MARGIN_TICKS = 3;

    /** How long you are taken to stand where you come down alive, in ticks: longer than a turn and a flight take. */
    private static final int STANDING = 100;

    /**
     * What there is to see this tick.
     *
     * @param coast      you with no key held
     * @param held       you with the movement keys as they are now
     * @param terrain    everything a fall comes down on, and is stopped by
     * @param killY      the height that kills you
     * @param maxTicks   how far ahead a fall is forecast
     * @param deadly     the fall distance from which coming down kills you
     * @param push       the most a movement key pushes you in the air, a tick
     * @param inOwnJump  your own jump is still in its arc
     * @param wings      you wear something you can glide with
     * @param havePearl  a pearl is in the hotbar
     * @param onCooldown it is on cooldown
     * @param screenOpen a screen is open
     * @param clutch     Block Clutch is saving you, or may yet
     * @param spareTicks how long before the end of the fall a throw that waits must have landed you: a slow connection
     *                   can hold up your moves and then let the server have them all at once, while the pearl takes its
     *                   time
     * @param budget     how long the search may run, in nanoseconds; on a tick that has to find both a throw and one
     *                   that lasts longer, the second gets at least half of it on top
     */
    public record Look(BridgeMath.Body coast, BridgeMath.Body held, VoidFall.Terrain terrain, double killY,
                       int maxTicks, double deadly, double push, boolean inOwnJump, boolean wings, boolean havePearl,
                       boolean onCooldown, boolean screenOpen, boolean clutch, int spareTicks, long budget) {
    }

    /** Makes the planner for a fall whose throw starts {@code delay} ticks from now. */
    @FunctionalInterface
    public interface Planners {
        VoidPearlPlanner of(VoidFall.Result fall, int delay);
    }

    /**
     * What to do this tick, and what it was decided from.
     *
     * @param ahead the fall ends in the void, and isn't the arc of your own jump
     * @param fall  the fall with no key held, or null when none is judged
     * @param now   the planner for a throw from here, or null when none is wanted
     * @param plan  the throw to make from here, or null while none is known
     */
    public record Call(DeferRules.Act act, String why, boolean ahead, VoidFall.Result fall, VoidPearlPlanner now,
                       Landing plan) {
    }

    private FallWatch() {
    }

    /** Judges a tick in the air. {@code onItsWay} tells whether a pearl already flying will save you. */
    public static Call judge(Look l, Planners planners, VoidSave save, Predicate<VoidPearlPlanner> onItsWay) {
        long start = System.nanoTime();
        if (VoidFall.forecast(l.held(), l.terrain(), l.killY(), l.maxTicks()) == null) {
            save.clear();
            return new Call(DeferRules.Act.NONE, null, false, null, null, null);
        }
        boolean ahead = !l.inOwnJump();
        if (l.wings()) { // you open them, or you meant to: a pearl would take the hands and the camera for nothing
            save.clear();
            return new Call(DeferRules.Act.NONE, ahead ? "wearing an elytra" : null, false, null, null, null);
        }
        VoidFall.Result fall = toTheEnd(VoidFall.follow(l.coast(), 0, l.terrain(), l.killY(), l.maxTicks()),
                l.deadly());
        VoidPearlPlanner now = planners.of(fall, 0);
        if (onItsWay.test(now)) {
            save.clear();
            return new Call(DeferRules.Act.NONE, "pearl in flight", ahead, fall, now, null);
        }
        Landing plan = l.havePearl() ? save.plan(now, l.budget()) : null;
        boolean others = ahead && plan != null && (fall.lands() || l.clutch()
                || VoidFall.reaches(l.coast(), l.terrain(), l.killY(), l.maxTicks(), l.push()));
        boolean unsure = ahead && plan != null && !plan.good();
        // While you still come down alive with the keys let go of by then, a throw begun later loses nothing. And while
        // only throws that may miss are known, a search that isn't done may find better ground lower down.
        boolean later = others && (fallFrom(l, MARGIN_TICKS).survived(l.deadly()) || unsure && save.searching())
                || (others || unsure) && save.landsLater(delay -> planners.of(fallFrom(l, delay), delay), MARGIN_TICKS,
                        others ? plan.worth() : plan.worth() + 1,
                        Math.max(l.budget() / 2, l.budget() - (System.nanoTime() - start)));
        DeferRules.Decision d = DeferRules.decide(ahead, l.havePearl(), l.onCooldown(), l.screenOpen(), l.clutch(),
                others || unsure, later, plan != null);
        String why = d.why();
        if (d.act() == DeferRules.Act.WAIT) {
            if (plan == null && save.hopeless()) why = "no landing";
            else if (plan != null && !others) why = "a surer throw is coming";
        }
        return new Call(d.act(), why, ahead, fall, now, plan);
    }

    /**
     * The fall a throw under way is aimed from, the movement keys being up for it; null once the throw isn't needed any
     * more, as you come down alive both with the keys up and with those you hold ({@code held}), which are yours again
     * then. While these would take you past what the keys up land you on, the throw goes on.
     */
    public static VoidFall.Result underWay(BridgeMath.Body coast, BridgeMath.Body held, VoidFall.Terrain terrain,
                                           double killY, int maxTicks, double deadly) {
        VoidFall.Result up = VoidFall.follow(coast, 0, terrain, killY, maxTicks);
        if (up == null) return null;
        VoidFall.Result down = up.survived(deadly) ? VoidFall.follow(held, maxTicks, terrain, killY, maxTicks) : up;
        return down == null || down.survived(deadly) ? null : toTheEnd(up, deadly);
    }

    /**
     * The fall a throw that starts {@code delay} ticks from now is made from: the keys you hold push you until then,
     * and are up from there on. It ends {@link Look#spareTicks} early.
     */
    private static VoidFall.Result fallFrom(Look l, int delay) {
        VoidFall.Result f = VoidFall.follow(l.held(), delay, l.terrain(), l.killY(), l.maxTicks());
        return toTheEnd(f, l.deadly()).sooner(l.spareTicks());
    }

    /** A fall up to what ends it for you, which a landing you survive does not: a pearl may land you after it too. */
    private static VoidFall.Result toTheEnd(VoidFall.Result f, double deadly) {
        return f.survived(deadly) ? f.standing(STANDING) : f;
    }
}
