package dev.erebus.client.bot;

import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * One way to hold the walking keys, and where it leads.
 *
 * @param forward 1 for the forward key, -1 for back, 0 for neither
 * @param left    1 for the left key, -1 for the right, 0 for neither
 * @param jump    whether jump is held
 * @param sprint  whether sprint is held: exactly when walking forward
 * @param path    the feet after each of the next {@link Steps#TICKS} ticks
 */
public record Step(int forward, int left, boolean jump, boolean sprint, List<Vec3> path) {
}
