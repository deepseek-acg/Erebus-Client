package dev.erebus.client.bot;

import dev.erebus.client.module.combat.pearl.PearlAim;
import dev.erebus.client.module.combat.pearl.PearlAim.Throw;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleBinaryOperator;
import java.util.function.ToDoubleFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A flat floor at 0, us over the origin and them along +z. Every throw comes out where it was meant to. */
class PearlMovesTest {
    private static final PearlMoves.Weights ALL = new PearlMoves.Weights(true, true, true);

    /** What a {@link PearlMoves.Scene} is made of, so that a test changes one thing and leaves the rest. */
    private static final class Fight {
        float myCharge = 0, foeCharge = 0, health = 20;
        Vec3 me = Vec3.ZERO, velocity = Vec3.ZERO, foe = Vec3.ZERO, foeVelocity = Vec3.ZERO;
        boolean onGround = true, foeArmed = true;
        int lead = 3, hurtLeft = 0, cooldown = 0;
        double cost = 3.4, floor = 0, foeFloor = 0;

        PearlMoves.Scene scene() {
            return new PearlMoves.Scene(myCharge, foeCharge, foeArmed, me, velocity, onGround, floor, health, cost,
                    foe, foeVelocity, foeFloor, lead, hurtLeft, cooldown);
        }
    }

    /** They are out of reach: a throw to them. */
    private static Fight far() {
        Fight f = new Fight();
        f.foe = new Vec3(0, 0, 9);
        return f;
    }

    /** They are close, the landing is 5 ticks off and their hit is due 2 ticks after it. */
    private static Fight close() {
        Fight f = new Fight();
        f.foe = new Vec3(0, 0, 3);
        f.foeCharge = 0.4f;
        return f;
    }

    /** Knocked up, with them too far up the line to matter for anything but a throw down. */
    private static Fight up() {
        Fight f = new Fight();
        f.me = new Vec3(0, 1.15, 0);
        f.velocity = new Vec3(0, 0.2, 0);
        f.onGround = false;
        f.foe = new Vec3(0, 0, 4);
        return f;
    }

    /** Flights of 2 ticks to a spot and 1 tick down; remembers what was asked. */
    private static final class Fake implements PearlMoves.Ask {
        final ToDoubleFunction<Vec3> ready;
        final List<Vec3> spots = new ArrayList<>();
        final List<Vec3> readies = new ArrayList<>();
        Vec3 under = Vec3.ZERO;
        double floor = 0;

        Fake(ToDoubleFunction<Vec3> ready) {
            this.ready = ready;
        }

        @Override
        public Throw to(Vec3 spot) {
            spots.add(spot);
            return new Throw(0, 0, spot, 2);
        }

        @Override
        public Throw down() {
            return new Throw(0, 60, under, 1);
        }

        @Override
        public double ground(double x, double z) {
            throw new AssertionError("only a throw away needs to know");
        }

        @Override
        public double floor(Vec3 lands) {
            return floor;
        }

        @Override
        public float ready(Vec3 feet) {
            readies.add(feet);
            return (float) ready.applyAsDouble(feet);
        }
    }

    private static PearlMoves.Move choose(Fight f) {
        return PearlMoves.choose(f.scene(), new Fake(p -> 0), ALL);
    }

    private static PearlMoves.Why why(Fight f) {
        PearlMoves.Move move = choose(f);
        return move == null ? null : move.why();
    }

    @Test
    void aChargedSwordKeepsItInHand() {
        for (Fight f : List.of(up(), close())) {
            f.myCharge = 0.34f;
            assertEquals(f.onGround ? PearlMoves.Why.SHIELD : PearlMoves.Why.DOWN, why(f));
            f.myCharge = 0.35f;
            assertNull(choose(f));
        }
    }

    @Test
    void outOfReachAChargedSwordHasNothingToHit() {
        Fight f = far();
        f.myCharge = 1;
        assertEquals(PearlMoves.Why.CLOSE, why(f));
    }

    @Test
    void aPearlOnCooldownIsNotThrown() {
        Fight f = far();
        f.cooldown = 1;
        assertNull(choose(f));
    }

    @Test
    void knockedUpComesDown() {
        assertEquals(PearlMoves.Why.DOWN, why(up()));
    }

    @Test
    void nearlyDownWaits() {
        Fight f = up();
        f.me = new Vec3(0, 0.4, 0);
        assertNull(choose(f));
    }

    @Test
    void aThrowHardlyQuickerThanTheFallIsNotMade() {
        // falling from 1.15 takes 10 ticks: landing on the 7th saves 3, on the 8th only 2
        Fight f = up();
        f.lead = 6;
        assertEquals(PearlMoves.Why.DOWN, why(f));
        f.lead = 7;
        assertNull(choose(f));
    }

    @Test
    void theirHitLandsIntoHurtTime() {
        assertEquals(PearlMoves.Why.SHIELD, why(close()));
    }

    @Test
    void withoutAWeaponTheyHaveNoHitToShield() {
        Fight f = close();
        f.foeArmed = false;
        assertNull(choose(f));
    }

    @Test
    void theOtherReasonsDontAskWhatTheyHold() {
        for (Fight f : List.of(up(), far())) {
            PearlMoves.Why armed = why(f);
            f.foeArmed = false;
            assertEquals(armed, why(f));
        }
    }

    @Test
    void noShieldWhileHurtTimeStillRuns() {
        Fight f = close();
        f.hurtLeft = 6;
        assertNull(choose(f));
    }

    @Test
    void noShieldWhenHurtTimeEndsOnTheLanding() {
        // the landing is 5 ticks off, and a tick early it would do nothing
        Fight f = close();
        f.hurtLeft = 5;
        assertNull(choose(f));
        f.hurtLeft = 4;
        assertEquals(PearlMoves.Why.SHIELD, why(f));
    }

    @Test
    void theirHitBeforeTheLandingIsTooLate() {
        Fight f = close();
        // charged after 4 ticks, the landing takes 5
        f.foeCharge = 0.6f;
        assertNull(choose(f));
    }

    @Test
    void theirHitLongAfterTheLandingIsNotShielded() {
        Fight f = close();
        // charged after 12 ticks: 7 after a landing on the 5th, 10 after one on the 2nd
        f.foeCharge = 0;
        assertEquals(PearlMoves.Why.SHIELD, why(f));
        f.lead = 0;
        assertNull(choose(f));
    }

    @Test
    void theShieldTakesTheQuietestSpot() {
        // the spot at -x has the least
        Fake ask = new Fake(p -> p.x < -1 ? 1 : 3);
        PearlMoves.Move move = PearlMoves.choose(close().scene(), ask, ALL);
        assertEquals(new Vec3(-1.5, 0, 0), move.toss().lands());
        assertEquals(List.of(Vec3.ZERO, new Vec3(1.5, 0, 0), new Vec3(-1.5, 0, 0), new Vec3(0, 0, 1.5),
                new Vec3(0, 0, -1.5)), ask.spots);
        // our own place is a spot and what the others are held against: once is enough
        assertEquals(1, ask.readies.stream().filter(Vec3.ZERO::equals).count());
    }

    @Test
    void onATieOurOwnFeetWin() {
        assertEquals(Vec3.ZERO, choose(close()).toss().lands());
    }

    @Test
    void outOfReachGoesToThem() {
        PearlMoves.Move move = choose(far());
        assertEquals(PearlMoves.Why.CLOSE, move.why());
        assertEquals(new Vec3(0, 0, 6.5), move.toss().lands());
    }

    @Test
    void itLeadsThemToWhereTheyWillBe() {
        Fight f = far();
        // 5 ticks to the landing; rising doesn't move the spot
        f.foeVelocity = new Vec3(0.2, 0.4, 0);
        Vec3 lands = choose(f).toss().lands();
        Vec3 there = new Vec3(1, 0, 9);
        Vec3 spot = there.add(there.scale(-1).normalize().scale(2.5));
        assertEquals(spot.x, lands.x, 1e-9);
        assertEquals(0, lands.y);
        assertEquals(spot.z, lands.z, 1e-9);
    }

    @Test
    void somebodyRunningAtUsIsntMetByAPearlToWhereWeStand() {
        // 5 ticks to the landing, so at 0.9 a tick they are 4.5 blocks nearer by then and the spot is 2 off
        Fight f = far();
        f.foeVelocity = new Vec3(0, 0, -0.89);
        assertEquals(2.05, choose(f).toss().lands().z, 1e-6);
        f.foeVelocity = new Vec3(0, 0, -0.91);
        assertNull(choose(f));
    }

    @Test
    void twoBlocksAreCountedFlat() {
        Fight f = far();
        f.me = new Vec3(0, 3, 0);
        f.foeVelocity = new Vec3(0, 0, -0.91);
        assertNull(choose(f));
    }

    @Test
    void onlyFromFourAndAHalfToFortyBlocks() {
        Fight f = far();
        f.foe = new Vec3(0, 0, 4.4);
        assertNull(choose(f));
        f.foe = new Vec3(0, 0, 40.1);
        assertNull(choose(f));
    }

    @Test
    void besideAnArmedCrystalIsNoSpot() {
        assertNull(PearlMoves.choose(far().scene(), new Fake(p -> p.z > 1 ? 9 : 0), ALL));
        // 4 more than here is still taken
        assertEquals(PearlMoves.Why.CLOSE,
                PearlMoves.choose(far().scene(), new Fake(p -> p.z > 1 ? 4 : 0), ALL).why());
    }

    @Test
    void aSpotNoWorseThanABadOneHereIsTaken() {
        assertEquals(PearlMoves.Why.CLOSE, PearlMoves.choose(far().scene(), new Fake(p -> 9), ALL).why());
    }

    @Test
    void lowHealthStays() {
        Fight f = far();
        f.health = 9.3f;
        assertNull(choose(f));
        f.health = 9.5f;
        assertEquals(PearlMoves.Why.CLOSE, why(f));
    }

    @Test
    void aCheapLandingIsAllowedLower() {
        Fight f = far();
        f.health = 7.5f;
        f.cost = 1.0;
        assertEquals(PearlMoves.Why.CLOSE, why(f));
        f.cost = 3.4;
        assertNull(choose(f));
    }

    @Test
    void healthIsKept() {
        Fight f = far();
        f.cost = 1.0;
        f.health = 7.0f;
        assertNull(choose(f));
        f.health = 7.1f;
        assertEquals(PearlMoves.Why.CLOSE, why(f));
    }

    @Test
    void aFreeLandingIsAllowedAtLowHealth() {
        Fight f = far();
        f.health = 9.3f;
        f.hurtLeft = 9;
        assertEquals(PearlMoves.Why.CLOSE, why(f));
    }

    @Test
    void nothingIsAskedAboutAPlaceForAThrowThatCannotBe() {
        Fight f = far();
        f.health = 9.3f;
        Fake ask = new Fake(p -> 0);
        assertNull(PearlMoves.choose(f.scene(), ask, ALL));
        assertEquals(List.of(), ask.readies);
    }

    @Test
    void switchedOffReasonsDontThrow() {
        assertNull(PearlMoves.choose(up().scene(), new Fake(p -> 0), new PearlMoves.Weights(false, true, true)));
        assertNull(PearlMoves.choose(close().scene(), new Fake(p -> 0), new PearlMoves.Weights(true, false, true)));
        assertNull(PearlMoves.choose(far().scene(), new Fake(p -> 0), new PearlMoves.Weights(true, true, false)));
    }

    @Test
    void aReasonWithoutAThrowLeavesTheNextOne() {
        // down would come out beside a crystal, going to them would not
        Fight f = up();
        f.foe = new Vec3(0, 0, 9);
        Fake ask = new Fake(p -> p.x > 1 ? 15 : 0);
        ask.under = new Vec3(1.5, 0, 0);
        assertEquals(PearlMoves.Why.CLOSE, PearlMoves.choose(f.scene(), ask, ALL).why());
        assertEquals(1, ask.readies.stream().filter(f.me::equals).count());
    }

    /** The real aim over ground that is so high at x, z; we stand on it. */
    private static final class Aimed implements PearlMoves.Ask {
        final DoubleBinaryOperator height;
        final PearlAim.Thrower from;

        Aimed(DoubleBinaryOperator height) {
            this.height = height;
            from = new PearlAim.Thrower(new Vec3(0, height.applyAsDouble(0, 0) + 1.62, 0), Vec3.ZERO, true);
        }

        @Override
        public Throw to(Vec3 spot) {
            return PearlAim.to(from, spot, 0, 180, AwaySpotsTest.ground(height), 40, t -> true);
        }

        @Override
        public Throw down() {
            throw new AssertionError("we stand");
        }

        @Override
        public double ground(double x, double z) {
            throw new AssertionError("only a throw away needs to know");
        }

        @Override
        public double floor(Vec3 lands) {
            return height.applyAsDouble(lands.x, lands.z);
        }

        @Override
        public float ready(Vec3 feet) {
            return 0;
        }
    }

    /** What is thrown over that ground at somebody {@code away} along +z whose feet are {@code up} over theirs. */
    private static PearlMoves.Move over(DoubleBinaryOperator height, double away, double up) {
        Fight f = new Fight();
        f.floor = height.applyAsDouble(0, 0);
        f.me = new Vec3(0, f.floor, 0);
        f.foeFloor = height.applyAsDouble(0, away);
        f.foe = new Vec3(0, f.foeFloor + up, away);
        return PearlMoves.choose(f.scene(), new Aimed(height), new PearlMoves.Weights(false, false, true));
    }

    @Test
    void noPearlIntoTheFootOfTheirHill() {
        for (int high = 2; high <= 10; high++) {
            int top = high;
            assertNull(over((x, z) -> z > 7.5 ? top : 0, 10, 0), high + " high");
        }
        // a step up is no hill
        assertNotNull(over((x, z) -> z > 7.5 ? 1 : 0, 10, 0));
    }

    @Test
    void noPearlIntoTheWallOfOurOwnCrater() {
        DoubleBinaryOperator crater = (x, z) -> Math.hypot(x, z) < 3 ? -2 : 0;
        for (double away = 4.75; away <= 6.25; away += 0.25) {
            PearlMoves.Move move = over(crater, away, 0);
            assertTrue(move == null || crater.applyAsDouble(move.toss().lands().x, move.toss().lands().z) == 0,
                    away + " away: " + move);
        }
        assertNull(over(crater, 5, 0));
    }

    @Test
    void somebodyInTheAirCountsByTheGroundUnderThem() {
        assertNotNull(over((x, z) -> 0, 10, 1.3));
        assertNull(over((x, z) -> z > 7.5 ? 3 : 0, 10, 0.5));
    }

    @Test
    void aFloorAJumpBelowTheirsIsStillClose() {
        Fight f = far();
        Fake ask = new Fake(p -> 0);
        ask.floor = -1.25;
        assertEquals(PearlMoves.Why.CLOSE, PearlMoves.choose(f.scene(), ask, ALL).why());
        ask.floor = -1.5;
        assertNull(PearlMoves.choose(f.scene(), ask, ALL));
        assertFalse(PearlMoves.highEnough(f.scene(), -1.5));
        f.foeFloor = -0.5; // they are in the air, and come down lower too
        assertEquals(PearlMoves.Why.CLOSE, PearlMoves.choose(f.scene(), ask, ALL).why());
        assertTrue(PearlMoves.highEnough(f.scene(), -1.5));
    }
}
