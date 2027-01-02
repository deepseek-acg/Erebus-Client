package dev.erebus.client.module.combat.legacy;

import net.minecraft.world.phys.Vec3;

/** How much of a knockback Velocity's Packet mode lets through, free of game state so it can be tested. */
public final class VelocityMath {
    /** A hit inside the last one's hurt window still knocks but sends no damage of its own, hence the ten ticks. */
    private static final int HIT_WINDOW = 10;

    private VelocityMath() {
    }

    /**
     * The motion to take for a knockback that replaces yours: {@code own} moved toward {@code knock} by the given
     * percentages. At 0% you keep moving as you were, rather than stopping dead.
     */
    public static Vec3 taken(Vec3 own, Vec3 knock, double horizontal, double vertical) {
        double h = horizontal / 100, v = vertical / 100;
        return new Vec3(own.x + (knock.x - own.x) * h, own.y + (knock.y - own.y) * v, own.z + (knock.z - own.z) * h);
    }

    /** What is left of an explosion's push, which the game adds to your motion. */
    public static Vec3 push(Vec3 push, double horizontal, double vertical) {
        return push.multiply(horizontal / 100, vertical / 100, horizontal / 100);
    }

    /** Whether motion set on tick {@code now} belongs to a hit taken on tick {@code hitAt} (-1 for none). */
    public static boolean fromHit(int now, int hitAt) {
        int since = now - hitAt;
        return hitAt >= 0 && since >= 0 && since <= HIT_WINDOW;
    }

    /** How many ticks Jump reset holds the jump key for this jump: {@code low} to {@code high}, by a roll of 0 to 1. */
    public static int holdTicks(int low, int high, double roll) {
        return Math.max(1, low + (int) (roll * (high - low + 1)));
    }

    /**
     * Whether the jump key comes up this tick: held for long enough, or you are on the ground again. The jump leaves
     * the ground on the very tick of the press, so being on it later means you landed (or never left), and a key still
     * down there could jump once more.
     */
    public static boolean letGo(int ticksLeft, boolean onGround) {
        return ticksLeft <= 0 || onGround;
    }
}
