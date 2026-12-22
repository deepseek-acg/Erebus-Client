package dev.erebus.client.module.movement.antivoid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.combat.pearl.PearlPhysics;
import dev.erebus.client.module.movement.BridgeMath;
import dev.erebus.client.module.movement.antivoid.VoidPearlPlanner.Landing;
import dev.erebus.client.module.movement.antivoid.VoidPearlPlanner.Setup;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Plays whole falls tick by tick through the rules the module goes by: the forecast, the search, the wait, the turn (a
 * camera that takes a fixed number of ticks) and the click. The pearl is then flown from where the player really was,
 * and the player has to end up standing. The ground is at y -30 with open void below, as on the in-game test rig.
 */
class VoidReplayTest {
    private static final int TOP = -30;
    private static final double KILL = -128, EYE = 1.62, GRAVITY = 0.08;
    /** The keys' push in the air, sprinting. */
    private static final double SPRINT = 0.026;
    /** Room for a slow test machine: what a search costs is pinned in VoidPearlPlannerTest, by counting. */
    private static final long BUDGET = 100_000_000L;

    /** How a fall went: the tick of the click (-1: none) and where the pearl put the player. */
    private record Run(int start, int thrown, PearlPhysics.Flight pearl, boolean stands) {
    }

    /** The rig: the 5 x 5 platform and the 7 x 7 island 14 blocks past its +z edge. */
    private static VoidWorld rig() {
        return new VoidWorld().island(298, 303, -2, 3, TOP).island(297, 304, 17, 24, TOP);
    }

    /** A player off the ground: where, how fast, and the push of the key held for the first {@code keyTicks} ticks. */
    private static final class Player {
        final VoidWorld world;
        double x, y, z, vx, vy, vz, pushZ;
        double[] before;
        final double takeOffY;
        boolean ownJump;
        int keyTicks;

        /** On the first tick in the air, {@code up} above the platform. */
        Player(VoidWorld world, double x, double up, double z, double vx, double vy, double vz) {
            this.world = world;
            this.x = x;
            this.y = TOP + up;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            takeOffY = TOP;
            before = new double[]{x - vx, y - vy, z - vz};
        }

        BridgeMath.Body body(double push) {
            return new BridgeMath.Body(x, y, z, vx, vy, vz, GRAVITY, 0.3, 1.8, EYE, 0, false,
                    BridgeMath.GROUND_DRAG, 0, push);
        }

        /** One tick of the game; false once the player is on the ground. */
        boolean move(double push) {
            BridgeMath.Flight f = BridgeMath.fly(body(push), VoidFall.world(world, KILL), List.of(), 1);
            before = new double[]{x, y, z};
            double[] to = f.at(1);
            x = to[0];
            y = to[1];
            z = to[2];
            vx *= BridgeMath.AIR_DRAG;
            vz = (vz + push) * BridgeMath.AIR_DRAG;
            vy = (vy - GRAVITY) * BridgeMath.DRAG;
            return f.touch() < 0;
        }
    }

    /**
     * Plays a fall. The view starts facing {@code yaw}, level; once a throw is chosen the camera is on it
     * {@code turnTicks} later and follows it from then on. {@code clutchFor}: ticks Block Clutch keeps trying, in vain.
     */
    private static Run play(Player p, float yaw, int turnTicks, int clutchFor, int maxTicks) {
        VoidSave save = new VoidSave();
        float viewYaw = yaw, viewPitch = 0;
        int started = -1;
        Landing aimed = null;
        for (int tick = 0; tick < maxTicks; tick++) {
            if (aimed != null && tick - started >= turnTicks) { // the camera moves between ticks
                viewYaw = aimed.yaw();
                viewPitch = aimed.pitch();
            }
            double push = started < 0 && tick < p.keyTicks ? p.pushZ : 0;
            VoidFall.Result fall = VoidFall.forecast(p.body(0), p.world, KILL, 240);
            boolean keysLand = VoidFall.forecast(p.body(push), p.world, KILL, 240) == null;
            int left = started < 0 ? turnTicks : Math.max(0, turnTicks - (tick - started));
            VoidPearlPlanner now = fall == null ? null : planner(p, fall, left);
            if (started >= 0) {
                assertNotNull(now, "the fall ended without a throw on tick " + tick);
                VoidSave.Aim aim = save.aim(now, viewYaw, viewPitch, BUDGET);
                if (aim.click()) return thrown(p, started, tick, viewYaw, viewPitch);
                if (aim.at() != null) aimed = aim.at();
            } else if (keysLand) {
                save.clear();
            } else if (now != null) {
                Landing l = save.plan(now, BUDGET);
                boolean steer = VoidFall.steersBack(p.body(0), p.world, KILL, 240, 0.02);
                boolean judged = !VoidRules.inOwnJump(p.ownJump, p.y, p.takeOffY);
                DeferRules.Decision d = DeferRules.decide(judged, true, false, false, tick < clutchFor, steer,
                        l != null && now.again(l, 2) != null, l != null);
                if (d.act() == DeferRules.Act.THROW) {
                    started = tick;
                    aimed = l;
                    push = 0;
                    if (save.aim(now, viewYaw, viewPitch, BUDGET).click()) {
                        return thrown(p, started, tick, viewYaw, viewPitch);
                    }
                }
            }
            if (!p.move(push)) return new Run(started, -1, null, true);
        }
        return new Run(started, -1, null, false);
    }

    private static VoidPearlPlanner planner(Player p, VoidFall.Result fall, int turn) {
        Setup s = new Setup(fall.path(), p.before, EYE, GRAVITY, fall.ticksToVoid(), 300.5, 0.5, List.of(), 40);
        return new VoidPearlPlanner(s, (yaw, pitch) -> turn, p.world, p.world, p.world, KILL);
    }

    /** The server's side: the pearl from the player's place with his last move, then him where it puts him. */
    private static Run thrown(Player p, int started, int tick, float yaw, float pitch) {
        double[] v = PearlPhysics.launch(yaw, pitch, 0.5, -0.5, p.x - p.before[0], p.y - p.before[1],
                p.z - p.before[2], false);
        PearlPhysics.Flight f = PearlPhysics.fly(p.x, p.y + EYE - 0.1, p.z, v, 80, p.world, false);
        for (int i = 0; i < f.ticks(); i++) assertTrue(p.move(0), "fell on something before the pearl landed");
        p.x = f.landX();
        p.y = f.landY();
        p.z = f.landZ();
        BridgeMath.Flight rest = BridgeMath.fly(p.body(0), VoidFall.world(p.world, KILL), List.of(), 60);
        return new Run(started, tick, f, f.landed() && rest.lands() && rest.at(rest.land())[1] == TOP);
    }

    private static void saved(Run r) {
        assertTrue(r.thrown() >= 0, "no pearl was thrown");
        assertTrue(r.stands(), "the pearl put the player at " + r.pearl());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 5})
    void walkOffIsSaved(int turn) {
        Player p = new Player(rig(), 300.5, 0, 3.31, 0, -0.0784, 0.2);
        p.pushZ = 0.02;
        p.keyTicks = 10;
        saved(play(p, 0, turn, 0, 60));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 5})
    void aHitOffTheEdgeIsSaved(int turn) {
        saved(play(new Player(rig(), 303.3, 0.4, 0.5, 0.36, 0.3136, 0), -90, turn, 0, 60));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 5})
    void aBlastOffTheEdgeIsSaved(int turn) {
        saved(play(new Player(rig(), 302.1, 0.6, 0.5, 0.55, 0.5, 0), -90, turn, 0, 60));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 5})
    void betweenTwoIslandsIsSaved(int turn) {
        VoidWorld w = new VoidWorld().island(298, 303, -2, 3, TOP).island(298, 303, 17, 22, TOP);
        saved(play(new Player(w, 300.5, 0.4, 3.4, 0, 0.3136, 0.55), 0, turn, 0, 60));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 5})
    void aClutchThatComesToNothingLeavesTimeToThrow(int turn) {
        // Block Clutch keeps trying to the end: the throw has to go out anyway while it still reaches
        Run r = play(new Player(rig(), 303.3, 0.4, 0.5, 0.36, 0.3136, 0), -90, turn, 60, 60);
        saved(r);
        assertTrue(r.start() > 3, "Block Clutch got its go first, started on tick " + r.start());
    }

    @ParameterizedTest
    @ValueSource(doubles = {3, 3.5, 4})
    void sprintJumpsThatLandAreLeftAlone(double gap) {
        // the first tick in the air of a sprint jump at full speed off the edge, W held, and let go after 0.6 s
        VoidWorld w = new VoidWorld().island(298, 303, -2, 3, TOP)
                .part(298, TOP - 1, 3 + gap, 303, TOP, 9 + gap);
        for (boolean own : new boolean[]{true, false}) { // the held keys alone are enough to know
            Player p = new Player(w, 300.5, 0.42, 3.88, 0, 0.3332, 0.33);
            p.pushZ = SPRINT;
            p.keyTicks = 12;
            p.ownJump = own;
            Run r = play(p, 0, 3, 0, 60);
            assertEquals(-1, r.start(), "a throw for a jump over " + gap);
            assertTrue(r.stands());
        }
    }

    @Test
    void aJumpThatMissesIsSavedOnceItIsBelowTheTakeOff() {
        VoidWorld w = rig();
        Player p = new Player(w, 300.5, 0.42, 3.88, 0, 0.3332, 0.33);
        p.pushZ = SPRINT;
        p.keyTicks = 60;
        p.ownJump = true;
        Run r = play(p, 0, 3, 0, 60);
        saved(r);
        assertFalse(r.start() < 10, "still in the jump's arc on tick " + r.start());
    }

    @Test
    void theWarmUpRuns() {
        VoidSave.warmUp(); // made-up searches: they must not fail, as nobody would see it
    }

    @Test
    void slabsAndStairsBelowAreNoVoid() {
        VoidWorld w = new VoidWorld().island(298, 303, -2, 3, TOP).part(298, TOP - 6, 3, 303, TOP - 5.5, 9);
        assertEquals(-1, play(new Player(w, 300.5, 0, 3.31, 0, -0.0784, 0.2), 0, 3, 0, 60).start());
    }
}
