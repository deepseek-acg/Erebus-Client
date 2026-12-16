package dev.erebus.client.module.combat.hitflick;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: Hit Flick's angle, chance, delay, hurt-window, view and item-list arithmetic. */
class HitFlickMathTest {
    @Test
    void anglesWrapIntoOneTurn() {
        assertEquals(10f, HitFlickMath.normalizeAngle(370f), 1e-4);
        assertEquals(350f, HitFlickMath.normalizeAngle(-10f), 1e-4);
        assertEquals(0f, HitFlickMath.normalizeAngle(360f), 1e-4);
        assertEquals(-90f, HitFlickMath.signedAngle(270f), 1e-4);
        assertEquals(180f, HitFlickMath.signedAngle(180f), 1e-4);
        assertEquals(0f, HitFlickMath.signedAngle(0f), 1e-4);
    }

    @Test
    void zeroAngleOnlyWorksWithRandomization() {
        assertFalse(HitFlickMath.hasAngle(0, false, 10));
        assertFalse(HitFlickMath.hasAngle(360, false, 10));
        assertTrue(HitFlickMath.hasAngle(0, true, 10));
        assertTrue(HitFlickMath.hasAngle(90, false, 0));
        assertFalse(HitFlickMath.hasAngle(0, true, 0));
    }

    @Test
    void randomOffsetIsHalfTheRangeEitherWay() {
        assertEquals(90f, HitFlickMath.resolveAngle(90, false, 10, 0.9f, false, false, false), 1e-4);
        assertEquals(85f, HitFlickMath.resolveAngle(90, true, 10, 0f, false, false, false), 1e-4);
        assertEquals(95f, HitFlickMath.resolveAngle(90, true, 10, 1f, false, false, false), 1e-4);
        assertEquals(90f, HitFlickMath.resolveAngle(90, true, 10, 0.5f, false, false, false), 1e-4);
        assertEquals(355f, HitFlickMath.resolveAngle(0, true, 10, 0f, false, false, false), 1e-4);
    }

    @Test
    void strafeInvertMirrorsTheAngleWheneverStrafingSideways() {
        // 90 flicks right and mirrors to 270 left whether strafing left or right
        assertEquals(270f, HitFlickMath.resolveAngle(90, false, 0, 0.5f, true, false, true), 1e-4);
        assertEquals(270f, HitFlickMath.resolveAngle(90, false, 0, 0.5f, true, true, false), 1e-4);
        // 270 flicks left and mirrors to 90 right
        assertEquals(90f, HitFlickMath.resolveAngle(270, false, 0, 0.5f, true, true, false), 1e-4);
        assertEquals(90f, HitFlickMath.resolveAngle(270, false, 0, 0.5f, true, false, true), 1e-4);
        // straight ahead and straight back have no side
        assertEquals(0f, HitFlickMath.resolveAngle(0, false, 0, 0.5f, true, false, true), 1e-4);
        assertEquals(180f, HitFlickMath.resolveAngle(180, false, 0, 0.5f, true, false, true), 1e-4);
        // both or neither: no flip
        assertEquals(90f, HitFlickMath.resolveAngle(90, false, 0, 0.5f, true, true, true), 1e-4);
        assertEquals(90f, HitFlickMath.resolveAngle(90, false, 0, 0.5f, true, false, false), 1e-4);
    }

    @Test
    void flickYawAddsTheOffset() {
        assertEquals(10f, HitFlickMath.flickYaw(350f, 20f), 1e-4);
        assertEquals(180f, HitFlickMath.flickYaw(90f, 90f), 1e-4);
        assertEquals(0f, HitFlickMath.flickYaw(90f, 270f), 1e-4);
    }

    @Test
    void chanceAndDelayGateAttempts() {
        assertFalse(HitFlickMath.chancePasses(0, 0));
        assertTrue(HitFlickMath.chancePasses(100, 0.999));
        assertTrue(HitFlickMath.chancePasses(50, 0.49));
        assertFalse(HitFlickMath.chancePasses(50, 0.5));
        assertTrue(HitFlickMath.delayReady(0, 1_000_000_000L, 250));
        assertFalse(HitFlickMath.delayReady(1_000_000_000L, 1_249_000_000L, 250));
        assertTrue(HitFlickMath.delayReady(1_000_000_000L, 1_250_000_000L, 250));
        assertTrue(HitFlickMath.delayReady(1_000_000_000L, 1_000_000_000L, 0));
    }

    @Test
    void pingAndSelectHitsUseTheHurtWindow() {
        assertEquals(0, HitFlickMath.pingTicks(-1));
        assertEquals(0, HitFlickMath.pingTicks(0));
        assertEquals(1, HitFlickMath.pingTicks(1));
        assertEquals(1, HitFlickMath.pingTicks(50));
        assertEquals(2, HitFlickMath.pingTicks(51));
        assertTrue(HitFlickMath.selectHit(3, 2, true));
        assertFalse(HitFlickMath.selectHit(4, 2, true));
        assertTrue(HitFlickMath.selectHit(10, 0, false));
        assertTrue(HitFlickMath.selectHit(0, 0, true));
    }

    @Test
    void rotationToUsesMinecraftYawAndPitch() {
        assertArrayEquals(new float[]{0f, 0f}, HitFlickMath.rotationTo(0, 0, 0, 0, 0, 1), 1e-4f);
        assertArrayEquals(new float[]{180f, 0f}, HitFlickMath.rotationTo(0, 0, 0, 0, 0, -1), 1e-4f);
        assertArrayEquals(new float[]{90f, 0f}, HitFlickMath.rotationTo(0, 0, 0, -1, 0, 0), 1e-4f);
        assertArrayEquals(new float[]{270f, 0f}, HitFlickMath.rotationTo(0, 0, 0, 1, 0, 0), 1e-4f);
        assertArrayEquals(new float[]{0f, -90f}, HitFlickMath.rotationTo(0, 0, 0, 0, 1, 0), 1e-4f);
        assertArrayEquals(new float[]{0f, 90f}, HitFlickMath.rotationTo(0, 0, 0, 0, -1, 0), 1e-4f);
        assertArrayEquals(new float[]{0f, 0f}, HitFlickMath.rotationTo(0, 0, 0, 0, 0, 0), 1e-4f);
    }

    @Test
    void closestPointClampsAndUsesTheMiddleInside() {
        assertArrayEquals(new double[]{-1, 0, 0}, HitFlickMath.closestPoint(-1, -1, -1, 1, 1, 1, -2, 0, 0), 1e-4);
        assertArrayEquals(new double[]{0, 0, 0}, HitFlickMath.closestPoint(-1, -1, -1, 1, 1, 1, 0, 0, 0), 1e-4);
        assertArrayEquals(new double[]{1, 1, 1}, HitFlickMath.closestPoint(-1, -1, -1, 1, 1, 1, 2, 2, 2), 1e-4);
        assertArrayEquals(new double[]{0, 0, 0},
                HitFlickMath.closestPoint(-1, -1, -1, 1, 1, 1, 0.5, 0.25, -0.5), 1e-4);
    }

    @Test
    void leadPointMovesWithTheBoxAndStaysInside() {
        assertArrayEquals(new double[]{1, 0, 0},
                HitFlickMath.leadPoint(0, 0, 0, 1, 0, 0, -1, -1, -1, 1, 1, 1), 1e-4);
        assertArrayEquals(new double[]{2, 0, 0},
                HitFlickMath.leadPoint(1, 0, 0, 1, 0, 0, -1, -1, -1, 1, 1, 1), 1e-4);
        assertArrayEquals(new double[]{0, 1, 0},
                HitFlickMath.leadPoint(0, 0, 0, 0, 1, 0, -1, -1, -1, 1, 1, 1), 1e-4);
    }

    @Test
    void itemTokensAreTrimmedAndLowercased() {
        assertEquals(List.of("swords", "axes", "minecraft:shield", "slot 1"),
                HitFlickMath.itemTokens(" Swords, axes ,, Minecraft:Shield, slot   1 "));
        assertEquals(List.of(), HitFlickMath.itemTokens(""));
        assertEquals(List.of(), HitFlickMath.itemTokens(null));
    }

    private static void assertArrayEquals(float[] expected, float[] actual, float delta) {
        assertEquals(expected.length, actual.length);
        for (int i = 0; i < expected.length; i++) assertEquals(expected[i], actual[i], delta);
    }

    private static void assertArrayEquals(double[] expected, double[] actual, double delta) {
        assertEquals(expected.length, actual.length);
        for (int i = 0; i < expected.length; i++) assertEquals(expected[i], actual[i], delta);
    }
}
