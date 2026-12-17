package dev.erebus.client.module.combat.crystal;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Where the server will have a target when a packet clicked at a given client tick arrives (design §2.2-2.3). The
 * explosion is computed against the server's copy of the victim, which lags the victim's own flight by the victim's
 * round trip and about a tick (research B8.3); the client's lerped position lags further. So everything here starts
 * from the server position (the interpolation target) and counts server ticks.
 */
public final class Predictor {
    /** Most ticks ahead it predicts. */
    static final int MAX_STEPS = 40;
    /**
     * How close (blocks) a server sample must come to the hit's prior path for that path to keep describing the flight,
     * and how many moves either side of the expected age the sample is matched over.
     */
    static final double ANCHOR_TOLERANCE = 0.35;
    static final int ANCHOR_WINDOW = 3;
    /**
     * Blocks a move of age away from the expected one counts as, when placing a sample on the path: small next to the
     * path's own steps (a tenth of a block and more), so it only decides between points the sample is about equally near.
     */
    static final double AGE_PENALTY = 0.03;
    /** Walking: horizontal speed cap (blocks/tick) and the most ticks it is carried forward. */
    static final double WALK_CAP = 0.35;
    static final int WALK_TICKS = 6;

    private Predictor() {
    }

    /**
     * The target's server body when a packet clicked at {@code clickTick} arrives. The packet meets the server's world
     * {@code k = round(clickTick − now + rtt)} ticks (0..40) after the latest state we know, plus the age of that state.
     * <ol>
     * <li>Our hit's lift seen on the server, on the prior's path ({@link #anchor}): that path from the sample, to the
     * arrival's flight age by our clock.</li>
     * <li>Any other lift seen on the server: {@link FlightModel} from (serverFeet, serverVel).</li>
     * <li>Our hit's lift not seen yet: flight age {@code a = clickTick − H − victimRtt − 1} (our own one-way delay
     * cancels); {@code a ≤ 0} is the pre-hit feet, otherwise {@code a} ticks of flight with the prior velocity.</li>
     * <li>Otherwise walking: horizontal velocity capped at 0.35 b/t for at most 6 ticks and stopped by walls,
     * vertical ballistics when airborne, kept on the floor.</li>
     * </ol>
     */
    public static Body atArrival(TargetTrack t, int clickTick, int now, Latency lat, FlightModel.Floor floor) {
        return atArrival(t, clickTick, now, lat, floor, 0);
    }

    /**
     * {@link #atArrival} with the victim's keys after our hit's knock: {@code keys} times the push they were walking with
     * ({@link TargetTrack#inputX}), so 1 holds them, 0 lets go and −1 turns back. Which they do can't be known; where a
     * click into their body would be refused, all three count.
     */
    public static Body atArrival(TargetTrack t, int clickTick, int now, Latency lat, FlightModel.Floor floor, int keys) {
        double ix = keys * t.inputX(), iz = keys * t.inputZ();
        Vec3 feet = t.serverFeet();
        Vec3 vel = t.serverVelocity();
        int age = Math.max(0, Math.min(4, now - t.serverFeetTick()));
        int k = (int) Math.round(clickTick - now + lat.rtt());
        k = Math.max(0, Math.min(MAX_STEPS, k + age));

        FlightModel.State end;
        boolean observedLift = (t.liftObserved() && !t.landed() && !t.onGround()) || (!t.onGround() && vel.y > 0.05);
        Vec3 prior = t.priorVelocity();
        Anchor anchored = null;
        int a = clickTick - t.hitTick() - t.hitVictimRtt() - 1; // flight age at the click's arrival, by our clock
        if (observedLift && prior != null && t.hitTick() != TargetTrack.NEVER && !t.landed()
                && now - t.hitTick() <= 15 + t.hitVictimRtt() + 1) {
            // the server's sample of our hit's flight, carried on along the prior's path where it agrees with it: from
            // the matched point to the arrival's age by our clock, which the samples' arrival jitter doesn't touch
            int expected = t.serverFeetTick() - t.hitTick() - (int) Math.round(lat.rtt()) - t.hitVictimRtt() - 1;
            anchored = anchor(t.knockFrom(), prior, feet, expected, floor, t.knockSlack());
        }
        if (anchored != null) {
            end = FlightModel.advance(anchored.at(), Math.max(0, Math.min(MAX_STEPS, a - anchored.age())), floor, ix, iz);
        } else if (observedLift) {
            // the measured velocity is the one already used for the last move: gravity and drag come first, the drag
            // picked from the ground state before that move (a take-off tick drags like the ground, MC LivingEntity.java:2348)
            double h = t.groundBeforeMove() ? FlightModel.GROUND_DRAG_H : FlightModel.AIR_DRAG_H;
            FlightModel.State s = new FlightModel.State(feet.x, feet.y, feet.z, vel.x * h,
                    (vel.y - FlightModel.GRAVITY) * FlightModel.AIR_DRAG_Y, vel.z * h, false);
            end = FlightModel.advance(s, k, floor);
        } else if (prior != null && t.hitTick() != TargetTrack.NEVER && !t.liftObserved() && !t.landed()
                && now - t.hitTick() <= 15 + t.hitVictimRtt() + 1 && t.clearing(now)) {
            // (only while the knock can still be on its way: once it has had time to show and they still stand, the
            // hit didn't move them, a hole's side or their knockback resistance held them, and they are where the
            // server says, walking or standing)
            // the knockback reaches the victim only after their ping, and until then they go on walking: a strafe's
            // steps since the hit are already in the server's sample, and more follow before the knock lands. With a
            // 100 ms opponent that is a quarter of a block or more, enough to put them in the cell beside them, so
            // the path starts where those steps lead rather than where they stood when hit
            int expected = t.serverFeetTick() - t.hitTick() - (int) Math.round(lat.rtt()) - t.hitVictimRtt() - 1;
            Vec3 start = t.knockFrom();
            int pre = 0;
            if (expected < 0) { // the sample is from before the knock: the moves still to come before it are walked
                start = feet;
                pre = -expected;
            }
            if (a <= 0 && expected < 0) {
                end = walk(feet, vel, t.onGround(), k, floor); // still walking when the click arrives
            } else {
                FlightModel.State w = pre > 0 ? walk(start, vel, t.onGround(), pre, floor)
                        : new FlightModel.State(start.x, start.y, start.z, 0, 0, 0, true);
                FlightModel.State s = new FlightModel.State(w.x(), w.y(), w.z(), prior.x, prior.y, prior.z, true);
                end = a <= 0 ? s : FlightModel.advance(s, Math.min(a, MAX_STEPS), floor, ix, iz);
            }
        } else {
            end = walk(feet, vel, t.onGround(), k, floor);
        }
        Vec3 at = new Vec3(end.x(), end.y(), end.z());
        AABB box = t.entity().getBoundingBox().move(at.subtract(t.entity().position()));
        return new Body(at, box, !end.onGround());
    }

    /**
     * The flight state at a server sample of our hit's knock-up, taken from the hit's prior path: the sample's own
     * position with the path's velocity at the point the sample matches. Null when no point of the path within
     * {@link #ANCHOR_WINDOW} moves of {@code expectedAge} comes within {@link #ANCHOR_TOLERANCE} of it (the flight isn't
     * the one the prior describes: then the measured velocity is all there is).
     *
     * <p>Why not the measured velocity: the server sends a player's position every second tick (its tracker's update
     * interval, MC EntityType.java:1117, ServerEntity.java:119), and a packet carries one move or two depending on how the
     * victim's moves fell between the server's ticks. A difference of two samples is then a one- or two-move average that
     * the client's arrival ticks can't tell apart, and extrapolating it makes the predicted lift jump between a rise and a
     * fall from one tick to the next. The prior's path, seen to agree with the sample, has the right velocity at every
     * point.
     *
     * @param expectedAge the moves of flight the sample should show by our clock (the arrival rule of {@link #atArrival})
     */
    static Anchor anchor(Vec3 preHit, Vec3 prior, Vec3 sample, int expectedAge, FlightModel.Floor floor) {
        return anchor(preHit, prior, sample, expectedAge, floor, 0);
    }

    /**
     * {@link #anchor} with {@code slack} blocks of horizontal distance forgiven: the steps a victim may have walked
     * between {@code preHit} (then the last ground sample) and the knock. The knock sets their velocity outright (the
     * server sends a hurtMarked entity's motion to it too, MC ServerEntity.java:215-217, and the client sets it,
     * Entity.java:2539-2541), so wherever those steps took them the flight's velocity is the prior's (but for the little
     * their keys add in the air); it is the start that moved. A rise or fall the path doesn't show isn't forgiven: that
     * is a different flight (a jump).
     */
    static Anchor anchor(Vec3 preHit, Vec3 prior, Vec3 sample, int expectedAge, FlightModel.Floor floor, double slack) {
        int from = Math.max(1, expectedAge - ANCHOR_WINDOW), to = Math.min(MAX_STEPS, expectedAge + ANCHOR_WINDOW);
        if (to < from) return null;
        FlightModel.State s = new FlightModel.State(preHit.x, preHit.y, preHit.z, prior.x, prior.y, prior.z, true);
        FlightModel.State best = null;
        int bestAge = -1;
        double bestD = ANCHOR_TOLERANCE * ANCHOR_TOLERANCE;
        for (int m = 1; m <= to; m++) {
            s = FlightModel.step(s, floor);
            if (m < from) continue;
            double dx = s.x() - sample.x, dy = s.y() - sample.y, dz = s.z() - sample.z;
            double h = Math.max(0, Math.sqrt(dx * dx + dz * dz) - slack);
            // near the top a rise and a fall pass the same height; the age our clock expects decides between them
            double off = AGE_PENALTY * (m - expectedAge);
            double d = h * h + dy * dy + off * off;
            if (d <= bestD) {
                bestD = d;
                best = s;
                bestAge = m;
            }
        }
        if (best == null) return null;
        return new Anchor(new FlightModel.State(sample.x, sample.y, sample.z, best.vx(), best.vy(), best.vz(), best.onGround()), bestAge);
    }

    /** A server sample placed on the prior's path: its state, and the moves of flight it shows. */
    record Anchor(FlightModel.State at, int age) {
    }

    static FlightModel.State walk(Vec3 feet, Vec3 vel, boolean onGround, int k, FlightModel.Floor floor) {
        double hx = vel.x, hz = vel.z;
        double h = Math.sqrt(hx * hx + hz * hz);
        if (h > WALK_CAP) {
            hx *= WALK_CAP / h;
            hz *= WALK_CAP / h;
        }
        int n = Math.min(k, WALK_TICKS);
        double[] side = floor.slide(feet.x, feet.y, feet.z, hx * n, hz * n); // a walk stops at a wall
        double x = feet.x + side[0], z = feet.z + side[1];
        if (onGround) {
            // up a step, or down onto what is there; floating over a drop is kept as is (the fall comes later than
            // a walking guess is worth)
            double top = floor.below(x, feet.y + 0.6, z);
            double y = Double.isInfinite(top) || top < feet.y - 1.0 ? feet.y : top;
            return new FlightModel.State(x, y, z, hx, 0, hz, true);
        }
        FlightModel.State v = new FlightModel.State(x, feet.y, z, 0, (vel.y - FlightModel.GRAVITY) * FlightModel.AIR_DRAG_Y, 0, false);
        return FlightModel.advance(v, k, floor);
    }
}
