package dev.erebus.client.bot;

import dev.erebus.client.module.combat.pearl.PearlAim;
import dev.erebus.client.module.combat.pearl.PearlAim.Throw;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Us over the origin and them along +z, so that away from them is -z. */
class AwaySpotsTest {
    private static final Vec3 ME = Vec3.ZERO, FOE = new Vec3(0, 0, 3);

    /** Answers a spot with a throw and remembers what was asked. */
    private static final class Fake implements PearlMoves.Ask {
        final Function<Vec3, Throw> to;
        final List<Vec3> spots = new ArrayList<>();

        Fake(Function<Vec3, Throw> to) {
            this.to = to;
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

    /** What it leaves out to save time never changes the answer. */
    @Test
    void findsTheSameAsAskingForAll() {
        Random random = new Random(7);
        for (int fight = 0; fight < 500; fight++) {
            Vec3 foe = new Vec3(random.nextDouble() * 8 - 4, 0, random.nextDouble() * 8 - 4);
            Map<Vec3, Throw> throwsTo = new HashMap<>();
            // some spots can't be reached, and the others are missed by as much as the aim allows
            Function<Vec3, Throw> world = spot -> throwsTo.computeIfAbsent(spot, s -> {
                double side = random.nextDouble() * 2 * Math.PI, off = random.nextDouble() * PearlAim.MISS;
                Vec3 lands = s.add(off * Math.cos(side), 0, off * Math.sin(side));
                int ticks = (int) Math.ceil(lands.length() / 1.7) + 1 + random.nextInt(8);
                return new Throw(random.nextInt(3) == 0 ? 1 : 0, 0, lands, ticks);
            });
            Fake all = new Fake(spot -> null);
            AwaySpots.best(ME, foe, all);
            double most = Double.NEGATIVE_INFINITY;
            for (Vec3 spot : all.spots) {
                Throw t = world.apply(spot);
                if (t.yaw() == 0 && t.lands().distanceTo(foe) >= 10) most = Math.max(most, worth(t, foe));
            }
            Throw best = AwaySpots.best(ME, foe, new Fake(spot -> {
                Throw t = world.apply(spot);
                return t.yaw() == 0 ? t : null;
            }));
            assertEquals(most, worth(best, foe), 1e-9);
        }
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
