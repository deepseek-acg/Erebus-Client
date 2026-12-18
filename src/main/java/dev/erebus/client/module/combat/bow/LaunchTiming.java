package dev.erebus.client.module.combat.bow;

import net.minecraft.world.phys.Vec3;

/**
 * How many ticks after a solve the shot leaves the server, by how the held item fires, and the straight-line lead
 * that uses it. Plain values only, so it can be tested without a running game.
 */
public final class LaunchTiming {
    /**
     * A bow or trident fires on release: vanilla sends that packet before this tick's rotation, so the server shoots
     * from the previous tick's, which the frames turned toward the solve of the tick before.
     */
    public static final int RELEASE_LAUNCH_DELAY = 2;
    /** A crossbow fires by a use packet that carries its own rotation, taken from the previous tick's solve. */
    public static final int USE_LAUNCH_DELAY = 1;

    private LaunchTiming() {
    }

    /** Ticks from a solve to the launch, beyond the round trip; {@code firesOnRelease} for a bow or trident. */
    public static int delay(boolean firesOnRelease) {
        return firesOnRelease ? RELEASE_LAUNCH_DELAY : USE_LAUNCH_DELAY;
    }

    /** Where a target at {@code aim} moving {@code vel} a tick is after the flight ticks plus the launch delay. */
    public static Vec3 straightAim(Vec3 aim, Vec3 vel, double flight, int delay) {
        return aim.add(vel.scale(flight + delay));
    }
}
