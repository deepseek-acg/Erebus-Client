package dev.erebus.client.module.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * What happens to a dive once the elytra comes off, with no game state so it can be tested. A mace only smashes
 * while not gliding ({@code MaceItem.canSmashAttack}), so an elytra mace has to end the glide before the hit: this
 * steps the unpowered fall that follows and says on which tick a smash could land.
 *
 * <p>The motion is the player's own air movement: gravity of 0.08 a tick, vertical drag of 0.98 and horizontal drag
 * of 0.91, with the banked fall growing by how far the tick descends. Releasing a glide keeps the momentum, and
 * nothing resets the fall distance, so a dive's height is still there when the elytra comes off.
 */
public final class DiveMath {
    private DiveMath() {
    }

    public static final double GRAVITY = 0.08;
    public static final double VERTICAL_DRAG = 0.98;
    public static final double HORIZONTAL_DRAG = 0.91;

    /** One tick of an unpowered fall: gravity, then drag. */
    public static Vec3 step(Vec3 v) {
        return new Vec3(v.x * HORIZONTAL_DRAG, (v.y - GRAVITY) * VERTICAL_DRAG, v.z * HORIZONTAL_DRAG);
    }

    /**
     * One tick of an airborne target's own flight: gravity and vertical drag, as for the player, but the sideways speed
     * kept. A player in the air holding their keys keeps about the speed they had (air control makes up the drag),
     * and their sideways movement is all this has of their intent.
     */
    public static Vec3 targetStep(Vec3 v) {
        return new Vec3(v.x, (v.y - GRAVITY) * VERTICAL_DRAG, v.z);
    }

    /** The fall distance after a tick that moved the entity by {@code v} (the game adds -vy while descending). */
    public static double fallAfter(double fall, Vec3 v) {
        return fall + Math.max(0, -v.y);
    }

    /**
     * A smash that becomes possible {@code ticks} from now, with the fall banked by then, the distance from the eye to
     * the hitbox, and where the eye and the hitbox are on that tick: what a turn has to line up for the hit.
     */
    public record Hit(int ticks, double fall, double distance, Vec3 eye, AABB box) {
    }

    /**
     * Steps an unpowered fall from {@code eye} with {@code velocity} and {@code fall} already banked, moving
     * {@code box} by {@code targetVelocity} each tick, and returns the first tick where the fall is past
     * {@code minFall} and the eye is within {@code reach} of the box. Null when it never happens within
     * {@code maxTicks}, when the eye drops below {@code floorY} first (the ground, the sea), or when the target is
     * above and the fall carries the eye away from it.
     */
    public static Hit solve(Vec3 eye, Vec3 velocity, double fall, AABB box, Vec3 targetVelocity,
                            double reach, double minFall, double floorY, int maxTicks) {
        return solve(eye, velocity, fall, box, targetVelocity, reach, minFall, floorY, maxTicks, 0);
    }

    /**
     * Like {@link #solve(Vec3, Vec3, double, AABB, Vec3, double, double, double, int)}, with {@code glideTicks} ticks
     * that are still gliding first: taking the elytra off is a chest swap the server answers a round trip later, and
     * until it does the client keeps flying at the glide's velocity. While gliding the game also clamps the fall to
     * one block unless the descent is steeper than half a block a tick, so a shallow glide banks nothing until it
     * ends. A tick that is still gliding is never the hit: the game doesn't smash while gliding.
     */
    public static Hit solve(Vec3 eye, Vec3 velocity, double fall, AABB box, Vec3 targetVelocity,
                            double reach, double minFall, double floorY, int maxTicks, int glideTicks) {
        return solve(eye, velocity, fall, box, targetVelocity, reach, minFall, floorY, maxTicks, glideTicks, null);
    }

    /**
     * Like {@link #solve(Vec3, Vec3, double, AABB, Vec3, double, double, double, int, int)}, with a firework rocket
     * still burning during the glide ticks: each of them pulls the velocity halfway to 1.5 along {@code boost} (the
     * look direction) and adds a tenth more ({@code FireworkRocketEntity.tick}). A rocket only pushes while gliding,
     * so the fall after the wings come off is unpowered. Null {@code boost}: no rocket, the glide keeps its velocity.
     *
     * @param floorY the lowest the eye may go: the ground's top plus the eye height, so a fall the feet would already
     *               have ended is not counted
     */
    public static Hit solve(Vec3 eye, Vec3 velocity, double fall, AABB box, Vec3 targetVelocity,
                            double reach, double minFall, double floorY, int maxTicks, int glideTicks, Vec3 boost) {
        return solve(eye, velocity, fall, box, targetVelocity, reach, minFall, floorY, maxTicks, glideTicks, boost, Double.NaN);
    }

    /**
     * Like {@link #solve(Vec3, Vec3, double, AABB, Vec3, double, double, double, int, int, Vec3)}, with a target that is
     * in the air: it falls by {@link #targetStep} instead of carrying its velocity on in a straight line, and stops on
     * {@code targetFloor} (the top of the ground under it), then keeps its sideways speed there. Carried on straight, a
     * target knocked up was taken to rise for ever and one coming down to fall through the floor, so a smash on them
     * looked out of reach. NaN keeps the straight line, for a target on the ground (whose upward speed is already
     * taken out) or one that flies.
     */
    public static Hit solve(Vec3 eye, Vec3 velocity, double fall, AABB box, Vec3 targetVelocity,
                            double reach, double minFall, double floorY, int maxTicks, int glideTicks, Vec3 boost,
                            double targetFloor) {
        return solve(eye, velocity, fall, box, targetVelocity, reach, minFall, floorY, maxTicks, glideTicks, boost,
                targetFloor, Vec3.ZERO);
    }

    /**
     * Like {@link #solve(Vec3, Vec3, double, AABB, Vec3, double, double, double, int, int, Vec3, double)}, with the
     * movement keys held: {@code push} is the speed they add each tick of the fall. Without it the drag stops you in
     * the projection within a block or two, where really you fly on over the target and come down on their other side.
     */
    public static Hit solve(Vec3 eye, Vec3 velocity, double fall, AABB box, Vec3 targetVelocity,
                            double reach, double minFall, double floorY, int maxTicks, int glideTicks, Vec3 boost,
                            double targetFloor, Vec3 push) {
        return solve(eye, velocity, fall, box, targetVelocity, reach, minFall, floorY, maxTicks, glideTicks, boost,
                targetFloor, push, Double.NaN);
    }

    /**
     * Where the fall is reset on the way: given the eye at a tick and the move after it, whether the server has the
     * fall reset by the time an attack from there reaches it. Water, a ladder, vine, cobweb or berry bush does that,
     * and in a real fall a tick before you touch it ({@link #resetsNext}).
     */
    @FunctionalInterface
    public interface Resets {
        Resets NONE = (eye, next) -> false;

        boolean at(Vec3 eye, Vec3 next);

        /** Such a thing level under the whole fall, the eye at {@code resetEyeY} when the feet reach it; NaN: none. */
        static Resets below(double resetEyeY) {
            return Double.isNaN(resetEyeY) ? NONE : (eye, next) -> resetsNext(eye.y, next, resetEyeY);
        }
    }

    /**
     * Like {@link #solve(Vec3, Vec3, double, AABB, Vec3, double, double, double, int, int, Vec3, double, Vec3)}, with
     * water (or a ladder, vine, cobweb or berry bush) under the fall at {@code resetEyeY}, as the height the eye is at
     * when the feet reach it. NaN: nothing like that under you.
     */
    public static Hit solve(Vec3 eye, Vec3 velocity, double fall, AABB box, Vec3 targetVelocity,
                            double reach, double minFall, double floorY, int maxTicks, int glideTicks, Vec3 boost,
                            double targetFloor, Vec3 push, double resetEyeY) {
        return solve(eye, velocity, fall, box, targetVelocity, reach, minFall, floorY, maxTicks, glideTicks, boost,
                targetFloor, push, Resets.below(resetEyeY));
    }

    /**
     * Like {@link #solve(Vec3, Vec3, double, AABB, Vec3, double, double, double, int, int, Vec3, double, Vec3)}, with
     * what resets the fall on the way ({@link Resets}): a tick it has reset is no smash, and nor is any after it.
     * Asked at every tick of the path, as the fall can carry you a long way sideways, over water and off it again.
     */
    public static Hit solve(Vec3 eye, Vec3 velocity, double fall, AABB box, Vec3 targetVelocity,
                            double reach, double minFall, double floorY, int maxTicks, int glideTicks, Vec3 boost,
                            double targetFloor, Vec3 push, Resets resets) {
        if (boost != null && !finite(boost)) return null;
        return solveGlide(eye, velocity, fall, box, targetVelocity, reach, minFall, floorY, maxTicks, glideTicks,
                boost == null ? Gliding.STRAIGHT : (tick, at, v, target) -> rocket(v, boost), targetFloor, push,
                resets);
    }

    /** How a tick of the glide moves you. */
    @FunctionalInterface
    public interface Gliding {
        Gliding STRAIGHT = (tick, at, v, target) -> v;

        /** The speed of the move, from the eye, the speed and their hitbox before it. */
        Vec3 next(int tick, Vec3 at, Vec3 v, AABB target);

        /** The speed it leaves you with, from the eye and the speed of the move: what pushes you after moving. */
        default Vec3 after(int tick, Vec3 at, Vec3 v, AABB target) {
            return v;
        }
    }

    /**
     * Like {@link #solve(Vec3, Vec3, double, AABB, Vec3, double, double, double, int, int, Vec3, double, Vec3,
     * Resets)}, with the glide's own movement in its ticks.
     */
    public static Hit solveGlide(Vec3 eye, Vec3 velocity, double fall, AABB box, Vec3 targetVelocity,
                            double reach, double minFall, double floorY, int maxTicks, int glideTicks, Gliding glide,
                            double targetFloor, Vec3 push, Resets resets) {
        if (maxTicks <= 0 || glideTicks < 0 || !finite(eye) || !finite(velocity) || !Double.isFinite(fall) || !finite(box)
                || (targetVelocity != null && !finite(targetVelocity)) || !Double.isFinite(reach)
                || !Double.isFinite(minFall) || !Double.isFinite(floorY) || !finite(push)) {
            return null;
        }
        Vec3 v = velocity;
        Vec3 at = eye;
        double banked = fall;
        AABB target = box;
        Vec3 tv = targetVelocity;
        boolean targetFalls = tv != null && !Double.isNaN(targetFloor);
        for (int tick = 1; tick <= maxTicks; tick++) {
            boolean gliding = tick <= glideTicks;
            if (!gliding) {
                v = step(v).add(push);
            } else {
                v = glide.next(tick, at, v, target);
            }
            at = at.add(v);
            banked = fallAfter(banked, v);
            if (gliding && v.y > -0.5 && banked > 1.0) banked = 1.0; // the game's own clamp while gliding
            if (tv != null) {
                if (targetFalls) tv = targetStep(tv);
                target = target.move(tv);
                if (targetFalls && target.minY <= targetFloor) {
                    target = target.move(0, targetFloor - target.minY, 0); // landed: on the ground from here
                    tv = new Vec3(tv.x, 0, tv.z);
                    targetFalls = false;
                }
            }
            if (at.y < floorY) return null;
            // the fall is reset from here
            if (!gliding && resets != null && resets.at(at, step(v).add(push))) return null;
            if (gliding) v = glide.after(tick, at, v, target);
            if (gliding || banked <= minFall) continue;
            double distance = Math.sqrt(target.distanceToSqr(at));
            if (distance <= reach) return new Hit(tick, banked, distance, at, target);
        }
        return null;
    }

    /**
     * Whether the fall is reset by now, at height {@code y} with {@code next} as the coming move, over water (or a
     * ladder, vine, cobweb or berry bush) at {@code resetY}. Touching it resets the fall. And moving a block or more in
     * a tick, the game casts ahead along the move for such things and resets the fall as soon as one is in the way
     * ({@code Entity.move}, {@code ClipContext.Block.FALLDAMAGE_RESETTING}), so in a real fall the server has it reset
     * a tick before you touch the water, and a smash on that tick is a plain hit. NaN {@code resetY}: nothing below.
     */
    public static boolean resetsNext(double y, Vec3 next, double resetY) {
        if (Double.isNaN(resetY)) return false;
        double ahead = next.lengthSqr() >= 1 ? Math.min(0, next.y) : 0;
        return y + ahead <= resetY;
    }

    /** The speed one tick of the movement keys adds in the air, walking or sprinting. */
    private static final double AIR_PUSH = 0.0196;
    private static final double AIR_PUSH_SPRINTING = 0.02548;

    /**
     * What the movement keys add to your speed each tick in the air.
     *
     * @param forward forward minus back, -1 to 1
     * @param left    left minus right, -1 to 1
     */
    public static Vec3 airPush(int forward, int left, float yaw, boolean sprinting) {
        double len = Math.hypot(forward, left);
        if (len == 0) return Vec3.ZERO;
        double a = (sprinting ? AIR_PUSH_SPRINTING : AIR_PUSH) / len;
        double sin = Math.sin(Math.toRadians(yaw)), cos = Math.cos(Math.toRadians(yaw));
        return new Vec3((left * cos - forward * sin) * a, 0, (forward * cos + left * sin) * a);
    }

    /** One tick of a firework rocket's push on a gliding player looking along {@code look}. */
    public static Vec3 rocket(Vec3 v, Vec3 look) {
        return v.add(look.x * 0.1 + (look.x * 1.5 - v.x) * 0.5,
                look.y * 0.1 + (look.y * 1.5 - v.y) * 0.5,
                look.z * 0.1 + (look.z * 1.5 - v.z) * 0.5);
    }

    private static boolean finite(Vec3 v) {
        return Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
    }

    private static boolean finite(AABB b) {
        return Double.isFinite(b.minX) && Double.isFinite(b.minY) && Double.isFinite(b.minZ)
                && Double.isFinite(b.maxX) && Double.isFinite(b.maxY) && Double.isFinite(b.maxZ);
    }
}
