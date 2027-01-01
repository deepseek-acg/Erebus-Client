package dev.erebus.client.bot;

import dev.erebus.client.module.combat.pearl.SelfMotion;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The ways to hold the keys, walked over a floor and walls made of boxes. Yaw 0, so forward is +z. */
class StepsTest {
    private static final double FAR = 100, HALF = 0.3, HEIGHT = 1.8;
    private static final Steps.Body BODY = new Steps.Body(0, 0.1, 0.6, 0.42, 0.08, true);

    /** A solid box, as its lowest and highest corner. */
    private record Box(double[] min, double[] max) {
    }

    private final List<Box> solid = new ArrayList<>(List.of(floorUpTo(FAR)));
    private SelfMotion.State now = new SelfMotion.State(0, 1, 0, 0, -0.0784, 0, true, 0, 0, 0);
    private Steps.Body body = BODY;
    /** How far along z the last move of {@link #walked} would have gone without a wall. */
    private double wanted;

    private static Box floorUpTo(double z) {
        return new Box(new double[]{-FAR, 0, -FAR}, new double[]{FAR, 1, z});
    }

    private void wallAt(double z) {
        solid.add(new Box(new double[]{-FAR, 1, z}, new double[]{FAR, 2, FAR}));
    }

    /** As the game clips a move: one axis at a time, vertical first, then the longer of the two level ones. */
    private double[] move(double x, double y, double z, double dx, double dy, double dz) {
        double[] min = {x - HALF, y, z - HALF}, max = {x + HALF, y + HEIGHT, z + HALF};
        double[] moved = {dx, dy, dz};
        for (int axis : Math.abs(dx) < Math.abs(dz) ? new int[]{1, 2, 0} : new int[]{1, 0, 2}) {
            for (Box box : solid) moved[axis] = clip(box, min, max, axis, moved[axis]);
            min[axis] += moved[axis];
            max[axis] += moved[axis];
        }
        return moved;
    }

    private static double clip(Box box, double[] min, double[] max, int axis, double d) {
        for (int other = 0; other < 3; other++) {
            if (other != axis && (max[other] <= box.min[other] + 1e-7 || min[other] >= box.max[other] - 1e-7)) return d;
        }
        if (d > 0 && max[axis] <= box.min[axis] + 1e-7) return Math.min(d, box.min[axis] - max[axis]);
        if (d < 0 && min[axis] >= box.max[axis] - 1e-7) return Math.max(d, box.max[axis] - min[axis]);
        return d;
    }

    private List<Step> all() {
        return Steps.all(now, body, this::move, true);
    }

    private Step step(int forward, int left, boolean jump) {
        return all().stream().filter(s -> s.forward() == forward && s.left() == left && s.jump() == jump)
                .findFirst().orElseThrow();
    }

    private Vec3 end(int forward, int left, boolean jump) {
        return step(forward, left, jump).path().getLast();
    }

    @Test
    void thereAreEighteenAndNoTwoAlike() {
        List<Step> steps = all();
        assertEquals(18, steps.size());
        assertEquals(18, steps.stream().map(s -> s.forward() + " " + s.left() + " " + s.jump()).distinct().count());
        assertEquals(18, steps.stream().map(s -> s.path().getLast()).distinct().count());
        for (Step s : steps) {
            assertEquals(Steps.TICKS, s.path().size());
            assertEquals(s.forward() == 1, s.sprint());
        }
    }

    @Test
    void withNothingInTheWayNoneOfThemJumps() {
        List<Step> steps = Steps.all(now, body, this::move, false);
        assertEquals(9, steps.size());
        assertTrue(steps.stream().noneMatch(Step::jump));
    }

    @Test
    void forwardSprintsAndBackwardsWalks() {
        assertEquals(2.470, end(1, 0, false).z, 0.005);
        assertEquals(-1.900, end(-1, 0, false).z, 0.005);
    }

    @Test
    void leftIsTheLeftKey() {
        // facing +z, your left hand points to +x
        assertEquals(1.900, end(0, 1, false).x, 0.005);
        assertEquals(-1.900, end(0, -1, false).x, 0.005);
    }

    @Test
    void aWallABlockHighNeedsAJump() {
        wallAt(1.0); // one block high, from z 1 on
        assertTrue(end(1, 0, false).z < 0.71);
        assertTrue(end(1, 0, true).z > 1.0 && end(1, 0, true).y >= 2);
    }

    @Test
    void outOfACraterWhenPushingAgainstItsWall() {
        assertTrue(walked(0.7, new Step(1, 0, false, true, List.of())) > 1.0);
    }

    @Test
    void outOfACraterFromStandingStill() {
        assertTrue(walked(1.0, new Step(0, 0, false, false, List.of())) > 1.0);
    }

    /**
     * How far along z the feet get in three seconds, choosing anew every tick. They start at 0 on the floor, the wall
     * of the crater is a block high and begins at {@code wall}, and somebody stands still on top of it, 5 blocks away.
     */
    private double walked(double wall, Step last) {
        wallAt(wall);
        Vec3 foe = new Vec3(0, 2, 5);
        boolean touching = false;
        for (int tick = 0; tick < 60; tick++) {
            List<Step> steps = Steps.all(now, body, this::move, touching && now.onGround());
            last = Footwork.choose(steps, last, new Footwork.Scene(foe, Vec3.ZERO, 1, 1, 2.5, p -> 0, p -> false),
                    Footwork.Weights.ALL).step();
            // the keys of a step, held for a tick
            boolean sprint = last.sprint();
            SelfMotion.Input keys = new SelfMotion.Input(last.forward(), last.left(), 1, 0, sprint ? 0.13 : 0.1,
                    sprint ? 0.026 : 0.02, 0.6, last.jump(), sprint, 0.42, 0.08);
            double ahead = now.z();
            now = SelfMotion.step(now, keys, (x, y, z, dx, dy, dz) -> {
                double[] moved = move(x, y, z, dx, dy, dz);
                wanted = dz;
                return moved;
            });
            touching = Math.abs(now.z() - ahead - wanted) > 1e-7;
        }
        return now.z();
    }

    @Test
    void tooHungryToSprint() {
        body = new Steps.Body(0, 0.1, 0.6, 0.42, 0.08, false);
        assertEquals(1.900, end(1, 0, false).z, 0.005);
    }

    @Test
    void inTheAirKeysDoLittle() {
        double onTheGround = end(1, 0, false).z - end(-1, 0, false).z;
        now = new SelfMotion.State(0, 6, 0, 0, -0.0784, 0, false, 0, 0, 0);
        double inTheAir = end(1, 0, false).z - end(-1, 0, false).z;
        assertEquals(4.4, onTheGround, 0.05);
        assertTrue(inTheAir < 2.5, "apart in the air: " + inTheAir);
    }

    @Test
    void offAnEdgeItFalls() {
        solid.set(0, floorUpTo(1.0));
        assertTrue(end(1, 0, false).y < 1);
        assertEquals(1, end(-1, 0, false).y, 1e-6);
    }
}
