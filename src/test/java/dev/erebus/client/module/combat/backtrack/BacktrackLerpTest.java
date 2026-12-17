package dev.erebus.client.module.combat.backtrack;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Pure Backtrack real-position interpolation: three steps to each new endpoint, restarted by the next one. */
class BacktrackLerpTest {
    private static final double EPS = 1e-9;

    @Test
    void resetStandsStill() {
        BacktrackLerp lerp = new BacktrackLerp();
        lerp.reset(new Vec3(1, 2, 3));
        lerp.tick();
        assertVec(1, 2, 3, lerp.position());
        assertEquals(0, lerp.steps());
        assertVec(1, 2, 3, lerp.target());
    }

    @Test
    void reachesNewEndpointInThreeEqualSteps() {
        BacktrackLerp lerp = new BacktrackLerp();
        lerp.reset(Vec3.ZERO);
        lerp.moveTo(new Vec3(3, 0, 0));
        assertEquals(3, lerp.steps());

        lerp.tick();
        assertVec(1, 0, 0, lerp.position());
        assertEquals(2, lerp.steps());
        lerp.tick();
        assertVec(2, 0, 0, lerp.position());
        assertEquals(1, lerp.steps());
        lerp.tick();
        assertVec(3, 0, 0, lerp.position());
        assertEquals(0, lerp.steps());

        lerp.tick();
        assertVec(3, 0, 0, lerp.position());
    }

    @Test
    void newEndpointRestartsTheThreeStepsFromTheCurrentPosition() {
        BacktrackLerp lerp = new BacktrackLerp();
        lerp.reset(Vec3.ZERO);
        lerp.moveTo(new Vec3(3, 0, 0));
        lerp.tick();
        assertVec(1, 0, 0, lerp.position());

        lerp.moveTo(new Vec3(6, 0, 0));
        assertEquals(3, lerp.steps());
        assertVec(6, 0, 0, lerp.target());
        lerp.tick();
        assertVec(8.0 / 3, 0, 0, lerp.position());
        lerp.tick();
        assertVec(13.0 / 3, 0, 0, lerp.position());
        lerp.tick();
        assertVec(6, 0, 0, lerp.position());
        assertEquals(0, lerp.steps());
    }

    @Test
    void startsFromTheHandlersRemainingSteps() {
        BacktrackLerp lerp = new BacktrackLerp();
        lerp.reset(new Vec3(0, 0, 0), new Vec3(4, 0, 0), 2);
        assertEquals(2, lerp.steps());
        assertVec(4, 0, 0, lerp.target());
        assertVec(0, 0, 0, lerp.position());

        lerp.tick();
        assertVec(2, 0, 0, lerp.position());
        assertEquals(1, lerp.steps());
        lerp.tick();
        assertVec(4, 0, 0, lerp.position());
        assertEquals(0, lerp.steps());
    }

    @Test
    void resetWithoutStepsStandsAtTheGivenPosition() {
        BacktrackLerp lerp = new BacktrackLerp();
        lerp.reset(new Vec3(1, 2, 3), new Vec3(9, 9, 9), 0);
        assertEquals(0, lerp.steps());
        assertVec(1, 2, 3, lerp.position());
        assertVec(1, 2, 3, lerp.target());
        lerp.tick();
        assertVec(1, 2, 3, lerp.position());
    }

    @Test
    void endpointAtTheSamePlaceDoesNotMove() {
        BacktrackLerp lerp = new BacktrackLerp();
        Vec3 at = new Vec3(4, 5, 6);
        lerp.reset(at);
        lerp.moveTo(at);
        for (int i = 0; i < 4; i++) {
            lerp.tick();
            assertVec(4, 5, 6, lerp.position());
        }
        assertEquals(0, lerp.steps());
    }

    private static void assertVec(double x, double y, double z, Vec3 v) {
        assertEquals(x, v.x, EPS);
        assertEquals(y, v.y, EPS);
        assertEquals(z, v.z, EPS);
    }
}
