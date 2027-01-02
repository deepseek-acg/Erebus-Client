package dev.erebus.client.bot;

import dev.erebus.client.module.combat.pearl.PearlAim;
import dev.erebus.client.module.combat.pearl.PearlAim.Throw;
import dev.erebus.client.module.combat.pearl.PearlPhysics;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.DoubleBinaryOperator;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Us over the origin and them along +z, so that away from them is -z. */
class AwaySpotsTest {
    private static final Vec3 ME = Vec3.ZERO, FOE = new Vec3(0, 0, 3);
    /** Points looked at along a tick of flight. */
    private static final int STEPS = 16;

    /** Answers a spot with a throw and remembers what was asked. */
    private static final class Fake implements PearlMoves.Ask {
        final Function<Vec3, Throw> to;
        final DoubleBinaryOperator ground;
        final List<Vec3> spots = new ArrayList<>();

        /** Over flat ground at our own height. */
        Fake(Function<Vec3, Throw> to) {
            this(to, (x, z) -> 0);
        }

        Fake(Function<Vec3, Throw> to, DoubleBinaryOperator ground) {
            this.to = to;
            this.ground = ground;
        }

        @Override
        public Throw to(Vec3 spot) {
            spots.add(spot);
            return to.apply(spot);
        }

        @Override
        public Throw down() {
            throw new AssertionError("nobody goes down here");
        }

        @Override
        public double ground(double x, double z) {
            return ground.applyAsDouble(x, z);
        }

        @Override
        public double floor(Vec3 lands) {
            throw new AssertionError("how low it lands doesn't matter here");
        }

        @Override
        public float ready(Vec3 feet) {
            throw new AssertionError("what waits there is no reason to stay");
        }
    }

    /** It comes out right on the spot, about as soon as the game has it. */
    private static Throw exact(Vec3 spot) {
        return new Throw(0, 0, spot, (int) Math.round(spot.distanceTo(ME) * 0.8));
    }

    private static Throw best(Vec3 foe, Function<Vec3, Throw> to) {
        return AwaySpots.best(ME, foe, new Fake(to));
    }

    private static void assertAt(double x, double z, Vec3 at) {
        assertEquals(x, at.x, 1e-6);
        assertEquals(z, at.z, 1e-6);
    }

    @Test
    void goesAwayFromThem() {
        assertAt(0, -24, best(FOE, AwaySpotsTest::exact).lands());
        assertAt(-24, 0, best(new Vec3(3, 0, 0), AwaySpotsTest::exact).lands());
    }

    @Test
    void asksForTwelveDirectionsAtThreeDistances() {
        Fake ask = new Fake(spot -> null);
        AwaySpots.best(ME, FOE, ask);
        for (double distance : new double[]{12, 18, 24}) {
            List<Vec3> ring = ask.spots.stream().filter(s -> Math.abs(s.length() - distance) < 1e-6).toList();
            assertEquals(12, ring.size());
            for (Vec3 a : ring) for (Vec3 b : ring) assertTrue(a == b || a.distanceTo(b) > distance / 2);
        }
        assertEquals(36, ask.spots.size());
    }

    @Test
    void asksOnlyForSpotsThatCanStillWin() {
        Fake ask = new Fake(AwaySpotsTest::exact);
        AwaySpots.best(ME, FOE, ask);
        assertTrue(ask.spots.size() <= 8, ask.spots.size() + " asked");
    }

    /** What it leaves out to save time never changes the answer, with flights as they really are. */
    @Test
    void findsTheSameAsAskingForAll() {
        Random random = new Random(7);
        PearlPhysics.World flat = ground((x, z) -> 0);
        for (int fight = 0; fight < 60; fight++) {
            Vec3 foe = new Vec3(random.nextDouble() * 8 - 4, 0, random.nextDouble() * 8 - 4);
            double speed = random.nextDouble() * 0.5, way = random.nextDouble() * 2 * Math.PI;
            Vec3 moving = new Vec3(speed * Math.cos(way), 0, speed * Math.sin(way));
            Fake all = new Fake(spot -> null);
            AwaySpots.best(ME, foe, all);
            // something is in the way of most spots, or straight away would always win
            Map<Vec3, Throw> open = new HashMap<>();
            for (Vec3 spot : all.spots) {
                if (random.nextInt(4) == 0) open.put(spot, aimed(ME, moving, spot, flat));
            }
            double most = open.values().stream().filter(t -> t != null && t.lands().distanceTo(foe) >= 10)
                    .mapToDouble(t -> worth(t, foe)).max().orElse(Double.NaN);
            Throw best = AwaySpots.best(ME, foe, new Fake(open::get));
            assertEquals(most, best == null ? Double.NaN : worth(best, foe), 1e-9);
        }
    }

    /** The real throw to a spot. */
    private static Throw aimed(Vec3 me, Vec3 moving, Vec3 spot, PearlPhysics.World world) {
        return PearlAim.to(new PearlAim.Thrower(me.add(0, 1.62, 0), moving, true), spot, 0, 180, world, 40, t -> true);
    }

    /** Nothing but ground of this height at x, z. */
    static PearlPhysics.World ground(DoubleBinaryOperator height) {
        return new PearlPhysics.World() {
            @Override
            public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
                for (int i = 1; i <= STEPS; i++) {
                    double f = (double) i / STEPS;
                    double x = fx + (tx - fx) * f, z = fz + (tz - fz) * f;
                    if (fy + (ty - fy) * f <= height.applyAsDouble(x, z)) return f;
                }
                return -1;
            }

            @Override
            public boolean water(double x, double y, double z) {
                return false;
            }
        };
    }

    private static double worth(Throw t, Vec3 foe) {
        return t.lands().distanceTo(foe) - 0.3 * t.ticks();
    }

    @Test
    void aWallBehindUsMeansTheSide() {
        Vec3 at = best(FOE, spot -> spot.z < -1 ? null : exact(spot)).lands();
        assertAt(24, 0, new Vec3(Math.abs(at.x), 0, at.z));
    }

    @Test
    void aLongFlightCountsAgainstASpot() {
        // 6 blocks further are worth 20 ticks
        for (int longer : new int[]{19, 21}) {
            Throw t = best(FOE, spot -> new Throw(0, 0, spot, spot.length() > 23 ? 10 + longer : 10));
            assertAt(0, longer == 19 ? -24 : -18, t.lands());
        }
    }

    @Test
    void nothingFarEnoughIsNoThrow() {
        assertNull(best(FOE, spot -> null));
        // what counts is where a throw comes out, not where it was meant to
        assertNull(best(FOE, spot -> new Throw(0, 0, new Vec3(0, 0, -6.9), 5)));
        assertNotNull(best(FOE, spot -> new Throw(0, 0, new Vec3(0, 0, -7), 5)));
    }

    @Test
    void heightIsNoDistance() {
        assertNull(best(FOE, spot -> new Throw(0, 0, new Vec3(0, -20, -6), 5)));
    }

    /** With the real aim, which takes no landing above the spot. */
    @Test
    void outOfAHole() {
        for (int[] hole : new int[][]{{3, 1}, {4, 2}}) {
            Vec3 bottom = new Vec3(0, -hole[1], 0);
            DoubleBinaryOperator height = (x, z) -> Math.hypot(x, z) < hole[0] ? -hole[1] : 0;
            PearlPhysics.World world = ground(height);
            Throw t = AwaySpots.best(bottom, FOE, new Fake(s -> aimed(bottom, Vec3.ZERO, s, world), height));
            assertNotNull(t, hole[1] + " deep");
            assertTrue(t.lands().y >= 0);
        }
    }

    @Test
    void spotsLieOnTheGround() {
        Fake higher = new Fake(spot -> null, (x, z) -> 1);
        AwaySpots.best(ME, FOE, higher);
        assertEquals(36, higher.spots.size());
        for (Vec3 spot : higher.spots) assertEquals(1, spot.y);
        Fake lowerAside = new Fake(spot -> null, (x, z) -> x > 1 ? -2 : 0);
        AwaySpots.best(ME, FOE, lowerAside);
        for (Vec3 spot : lowerAside.spots) assertEquals(spot.x > 1 ? -2 : 0, spot.y);
    }

    @Test
    void whereThereIsNoGroundItDoesntAsk() {
        Fake ask = new Fake(AwaySpotsTest::exact, (x, z) -> z < -1 ? Double.NaN : 0);
        assertEquals(24, Math.abs(AwaySpots.best(ME, FOE, ask).lands().x), 1e-6);
        for (Vec3 spot : ask.spots) assertTrue(spot.z >= -1);
        assertNull(AwaySpots.best(ME, FOE, new Fake(AwaySpotsTest::exact, (x, z) -> Double.NaN)));
    }

    @Test
    void nothingFoundIsNotAskedAgainAtOnce() {
        int[] now = {100};
        AwaySpots spots = new AwaySpots(() -> now[0]);
        Fake none = new Fake(spot -> null), some = new Fake(AwaySpotsTest::exact);
        assertNotNull(spots.find(ME, FOE, some));
        assertNotNull(spots.find(ME, FOE, some)); // finding one costs no wait
        assertNull(spots.find(ME, FOE, none));
        int asked = some.spots.size();
        now[0] = 109;
        assertNull(spots.find(ME, FOE, some));
        assertEquals(asked, some.spots.size());
        now[0] = 110;
        assertNotNull(spots.find(ME, FOE, some));
        // a clock that starts again is no reason to wait
        assertNull(spots.find(ME, FOE, none));
        now[0] = 0;
        assertNotNull(spots.find(ME, FOE, some));
    }

    @Test
    void standingInsideThemStillFindsAWay() {
        assertEquals(24, best(ME, AwaySpotsTest::exact).lands().length(), 1e-6);
    }

    @Test
    void aBegunThrowKeepsItsSpot() {
        Fake ask = new Fake(AwaySpotsTest::exact);
        Vec3 spot = new Vec3(5, 0, -20);
        assertEquals(spot, AwaySpots.again(spot, FOE, ask).lands());
        assertEquals(List.of(spot), ask.spots);
        assertNull(AwaySpots.again(spot, FOE, new Fake(any -> null)));
        // they got there first
        assertNull(AwaySpots.again(spot, new Vec3(5, 0, -11), ask));
    }

    @Test
    void theLandingLeavesMoreThanAHeart() {
        assertTrue(AwaySpots.affords(3.1, 1));
        assertFalse(AwaySpots.affords(3, 1));
        assertFalse(AwaySpots.affords(5, 3.4));
    }
}
