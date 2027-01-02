package dev.erebus.client.bot;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

/**
 * Which step is best. Each gets a score in half hearts, higher is better: who gets to hit first, what stands ready to
 * blow up there, and how far from them it ends.
 *
 * <p>The score is about hits and not about the worst possible blast, which is much the same nearly everywhere close by.
 */
public final class Footwork {
    private static final double EYE = 1.62, HALF_WIDTH = 0.3, HEIGHT = 1.8, REACH = 3;
    /** Swords both charge fully in this many ticks. */
    private static final double CHARGE_TICKS = 12.5;
    /** How charged a sword has to be for its hit to count. */
    private static final double CHARGED = 0.9;
    /** A hit on tick i is worth 1 - i / this of its weight: the later it is, the less sure. */
    private static final double FADE = 20;
    /** Which tick's place is asked what stands ready there. */
    private static final int READY_TICK = 4;
    /** Asking what stands ready is dear, so only this many of the steps best without it are asked. */
    private static final int ASKED = 6;
    /** What a bad place on the way costs: more than anything a step can win. */
    private static final double BAD = 100;

    private Footwork() {
    }

    /**
     * What a tick's steps are judged against.
     *
     * @param foeFeet     where they are
     * @param foeVelocity how far they move a tick
     * @param myCharge    our sword's charge, 0 to 1
     * @param foeCharge   theirs
     * @param distance    how far from them we want to be, flat
     * @param ready       the damage waiting at a place
     * @param bad         whether a place is lava, fire, cobweb or a fall of more than 3 blocks
     */
    public record Scene(Vec3 foeFeet, Vec3 foeVelocity, float myCharge, float foeCharge, double distance,
                        ToDoubleFunction<Vec3> ready, Predicate<Vec3> bad) {
    }

    /**
     * How much each part of the score counts, so that parts can be switched off one by one.
     *
     * @param sprintHit a hit with a sprint, which throws the other one up
     * @param plainHit  a hit without
     * @param ready     each half heart waiting at a place
     * @param distance  each block away from the wanted distance
     * @param stay      going on the same way, so two nearly equal steps don't take turns
     */
    public record Weights(double sprintHit, double plainHit, double ready, double distance, double stay) {
        public static final Weights ALL = new Weights(8, 4, 1, 1, 1.5);
        public static final Weights TIMING = new Weights(8, 4, 0, 1, 1.5);
        public static final Weights DODGE = new Weights(0, 0, 1, 1, 1.5);
    }

    /**
     * The step chosen and what its score is made of, for the log. The parts are as they went into the score, weights
     * included; the score also has the bonus for staying and the cost of a bad place.
     *
     * @param ours   for our hit
     * @param theirs against theirs
     * @param ready  against what stands ready there
     * @param off    against ending away from the wanted distance
     */
    public record Choice(Step step, double score, double ours, double theirs, double ready, double off) {
    }

    /** The best of the steps; {@code last} is the one chosen the tick before. */
    public static Choice choose(List<Step> steps, @Nullable Step last, Scene scene, Weights w) {
        List<Choice> rated = new ArrayList<>(steps.size());
        for (Step step : steps) rated.add(rate(step, last, scene, w));
        rated.sort(Comparator.comparingDouble(Choice::score).reversed());
        Choice best = null;
        for (Choice choice : rated.subList(0, Math.min(ASKED, rated.size()))) {
            Choice full = w.ready() == 0 ? choice : withReady(choice, scene, w);
            if (best == null || full.score() > best.score()) best = full;
        }
        return best;
    }

    /** Everything but what stands ready. */
    private static Choice rate(Step step, @Nullable Step last, Scene scene, Weights w) {
        double ours = 0, theirs = 0, cost = 0;
        Vec3 me = null, foe = null;
        for (int tick = 1; tick <= Steps.TICKS; tick++) {
            me = step.path().get(tick - 1);
            foe = scene.foeFeet().add(scene.foeVelocity().scale(tick));
            // only the first hit of each side counts
            if (ours == 0 && lands(scene.myCharge(), tick, me, foe)) {
                ours = (step.sprint() ? w.sprintHit() : w.plainHit()) * (1 - tick / FADE);
            }
            // we can't see their keys, so theirs is taken to be the worse kind
            if (theirs == 0 && lands(scene.foeCharge(), tick, foe, me)) theirs = w.sprintHit() * (1 - tick / FADE);
            if (scene.bad().test(me)) cost = BAD;
        }
        double off = Math.abs(Math.hypot(foe.x - me.x, foe.z - me.z) - scene.distance()) * w.distance();
        // standing still is no way to keep, and a jump doesn't turn: with a bonus against either, it would never leave
        // a crater, since a wall gains a jump only half a block in the time looked at
        boolean moves = step.forward() != 0 || step.left() != 0;
        boolean held = moves && last != null && step.forward() == last.forward() && step.left() == last.left();
        double score = ours - theirs - off + (held ? w.stay() : 0) - cost;
        return new Choice(step, score, ours, theirs, 0, off);
    }

    /** Whether a hit from {@code from} at {@code to} is charged and in reach after that many ticks. */
    private static boolean lands(float charge, int tick, Vec3 from, Vec3 to) {
        if (Math.min(1, charge + tick / CHARGE_TICKS) < CHARGED) return false;
        AABB body = new AABB(to.x - HALF_WIDTH, to.y, to.z - HALF_WIDTH,
                to.x + HALF_WIDTH, to.y + HEIGHT, to.z + HALF_WIDTH);
        return body.distanceToSqr(from.add(0, EYE, 0)) <= REACH * REACH;
    }

    private static Choice withReady(Choice c, Scene scene, Weights w) {
        double ready = scene.ready().applyAsDouble(c.step().path().get(READY_TICK - 1)) * w.ready();
        return new Choice(c.step(), c.score() - ready, c.ours(), c.theirs(), ready, c.off());
    }
}
