package dev.erebus.client.module.combat.pearl;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the straight-up wind-charge catch and the point-at rescue, as the two projectiles fly in 1.21.11. */
class PearlCatchMathTest {
    /** Open air: nothing is hit. */
    static final PearlCatchMath.World AIR = (fx, fy, fz, tx, ty, tz) -> -1;

    /** A flat floor whose top is y = 0. */
    static final PearlCatchMath.World FLOOR = (fx, fy, fz, tx, ty, tz) -> fy >= 0 && ty < 0 ? fy / (fy - ty) : -1;

    /** A pearl thrown from the eyes at (0, {@code eyeY}, 0) and flown {@code ticks} ticks. */
    private static PearlCatchMath.Pearl thrown(float yaw, float pitch, double mx, double my, double mz,
                                               boolean onGround, double eyeY, int ticks) {
        PearlCatchMath.Pearl p = PearlCatchMath.Pearl.launch(0, eyeY, 0, yaw, pitch, mx, my, mz, onGround);
        for (int i = 0; i < ticks; i++) p = p.step();
        return p;
    }

    /** A still player's straight-up charge, thrown {@code delay} ticks after a straight-up pearl. */
    private static PearlCatchMath.Plan stillCharge(int delay) {
        PearlCatchMath.Pearl p = thrown(0, -90, 0, 0, 0, true, 80, delay);
        return PearlCatchMath.check(p, 0, 80, 0, 0, 0, 0, true, 0, -90, AIR);
    }

    @Test
    void straightUpPearlIsCaughtAboveTheEye() {
        PearlCatchMath.Pearl p = thrown(0, -90, 0, 0, 0, true, 80, 3);
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, 0, 80, 0, 0, 0, 0, true, 0, AIR);
        assertNotNull(plan);
        assertTrue(plan.straight(), "the untouched up-line is used: " + plan.pitch());
        assertEquals(0f, plan.yaw(), 1e-6);
        assertTrue(plan.chance() >= PearlCatchMath.SURE, "chance " + plan.chance());
        assertTrue(plan.y() > 95, "caught well above the eyes: " + plan.y());
        assertEquals(plan.tick(), serverCatch(plan, p, 0, 80, 0, 0, 0, 0), "the server's own rule catches it then");
    }

    @Test
    void aDeadStraightChargeCanStillSlipPastTheSlowPearl() {
        // seven ticks late, the charge gains more on the pearl each tick than the pearl moves: its box passes the
        // pearl between two ticks, and the pearl never enters it from outside
        assertNull(stillCharge(7));
        assertEquals(-1, serverCatch(new PearlCatchMath.Plan(0, -90, 0, 0, 0, 0, 1, 0),
                thrown(0, -90, 0, 0, 0, true, 80, 7), 0, 80, 0, 0, 0, 0));
        // while one tick either side it catches
        assertNotNull(stillCharge(6));
        assertNotNull(stillCharge(8));
    }

    @Test
    void anEarlyChargeIsTheSureOne() {
        PearlCatchMath.Plan early = stillCharge(3);
        PearlCatchMath.Plan late = stillCharge(5);
        assertNotNull(early);
        assertNotNull(late);
        assertTrue(early.chance() >= 0.95, "three ticks: " + early.chance());
        assertTrue(late.chance() < PearlCatchMath.SURE, "five ticks is near the edge: " + late.chance());
        assertTrue(late.y() > early.y(), "but it catches higher: " + late.y() + " against " + early.y());
    }

    @Test
    void anUnseenPearlIsScoredWithBothSpreads() {
        assertTrue(PearlCatchMath.spread(false) > PearlCatchMath.spread(true));
        PearlCatchMath.Pearl p = thrown(0, -90, 0, 0, 0, true, 80, 5);
        PearlCatchMath.Plan known = PearlCatchMath.check(p, 0, 80, 0, 0, 0, 0, true, 0, -90,
                PearlCatchMath.spread(true), AIR);
        PearlCatchMath.Plan unknown = PearlCatchMath.check(p, 0, 80, 0, 0, 0, 0, true, 0, -90,
                PearlCatchMath.spread(false), AIR);
        assertTrue(unknown.chance() <= known.chance() + 1e-9, unknown.chance() + " against " + known.chance());
    }

    private static final SelfMotion.Collide GROUND = (x, y, z, dx, dy, dz) ->
            new double[]{dx, y + dy < 0 ? -y : dy, dz};
    private static final SelfMotion.Input HANDS_OFF = new SelfMotion.Input(0, 0, 1, 0f, 0.1, 0.02, 0.6, false, false,
            0.42, 0.08);
    private static final SelfMotion.Input SPRINT = new SelfMotion.Input(1, 0, 1, 0f, 0.13, 0.026, 0.6, false, true,
            0.42, 0.08);

    /** The thrower now and on the next {@code ticks} ticks, eyes 1.62 above the feet. */
    private static PearlCatchMath.Thrower[] ahead(SelfMotion.State s, SelfMotion.Input in, int ticks) {
        PearlCatchMath.Thrower[] out = new PearlCatchMath.Thrower[ticks + 1];
        for (int k = 0; k <= ticks; k++) {
            SelfMotion.State at = SelfMotion.after(s, in, GROUND, k);
            out[k] = new PearlCatchMath.Thrower(at.x(), at.y() + 1.62, at.z(), at.mx(), at.my(), at.mz(),
                    at.onGround());
        }
        return out;
    }

    /** {@code ticks} ticks after a push off the ground. */
    private static SelfMotion.State pushed(double vx, double vy, double vz, int ticks) {
        return SelfMotion.after(new SelfMotion.State(0, 0, 0, vx, vy, vz, false, 0, 0, 0), HANDS_OFF, GROUND, ticks);
    }

    private static SelfMotion.State running() {
        return SelfMotion.after(new SelfMotion.State(0, 0, 0, 0, -0.0784, 0, true, 0, 0, 0), SPRINT, GROUND, 60);
    }

    private static PearlCatchMath.Throw plan(PearlCatchMath.Thrower[] self, int delay) {
        return PearlCatchMath.planThrow(self, 0f, delay, PearlCatchMath.wanted(delay), true, AIR);
    }

    @Test
    void aStillThrowKeepsTheDelayAskedFor() {
        SelfMotion.State still = new SelfMotion.State(0, 0, 0, 0, -0.0784, 0, true, 0, 0, 0);
        for (int delay : new int[]{2, 3, 5}) { // five is a gamble even standing still, and the player asked for it
            PearlCatchMath.Throw t = plan(ahead(still, HANDS_OFF, delay), delay);
            assertEquals(delay, t.delay());
            assertEquals(-90f, t.pitch(), 1e-6);
        }
    }

    @Test
    void aRunLeansThePearlForwardWithoutATurn() {
        PearlCatchMath.Throw t = plan(ahead(running(), SPRINT, 3), 3);
        assertEquals(3, t.delay());
        assertEquals(0f, t.yaw(), 1e-6);
        assertTrue(t.pitch() > -90f && t.pitch() < -88f, "a small forward lean: " + t.pitch());
        assertTrue(t.chance() >= PearlCatchMath.SURE, "chance " + t.chance());
    }

    @Test
    void aStopTakesTheForwardLeanBack() {
        // letting go as the pearl goes out: it keeps the run and the charge doesn't, so a forward lean only carries it
        // further away
        PearlCatchMath.Throw t = PearlCatchMath.planThrow(ahead(running(), SPRINT.released(), 3), 0f, 3,
                PearlCatchMath.wanted(3), false, AIR);
        assertTrue(t == null || t.pitch() == -90f, "no forward lean: " + t);
    }

    @Test
    void aChargeGoesOutSoonerInAJump() {
        // near the top of a jump a charge three ticks behind the pearl catches seven or eight times in ten, one two
        // ticks behind is all but certain
        for (int k = 4; k <= 8; k++) {
            PearlCatchMath.Thrower[] self = ahead(pushed(0, 0.42, 0, k), HANDS_OFF, 4);
            PearlCatchMath.Throw t = plan(self, 4);
            assertEquals(2, t.delay(), "tick " + k);
            assertTrue(t.chance() >= PearlCatchMath.SURE, "tick " + k + ": " + t.chance());
        }
    }

    @Test
    void aKnockLeansThePearlTheWayItCarriesYou() {
        for (int k = 1; k <= 12; k++) {
            PearlCatchMath.Thrower[] self = ahead(pushed(1, 0.5, 0, k), HANDS_OFF, 3);
            PearlCatchMath.Throw t = plan(self, 3);
            assertNotNull(t);
            assertTrue(t.chance() >= PearlCatchMath.SURE, "tick " + k + ": " + t.chance());
            // straight up, it would leave the slowing thrower behind
            PearlCatchMath.Plan up = PearlCatchMath.score(self[0], self[2], 2, 0f, -90f, AIR);
            assertTrue(up == null || up.chance() < PearlCatchMath.FAIR, "tick " + k);
        }
    }

    @Test
    void theRunIsNotTurnedForAThrow() {
        PearlCatchMath.Thrower[] self = ahead(pushed(1, 0.5, 0, 5), HANDS_OFF, 3);
        PearlCatchMath.Throw t = PearlCatchMath.planThrow(self, 0f, 3, PearlCatchMath.SURE, false, AIR);
        assertTrue(t == null || t.yaw() == 0f);
    }

    @Test
    void theViewInHandIsThrownOnItsOwnBestDelay() {
        PearlCatchMath.Thrower[] self = ahead(pushed(0, 0.42, 0, 6), HANDS_OFF, 4);
        PearlCatchMath.Throw t = PearlCatchMath.throwNow(self, 0f, -90f, 4, PearlCatchMath.SURE, AIR);
        assertEquals(2, t.delay());
        assertNull(PearlCatchMath.throwNow(self, 0f, -40f, 4, PearlCatchMath.SURE, AIR),
                "a flat throw catches nothing");
    }

    private static final SelfMotion.Collide OPEN = SelfMotion.AIR;

    /** What is thrown from here at once, for a thrower moving like this with no ground under them. */
    private static PearlCatchMath.Throw falling(double vx, double vy, SelfMotion.Input in) {
        SelfMotion.State s = new SelfMotion.State(0, 200, 0, vx * 0.91, (vy - 0.08) * 0.98, 0, false, vx, vy, 0);
        PearlCatchMath.Thrower[] self = new PearlCatchMath.Thrower[4];
        for (int k = 0; k < 4; k++) {
            SelfMotion.State at = SelfMotion.after(s, in, OPEN, k);
            self[k] = new PearlCatchMath.Thrower(at.x(), at.y() + 1.62, at.z(), at.mx(), at.my(), at.mz(), false);
        }
        return PearlCatchMath.throwAtOnce(self, 0f, 3, PearlCatchMath.wanted(3), true, AIR);
    }

    @Test
    void aFallNeverKeepsAPressWaiting() {
        // waiting for a surer throw while you fall is what made a press take a second
        int waits = 0;
        for (double start = 0.4; start > -3.2; start -= 0.1) {
            double vy = start;
            int waited = 0;
            PearlCatchMath.Throw t = falling(0, vy, HANDS_OFF);
            while ((t == null || t.chance() < PearlCatchMath.FAIR) && waited < 9) {
                vy = (vy - 0.08) * 0.98;
                waited++;
                t = falling(0, vy, HANDS_OFF);
            }
            assertTrue(waited <= PearlCatchMath.PATIENCE + 1, "falling at " + start + " waits " + waited + " ticks");
            if (waited > 0) waits++;
        }
        assertTrue(waits <= 3, "only in the gap around a block a tick, not for " + waits + " of the speeds");
    }

    @Test
    void aPushAlongTheGroundStillHasAThrow() {
        for (double v : new double[]{0.3, 0.5, 0.7, 0.9}) {
            for (SelfMotion.Input in : List.of(HANDS_OFF, SPRINT)) {
                SelfMotion.State s = new SelfMotion.State(0, 0, 0, 0, -0.0784, v * 0.546, true, 0, 0, v);
                PearlCatchMath.Throw t = PearlCatchMath.throwAtOnce(ahead(s, in, 3), 0f, 3, PearlCatchMath.wanted(3),
                        false, AIR);
                assertNotNull(t, v + " blocks a tick");
                assertTrue(t.chance() >= PearlCatchMath.MIN_CHANCE, v + " blocks a tick: " + t);
            }
        }
    }

    @Test
    void aChargeThatMustWaitForTheServerIsNeverPlannedSooner() {
        for (double vy = 0.4; vy > -1; vy -= 0.1) {
            SelfMotion.State s = new SelfMotion.State(0, 64, 0, 0, vy, 0.28, false, 0, vy, 0.28);
            PearlCatchMath.Throw t = PearlCatchMath.throwAtOnce(ahead(s, SPRINT, 3), 0f, PearlCatchMath.AFTER_SKIP, 3,
                    PearlCatchMath.wanted(3), true, AIR);
            if (t != null) assertEquals(3, t.delay(), "at " + vy);
        }
    }

    @Test
    void aFairCatchGoesOutWhenTheNextTicksAreWorse() {
        assertTrue(PearlCatchMath.nothingBetter(chance(0.67), chance(0.54), null, chance(0.53)));
        assertFalse(PearlCatchMath.nothingBetter(chance(0.67), chance(0.54), chance(0.9)));
        assertFalse(PearlCatchMath.nothingBetter(chance(0.1), null, null), "hopeless is no catch to hurry for");
        assertFalse(PearlCatchMath.nothingBetter(null, chance(0.5)));
    }

    private static PearlCatchMath.Plan chance(double chance) {
        return new PearlCatchMath.Plan(0f, -90f, 12, 0, 0, 0, chance, 0);
    }

    @Test
    void aStraightThrowThatIsLikelyIsNotTilted() {
        PearlCatchMath.Thrower[] self = ahead(running(), SPRINT, 3);
        assertEquals(plan(self, 3), PearlCatchMath.throwAtOnce(self, 0f, 3, PearlCatchMath.wanted(3), true, AIR));
    }

    @Test
    void theViewInHandIsGoodWhenATiltedChargeWouldCatch() {
        SelfMotion.State s = new SelfMotion.State(0, 0, 0, 0, -0.0784, 0.5 * 0.546, true, 0, 0, 0.5);
        PearlCatchMath.Thrower[] self = ahead(s, HANDS_OFF, 3);
        assertNull(PearlCatchMath.throwNow(self, 0f, -90f, 3, PearlCatchMath.wanted(3), AIR));
        PearlCatchMath.Throw t = PearlCatchMath.viewAtOnce(self, 0f, -90f, 3, PearlCatchMath.wanted(3), AIR);
        assertNotNull(t);
        assertTrue(t.chance() >= PearlCatchMath.MIN_CHANCE, "" + t);
    }

    @Test
    void aRoofLeavesNothingToThrow() {
        PearlCatchMath.World roof = (fx, fy, fz, tx, ty, tz) -> fy < 3 && ty >= 3 ? (3 - fy) / (ty - fy) : -1;
        SelfMotion.State still = new SelfMotion.State(0, 0, 0, 0, -0.0784, 0, true, 0, 0, 0);
        assertNull(PearlCatchMath.throwAtOnce(ahead(still, HANDS_OFF, 3), 0f, 3, PearlCatchMath.wanted(3), true, roof));
    }

    @Test
    void aPressIsNeverHeldBackForLong() {
        assertEquals(PearlCatchMath.FAIR, PearlCatchMath.pearlFloor(0), 1e-9);
        assertEquals(0, PearlCatchMath.pearlFloor(PearlCatchMath.PATIENCE), 1e-9);
        assertTrue(PearlCatchMath.PATIENCE <= 3, "three ticks is the most a press may wait");
    }

    @Test
    void aLateChargeSettlesForLess() {
        assertEquals(PearlCatchMath.MIN_CHANCE, PearlCatchMath.floor(-1), 1e-9);
        assertEquals(PearlCatchMath.MIN_CHANCE, PearlCatchMath.floor(1), 1e-9);
        assertEquals(PearlCatchMath.FAIR, PearlCatchMath.floor(3), 1e-9);
        assertEquals(PearlCatchMath.LAST_CHANCE, PearlCatchMath.floor(9), 1e-9);
    }

    @Test
    void aSlowPearlAfterAStopStillHasACatch() {
        // logged in the game: a stop right after the pearl went out, the pearl 8 blocks up and slowing. Aimed exactly
        // at it, every tick's meeting lets it slip between two ticks of the charge; lines to its later points catch
        PearlCatchMath.Pearl p = new PearlCatchMath.Pearl(-113.574, -50.413, 9.165, -0.0120, 1.2369, 0.2773);
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, -113.5, -58.380, 7.787, 0, 0, 0.007, true, 0f, AIR);
        assertNotNull(plan, "a catch exists");
        assertTrue(plan.chance() >= PearlCatchMath.FAIR, "chance " + plan.chance());
    }

    @Test
    void aPearlStepsBackToWhereItWas() {
        PearlCatchMath.Pearl p = thrown(0, -88, 0, 0, 0.2, true, 80, 4);
        PearlCatchMath.Pearl back = p.step().back();
        assertEquals(p.x(), back.x(), 1e-9);
        assertEquals(p.y(), back.y(), 1e-9);
        assertEquals(p.z(), back.z(), 1e-9);
        assertEquals(p.vy(), back.vy(), 1e-9);
        assertEquals(p.vz(), back.vz(), 1e-9);
    }

    @Test
    void aRunningChargeLeansAlongTheViewInsteadOfTurningIt() {
        // sprinting along +z (yaw 0) with an unleaned pearl five ticks out: the drag has left the pearl behind
        PearlCatchMath.Pearl p = thrown(0, -90, 0, 0, 0.28, true, 80, 5);
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, 0, 80, 1.4, 0, 0, 0.28, true, 0, AIR);
        assertNotNull(plan);
        // a turned yaw would turn the run: whatever is thrown keeps the yaw and at most leans forward
        assertEquals(0f, plan.yaw(), 1e-6);
        assertTrue(plan.pitch() >= -90f && plan.pitch() <= -90f + PearlCatchMath.MAX_LEAD, "pitch " + plan.pitch());
        assertTrue(plan.chance() >= PearlCatchMath.FAIR, "chance " + plan.chance());
    }

    @Test
    void aStopBetweenTheThrowsTiltsTheChargeBackOntoThePearl() {
        // the pearl was thrown while moving +x; by the charge's throw the player has stopped
        PearlCatchMath.Pearl p = thrown(0, -90, 0.25, 0, 0, false, 80, 3);
        assertNull(PearlCatchMath.check(p, 0, 80, 0, 0, 0, 0, false, 0, -90, AIR),
                "a straight-up charge doesn't reach a pearl that drifted off the line");
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, 0, 80, 0, 0, 0, 0, false, 0, AIR);
        assertNotNull(plan, "the point-at turn finds the drifting pearl");
        assertFalse(plan.straight());
        assertTrue(plan.chance() > 0.5, "chance " + plan.chance());
        assertTrue(Math.abs(plan.yaw()) > 20, "the charge is turned towards +x: yaw " + plan.yaw());
        assertEquals(plan.tick(), serverCatch(plan, p, 0, 80, 0, 0, 0, 0));
    }

    @Test
    void aStartingMovementIsTakenOutOfTheAim() {
        // the pearl was thrown while still; the charge is thrown while the player moves +x
        PearlCatchMath.Pearl p = thrown(0, -90, 0, 0, 0, false, 80, 3);
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, 0, 80, 0, 0.25, 0, 0, false, 0, AIR);
        assertNotNull(plan);
        assertFalse(plan.straight(), "the inherited movement is compensated: pitch " + plan.pitch());
        assertTrue(plan.yaw() > 20, "the charge leans against +x, towards -x: yaw " + plan.yaw());
        assertEquals(plan.tick(), serverCatch(plan, p, 0, 80, 0, 0.25, 0, 0));
    }

    @Test
    void aChargeStoppedBelowThePearlDoesNotCatch() {
        // a block at y 83 stops the charge before the pearl at about 84.5
        PearlCatchMath.World ceiling = (fx, fy, fz, tx, ty, tz) -> fy < 83 && ty >= 83 ? (83 - fy) / (ty - fy) : -1;
        PearlCatchMath.Pearl p = thrown(0, -90, 0, 0, 0, true, 80, 3);
        assertNull(PearlCatchMath.check(p, 0, 80, 0, 0, 0, 0, true, 0, -90, ceiling));
    }

    @Test
    void aPearlThatHitsTheFloorIsNotCaught() {
        // one move above the floor: its next move lands, so there is no path to catch it on
        PearlCatchMath.Pearl p = PearlCatchMath.Pearl.launch(0, 1.62, 0, 0, 80, 0, 0, 0, true).step();
        assertTrue(p.y() > 0 && p.y() < 0.2, "just above the floor: " + p.y());
        assertNull(PearlCatchMath.solve(p, 0, 1.62, 0, 0, 0, 0, true, 0, FLOOR));
    }

    @Test
    void aPearlSeenARoundTripLateIsFlownOnToWhereTheServerHasIt() {
        PearlCatchMath.Pearl launched = PearlCatchMath.Pearl.launch(0, 80, 0, 37, -80, 0.25, 0, 0.1, false);
        // the server's pearl, six ticks on, with a bit of the throw's spread the launch state can't know
        PearlCatchMath.Pearl server = new PearlCatchMath.Pearl(launched.x() + 0.02, launched.y(), launched.z() - 0.01,
                launched.vx() + 0.02, launched.vy(), launched.vz() - 0.01);
        PearlCatchMath.Pearl[] flight = new PearlCatchMath.Pearl[7];
        flight[0] = server;
        for (int k = 1; k <= 6; k++) flight[k] = flight[k - 1].step();
        // this client shows it two ticks behind: a 100 ms round trip
        PearlCatchMath.Pearl caught = PearlCatchMath.catchUp(flight[4], launched, 6);
        assertEquals(flight[6].x(), caught.x(), 1e-9);
        assertEquals(flight[6].y(), caught.y(), 1e-9);
        assertEquals(flight[6].z(), caught.z(), 1e-9);
        // a pearl already level with the flight is taken as it is
        PearlCatchMath.Pearl level = PearlCatchMath.catchUp(flight[6], launched, 6);
        assertEquals(flight[6].y(), level.y(), 1e-9);
        // the gap is real: two ticks of a rising pearl is more than the charge's whole box
        assertTrue(flight[6].y() - flight[4].y() > 1.2);
    }

    @Test
    void aPearlABlastPushedIsFlownOnForTheTicksItIsBehind() {
        PearlCatchMath.Pearl launched = PearlCatchMath.Pearl.launch(0, 80, 0, 0, -90, 0, 0, 0, true);
        PearlCatchMath.Pearl p = launched.step().step().step();
        assertEquals(1, PearlCatchMath.behind(p, launched, 4));
        // a crystal went off beside you: the pearl is faster and off to the side now, and on no point of its own path
        PearlCatchMath.Pearl pushed = new PearlCatchMath.Pearl(p.x(), p.y(), p.z(),
                p.vx() + 0.23, p.vy() + 0.5, p.vz() + 0.15);
        assertEquals(PearlCatchMath.PUSHED, PearlCatchMath.behind(pushed, launched, 4));
        // matched to the path it counted as just thrown, and was flown on four ticks instead of one
        PearlCatchMath.Pearl slight = new PearlCatchMath.Pearl(p.x(), p.y(), p.z(),
                p.vx() + 0.05, p.vy() + 0.21, p.vz() - 0.035);
        assertEquals(PearlCatchMath.PUSHED, PearlCatchMath.behind(slight, launched, 4));
    }

    @Test
    void thePearlsOwnSpreadIsNotAPush() {
        double most = PearlCatchMath.SPREAD;
        PearlCatchMath.Pearl launched = PearlCatchMath.Pearl.launch(0, 80, 0, 0, -90, 0, 0, 0, true);
        for (int way = 0; way < 8; way++) {
            PearlCatchMath.Pearl seen = new PearlCatchMath.Pearl(launched.x(), launched.y(), launched.z(),
                    launched.vx() + ((way & 1) == 0 ? most : -most), launched.vy() + ((way & 2) == 0 ? most : -most),
                    launched.vz() + ((way & 4) == 0 ? most : -most));
            for (int k = 0; k <= 12; k++, seen = seen.step()) {
                assertTrue(PearlCatchMath.behind(seen, launched, k + 2) >= 0, "way " + way + " tick " + k);
            }
        }
    }

    @Test
    void aBlastPushesAPearlItReaches() {
        PearlCatchMath.Pearl p = PearlCatchMath.Pearl.launch(0, 1.62, 0, 0, -90, 0, 0, 0, true);
        for (int k = 0; k < 4; k++) p = p.step();
        assertTrue(p.reachedBy(2, 0, 2, 12));
        for (int k = 0; k < 6; k++) p = p.step();
        assertFalse(p.reachedBy(2, 0, 2, 12));
    }

    @Test
    void aSlowPearlIsMatchedByItsVelocityAsWellAsItsPosition() {
        PearlCatchMath.Pearl launched = PearlCatchMath.Pearl.launch(0, 80, 0, 0, -90, 0, 0, 0, true);
        // The server's pearl at tick 30, with a plausible +0.02 spread on x and y. Near the top the path's points
        // are close: the nearest point alone is tick 32, two ticks of flight late. The velocity says 30.
        PearlCatchMath.Pearl seen = new PearlCatchMath.Pearl(launched.x(), launched.y(), launched.z(),
                launched.vx() + 0.02, launched.vy() + 0.02, launched.vz());
        for (int k = 0; k < 30; k++) seen = seen.step();
        // This client sees it two ticks behind: by now the server's pearl is at tick 32. The old nearest-position
        // match picked tick 32 and flew it on by nothing, returning the seen pearl.
        PearlCatchMath.Pearl want = seen.step().step();
        PearlCatchMath.Pearl got = PearlCatchMath.catchUp(seen, launched, 32);
        assertEquals(want.x(), got.x(), 1e-9);
        assertEquals(want.y(), got.y(), 1e-9);
        assertEquals(want.z(), got.z(), 1e-9);
        assertEquals(want.vx(), got.vx(), 1e-9);
        assertEquals(want.vy(), got.vy(), 1e-9);
        assertEquals(want.vz(), got.vz(), 1e-9);
    }

    @Test
    void aTinyDriftDoesNotStopThePointAtRescue() {
        // The pearl went out while the player was running +z at 0.16; six ticks later they have slowed to 0.028.
        // The straight or leaned throw has a fair chance (0.671), but the point-at turn is clearly better (0.811).
        PearlCatchMath.Pearl p = PearlCatchMath.Pearl.launch(0, 80, 0, 0, -90, 0, 0, 0.16, true);
        for (int k = 0; k < 6; k++) p = p.step();
        PearlCatchMath.Plan plan = PearlCatchMath.solve(p, 0, 80, 0, 0, 0, 0.028, true, 0f, AIR);
        assertNotNull(plan);
        assertFalse(plan.straight(), "the charge is not the straight-up one: pitch " + plan.pitch());
        assertTrue(plan.chance() >= 0.75, "the point-at plan is used: " + plan.chance());
        assertEquals(plan.tick(), serverCatch(plan, p, 0, 80, 0, 0, 0, 0.028),
                "the server's own rule catches it then");
    }

    @Test
    void theViewInHandIsThrownWhenItCatchesAboutAsWellAsTheBestPlan() {
        PearlCatchMath.Pearl p = thrown(0, -90, 0.25, 0, 0, false, 80, 3);
        PearlCatchMath.Plan best = PearlCatchMath.solve(p, 0, 80, 0, 0, 0, 0, false, 0, AIR);
        assertNotNull(best);
        // the plan's own view replays as the plan
        PearlCatchMath.Plan same = PearlCatchMath.check(p, 0, 80, 0, 0, 0, 0, false, best.yaw(), best.pitch(), AIR);
        assertNotNull(same);
        assertEquals(best.chance(), same.chance(), 1e-9);
        assertTrue(PearlCatchMath.goodEnough(same.chance(), best.chance(), PearlCatchMath.MIN_CHANCE));
        // a view well off the line is held back
        PearlCatchMath.Plan off = PearlCatchMath.check(p, 0, 80, 0, 0, 0, 0, false,
                best.yaw() + 25f, best.pitch() + 12f, AIR);
        assertTrue(off == null || !PearlCatchMath.goodEnough(off.chance(), best.chance(), PearlCatchMath.MIN_CHANCE));
    }

    @Test
    void aCoinFlipIsNotThrown() {
        PearlCatchMath.Plan thin = new PearlCatchMath.Plan(0, -90, 10, 0, 0, 0, 0.65, 0);
        assertFalse(PearlCatchMath.goodEnough(thin.chance(), thin.chance(), PearlCatchMath.MIN_CHANCE),
                "a 0.65 catch is below the floor");
        PearlCatchMath.Plan ok = new PearlCatchMath.Plan(0, -90, 10, 0, 0, 0, 0.71, 0);
        assertTrue(PearlCatchMath.goodEnough(ok.chance(), thin.chance(), PearlCatchMath.MIN_CHANCE),
                "just above the floor is thrown");
    }

    @Test
    void aTickIsWaitedOnlyForAMuchSurerCatch() {
        PearlCatchMath.Plan sure = new PearlCatchMath.Plan(0, -90, 10, 0, 0, 0, 0.95, 0);
        PearlCatchMath.Plan thin = new PearlCatchMath.Plan(0, -90, 10, 0, 0, 0, 0.4, 0);
        assertTrue(PearlCatchMath.worthWaiting(thin, sure));
        assertTrue(PearlCatchMath.worthWaiting(null, thin));
        assertFalse(PearlCatchMath.worthWaiting(sure, thin));
        assertFalse(PearlCatchMath.worthWaiting(thin, null));
        assertFalse(PearlCatchMath.worthWaiting(thin, new PearlCatchMath.Plan(0, -90, 10, 0, 0, 0, 0.5, 0)));
    }

    @Test
    void aMoveOnlyEntersABoxFromOutside() {
        // up through the bottom face, halfway along
        assertEquals(0.5, PearlCatchMath.enter(-1, 0, -1, 1, 1, 1, 0, -1, 0, 0, 1, 0), 1e-9);
        // starting inside: no hit, which is how a pearl can be passed between two ticks
        assertEquals(-1, PearlCatchMath.enter(-1, 0, -1, 1, 1, 1, 0, 0.5, 0, 0, 2, 0), 1e-9);
        // beside the box
        assertEquals(-1, PearlCatchMath.enter(-1, 0, -1, 1, 1, 1, 2, -1, 0, 2, 1, 0), 1e-9);
        // short of it
        assertEquals(-1, PearlCatchMath.enter(-1, 0, -1, 1, 1, 1, 0, -2, 0, 0, -0.5, 0), 1e-9);
    }

    /**
     * The server's rule, written out on its own: each pearl tick clips its move against the charge's box where the
     * charge stood when the tick began (0.3125 wide, from 0.15 below its position, grown by the pearl's 0.3 margin),
     * and only a move that starts outside the box can enter it. Returns the pearl's tick of the catch, or −1.
     */
    private static int serverCatch(PearlCatchMath.Plan plan, PearlCatchMath.Pearl p, double ex, double ey, double ez,
                                   double mx, double my, double mz) {
        double[] look = PearlPhysics.look(plan.yaw(), plan.pitch());
        double cvx = look[0] * 1.5 + mx, cvy = look[1] * 1.5 + my, cvz = look[2] * 1.5 + mz;
        double cx = ex, cy = ey, cz = ez;
        double px = p.x(), py = p.y(), pz = p.z(), vx = p.vx(), vy = p.vy(), vz = p.vz();
        for (int k = 1; k <= PearlCatchMath.MAX_TICKS; k++) {
            vx *= 0.99;
            vy = (vy - 0.03) * 0.99;
            vz *= 0.99;
            double[] lo = {cx - 0.45625, cy - 0.45, cz - 0.45625};
            double[] hi = {cx + 0.45625, cy - 0.15 + 0.3125 + 0.3, cz + 0.45625};
            double[] from = {px, py, pz};
            double[] d = {vx, vy, vz};
            boolean inside = true;
            for (int a = 0; a < 3; a++) inside &= from[a] > lo[a] && from[a] < hi[a];
            if (!inside && slab(lo, hi, from, d)) return k;
            px += vx;
            py += vy;
            pz += vz;
            cx += cvx;
            cy += cvy;
            cz += cvz;
        }
        return -1;
    }

    /** Whether the segment {@code from → from + d} meets the box (slab test). */
    private static boolean slab(double[] lo, double[] hi, double[] from, double[] d) {
        double t0 = 0, t1 = 1;
        for (int a = 0; a < 3; a++) {
            if (Math.abs(d[a]) < 1e-12) {
                if (from[a] < lo[a] || from[a] > hi[a]) return false;
                continue;
            }
            double ta = (lo[a] - from[a]) / d[a], tb = (hi[a] - from[a]) / d[a];
            t0 = Math.max(t0, Math.min(ta, tb));
            t1 = Math.min(t1, Math.max(ta, tb));
        }
        return t0 <= t1;
    }
}
