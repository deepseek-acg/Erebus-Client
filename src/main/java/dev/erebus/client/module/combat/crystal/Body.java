package dev.erebus.client.module.combat.crystal;

/**
 * A predicted server-side body.
 *
 * @param feet     feet position
 * @param box      the entity's current bounding box moved to feet
 * @param airborne the simulated state is not on the ground
 */
public record Body(net.minecraft.world.phys.Vec3 feet, net.minecraft.world.phys.AABB box, boolean airborne) {
}
