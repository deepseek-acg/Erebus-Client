package dev.erebus.client.module.movement.antivoid;

import static dev.erebus.client.module.movement.antivoid.VoidSim.SPRINT;
import static dev.erebus.client.module.movement.antivoid.VoidSim.TOP;
import static dev.erebus.client.module.movement.antivoid.VoidSim.WALK;
import static dev.erebus.client.module.movement.antivoid.VoidSim.fixed;
import static dev.erebus.client.module.movement.antivoid.VoidSim.turning;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.movement.antivoid.VoidPearlPlanner.Sight;
import dev.erebus.client.module.movement.antivoid.VoidSim.Heard;
import dev.erebus.client.module.movement.antivoid.VoidSim.Keys;
import dev.erebus.client.module.movement.antivoid.VoidSim.Player;
import dev.erebus.client.module.movement.antivoid.VoidSim.Run;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Whole falls through the rules the module goes by ({@link VoidSim}): the forecast, the search, the wait, the turn and
 * the click. The player has to end up standing, on the ground the throw was meant for, and falls he lands himself must
 * cost no pearl.
 */
class VoidReplayTest {
    /** How many blocks deep the islands are; {@link VoidReplayThickTest} plays every fall with deep ones too. */
    int depth() {
        return 1;
    }

    /** The rig: the 5 x 5 platform and the 7 x 7 island 14 blocks past its +z edge. */
    private VoidWorld rig() {
        return new VoidWorld(depth()).island(298, 303, -2, 3, TOP).island(297, 304, 17, 24, TOP);
    }

    /** Plays a fall with the camera {@code turnTicks} from any throw, starting level at {@code yaw}. */
    private static Run play(Player p, Keys keys, float yaw, int turnTicks) {
        return VoidSim.play(p, keys, fixed(yaw, turnTicks), 60);
    }

    /** W (or another key pushing {@code push} along z) held for this many ticks, then nothing. */
    private static Keys hold(double push, int ticks) {
        return (tick, p) -> tick < ticks ? push : 0;
    }

    private static void saved(Run r) {
        assertTrue(r.thrown() >= 0, "no pearl was thrown");
        assertTrue(r.stands() && r.restY() == TOP, "the pearl put the player at " + r.pearl());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 5})
    void walkOffIsSaved(int turn) {
        Player p = new Player(rig(), 300.5, 0, 3.31, 0, -0.0784, 0.2);
        saved(play(p, hold(0.02, 10), 0, turn));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 5})
    void aHitOffTheEdgeIsSaved(int turn) {
        saved(play(new Player(rig(), 303.3, 0.4, 0.5, 0.36, 0.3136, 0), Keys.NONE, -90, turn));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 5})
    void aBlastOffTheEdgeIsSaved(int turn) {
        saved(play(new Player(rig(), 302.1, 0.6, 0.5, 0.55, 0.5, 0), Keys.NONE, -90, turn));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 5})
    void betweenTwoIslandsIsSaved(int turn) {
        VoidWorld w = new VoidWorld(depth()).island(298, 303, -2, 3, TOP).island(298, 303, 17, 22, TOP);
        saved(play(new Player(w, 300.5, 0.4, 3.4, 0, 0.3136, 0.55), Keys.NONE, 0, turn));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 5})
    void aClutchThatComesToNothingLeavesTimeToThrow(int turn) {
        // Block Clutch keeps trying to the end: the throw has to go out anyway while it still reaches
        Player p = new Player(rig(), 303.3, 0.4, 0.5, 0.36, 0.3136, 0);
        p.clutchFor = 60;
        Run r = play(p, Keys.NONE, -90, turn);
        saved(r);
        assertTrue(r.start() > 3, "Block Clutch got its go first, started on tick " + r.start());
    }

    @ParameterizedTest
    @ValueSource(doubles = {3, 3.5, 4})
    void sprintJumpsThatLandAreLeftAlone(double gap) {
        // the first tick in the air of a sprint jump at full speed off the edge, W held, and let go after 0.6 s
        VoidWorld w = new VoidWorld(depth()).island(298, 303, -2, 3, TOP)
                .part(298, TOP - depth(), 3 + gap, 303, TOP, 9 + gap);
        for (boolean own : new boolean[]{true, false}) { // the held keys alone are enough to know
            Player p = new Player(w, 300.5, 0.42, 3.88, 0, 0.3332, 0.33);
            p.ownJump = own;
            Run r = play(p, hold(SPRINT, 12), 0, 3);
            assertEquals(-1, r.start(), "a throw for a jump over " + gap);
            assertTrue(r.stands());
        }
    }

    @Test
    void aJumpThatMissesIsSavedOnceItIsBelowTheTakeOff() {
        VoidWorld w = rig();
        Player p = new Player(w, 300.5, 0.42, 3.88, 0, 0.3332, 0.33);
        p.ownJump = true;
        Run r = play(p, hold(SPRINT, 60), 0, 3);
        saved(r);
        assertFalse(r.start() < 10, "still in the jump's arc on tick " + r.start());
    }

    /** The search for a throw that lasts longer isn't done, and the one it waits with is out of reach for a tick. */
    @Test
    void aThrowWaitedForIsNotForgotten() {
        VoidWorld w = new VoidWorld(depth()).island(298, 303, -2, 3, TOP).island(297, 304, 21, 28, TOP);
        Player p = new Player(w, 300.5, 0.42, 3.31, 0, 0.3332, 0.33);
        p.ownJump = true;
        saved(VoidSim.play(p, hold(SPRINT, 150), turning(90, 10), 150));
    }

    @Test
    void theWarmUpRuns() {
        VoidSave.warmUp(); // made-up searches: they must not fail, as nobody would see it
    }

    @Test
    void slabsAndStairsBelowAreNoVoid() {
        VoidWorld w = new VoidWorld(depth()).island(298, 303, -2, 3, TOP).part(298, TOP - 6, 3, 303, TOP - 5.5, 9);
        assertEquals(-1, play(new Player(w, 300.5, 0, 3.31, 0, -0.0784, 0.2), Keys.NONE, 0, 3).start());
    }

    /** Knocked off the far side of the platform while facing the enemy, who stands two blocks in on his own island. */
    @ParameterizedTest
    @CsvSource({"12, 0", "16, 0", "8, 5", "12, 5"})
    void theTurnDoesNotThrowToAnotherIslandOnItsWay(int gap, float pitch) {
        VoidWorld w = new VoidWorld(depth()).island(298, 303, -2, 3, TOP).island(297, 304, 3 + gap, 12 + gap, TOP);
        Player p = new Player(w, 300.5, 0.4, -2.35, 0, 0.3136, -0.36);
        p.enemies = List.of(new double[]{300.5, TOP, 5 + gap});
        Run r = VoidSim.play(p, Keys.NONE, turning(0, pitch), 60);
        saved(r);
        assertTrue(r.planned().z() < 3, "home is soonest");
        assertTrue(r.restZ() < 3.3, "planned for home, landed at z " + r.restZ());
    }

    /** A player who lands the fall himself: no throw may start. */
    private static void left(Player p, Keys keys) {
        Run r = VoidSim.play(p, keys, turning(0, 10), 150);
        assertTrue(r.stands());
        assertEquals(-1, r.start(), "a throw started, planned for " + r.planned());
    }

    @Test
    void steeringBackOntoALowerLayerCostsNoPearl() {
        // run off the edge, S from the third tick: down on a layer 17 lower that sticks out 2 blocks
        VoidWorld w = new VoidWorld(depth()).island(298, 303, -2, 3, TOP).island(298, 303, 3, 5, TOP - 17);
        left(new Player(w, 300.5, 0, 3.31, 0, -0.0784, 0.25), (tick, p) -> tick < 3 ? SPRINT : -WALK);
    }

    @Test
    void lettingGoMidwayCostsNoPearl() {
        // a sprint jump to an island 8 away and 35 lower: W all the way flies past it, letting go early falls short
        VoidWorld far = new VoidWorld(depth()).island(298, 303, -2, 3, TOP).island(298, 303, 11, 14, TOP - 35);
        Player jump = new Player(far, 300.5, 0.42, 3.31, 0, 0.3332, 0.33);
        jump.ownJump = true;
        left(jump, hold(SPRINT, 22));
        VoidWorld near = new VoidWorld(depth()).island(298, 303, -2, 3, TOP).island(298, 303, 7, 9, TOP - 20);
        left(new Player(near, 300.5, 0, 3.31, 0, -0.0784, 0.25), hold(SPRINT, 9));
    }

    /** Ground he comes down on alive is his, however late he turns back to it or lets go. */
    @ParameterizedTest
    @CsvSource({"true, 7, 5, 1, 13", "true, 11, 6, 1, 16", "true, 15, 7, 1, 19", "false, 5, 1, 2, 3",
            "false, 20, 4, 2, 14"})
    void groundInReachThatDoesNotKillCostsNoPearl(boolean jump, int lower, int gap, int length, int since) {
        VoidWorld w = new VoidWorld(depth()).island(298, 303, -2, 3, TOP)
                .island(298, 303, 3 + gap, 3 + gap + length, TOP - lower);
        Player p = jump ? new Player(w, 300.5, 0.42, 3.31, 0, 0.3332, 0.33)
                : new Player(w, 300.5, 0, 3.31, 0, -0.0784, 0.25);
        p.ownJump = jump;
        left(p, (tick, q) -> tick < since ? SPRINT : -WALK);
    }

    /** A held key that carries you past the only ground stays yours: what saves you then is the pearl. */
    @ParameterizedTest
    @CsvSource({"13, 15, 40, true", "5, 10, 24, false"})
    void aKeyHeldPastTheOnlyGroundLowerDownCostsAPearl(int z0, int z1, int lower, boolean jump) {
        VoidWorld w = new VoidWorld(depth()).island(298, 303, -2, 3, TOP).island(298, 303, z0, z1, TOP - lower);
        Player p = jump ? new Player(w, 300.5, 0.42, 3.31, 0, 0.3332, 0.33)
                : new Player(w, 300.5, 0, 3.31, 0, -0.0784, 0.25);
        p.ownJump = jump;
        Run r = VoidSim.play(p, hold(SPRINT, 240), turning(0, 10), 240);
        assertTrue(r.thrown() >= 0, "no pearl was thrown");
        assertTrue(r.stands());
    }

    /** Off the edge and pushing back: he comes down along the side, or right at it, and the side holds nobody. */
    @ParameterizedTest
    @CsvSource({"0, -0.0784, 0.12, 3", "0.2, 0.1, 0.3, 3", "0, -0.0784, 0.2, 5", "0, -0.0784, 0.25, 5",
            "0.4, 0.3136, 0.2, 3", "0.4, 0.3136, 0.2, 8", "0.4, 0.3136, 0.36, 0", "0.6, 0.5, 0.4, 5"})
    void pushingBackIntoTheSideIsNoLanding(double up, double vy, double vz, int since) {
        for (float yaw : new float[]{0, 90, 180}) {
            VoidWorld w = new VoidWorld(depth()).island(290, 311, -18, 3, TOP);
            Run r = VoidSim.play(new Player(w, 300.5, up, 3.31, 0, vy, vz), (tick, p) -> tick < since ? SPRINT : -WALK,
                    turning(yaw, 10), 240);
            assertTrue(r.stands() && r.restY() == TOP, "facing " + yaw + ": " + r);
        }
    }

    @Test
    void aJumpThatEndsAtTheSideIsSaved() {
        VoidWorld w = new VoidWorld(depth()).island(290, 311, -18, 3, TOP).island(290, 311, 9, 30, TOP);
        Player p = new Player(w, 300.5, 0.42, 3.9, 0, 0.3332, 0.2);
        p.ownJump = true;
        saved(VoidSim.play(p, hold(WALK, 240), turning(0, 10), 150));
    }

    @Test
    void aPlainWalkOffIsThrownAtOnce() {
        VoidWorld w = new VoidWorld(depth()).island(290, 311, -18, 3, TOP);
        Run r = VoidSim.play(new Player(w, 300.5, 0, 3.31, 0, -0.0784, 0.2), hold(WALK, 10), turning(0, 10), 150);
        saved(r);
        assertEquals(0, r.start());
    }

    /** With an island 12 lower a pearl still lands long after the way back up is gone: Block Clutch has until then. */
    @ParameterizedTest
    @CsvSource({"0, -0.0784, 0.2, 10", "0.4, 0.3136, 0.36, 15"})
    void blockClutchHasTheHandsWhileAnyGroundIsInReach(double up, double vy, double vz, int since) {
        VoidWorld w = new VoidWorld(depth()).island(298, 303, -2, 3, TOP).island(290, 311, 8, 24, TOP - 12);
        Player p = new Player(w, 300.5, up, 3.31, 0, vy, vz);
        p.clutchFor = 60;
        Run r = VoidSim.play(p, Keys.NONE, turning(0, 10), 60);
        assertTrue(r.stands());
        assertTrue(r.start() < 0 || r.start() >= since, "took the hands on tick " + r.start());
    }

    /** Block Clutch tries in vain until the last tick a pearl reaches: what is left is a long turn and a high throw. */
    @ParameterizedTest
    @CsvSource({"0.6, 0.5, 0.55, 90, 0", "0.9, 0.8, 1.0, 0, 5"})
    void theLastTicksAreStillEnough(double up, double vy, double vz, float yaw, int back) {
        VoidWorld w = new VoidWorld(depth()).island(298, 303, -2, 3, TOP).island(297, 304, 27, 34, TOP);
        Player p = new Player(w, 300.5, up, 3.31, 0, vy, vz);
        p.clutchFor = 60;
        saved(VoidSim.play(p, hold(-WALK, back), turning(yaw, 10), 60));
    }

    /** Below the take-off the only throw home may miss, and as S takes the speed out a sure one comes. */
    @Test
    void aThrowThatMayMissWaitsForASurerOne() {
        Player p = new Player(new VoidWorld(depth()).island(298, 303, -2, 3, TOP), 300.5, 0.42, 3.31, 0, 0.3332, 0.33);
        p.ownJump = true;
        Run r = VoidSim.play(p, (tick, q) -> tick < 8 ? SPRINT : -WALK, turning(90, 10), 240);
        saved(r);
        assertTrue(r.planned().sure());
    }

    /** The pearl lands him on the tick he comes down himself, which has taken the speed of his fall. */
    @Test
    void aPearlThatLandsAsHeComesDownStillHoldsHim() {
        VoidWorld w = new VoidWorld(depth()).island(298, 303, -2, 3, TOP).island(298, 303, 9, 11, TOP - 15);
        Player p = new Player(w, 300.5, 0.4, 3.31, 0, 0.3136, 0.36);
        assertTrue(VoidSim.play(p, hold(SPRINT, 240), turning(90, 10), 240).stands());
    }

    /** Two blocks to land on, and the camera is there a tick before the throw that lands on them for sure. */
    @Test
    void theClickWaitsForTheTickTheThrowWasPlannedFor() {
        VoidWorld w = new VoidWorld(depth()).island(296, 305, -6, 3, TOP).island(295, 297, 4, 6, TOP - 7);
        Player p = new Player(w, 300.5, 0.42, 3.31, 0, 0.3332, 0.33);
        p.ownJump = true;
        assertTrue(VoidSim.play(p, Keys.NONE, turning(240, 27), 240).stands());
    }

    @Test
    void aFallNoKeyCanSaveIsThrownAtOnce() {
        Run r = VoidSim.play(new Player(rig(), 300.5, 0.4, 3.4, 0, 0.3136, 0.8), Keys.NONE, turning(180, 10), 60);
        saved(r);
        assertEquals(0, r.start());
    }

    /** Every way the pearl may scatter, at a speed that is a move of the fall off: {up, vy, vz, yaw, z}. */
    @ParameterizedTest
    @CsvSource({"0, -0.0784, 0.2, 0, 3.31, false", "0, -0.0784, 0.12, 90, 3.31, false",
            "0.4, 0.3136, 0.36, 0, 3.31, false", "0.4, 0.4, 0.36, 180, 3.31, false",
            "9, -0.0784, 0, 90, 0.5, true", "9, -0.0784, 0.1, 180, 0.5, true"})
    void aServerWithTheSpeedOfAnotherMoveStillLandsHim(double up, double vy, double vz, float yaw, double z,
                                                       boolean pulled) {
        for (Heard heard : Heard.values()) {
            for (double[] spread : new double[][]{{0, 0}, {-1, -1}, {1, -1}, {-1, 1}, {1, 1}}) {
                VoidWorld w = new VoidWorld(depth()).island(297, 304, 17, 24, TOP);
                Player p = new Player(pulled ? w : w.island(290, 311, -18, 3, TOP), 300.5, up, z, 0, vy, vz);
                p.heard = heard;
                p.spread = spread;
                Run r = VoidSim.play(p, Keys.NONE, turning(yaw, 0), 150);
                assertTrue(r.stands() && r.restY() == TOP, heard + ", planned " + r.planned() + ": " + r.pearl());
            }
        }
    }

    /** The floor pulled away 16.5 blocks before the island, his back to it: near its middle, not on its edge. */
    @Test
    void theLandingIsWellInFromTheEdge() {
        VoidWorld w = new VoidWorld(depth()).island(297, 304, 17, 24, TOP);
        Run r = VoidSim.play(new Player(w, 300.5, 9, 0.5, 0, -0.0784, 0), Keys.NONE, turning(180, 0), 150);
        saved(r);
        assertTrue(r.restZ() > 18, "came to rest at z " + r.restZ());
    }

    /** Hit or walked off with the view near the edge he left: a pearl thrown at a block in reach may be cancelled. */
    @ParameterizedTest
    @CsvSource({"0.4, 0.4, 0.25, 90, 30", "0.4, 0.3136, 0.25, 180, 0", "0.4, 0.4, 0.36, 180, 30",
            "0.4, 0.2, 0.5, 180, 30", "0.6, 0.8, 1.0, 180, 30", "0, -0.0784, 0.12, 180, 30"})
    void theThrowGoesAlongAViewWithNoBlockInReach(double up, double vy, double vz, float yaw, float pitch) {
        for (int half : new int[]{1, 2, 10}) {
            VoidWorld w = new VoidWorld(depth()).island(300 - half, 301 + half, 2 - 2 * half, 3, TOP);
            Player p = new Player(w, 300.5, up, 3.31, 0, vy, vz);
            p.cancelsOnBlocks = true;
            Run r = VoidSim.play(p, Keys.NONE, turning(yaw, pitch), 150);
            saved(r);
            assertEquals(Sight.CLEAR, r.sight());
            assertFalse(r.refused(), "the first throw was cancelled");
        }
    }

    @ParameterizedTest
    @CsvSource({"0, -0.0784, 0.2, 0", "0.4, 0.3136, 0.36, 180", "0.6, 0.5, 0.55, 90"})
    void aCancelledThrowIsMadeAgainAtOnce(double up, double vy, double vz, float yaw) {
        VoidWorld w = new VoidWorld(depth()).island(290, 311, -18, 3, TOP);
        Player p = new Player(w, 300.5, up, 3.31, 0, vy, vz);
        p.cancels = 1;
        Run r = VoidSim.play(p, Keys.NONE, turning(yaw, 10), 150);
        saved(r);
        assertTrue(r.refused());
        assertEquals(Sight.CLEAR, r.sight());
    }

    @Test
    void anElytraMeansNoThrow() {
        Player p = new Player(rig(), 300.5, 0, 3.31, 0, -0.0784, 0.2);
        p.wings = true;
        assertEquals(-1, VoidSim.play(p, Keys.NONE, turning(0, 10), 60).start());
    }
}
