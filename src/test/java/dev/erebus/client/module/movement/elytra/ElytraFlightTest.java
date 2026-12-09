package dev.erebus.client.module.movement.elytra;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Flies the altitude controller on a flat world using the game's own elytra step, so the "it flies into the ground"
 * bug stays fixed. The physics below is Minecraft 1.21.11's {@code LivingEntity.updateFallFlyingMovement}, copied as
 * plain math: a nose-up climb trades speed for height, and below about 16 m/s there is no height to be had at all.
 * A firework is the game's too ({@code FireworkRocketEntity.tick}): not a shove, but a pull towards 1.5 blocks a tick
 * along the look for every tick of its life.
 *
 * <p>What the old point-at-the-height law did here: climbed at 40 degrees, spent 30 m/s down to 8 in two seconds, then
 * sank nose-up from 24 blocks above the ground into it 20 seconds later.
 */
class ElytraFlightTest {
    private static final double GROUND = 64;
    private static final double CLEARANCE = 24;
    private static final double TARGET = GROUND + CLEARANCE;

    /** One tick of gliding: the game's equations, with the look straight down +Z. Returns {vertical, horizontal}. */
    private static double[] glide(double vy, double vz, double pitchDeg) {
        double p = Math.toRadians(pitchDeg);
        double lookZ = Math.cos(p);
        double d0 = Math.abs(Math.cos(p));
        double d1 = Math.abs(vz);
        double d2 = Math.cos(p) * Math.cos(p);
        vy += 0.08 * (-1.0 + d2 * 0.75);                       // gravity, less the lift of a level elytra
        if (vy < 0 && d0 > 0) {                                // falling: part of it turns into speed forward
            double d3 = vy * -0.1 * d2;
            vy += d3;
            vz += lookZ * d3 / d0;
        }
        if (p < 0 && d0 > 0) {                                 // nose up: speed is traded for height (and some is lost)
            double d3 = d1 * (-Math.sin(p)) * 0.04;
            vy += d3 * 3.2;
            vz += -lookZ * d3 / d0;
        }
        vz += (lookZ / d0 * d1 - vz) * 0.1;
        return new double[]{vy * 0.98, vz * 0.99};
    }

    /** One tick of a firework fixed to the player, before the glide step: FireworkRocketEntity.java:126-133. */
    private static double[] rocket(double vy, double vz, double pitchDeg) {
        double p = Math.toRadians(pitchDeg);
        double ly = -Math.sin(p), lz = Math.cos(p);
        return new double[]{vy + ly * 0.1 + (ly * 1.5 - vy) * 0.5, vz + lz * 0.1 + (lz * 1.5 - vz) * 0.5};
    }

    /**
     * The module's fireworks: fired under 22 m/s (over the ground, as the module measures it), or while more than 6
     * blocks of height are still to gain and under 34 m/s, at most every 10 ticks, and never while one still burns.
     * A rocket reaches the client two ticks after the click and burns 25 ticks (a flight duration of 1 burns 20-31,
     * FireworkRocketEntity.java:67).
     */
    private static final class Rockets {
        private final boolean on;
        private int next, arrives = -1, burnsUntil = -1, fired;

        Rockets(boolean on) {
            this.on = on;
        }

        /**
         * Pushes the velocity {vy, vz} for this tick, firing first if the module would. {@code mayFire} is false
         * while landing (the module fires nothing then, though a rocket already lit burns on), {@code speedCounts}
         * false while coming down on a worn elytra (only a rise to climb is a reason then).
         */
        double[] tick(int t, double vy, double vz, double pitch, double heightToGain, boolean speedCounts,
                      boolean mayFire) {
            double speed = Math.abs(vz) * 20;
            boolean wanted = (speedCounts && speed < 22) || (heightToGain > 6 && speed < 34);
            if (on && mayFire && t >= next && arrives < 0 && t >= burnsUntil && wanted) {
                arrives = t + 2;
                next = t + 10;
                fired++;
            }
            if (arrives >= 0 && t >= arrives) {
                burnsUntil = t + 25;
                arrives = -1;
            }
            return t < burnsUntil ? rocket(vy, vz, pitch) : new double[]{vy, vz};
        }
    }

    private record Flight(boolean landed, int ticks, double minAir, double maxAir, double minSpeed, double distance) {
    }

    /**
     * A flight with the controller in the loop. The module eases its aim towards the plan (SmoothAim, a time constant
     * of 1/12 s at the default smoothing) and the camera eases onto that at 480 degrees a second.
     * Rockets are fired the way the module fires them ({@link Rockets}).
     */
    private static Flight fly(boolean rockets, double startAir, double startSpeed, int maxTicks) {
        double y = GROUND + startAir;
        double vy = 0, vz = startSpeed / 20.0, pitch = 0, aim = 0, distance = 0;
        double minAir = startAir, maxAir = startAir, minSpeed = startSpeed;
        AltitudeControl control = new AltitudeControl();
        Rockets boost = new Rockets(rockets);
        for (int t = 0; t < maxTicks; t++) {
            double air = y - GROUND;
            double speed = Math.abs(vz) * 20; // the module's speed: over the ground
            double want = control.pitch(TARGET - y, vy * 20, speed, 40, air, 0);
            aim += (want - aim) * (1 - Math.exp(-0.05 * 12)); // SmoothAim: tau = 1/smoothing, 0.05 s a tick
            pitch += clamp(aim - pitch, -24, 24) * 0.45;
            double[] r = boost.tick(t, vy, vz, pitch, TARGET - y, true, true);
            double[] v = glide(r[0], r[1], pitch);
            vy = v[0];
            vz = v[1];
            y += vy;
            distance += vz;
            minAir = Math.min(minAir, y - GROUND);
            maxAir = Math.max(maxAir, y - GROUND);
            minSpeed = Math.min(minSpeed, Math.hypot(vy, vz) * 20);
            if (y <= GROUND) return new Flight(true, t + 1, minAir, maxAir, minSpeed, distance);
        }
        return new Flight(false, maxTicks, minAir, maxAir, minSpeed, distance);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    @Test
    void holdsItsHeightFromBelowIt() {
        Flight f = fly(true, 10, 30, 600);
        assertTrue(!f.landed(), "never touches the ground");
        assertTrue(f.minAir() > 4, "stays well clear of it: " + f.minAir());
        assertTrue(Math.abs(f.maxAir() - CLEARANCE) < 6, "settles on the height, no porpoising: " + f.maxAir());
        assertTrue(f.minSpeed() > 12, "keeps flying speed: " + f.minSpeed());
        assertTrue(f.distance() > 300, "and covers ground: " + f.distance());
        assertTrue(f.maxAir() < CLEARANCE + 6, "and never climbs far above it: " + f.maxAir());
    }

    @Test
    void getsUpFromATakeoffJustAboveTheGround() {
        Flight f = fly(true, 2, 2, 600);
        assertTrue(!f.landed(), "a standing takeoff with rockets climbs away instead of landing on itself");
        assertTrue(f.minAir() > 0.5, "it never dips into the ground: " + f.minAir());
        assertTrue(f.maxAir() > CLEARANCE - 6, "it reaches the height: " + f.maxAir());
        assertTrue(f.distance() > 300);
    }

    @Test
    void withoutRocketsItGlidesDownInsteadOfStalling() {
        Flight f = fly(false, CLEARANCE, 30, 600);
        assertTrue(f.landed(), "without a rocket an elytra only goes down");
        assertTrue(f.ticks() > 200, "but it glides for a long time, not a stall and a drop: " + f.ticks());
        assertTrue(f.distance() > 200, "and covers ground on the way: " + f.distance());
        assertTrue(f.minSpeed() > 12, "it never stops flying (the old law sank at 7.6 m/s): " + f.minSpeed());
        assertTrue(f.maxAir() < CLEARANCE + 3, "it doesn't climb and then fall: " + f.maxAir());
    }

    @Test
    void descendingToTheHeightIsNotADive() {
        Flight f = fly(true, 36, 30, 600);
        assertTrue(!f.landed());
        assertTrue(f.minAir() > CLEARANCE - 8, "it does not undershoot into the ground: " + f.minAir());
        assertTrue(f.distance() > 300);
    }

    @Test
    void clearsARidgeOnTheApproachInsteadOfFlyingIntoIt() {
        Crossing c = crosses(z -> z >= 1700 && z <= 1750 ? 85 : GROUND, 1800);
        assertTrue(c.landedAt() > 0, "it lands");
        assertTrue(c.minClear() > 0.5, "it never clips the ridge on the way down: " + c.minClear()
                + " at z=" + Math.round(c.minClearAt()) + " y=" + String.format(java.util.Locale.ROOT, "%.1f", c.minClearY()));
        // an elytra sinks only about five blocks a second, and the ridge is 50 blocks before the end: it comes down
        // over the next stretch of ground rather than on the spot, but it does come down
        assertTrue(c.landedAt() < 1920, "and it lands, not flies on forever: " + Math.round(c.landedAt() - 1800));
    }

    @Test
    void climbsOverAHillThatRisesAboveTheCruiseHeight() {
        Crossing c = crosses(z -> z >= 1650 && z <= 1700 ? 100 : GROUND, 1800);
        assertTrue(c.landedAt() > 0, "it lands");
        assertTrue(c.minClear() > 0.5, "it climbs over the hill instead of into its face: " + c.minClear()
                + " at z=" + Math.round(c.minClearAt()) + " y=" + String.format(java.util.Locale.ROOT, "%.1f", c.minClearY()));
        // 36 blocks of hill with the end 100 blocks later: it cannot lose that much height in that distance
        assertTrue(c.landedAt() > 0 && c.landedAt() < 2000, "and it lands, not flies on forever: " + Math.round(c.landedAt() - 1800));
    }

    private record Crossing(double landedAt, double minClear, double minClearAt, double minClearY) {
    }

    /** Flies the module's target stack over {@code ground} from z=1500 to an end at {@code end}, at the cruise height. */
    private static Crossing crosses(java.util.function.DoubleUnaryOperator ground, double end) {
        double y = GROUND + CLEARANCE, z = 1500, vy = 0, vz = 30 / 20.0, pitch = 0, landedAt = -1;
        double minClear = Double.MAX_VALUE, minClearAt = 0, minClearY = 0;
        AltitudeControl control = new AltitudeControl();
        Rockets boost = new Rockets(true);
        for (int t = 0; t < 4000; t++) {
            double toEnd = end - z, floor = ground.applyAsDouble(z), air = y - floor;
            double speed = Math.abs(vz) * 20;
            boolean approaching = toEnd < AltitudeControl.approachStart(CLEARANCE);
            double target = GROUND + CLEARANCE;
            if (approaching) target = Math.min(target, AltitudeControl.approachHeight(CLEARANCE, GROUND, toEnd));
            double lift = approaching ? 6 : CLEARANCE * 0.5;
            for (double d = 24; d <= 160; d += 24) target = Math.max(target, ground.applyAsDouble(z + d) + lift);
            target = Math.max(target, floor + lift);
            double wanted = approaching ? AltitudeControl.approachClimb(CLEARANCE, speed) : 0;
            double want = toEnd <= 6
                    ? clamp(FlightModel.pitchFor(GROUND + 0.5 - y, Math.max(1, toEnd)), -40, 40)
                    : control.pitch(target - y, wanted, vy * 20, speed, 40, air, 0);
            pitch += clamp(want - pitch, -24, 24) * 0.45;
            double[] r = boost.tick(t, vy, vz, pitch, target - y, true, toEnd > 6);
            double[] v = glide(r[0], r[1], pitch);
            vy = v[0];
            vz = v[1];
            y += vy;
            z += vz;
            if (y <= floor) { // touching the ground is the landing, not a clip
                landedAt = z;
                break;
            }
            if (toEnd > 5 && y - floor < minClear) { // the flare just before touchdown is the landing, not a clip
                minClear = y - floor;
                minClearAt = z;
                minClearY = y;
            }
        }
        return new Crossing(landedAt, minClear, minClearAt, minClearY);
    }

    @Test
    void comesDownOnTheApproachAndLandsAtTheEnd() {
        double end = 1800;
        double y = GROUND + CLEARANCE, z = 0, vy = 0, vz = 30 / 20.0, pitch = 0, landedAt = -1;
        AltitudeControl control = new AltitudeControl();
        Rockets boost = new Rockets(true);
        for (int t = 0; t < 4000; t++) {
            double toEnd = end - z, air = y - GROUND, speed = Math.abs(vz) * 20;
            double target = AltitudeControl.approachHeight(CLEARANCE, GROUND, toEnd);
            double wanted = toEnd < AltitudeControl.approachStart(CLEARANCE)
                    ? AltitudeControl.approachClimb(CLEARANCE, speed) : 0;
            double want = toEnd <= 6
                    ? clamp(FlightModel.pitchFor(GROUND + 0.5 - y, Math.max(1, toEnd)), -40, 40)
                    : control.pitch(target - y, wanted, vy * 20, speed, 40, air, 0);
            pitch += clamp(want - pitch, -24, 24) * 0.45;
            double[] r = boost.tick(t, vy, vz, pitch, target - y, true, toEnd > 6);
            double[] v = glide(r[0], r[1], pitch);
            vy = v[0];
            vz = v[1];
            y += vy;
            z += vz;
            if (y <= GROUND) {
                landedAt = z;
                break;
            }
        }
        assertTrue(landedAt > 0, "it lands");
        // an elytra can't stop on the spot, but it comes down on a slope: the old 40-degree dive from the height
        // touched down about a hundred blocks past the end
        assertTrue(Math.abs(landedAt - end) < 30,
                "at the end, not " + Math.round(landedAt - end) + " blocks past it");
    }

    @Test
    void climbsAHundredBlocksOnOneRocketAtATime() {
        // a rocket already holds the speed near 33 m/s, so a second one lit while it burns pulls to the same speed:
        // one at a time is enough to climb, and spends about one rocket per burn instead of one every 10 ticks
        double target = GROUND + 120, y = GROUND + 24, vy = 0, vz = 30 / 20.0, pitch = 0, aim = 0;
        AltitudeControl control = new AltitudeControl();
        Rockets boost = new Rockets(true);
        int reached = -1;
        for (int t = 0; t < 1200 && reached < 0; t++) {
            double want = control.pitch(target - y, vy * 20, Math.abs(vz) * 20, 40, y - GROUND, 0);
            aim += (want - aim) * (1 - Math.exp(-0.05 * 12));
            pitch += clamp(aim - pitch, -24, 24) * 0.45;
            double[] r = boost.tick(t, vy, vz, pitch, target - y, true, true);
            double[] v = glide(r[0], r[1], pitch);
            vy = v[0];
            vz = v[1];
            y += vy;
            if (y >= target - 4) reached = t;
        }
        assertTrue(reached > 0, "it gets up there");
        assertTrue(boost.fired <= reached / 25 + 2, boost.fired + " rockets for a climb of " + reached + " ticks");
    }

    /**
     * Coming down on a worn elytra: the module aims a block over the ground under it, fires nothing for speed, and has
     * {@code 20 + height / 3} seconds of glide left when it starts. It must be on the ground well within that, and
     * slow enough to land rather than fall: the game resets the fall distance while sinking under 0.5 blocks a tick
     * (Entity.checkFallDistanceAccumulation).
     */
    @Test
    void aWornElytraComesDownBeforeItGivesOut() {
        for (double startAir : new double[]{24, 60, 120, 200}) {
            double y = GROUND + startAir, vy = 0, vz = 30 / 20.0, pitch = 0, aim = 0, lastVy = 0;
            AltitudeControl control = new AltitudeControl();
            Rockets boost = new Rockets(true);
            int landed = -1;
            for (int t = 0; t < 4000 && landed < 0; t++) {
                double target = GROUND + 1;
                double want = control.pitch(target - y, vy * 20, Math.abs(vz) * 20, 40, y - GROUND, 0);
                aim += (want - aim) * (1 - Math.exp(-0.05 * 12));
                pitch += clamp(aim - pitch, -24, 24) * 0.45;
                double[] r = boost.tick(t, vy, vz, pitch, target - y, false, true);
                double[] v = glide(r[0], r[1], pitch);
                lastVy = vy = v[0];
                vz = v[1];
                y += vy;
                if (y <= GROUND) landed = t;
            }
            double budget = (20 + startAir / 3) * 20;
            assertTrue(landed > 0, "from " + startAir + " up it lands");
            assertTrue(landed < budget * 0.75, "from " + startAir + " up: on the ground in " + landed + " ticks of "
                    + Math.round(budget));
            assertTrue(lastVy > -0.5, "and sets down instead of hitting the ground: " + lastVy + " a tick");
            assertTrue(boost.fired == 0, "with nothing to climb over it fires nothing");
        }
    }
}
