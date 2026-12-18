package dev.erebus.client.module.combat.bow;

import dev.erebus.client.module.combat.bow.InputGuess.Keys;
import dev.erebus.client.module.combat.crystal.FlightModel;
import dev.erebus.client.module.combat.crystal.FlightModel.State;
import java.util.ArrayList;
import java.util.List;

/**
 * A handful of weighted guesses of where an opponent's feet will be over the next ticks, each a vanilla roll-out
 * ({@link FlightModel}) of one plausible key story: keep what they hold, reverse the strafe at a likely tick, let go
 * of every key, or jump; stop and jump act at their mean tick over the horizon, not at tick 0. The weights come from
 * the learned {@link Habits}, so a target seen for the first time is mostly "keeps going" and a rhythmic strafer is
 * mostly "switches about now". The intercept solver then picks the aim that hits the most weight.
 */
public final class Futures {
    private static final double WALK = 0.1;
    private static final double SPRINT = 0.13;
    private static final double SNEAK_FACTOR = 0.3;
    private static final double JUMP_VELOCITY = 0.42;
    private static final double SPRINT_JUMP_BOOST = 0.2;
    /** Switch paths at most: the horizon is cut into this many buckets, each carried by its mass-weighted mean tick. */
    private static final int MAX_SWITCH_PATHS = 3;

    private Futures() {
    }

    /**
     * One future: feet per tick, index 0 = now ({@code ticks + 1} entries), with the weight of the story behind it.
     * {@code kind} is {@code keep}, {@code switch@k} (strafe reversed from tick k), {@code stop} or {@code jump}.
     */
    public record Path(String kind, double weight, double[] x, double[] y, double[] z, boolean sneaking) {
    }

    /**
     * Weighted futures of {@code now} over {@code ticks} ticks, given the facing {@code yaw} (degrees) and the habits;
     * weights sum to 1, at most 6 paths.
     */
    public static List<Path> roll(State now, float yaw, Habits h, FlightModel.Floor floor, int ticks) {
        Keys keys = h.current();
        boolean moving = keys.forward() != 0 || keys.strafe() != 0;
        List<Path> out = new ArrayList<>();
        List<Double> raw = new ArrayList<>();

        // s(k): chance the strafe has not been reversed in the first k ticks
        double[] stay = new double[ticks + 1];
        stay[0] = 1;
        for (int k = 0; k < ticks; k++) stay[k + 1] = stay[k] * (1 - h.switchChance(h.heldFor() + k));
        double keepShare = stay[ticks];

        if (keys.strafe() != 0) {
            for (int k : switchTicks(h, stay, ticks)) {
                double mass = bucketMass(h, stay, ticks, k);
                out.add(simulate("switch@" + k, now, yaw, keys, k, -1, -1, floor, ticks));
                raw.add(mass);
            }
        }

        double stopW = moving ? keepShare * (1 - Math.pow(1 - h.stopChance(), ticks)) : 0;
        int jumpAt = meanTick(h.jumpChance(), ticks);
        Path jump = simulate("jump", now, yaw, keys, -1, jumpAt, -1, floor, ticks);
        double jumpW = jump == null ? 0 : keepShare * (1 - Math.pow(1 - h.jumpChance(), ticks));
        // stop and jump are carved out of what "keep" would have had, so the three stay one story each
        out.add(simulate("keep", now, yaw, keys, -1, -1, -1, floor, ticks));
        raw.add(Math.max(keepShare - stopW - jumpW, 0));
        if (moving) {
            out.add(simulate("stop", now, yaw, keys, -1, -1, meanTick(h.stopChance(), ticks), floor, ticks));
            raw.add(stopW);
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
     * The mass-weighted mean switch tick of each bucket of the horizon (rounded), at most {@link #MAX_SWITCH_PATHS}
     * buckets. The likeliest tick would always be the bucket's first under a falling survival curve, which put a
     * "reverse now" path on a steady strafer.
     */
    private static List<Integer> switchTicks(Habits h, double[] stay, int ticks) {
        List<Integer> ks = new ArrayList<>();
        int buckets = Math.min(MAX_SWITCH_PATHS, ticks);
        for (int b = 0; b < buckets; b++) {
            int from = b * ticks / buckets, to = (b + 1) * ticks / buckets;
            double sum = 0, weighted = 0;
            for (int k = from; k < to; k++) {
                double m = switchMass(h, stay, k);
                sum += m;
                weighted += k * m;
            }
            ks.add(sum > 0 ? (int) Math.round(weighted / sum) : from);
        }
        return ks;
    }

    /** Chance the strafe is reversed exactly at tick k. */
    private static double switchMass(Habits h, double[] stay, int k) {
        return h.switchChance(h.heldFor() + k) * stay[k];
    }

    /** All the switch chance of the bucket holding tick {@code k}, carried by its mean tick. */
    private static double bucketMass(Habits h, double[] stay, int ticks, int k) {
        int buckets = Math.min(MAX_SWITCH_PATHS, ticks);
        int b = 0;
        while ((b + 1) * ticks / buckets <= k) b++;
        double sum = 0;
        for (int i = b * ticks / buckets; i < (b + 1) * ticks / buckets; i++) sum += switchMass(h, stay, i);
        return sum;
    }

    /**
     * The mean tick of an event with per-tick chance {@code p} that happens somewhere in the horizon: the weight of
     * the stop and jump paths covers the whole horizon, so they act at its mass-weighted mean tick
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
     * One roll-out. The strafe is reversed from tick {@code switchAt} and every key is let go from tick
     * {@code stopAt} (none when negative); with {@code jumpAt >= 0} the first grounded tick at or after it takes
     * off, and the result is null when the body never stands then in the horizon.
     */
    private static Path simulate(String kind, State now, float yaw, Keys keys, int switchAt, int jumpAt,
            int stopAt, FlightModel.Floor floor, int ticks) {
        double[] xs = new double[ticks + 1], ys = new double[ticks + 1], zs = new double[ticks + 1];
        State s = now;
        xs[0] = s.x();
        ys[0] = s.y();
        zs[0] = s.z();
        double rad = Math.toRadians(yaw);
        boolean jumped = false;
        for (int t = 0; t < ticks; t++) {
            boolean stopped = stopAt >= 0 && t >= stopAt;
            Keys held = stopped ? new Keys(0, 0, false, false, keys.sneak(), false) : keys;
            int strafe = switchAt >= 0 && t >= switchAt ? -keys.strafe() : held.strafe();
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
        return new Path(kind, 0, xs, ys, zs, keys.sneak());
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
