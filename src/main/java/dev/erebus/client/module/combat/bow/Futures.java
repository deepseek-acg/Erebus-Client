package dev.erebus.client.module.combat.bow;

import dev.erebus.client.module.combat.bow.InputGuess.Keys;
import dev.erebus.client.module.combat.crystal.FlightModel;
import dev.erebus.client.module.combat.crystal.FlightModel.State;
import java.util.ArrayList;
import java.util.List;

/**
 * A handful of weighted guesses of where an opponent's feet will be over the next ticks, each a vanilla roll-out
 * ({@link FlightModel}) of one plausible key story: keep what they hold, reverse the strafe at a likely tick, let go
 * of every key, walk off again after standing, or jump. The weights come from the learned {@link Habits}, so a target
 * seen for the first time is mostly "keeps going" and a rhythmic strafer is mostly "switches about now". The intercept
 * solver then picks the aim that hits the most weight.
 * <p>
 * Each event's chance over the horizon is cut into buckets, each carried by one path at its mass-weighted mean tick.
 * Switch buckets are a few ticks wide: a reversal at tick 0 and one at tick 5 end over a block apart, so a wider bucket
 * would put its whole weight where only part of it lands. A reversed strafe reverses again every
 * {@link Habits#medianHold()} ticks, since a strafer holds about as long as the horizon (latency plus flight) and a
 * single reversal would leave them walking off the wrong way. A standing target that has moved before gets "starts
 * walking again" paths, or a stop-go walker would be predicted to stand forever.
 */
public final class Futures {
    private static final double WALK = 0.1;
    private static final double SPRINT = 0.13;
    private static final double SNEAK_FACTOR = 0.3;
    private static final double JUMP_VELOCITY = 0.42;
    private static final double SPRINT_JUMP_BOOST = 0.2;
    /** Switch paths at most: the horizon is cut into this many buckets, each carried by its mass-weighted mean tick. */
    private static final int MAX_SWITCH_PATHS = 6;
    /** Stop paths, or start paths, at most, bucketed the same way. */
    private static final int MAX_EVENT_PATHS = 3;

    private Futures() {
    }

    /**
     * One future: feet per tick, index 0 = now ({@code ticks + 1} entries), with the weight of the story behind it.
     * {@code kind} is {@code keep}, {@code switch@k} (strafe reversed from tick k, then again every median hold),
     * {@code stop@k} (every key let go from tick k), {@code start@k} (standing until tick k, then the last moving keys)
     * or {@code jump}.
     */
    public record Path(String kind, double weight, double[] x, double[] y, double[] z, boolean sneaking) {
    }

    /** One bucket of an event's chance over the horizon: its mass-weighted mean tick and all its chance. */
    private record Bucket(int tick, double mass) {
    }

    /**
     * The key story of one roll-out; a negative tick means that change never comes. {@code hold} is the gap between
     * chained reversals, {@link Habits#NO_REVERSAL} for none after the first; {@code later} the keys pressed at
     * {@code startAt}.
     */
    private record Story(int switchAt, int hold, int jumpAt, int stopAt, int startAt, Keys later) {
        static final Story KEEP = new Story(-1, Habits.NO_REVERSAL, -1, -1, -1, null);
    }

    /**
     * Weighted futures of {@code now} over {@code ticks} ticks, given the facing {@code yaw} (degrees) and the habits;
     * weights sum to 1, at most 11 paths (6 switch, keep, 3 stop or start, jump).
     */
    public static List<Path> roll(State now, float yaw, Habits h, FlightModel.Floor floor, int ticks) {
        Keys keys = h.current();
        boolean moving = keys.forward() != 0 || keys.strafe() != 0;
        Keys later = h.lastMoving();
        List<Path> out = new ArrayList<>();
        List<Double> raw = new ArrayList<>();

        // s(k): chance the strafe has not been reversed in the first k ticks
        double[] stay = new double[ticks + 1];
        stay[0] = 1;
        for (int k = 0; k < ticks; k++) stay[k + 1] = stay[k] * (1 - h.switchChance(h.heldFor() + k));
        double keepShare = stay[ticks];

        if (keys.strafe() != 0) {
            double[] mass = new double[ticks];
            for (int k = 0; k < ticks; k++) mass[k] = h.switchChance(h.heldFor() + k) * stay[k];
            int hold = h.medianHold();
            for (Bucket b : buckets(mass, MAX_SWITCH_PATHS)) {
                Story story = new Story(b.tick(), hold, -1, -1, -1, null);
                out.add(simulate("switch@" + b.tick(), now, yaw, keys, story, floor, ticks));
                raw.add(b.mass());
            }
        }

        // a moving target may let go; a standing one that has walked before may walk off again
        boolean mayStart = !moving && later != null;
        List<Bucket> events = moving ? buckets(eventMass(h.stopChance(), keepShare, ticks), MAX_EVENT_PATHS)
                : mayStart ? buckets(eventMass(h.startChance(), keepShare, ticks), MAX_EVENT_PATHS) : List.of();
        double eventW = 0;
        for (Bucket b : events) eventW += b.mass();
        int jumpAt = meanTick(h.jumpChance(), ticks);
        Path jump = simulate("jump", now, yaw, keys, new Story(-1, Habits.NO_REVERSAL, jumpAt, -1, -1, null),
                floor, ticks);
        // stop or start comes first and the jump is taken from what is left: carving both out of keep as if they
        // were exclusive drove the stand-still path to 0 on long horizons, where their chances add up past 1
        double rest = keepShare - eventW;
        double jumpW = jump == null ? 0 : rest * (1 - Math.pow(1 - h.jumpChance(), ticks));
        out.add(simulate("keep", now, yaw, keys, Story.KEEP, floor, ticks));
        raw.add(Math.max(rest - jumpW, 0));
        for (Bucket b : events) {
            Story story = moving ? new Story(-1, Habits.NO_REVERSAL, -1, b.tick(), -1, null)
                    : new Story(-1, Habits.NO_REVERSAL, -1, -1, b.tick(), later);
            out.add(simulate((moving ? "stop@" : "start@") + b.tick(), now, yaw, keys, story, floor, ticks));
            raw.add(b.mass());
        }
        if (jump != null) {
            out.add(jump);
            raw.add(jumpW);
        }

        double total = 0;
        for (double w : raw) total += w;
        List<Path> result = new ArrayList<>();
        for (int i = 0; i < out.size(); i++) {
            Path p = out.get(i);
            // with no mass anywhere (a switch certain at every tick) keep carries all the weight, never NaN
            double w = total > 0 ? raw.get(i) / total : p.kind().equals("keep") ? 1 : 0;
            result.add(new Path(p.kind(), w, p.x(), p.y(), p.z(), p.sneaking()));
        }
        return result;
    }

    /**
     * The horizon's ticks cut into at most {@code max} buckets of the per-tick chance {@code mass}, each at its
     * mass-weighted mean tick (rounded). The likeliest tick would always be a bucket's first under a falling survival
     * curve, which put a "reverse now" path on a steady strafer.
     */
    private static List<Bucket> buckets(double[] mass, int max) {
        int ticks = mass.length;
        int n = Math.min(max, ticks);
        List<Bucket> out = new ArrayList<>();
        for (int b = 0; b < n; b++) {
            int from = b * ticks / n, to = (b + 1) * ticks / n;
            double sum = 0, weighted = 0;
            for (int k = from; k < to; k++) {
                sum += mass[k];
                weighted += k * mass[k];
            }
            out.add(new Bucket(sum > 0 ? (int) Math.round(weighted / sum) : from, sum));
        }
        return out;
    }

    /**
     * Chance per tick that an event with per-tick chance {@code p} first comes at tick k, scaled by {@code share}:
     * {@code share * p (1-p)^k}, summing to {@code share * (1 - (1-p)^ticks)} over the horizon.
     */
    private static double[] eventMass(double p, double share, int ticks) {
        double[] mass = new double[ticks];
        for (int k = 0; k < ticks; k++) mass[k] = share * p * Math.pow(1 - p, k);
        return mass;
    }

    /**
     * The mean tick of an event with per-tick chance {@code p} that happens somewhere in the horizon: the weight of
     * the jump path covers the whole horizon, so it acts at its mass-weighted mean tick
     * (sum k p (1-p)^k / sum p (1-p)^k over k = 0..ticks-1, rounded), not at tick 0.
     */
    private static int meanTick(double p, int ticks) {
        double sum = 0, weighted = 0;
        for (int k = 0; k < ticks; k++) {
            double m = p * Math.pow(1 - p, k);
            sum += m;
            weighted += k * m;
        }
        return sum > 0 ? (int) Math.round(weighted / sum) : 0;
    }

    /**
     * One roll-out of {@code story}. The strafe is reversed from tick {@code switchAt} and again every {@code hold}
     * ticks, every key is let go from tick {@code stopAt}, and {@code later} is held from tick {@code startAt}; with
     * {@code jumpAt >= 0} the first grounded tick at or after it takes off, and the result is null when the body never
     * stands then in the horizon.
     */
    private static Path simulate(String kind, State now, float yaw, Keys keys, Story story, FlightModel.Floor floor,
            int ticks) {
        double[] xs = new double[ticks + 1], ys = new double[ticks + 1], zs = new double[ticks + 1];
        State s = now;
        xs[0] = s.x();
        ys[0] = s.y();
        zs[0] = s.z();
        double rad = Math.toRadians(yaw);
        int switchAt = story.switchAt(), jumpAt = story.jumpAt();
        boolean jumped = false;
        for (int t = 0; t < ticks; t++) {
            Keys held = story.startAt() >= 0 && t >= story.startAt() ? story.later() : keys;
            if (story.stopAt() >= 0 && t >= story.stopAt()) held = new Keys(0, 0, false, false, keys.sneak(), false);
            int strafe = held.strafe();
            if (switchAt >= 0 && t >= switchAt) {
                int flips = 1 + (story.hold() < Habits.NO_REVERSAL ? (t - switchAt) / story.hold() : 0);
                strafe = flips % 2 == 1 ? -keys.strafe() : keys.strafe();
            }
            double[] push = push(held, strafe, rad);
            if (jumpAt >= 0 && t >= jumpAt && !jumped && s.onGround()) {
                jumped = true;
                // the take-off tick keeps onGround so it gets ground drag, as in the game
                double bx = keys.sprint() ? -Math.sin(rad) * SPRINT_JUMP_BOOST : 0;
                double bz = keys.sprint() ? Math.cos(rad) * SPRINT_JUMP_BOOST : 0;
                s = new State(s.x(), s.y(), s.z(), s.vx() + bx, JUMP_VELOCITY, s.vz() + bz, true);
            }
            s = FlightModel.step(s, floor, push[0], push[1]);
            xs[t + 1] = s.x();
            ys[t + 1] = s.y();
            zs[t + 1] = s.z();
        }
        if (jumpAt >= 0 && !jumped) return null;
        // a start path's body ends up walking with the keys it walked with before, and its hitbox with them
        boolean sneaking = story.startAt() >= 0 ? story.later().sneak() : keys.sneak();
        return new Path(kind, 0, xs, ys, zs, sneaking);
    }

    /** The keys' push on ordinary ground. Yaw 0 faces +z, 90 faces -x; A (strafe +1) pushes (cos yaw, sin yaw). */
    private static double[] push(Keys keys, int strafe, double rad) {
        double dx = keys.forward() * -Math.sin(rad) + strafe * Math.cos(rad);
        double dz = keys.forward() * Math.cos(rad) + strafe * Math.sin(rad);
        double len = Math.hypot(dx, dz);
        if (len == 0) return new double[]{0, 0};
        double mag = (keys.sprint() ? SPRINT : WALK) * (keys.sneak() ? SNEAK_FACTOR : 1);
        return new double[]{dx / len * mag, dz / len * mag};
    }
}
