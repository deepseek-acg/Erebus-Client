package dev.erebus.client.module.combat.fireball;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/**
 * Flies the fireballs of the in-game test rig (flat ground at y -60, explosion power 3, 12 blocks away) past the
 * deflect's rules tick by tick, with a camera that turns 30 degrees a tick, and pins when the click goes out. The
 * server is one to three ticks ahead of the fireball the client sees, so a click kept for the last tick before the
 * forecast burst comes too late: the fireball is already gone there.
 */
class DeflectReplayTest {
    private static final double GROUND = -60, REACH = 3, BLAST = 6, TURN_PER_TICK = 30;
    private static final Vec3 FEET = new Vec3(0.5, GROUND, 0.5), EYE = FEET.add(0, 1.62, 0);
    private static final AABB YOU = new AABB(0.2, GROUND, 0.2, 0.8, GROUND + 1.8, 0.8);
    private static final BiPredicate<Vec3, Vec3> SAFE = DeflectReplayTest::clearOfTheGround;

    /** What came of one fireball. Ticks count from the first one seen; -1 for never. */
    private record Run(int turned, int firstInReach, int clicked, int impact, Vec3 sent, Vec3 from) {
    }

    private static boolean clearOfTheGround(Vec3 from, Vec3 dir) {
        if (dir.y >= 0) return true;
        double s = (from.y - DeflectMath.HALF_SIZE - GROUND) / -dir.y;
        return from.subtract(0, DeflectMath.HALF_SIZE, 0).add(dir.scale(s)).distanceTo(FEET) > 3;
    }

    /** The centres of a fireball thrown from {@code from} at {@code to} (its feet), as the game flies it. */
    private static Vec3[] flight(Vec3 from, Vec3 to, double speed) {
        return FireballFlight.forecast(from.add(0, 0.5, 0), to.subtract(from).normalize().scale(speed),
                FireballFlight.VANILLA, 60);
    }

    /** Where the flight meets the ground. */
    private static DeflectMath.Burst onGround(Vec3[] path) {
        for (int i = 0; i + 1 < path.length; i++) {
            double a = path[i].y - 0.5 - GROUND, b = path[i + 1].y - 0.5 - GROUND;
            if (a > 0 && b <= 0) {
                return new DeflectMath.Burst(i + 1, path[i].lerp(path[i + 1], a / (a - b)).subtract(0, 0.5, 0));
            }
        }
        return null;
    }

    /** One fireball seen on every tick of {@code path}, by a player looking at {@code yaw}, {@code pitch}. */
    private static Run run(Vec3[] path, float yaw, float pitch, int pingTicks) {
        DeflectMath.Burst burst = onGround(path);
        Vec3 view = DeflectMath.direction(yaw, pitch), sent = view, asked = null;
        int turned = -1, inReach = -1;
        for (int t = 1; t + 31 < path.length && (burst == null || t < burst.tick()); t++) {
            if (asked != null) view = towards(view, asked);
            Vec3[] ahead = java.util.Arrays.copyOfRange(path, t, t + 31);
            Vec3 vel = path[t].subtract(path[t - 1]);
            DeflectMath.Burst rest = burst == null ? null : new DeflectMath.Burst(burst.tick() - t, burst.point());
            DeflectMath.Threat threat = DeflectMath.direct(ahead, YOU, rest);
            if (threat == null) threat = DeflectMath.nearMiss(ahead, path[t - 1], FEET, EYE, rest, BLAST);
            if (threat == null) break;
            int impact = t + threat.impactTick();
            DeflectMath.Window w = DeflectMath.reachWindow(ahead, EYE, REACH, threat.lastHitTick());
            if (w == null) {
                sent = view;
                continue;
            }
            if (w.first() == 0 && inReach < 0) inReach = t;
            boolean onIt = DeflectMath.picks(EYE, view, ahead[0], REACH);
            int box = DeflectStages.boxTick(threat.kind(), w);
            Vec3 want = DeflectMath.desiredDirection(ahead[DeflectStages.aimTick(w)], vel, null);
            Vec3 next = DeflectMath.view(threat.kind(), EYE, ahead[box], want, REACH,
                    server(ahead, threat, box, pingTicks), SAFE);
            if (turned < 0) {
                int due = DeflectStages.dueIndex(List.of(threat), List.of(w), new double[]{angle(view, next)}, 600,
                        DeflectStages.leastLead(pingTicks), onIt ? 0 : -1);
                if (due == 0) turned = t;
            }
            if (turned >= 0) {
                Vec3 from = server(ahead, threat, 0, pingTicks);
                int lead = DeflectStages.clickLead(threat.kind(), SAFE.test(from, sent), pingTicks);
                DeflectStages.Tick tick = new DeflectStages.Tick(true, w.first() == 0, angle(sent, next) <= 8, onIt,
                        DeflectStages.lastUsefulTick(threat, w, lead) <= 0, false, false, t - turned);
                if (DeflectStages.step(DeflectStages.Stage.TURN, tick).click()) {
                    return new Run(turned, inReach, t, impact, sent, from);
                }
                asked = next;
            }
            sent = view;
        }
        return new Run(turned, inReach, -1, -1, null, null);
    }

    private static Vec3 server(Vec3[] ahead, DeflectMath.Threat t, int tick, int pingTicks) {
        return ahead[Math.max(0, Math.min(tick + DeflectStages.leastLead(pingTicks), t.lastHitTick()))];
    }

    private static double angle(Vec3 a, Vec3 b) {
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, a.dot(b)))));
    }

    private static Vec3 towards(Vec3 from, Vec3 to) {
        double off = angle(from, to);
        if (off <= TURN_PER_TICK) return to;
        double k = TURN_PER_TICK / off, s = Math.sin(Math.toRadians(off));
        return from.scale(Math.sin((1 - k) * Math.toRadians(off)) / s)
                .add(to.scale(Math.sin(k * Math.toRadians(off)) / s));
    }

    private static final Vec3[][] BLASTS = {
            {new Vec3(-1.6, -55, 12.5), new Vec3(-1.6, GROUND, 0.5)},  // 2 to the right
            {new Vec3(12.5, -55, 3.5), new Vec3(0.5, GROUND, 3.5)},    // 3 in front, coming in from the side
            {new Vec3(1.5, -54, -9.5), new Vec3(1.5, GROUND, -1.5)}};  // 2 behind, coming from behind

    @Test
    void theRigsSlowBlastIsClickedTheFirstTickInReach() {
        // the client positions the rig logged for "bursts 2 right": z 5.97, 5.06, 4.12 (in reach), 3.14, 2.11, gone;
        // on the ground at z 0.5 about 1.6 ticks after the last one
        double[] z = {8.5, 7.72, 6.86, 5.97, 5.06, 4.12, 3.14, 2.11, 1.05, -0.03};
        List<Vec3> seen = new ArrayList<>();
        for (double at : z) seen.add(new Vec3(-1.6, GROUND + 0.5 + (at - 0.5) * 5 / 12, at));
        while (seen.size() < 60) seen.add(seen.getLast().add(0, -0.45, -1.08));
        Run r = run(seen.toArray(Vec3[]::new), 0, 0, 0);
        assertEquals(5, r.firstInReach());
        assertEquals(5, r.clicked(), "z 4.12, three ticks before it was gone");
        assertTrue(r.turned() <= 3, "turned at " + r.turned());
        assertTrue(clearOfTheGround(r.from(), r.sent()));
    }

    @Test
    void theRigsBlastInFrontIsClicked() {
        for (double speed : new double[]{0.1, 1.0}) {
            Run r = run(flight(new Vec3(0.5, -54, 12.5), new Vec3(0.5, GROUND, 2.5), speed), 0, 0, 0);
            assertEquals(r.firstInReach(), r.clicked(), "speed " + speed);
            assertTrue(clearOfTheGround(r.from(), r.sent()), "speed " + speed);
        }
    }

    @Test
    void blastsAroundYouAreClickedInTime() {
        for (double speed : new double[]{0.1, 1.0}) {
            for (Vec3[] b : BLASTS) {
                for (float yaw : new float[]{0, 90, 180, -90}) {
                    Run r = run(flight(b[0], b[1], speed), yaw, 0, 0);
                    String what = "speed " + speed + " at " + b[1] + " yaw " + yaw + ": " + r;
                    assertTrue(r.clicked() >= 0, what);
                    assertTrue(r.clicked() <= r.firstInReach() + 1, what);
                    assertTrue(r.impact() - r.clicked() >= 2, what); // the fireball is still there on the server
                    assertTrue(clearOfTheGround(r.from(), r.sent()), what);
                }
            }
        }
    }

    @Test
    void aPassBesideYouIsClickedAtEitherSpeed() {
        for (double speed : new double[]{0.1, 1.0}) {
            for (float yaw : new float[]{0, 90, 180}) {
                Run r = run(flight(new Vec3(-1.6, -58.6, 12.5), new Vec3(-1.6, -58.6, 0.5), speed), yaw, 0, 0);
                assertTrue(r.clicked() >= 0 && r.clicked() <= r.firstInReach() + 1, "speed " + speed + ": " + r);
            }
        }
    }

    @Test
    void aBlastOutOfReachTakesNoCamera() {
        Run r = run(flight(new Vec3(0.5, -54, 16.5), new Vec3(0.5, GROUND, 6.7), 1.0), 0, 0, 0);
        assertEquals(-1, r.turned());
        // nor does one the ping makes hopeless
        Run laggy = run(flight(BLASTS[0][0], BLASTS[0][1], 1.0), 0, 0, 4);
        assertEquals(-1, laggy.turned());
    }

    @Test
    void aDirectHitStillGoesBackOnTheLine() {
        for (double speed : new double[]{0.1, 1.0}) {
            for (float yaw : new float[]{0, 90, 180}) {
                Vec3[] path = flight(new Vec3(0.5, -58.6, 12.5), new Vec3(0.5, -58.6, 0.5), speed);
                Run r = run(path, yaw, 0, 0);
                assertNotNull(r.sent(), "speed " + speed + " yaw " + yaw);
                assertTrue(angle(r.sent(), new Vec3(0, 0, 1)) <= 8, "speed " + speed + " yaw " + yaw + ": " + r);
            }
        }
    }
}
