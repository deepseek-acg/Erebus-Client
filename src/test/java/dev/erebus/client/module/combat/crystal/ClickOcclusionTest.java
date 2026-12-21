package dev.erebus.client.module.combat.crystal;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the opponent's hitbox blocks a click ray when it lies between the eye and the point the click is for. */
class ClickOcclusionTest {
    private static final Vec3 EYE = new Vec3(0.5, 1.62, 0.5);
    private static final Vec3 BASE_TOP = new Vec3(0.5, 0.0, 4.0);

    @Test
    void aBodyBetweenEyeAndBlockBlocksTheClick() {
        AABB body = new AABB(-0.2, 0.0, 2.0, 0.8, 1.8, 2.6);
        assertTrue(ClickOcclusion.blocked(EYE, BASE_TOP, List.of(body)), "a base behind the opponent is hidden by them");
    }

    @Test
    void aBodyBesideOrBehindTheBlockDoesNotBlock() {
        AABB beside = new AABB(1.2, 0.0, 2.0, 2.0, 1.8, 2.6);
        AABB behind = new AABB(-0.2, 0.0, 4.2, 0.8, 1.8, 4.8);
        assertFalse(ClickOcclusion.blocked(EYE, BASE_TOP, List.of(beside)), "beside the ray");
        assertFalse(ClickOcclusion.blocked(EYE, BASE_TOP, List.of(behind)), "past the point");
        assertFalse(ClickOcclusion.blocked(EYE, BASE_TOP, List.of()), "no bodies");
    }

    @Test
    void aBodyAboveTheBaseLeavesTheRayToItsTopClear() {
        // A knocked-up opponent directly over the base: the ray ends on the base top below their feet.
        AABB above = new AABB(0.2, 1.2, 3.7, 0.8, 3.0, 4.3);
        assertFalse(ClickOcclusion.blocked(EYE, BASE_TOP, List.of(above)));
    }

    @Test
    void anEyeInsideABodyCountsAsBlocked() {
        AABB aroundEye = new AABB(0.0, 1.0, 0.0, 1.0, 2.0, 1.0);
        assertTrue(ClickOcclusion.blocked(EYE, BASE_TOP, List.of(aroundEye)));
    }

    @Test
    void theSpotAlreadyBeingWorkedIsNotDroppedWhenTheOpponentCrossesIt() {
        AABB body = new AABB(-0.2, 0.0, 2.0, 0.8, 1.8, 2.6);
        assertTrue(ClickOcclusion.blocksNewSpot(false, EYE, BASE_TOP, List.of(body)), "a new spot behind them is skipped");
        assertFalse(ClickOcclusion.blocksNewSpot(true, EYE, BASE_TOP, List.of(body)),
                "the spot in use keeps its working view and lets the view solver find another view");
    }
}
