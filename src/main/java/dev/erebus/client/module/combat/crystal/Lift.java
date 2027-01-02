package dev.erebus.client.module.combat.crystal;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Where somebody is a moment after a sword hit: off the ground, where a crystal reaches the whole body. Either the hit
 * is still to come, or it has thrown them already. Pure.
 */
public final class Lift {
    /** Ticks looked ahead: after a hit, that is near the top of the throw and about when the crystal goes off. */
    private static final int TICKS = 4;

    private Lift() {
    }

    /**
     * @param eye        the attacker's eye
     * @param body       the victim's body, with its feet at {@code feet}
     * @param velocity   the victim's, as their next move uses it
     * @param resistance the victim's knockback resistance, 0 to 1
     * @param sees       whether the attacker has a clear line to a point
     * @return the victim's feet then, or null when they stand and no hit could throw them up
     */
    public static @Nullable Vec3 soon(Vec3 eye, AABB body, Vec3 feet, Vec3 velocity, boolean onGround,
                                      double resistance, FlightModel.Floor floor, Predicate<Vec3> sees) {
        if (!onGround) return fly(feet, velocity, false, floor);
        double reach = ThreatSearch.BREAK_REACH + ThreatSearch.SLACK;
        if (resistance >= 1 || body.distanceToSqr(eye) > reach * reach) return null;
        Vec3 middle = body.getCenter(), head = new Vec3(middle.x, body.maxY - 0.1, middle.z);
        if (!sees.test(middle) && !sees.test(head)) return null; // behind cover
        float yaw = (float) Math.toDegrees(Math.atan2(eye.x - feet.x, feet.z - eye.z)); // looking at the victim
        // a Knockback sword would only throw them further, not higher
        Vec3 v = KnockbackPrior.velocity(feet, velocity, true, new KnockbackPrior.Hit(eye.x, eye.z, yaw, true, 0),
                resistance, true, true);
        return fly(feet, v, true, floor);
    }

    private static Vec3 fly(Vec3 feet, Vec3 v, boolean onGround, FlightModel.Floor floor) {
        FlightModel.State end = FlightModel.advance(
                new FlightModel.State(feet.x, feet.y, feet.z, v.x, v.y, v.z, onGround), TICKS, floor);
        return new Vec3(end.x(), end.y(), end.z());
    }
}
