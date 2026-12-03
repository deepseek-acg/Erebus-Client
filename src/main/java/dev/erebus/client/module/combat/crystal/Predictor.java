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
    /** Walking: horizontal speed cap (blocks/tick) and the most ticks it is carried forward. */
    static final double WALK_CAP = 0.35;
    static final int WALK_TICKS = 6;

    private Predictor() {
    }

    /**
     * The target's server body when a packet clicked at {@code clickTick} arrives. The packet meets the server's world
     * {@code k = round(clickTick − now + rtt)} ticks (0..40) after the latest state we know, plus the age of that state.
     * <ol>
     * <li>A lift seen on the server: {@link FlightModel} from (serverFeet, serverVel).</li>
     * <li>Our hit's lift not seen yet: flight age {@code a = clickTick − H − victimRtt − 1} (our own one-way delay
     * cancels); {@code a ≤ 0} is the pre-hit feet, otherwise {@code a} ticks of flight with the prior velocity.</li>
     * <li>Otherwise walking: horizontal velocity capped at 0.35 b/t for at most 6 ticks, vertical ballistics when
     * airborne, kept on the floor.</li>
     * </ol>
     */
    public static Body atArrival(TargetTrack t, int clickTick, int now, Latency lat, FlightModel.Floor floor) {
        Vec3 feet = t.serverFeet();
        Vec3 vel = t.serverVelocity();
        int age = Math.max(0, Math.min(4, now - t.serverFeetTick()));
        int k = (int) Math.round(clickTick - now + lat.rtt());
        k = Math.max(0, Math.min(MAX_STEPS, k + age));

        FlightModel.State end;
        boolean observedLift = (t.liftObserved() && !t.landed() && !t.onGround()) || (!t.onGround() && vel.y > 0.05);
        Vec3 prior = t.priorVelocity();
        if (observedLift) {
            // the measured velocity is the one already used for the last move: gravity and drag come first, the drag
            // picked from the ground state before that move (a take-off tick drags like the ground, MC LivingEntity.java:2348)
            double h = t.groundBeforeMove() ? FlightModel.GROUND_DRAG_H : FlightModel.AIR_DRAG_H;
            FlightModel.State s = new FlightModel.State(feet.x, feet.y, feet.z, vel.x * h,
                    (vel.y - FlightModel.GRAVITY) * FlightModel.AIR_DRAG_Y, vel.z * h, false);
            end = FlightModel.advance(s, k, floor);
        } else if (prior != null && t.hitTick() != TargetTrack.NEVER && !t.liftObserved() && !t.landed()
                && now - t.hitTick() <= 15 + t.hitVictimRtt() + 1) {
            int a = clickTick - t.hitTick() - t.hitVictimRtt() - 1;
            Vec3 start = t.preHitFeet();
            FlightModel.State s = new FlightModel.State(start.x, start.y, start.z, prior.x, prior.y, prior.z, true);
            end = a <= 0 ? s : FlightModel.advance(s, Math.min(a, MAX_STEPS), floor);
        } else {
            end = walk(feet, vel, t.onGround(), k, floor);
        }
        Vec3 at = new Vec3(end.x(), end.y(), end.z());
        AABB box = t.entity().getBoundingBox().move(at.subtract(t.entity().position()));
        return new Body(at, box, !end.onGround());
    }

    static FlightModel.State walk(Vec3 feet, Vec3 vel, boolean onGround, int k, FlightModel.Floor floor) {
        double hx = vel.x, hz = vel.z;
        double h = Math.sqrt(hx * hx + hz * hz);
        if (h > WALK_CAP) {
            hx *= WALK_CAP / h;
            hz *= WALK_CAP / h;
        }
        int n = Math.min(k, WALK_TICKS);
        double x = feet.x + hx * n, z = feet.z + hz * n;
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
