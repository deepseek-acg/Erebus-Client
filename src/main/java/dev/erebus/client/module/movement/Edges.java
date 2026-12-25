package dev.erebus.client.module.movement;

import dev.erebus.client.input.HeldViewKeys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The next step on the ground and whether it goes over an edge: for crouching on just the ticks it would, so that
 * vanilla's own edge back-off ({@code Player.maybeBackOffFromEdge}, on while crouched) stops you on the block, and you
 * walk at full speed the rest of the time. Used by Block Clutch's bridge guard and by Scaffold.
 */
final class Edges {
    /**
     * The predicted step is stretched by this much before it is checked, so a prediction a little short (a key pressed
     * between the check and the move) still crouches in time. Crouching a tick early only slows you for that tick.
     */
    static final double MARGIN = 1.2;

    private Edges() {
    }

    /**
     * The ground's push for one tick of the movement keys as they are down now, at full speed, uncrouched: the most this
     * tick's move can have. {@code KeyboardInput.tick} makes the key vector, {@code Entity.getInputVector} turns it to
     * the yaw, {@code LivingEntity.getFrictionInfluencedSpeed} sizes it. While Keep view holds the screen the game
     * reads the keys translated for it ({@link HeldViewKeys}), turned by the player's own yaw.
     */
    static double[] push(LocalPlayer p) {
        var o = Minecraft.getInstance().options;
        int[] k = HeldViewKeys.effective(p, (int) impulse(o.keyUp.isDown(), o.keyDown.isDown()),
                (int) impulse(o.keyLeft.isDown(), o.keyRight.isDown()));
        return push(k[0], k[1], p.getYRot(), groundSpeed(p));
    }

    /** {@code push} for a key vector (forward and left, each -1, 0 or 1) at a yaw, in degrees. */
    static double[] push(float forward, float strafe, float yaw, double speed) {
        double len = Math.sqrt(forward * forward + strafe * strafe);
        if (len < 1.0E-4) return new double[2];
        // KeyboardInput normalises the vector, so a diagonal is no faster than a straight line
        double sx = strafe / len * speed, sz = forward / len * speed;
        float rad = yaw * Mth.DEG_TO_RAD;
        double sin = Mth.sin(rad), cos = Mth.cos(rad);
        return new double[]{sx * cos - sz * sin, sz * cos + sx * sin};
    }

    private static float impulse(boolean a, boolean b) {
        return a == b ? 0 : a ? 1 : -1;
    }

    /** The ground's push a tick at full input: the movement speed over the block's slipperiness cubed. */
    static double groundSpeed(LocalPlayer p) {
        double f = p.level().getBlockState(p.getBlockPosBelowThatAffectsMyMovement()).getBlock().getFriction();
        return p.getAttributeValue(Attributes.MOVEMENT_SPEED) * 0.21600002 / (f * f * f);
    }

    /**
     * This tick's move on the ground, stretched by {@link #MARGIN}: the velocity left from the last tick plus this tick's
     * push ({@code LivingEntity.travel} adds the input before it moves, then applies friction).
     */
    static double[] step(LocalPlayer p) {
        Vec3 v = p.getDeltaMovement();
        double[] a = push(p);
        return new double[]{(v.x + a[0]) * MARGIN, (v.z + a[1]) * MARGIN};
    }

    /**
     * {@link #step} with the keys pushing the way the screen looks while Keep view holds it: the keys are translated to
     * the nearest of eight ways from the player's yaw, and while the player turns back onto the view (twenty degrees
     * and more a tick) the yaw the move is made with is not the one the forecast had. The way you mean on screen is
     * where the translation is heading. Null when no view is held.
     */
    static double[] stepOnScreen(LocalPlayer p) {
        if (!HeldViewKeys.active(p)) return null;
        var o = Minecraft.getInstance().options;
        Vec3 v = p.getDeltaMovement();
        double[] a = push(impulse(o.keyUp.isDown(), o.keyDown.isDown()), impulse(o.keyLeft.isDown(),
                o.keyRight.isDown()), HeldViewKeys.yaw(), groundSpeed(p));
        return new double[]{(v.x + a[0]) * MARGIN, (v.z + a[1]) * MARGIN};
    }

    /**
     * Whether the hitbox moved by (dx, dz) would have nothing under it for {@code depth} blocks: vanilla's
     * {@code canFallAtLeast}, from collision tops, with water counted as something to land in.
     */
    static boolean leaves(LocalPlayer p, double dx, double dz, double depth) {
        AABB b = p.getBoundingBox();
        double top = AutoClutch.floorShape(p, b.minX + 1.0E-7 + dx, b.minZ + 1.0E-7 + dz,
                b.maxX - 1.0E-7 + dx, b.maxZ - 1.0E-7 + dz, b.minY, b.minY - depth);
        return drops(top, b.minY, depth);
    }

    /**
     * Whether a {@link #step} walks off an edge: as stretched, or as it really is. Just short of the other side of a
     * gap the stretched one alone already touches it, and the real one comes down in between.
     */
    static boolean walksOff(LocalPlayer p, double[] step, double depth) {
        return leaves(p, step[0], step[1], depth) || leaves(p, step[0] / MARGIN, step[1] / MARGIN, depth);
    }

    /**
     * Whether a floor with its top at {@code top} (none: negative infinity) is more than {@code depth} below feet at
     * {@code feet}. A floor at exactly the depth stops the fall, as in vanilla, where shapes that touch collide.
     */
    static boolean drops(double top, double feet, double depth) {
        return top < feet - depth - 1.0E-6;
    }
}
