package dev.erebus.client.module.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * An elytra glide towards someone, and when in it the wings have to come off for the smash ({@link #release}), with no
 * game state so it can be tested.
 *
 * <p>A glide goes where you look, so unlike a fall it can still be turned onto them. Taken as a throw (the speed of
 * this tick kept, then the fall), a level approach had only one tick from which the throw came down on them, a dozen
 * blocks out, and the wings came off there, before the player had even pointed down. Here the wings stay on for as
 * long as turning onto them still gets there, and come off when the hit is due.
 *
 * @param eye      the standing eye: every tick that can be the hit comes after the glide and looks from there
 * @param velocity the coming move's, the rocket's last push in it
 * @param fall     the fall banked, as the server has it
 * @param look     where the player looks
 * @param rocket   a firework rocket is burning under them
 * @param steers   whether the view is turned onto the target once the wings are off, or stays where it is
 * @param eyeHeight how far the eye is above the feet
 * @param box      the target's hitbox, {@code targetVelocity} and {@code targetFloor} as {@link DiveMath} takes them
 * @param floorY   the lowest the eye may go
 */
record Glide(Vec3 eye, Vec3 velocity, double fall, Vec3 look, boolean rocket, boolean steers, double eyeHeight,
             AABB box, Vec3 targetVelocity, double targetFloor, double reach, double minFall, double floorY,
             DiveMath.Resets resets) {
    /** Ticks of falling still planned after the soonest the smash can come: a level glide has to gather speed first. */
    private static final int SPARE = 3;
    /** One more when the view is further off them than this (its cosine): it is still coming round as they go by. */
    private static final double POINTED = Math.cos(Math.toRadians(15));
    /** Ticks that still go by on the old view: the swap's own, and the one its turn starts in. */
    private static final int OLD_VIEW = 2;
    /** Ticks the view then takes to come round to them. */
    private static final int TURN = 3;
    /** With no later way in, the wings come off for a hit at most this many ticks after the answer. */
    private static final int LAST_CHANCE = 8;
    /** How much longer a glide is looked at for a later way in. */
    private static final int AHEAD = 20;
    private static final int MAX_TICKS = 60;
    /** The eye's height over the feet while gliding. */
    private static final double GLIDING_EYE = 0.4;

    /** A tick of gliding along {@code look}, as the game does it ({@code LivingEntity.updateFallFlyingMovement}). */
    static Vec3 step(Vec3 v, Vec3 look) {
        double level = Math.hypot(look.x, look.z), speed = Math.hypot(v.x, v.z);
        double lift = level * level; // the cosine of the pitch, squared
        v = v.add(0, DiveMath.GRAVITY * (-1 + lift * 0.75), 0);
        if (level > 0) {
            double x = look.x / level, z = look.z / level;
            if (v.y < 0) {
                double turned = v.y * -0.1 * lift;
                v = v.add(x * turned, turned, z * turned);
            }
            if (look.y > 0) {
                double climb = speed * look.y * 0.04;
                v = v.add(-x * climb, climb * 3.2, -z * climb);
            }
            v = v.add((x * speed - v.x) * 0.1, 0, (z * speed - v.z) * 0.1);
        }
        return v.multiply(0.99, 0.98, 0.99);
    }

    /**
     * Whether to take the wings off now, the glide lasting {@code budget} more ticks when you do: when the hit is due,
     * or when it would be lost by waiting, however they turned.
     */
    boolean release(int budget) {
        DiveMath.Hit hit = hit(budget);
        if (hit == null) return false;
        boolean pointed = !steers || look.dot(onto(eye, box)) > POINTED;
        if (hit.ticks() <= budget + SPARE + (pointed ? 0 : 1)) return true;
        return hit.ticks() <= budget + LAST_CHANCE && !laterWayIn(budget);
    }

    /** The smash if the wings came off now, or null. */
    DiveMath.Hit hit(int budget) {
        return solve(budget, (tick, at, target) -> steers ? turning(tick - OLD_VIEW, at, target) : look);
    }

    /** Whether the glide kept as it is for a tick and then pointed down at them still gets there, as a hand can. */
    private boolean laterWayIn(int budget) {
        for (int longer = 1; longer <= AHEAD; longer++) {
            if (solve(budget + longer, (tick, at, target) -> tick > 1 ? onto(at, target) : look) != null) return true;
        }
        return false;
    }

    /** Where you look in a tick of the glide. */
    @FunctionalInterface
    private interface View {
        Vec3 in(int tick, Vec3 at, AABB target);
    }

    private DiveMath.Hit solve(int gliding, View view) {
        return DiveMath.solveGlide(eye, velocity, fall, box, targetVelocity, reach, minFall, floorY, MAX_TICKS, gliding,
                new DiveMath.Gliding() {
                    @Override
                    public Vec3 next(int tick, Vec3 at, Vec3 v, AABB target) {
                        return step(v, view.in(tick, at, target));
                    }

                    // the rocket ticks after the player: it pushes once they have moved
                    @Override
                    public Vec3 after(int tick, Vec3 at, Vec3 v, AABB target) {
                        return rocket ? DiveMath.rocket(v, view.in(tick, at, target)) : v;
                    }
                }, targetFloor, Vec3.ZERO, resets);
    }

    /** The view {@code ticks} after it started to come round onto them. */
    private Vec3 turning(int ticks, Vec3 at, AABB target) {
        if (ticks <= 0) return look;
        if (ticks >= TURN) return onto(at, target);
        return look.lerp(onto(at, target), (double) ticks / TURN).normalize();
    }

    private Vec3 onto(Vec3 at, AABB target) {
        return target.getCenter().subtract(at.x, at.y - eyeHeight + GLIDING_EYE, at.z).normalize();
    }
}
