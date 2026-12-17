package dev.erebus.client.module.combat.backtrack;

import net.minecraft.world.phys.Vec3;

/**
 * Mirrors the target's position as the game and the server interpolate it from movement packets: each new endpoint is
 * reached in three ticks (a third of what is left each tick), the three steps vanilla's client interpolation and
 * server-side hit checks such as Intave's use. Held packets are not applied to the client's entity, so this tracks the
 * position the target would have without the hold: the actual-location marker and the hit check both read it.
 */
public final class BacktrackLerp {
    /** Ticks one position update takes to reach the entity, as in vanilla's entity interpolation. */
    public static final int STEPS = 3;

    private Vec3 position = Vec3.ZERO;
    private Vec3 target = Vec3.ZERO;
    private int steps;

    /** Starts at {@code at}, standing still. */
    public void reset(Vec3 at) {
        reset(at, at, 0);
    }

    /**
     * Starts from the game's exact interpolation state: the current calculated position, the endpoint it moves to, and
     * the number of ticks (steps) left before the next tick. Zero steps means no interpolation is running.
     */
    public void reset(Vec3 position, Vec3 target, int steps) {
        this.position = position;
        this.steps = Math.max(0, steps);
        this.target = this.steps == 0 || target == null ? position : target;
    }

    /** Sets a new endpoint to interpolate to over {@link #STEPS} ticks. */
    public void moveTo(Vec3 endpoint) {
        target = endpoint;
        steps = STEPS;
    }

    /** Advances one tick toward the target. */
    public void tick() {
        if (steps <= 0) return;
        position = position.add(target.subtract(position).scale(1.0 / steps));
        steps--;
    }

    /** The interpolated position now. */
    public Vec3 position() {
        return position;
    }

    /** The latest endpoint. */
    public Vec3 target() {
        return target;
    }

    /** Ticks left until the position reaches the target. */
    public int steps() {
        return steps;
    }
}
