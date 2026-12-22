package dev.erebus.client.module.movement.antivoid;

import dev.erebus.client.module.movement.BridgeMath;
import dev.erebus.client.module.movement.ClutchMath;
import dev.erebus.client.module.movement.antivoid.VoidPearlPlanner.Landing;
import java.util.function.Predicate;

/**
 * What Anti Void makes of one tick in the air, before any throw: whether the fall ends in the void, whether anything
 * but a pearl can still save it, and whether the throw has to start now. The module and its tests go by this one class.
 *
 * <p>No fall you land by going on as you are, or by letting the keys go, counts as one into the void. While any other
 * use of the movement keys could still land you ({@link VoidFall#reaches}), or Block Clutch is saving you, the throw
 * waits, but only as long as a pearl would still land you for sure {@value #MARGIN_TICKS} ticks later. A fall that
 * nothing but a pearl can save is thrown at once. When letting the keys go is what lands you and you don't, they are
 * let go of for you at the last moment.
 */
public final class FallWatch {
    /**
     * How many ticks later a pearl must still land for the throw to wait: one, as the next look is a tick from now, and
     * two for a camera or a push that isn't quite as forecast. The turn, the click after it and what you drop meanwhile
     * and during the pearl's flight are part of the throw judged, so they need no room here.
     */
    public static final int MARGIN_TICKS = 3;

    /**
     * What there is to see this tick.
     *
     * @param coast      you with no key held
     * @param held       you with the movement keys as they are now
     * @param floor      everything a fall comes down on
     * @param killY      the height that kills you
     * @param maxTicks   how far ahead a fall is forecast
     * @param push       the most a movement key pushes you in the air, a tick
     * @param inOwnJump  your own jump is still in its arc
     * @param wings      you wear something you can glide with
     * @param havePearl  a pearl is in the hotbar
     * @param onCooldown it is on cooldown
     * @param screenOpen a screen is open
     * @param clutch     Block Clutch is saving you, or may yet
     * @param spareTicks how long before the void a throw that waits must have landed you: a slow connection can hold
     *                   up your moves and then let the server have them all at once, while the pearl takes its time
     * @param budget     how long the search may run, in nanoseconds; on a tick that has to find both a throw and one
     *                   that lasts longer, the second gets at least half of it on top
     */
    public record Look(BridgeMath.Body coast, BridgeMath.Body held, ClutchMath.Floor floor, double killY, int maxTicks,
                       double push, boolean inOwnJump, boolean wings, boolean havePearl, boolean onCooldown,
                       boolean screenOpen, boolean clutch, int spareTicks, long budget) {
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
     * @param fall  the fall with no key held, or null when it lands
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
        VoidFall.Result fall = VoidFall.forecast(l.coast(), l.floor(), l.killY(), l.maxTicks());
        if (VoidFall.forecast(l.held(), l.floor(), l.killY(), l.maxTicks()) == null) {
            save.clear();
            return new Call(DeferRules.Act.NONE, null, false, fall, null, null);
        }
        boolean ahead = !l.inOwnJump();
        if (l.wings()) { // you open them, or you meant to: a pearl would take the hands and the camera for nothing
            save.clear();
            return new Call(DeferRules.Act.NONE, ahead ? "wearing an elytra" : null, false, fall, null, null);
        }
        if (fall == null) return lettingGoLands(l, ahead, planners, save);
        VoidPearlPlanner now = planners.of(fall, 0);
        if (onItsWay.test(now)) {
            save.clear();
            return new Call(DeferRules.Act.NONE, "pearl in flight", ahead, fall, now, null);
        }
        Landing plan = l.havePearl() ? save.plan(now, l.budget()) : null;
        boolean others = ahead && plan != null && (l.clutch()
                || VoidFall.reaches(l.coast(), l.floor(), l.killY(), l.maxTicks(), l.push()));
        boolean later = others && save.landsLater(delay -> planners.of(fallFrom(l, fall, delay), delay), MARGIN_TICKS,
                Math.max(l.budget() / 2, l.budget() - (System.nanoTime() - start)));
        DeferRules.Decision d = DeferRules.decide(ahead, l.havePearl(), l.onCooldown(), l.screenOpen(), l.clutch(),
                others, later, plan != null);
        String why = d.act() == DeferRules.Act.WAIT && plan == null && save.hopeless() ? "no landing" : d.why();
        return new Call(d.act(), why, ahead, fall, now, plan);
    }

    /**
     * The keys you hold carry you past ground you would come down on without them. That is yours to do, until it is
     * nearly too late for it and no pearl would land later either: then the keys are let go of for you, which takes no
     * pearl.
     */
    private static Call lettingGoLands(Look l, boolean ahead, Planners planners, VoidSave save) {
        VoidFall.Result then = !ahead || !l.havePearl() || l.onCooldown() || l.screenOpen() ? null
                : VoidFall.forecast(l.held(), MARGIN_TICKS, l.floor(), l.killY(), l.maxTicks());
        if (then == null) {
            save.clear();
            return new Call(DeferRules.Act.NONE, null, false, null, null, null);
        }
        boolean later = save.landsFrom(planners.of(then, MARGIN_TICKS), MARGIN_TICKS, l.budget());
        return new Call(later ? DeferRules.Act.WAIT : DeferRules.Act.LET_GO, later ? DeferRules.CAN_LAND : null, false,
                null, null, null);
    }

    /**
     * The fall a throw that starts {@code delay} ticks from now is made from: the keys you hold push you until then. It
     * ends {@link Look#spareTicks} before the void does.
     */
    private static VoidFall.Result fallFrom(Look l, VoidFall.Result coast, int delay) {
        VoidFall.Result f = VoidFall.forecast(l.held(), delay, l.floor(), l.killY(), l.maxTicks());
        if (f == null) f = coast; // it lands if you let go then: judge by letting go now
        return new VoidFall.Result(f.ticksToVoid() - l.spareTicks(), f.path());
    }
}
