package dev.erebus.client.module.combat.legacy;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.function.IntFunction;

/**
 * The flight of a fishing hook, snowball or egg thrown along the view, step for step as the game does it (without its
 * small random spread), so Auto Rod only throws one that hits. Free of game state so it can be tested.
 */
public final class ThrowPath {
    private static final double GRAVITY = 0.03;

    private ThrowPath() {
    }

    /**
     * The tick of its flight on which the throw hits, or -1 when it doesn't within {@code max} ticks. Blocks are not
     * looked at.
     *
     * @param hook    a fishing hook; otherwise a snowball or an egg
     * @param carried your own movement, which a snowball takes along and a hook doesn't
     * @param target  their hitbox at each tick of the flight
     */
    public static int hitTick(boolean hook, Vec3 eye, float yaw, float pitch, Vec3 carried, IntFunction<AABB> target,
                              int max) {
        Vec3 look = Vec3.directionFromRotation(pitch, yaw);
        Vec3 pos, vel;
        if (hook) {
            // FishingHook: starts 0.3 ahead, and its direction is (level look, slope clamped to 5), not a unit vector
            double rad = yaw * Mth.DEG_TO_RAD;
            Vec3 flat = new Vec3(-Math.sin(rad), 0, Math.cos(rad));
            pos = eye.add(flat.scale(0.3));
            double slope = Math.clamp(-Math.tan(pitch * Mth.DEG_TO_RAD), -5.0, 5.0);
            Vec3 dir = new Vec3(flat.x, slope, flat.z);
            vel = dir.scale(0.6 / dir.length() + 0.5);
        } else {
            pos = eye.add(0, -0.1, 0);
            vel = look.scale(1.5).add(carried);
        }
        for (int tick = 1; tick <= max; tick++) {
            if (!hook) vel = vel.add(0, -GRAVITY, 0).scale(0.99); // ThrowableProjectile moves after both
            double margin = Math.clamp((tick - 2) / 20.0, 0, 0.3); // ProjectileUtil.computeMargin
            AABB box = target.apply(tick).inflate(margin);
            if (box.contains(pos) || box.clip(pos, pos.add(vel)).isPresent()) return tick;
            if (hook) { // FishingHook looks for a hit first, then falls, moves and slows down
                vel = vel.add(0, -GRAVITY, 0);
                pos = pos.add(vel);
                vel = vel.scale(0.92);
            } else {
                pos = pos.add(vel);
            }
        }
        return -1;
    }
}
