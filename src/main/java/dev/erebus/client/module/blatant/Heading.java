package dev.erebus.client.module.blatant;

import dev.erebus.client.input.InputSim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Which way the movement keys point. */
final class Heading {
    private Heading() {
    }

    /** A flat step of {@code length} the way the held movement keys point, or null when they point nowhere. */
    static Vec3 held(LocalPlayer p, double length) {
        var o = Minecraft.getInstance().options;
        int forward = (InputSim.heldPhysically(o.keyUp) ? 1 : 0) - (InputSim.heldPhysically(o.keyDown) ? 1 : 0);
        int strafe = (InputSim.heldPhysically(o.keyLeft) ? 1 : 0) - (InputSim.heldPhysically(o.keyRight) ? 1 : 0);
        return forward == 0 && strafe == 0 ? null : step(forward, strafe, p.getYRot(), length);
    }

    /** Forward and strafe keys (1, 0 or -1; left is positive) as a step in the world. Diagonals are no longer. */
    static Vec3 step(int forward, int strafe, float yawDegrees, double length) {
        double scale = length / Math.hypot(forward, strafe);
        float yaw = (float) Math.toRadians(yawDegrees);
        float sin = Mth.sin(yaw), cos = Mth.cos(yaw);
        // the same basis as Entity.getInputVector: at yaw 0 forward is +z and left is +x
        return new Vec3((strafe * cos - forward * sin) * scale, 0, (forward * cos + strafe * sin) * scale);
    }
}
