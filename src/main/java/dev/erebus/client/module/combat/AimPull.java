package dev.erebus.client.module.combat;

import dev.erebus.client.input.MouseSim;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Aim Assist's pull, on its own so that Silent Aura turns with exactly the same motion. Each frame it works out how far
 * to turn toward a point on the target and hands that back as whole mouse counts, which go through the game's own mouse
 * handling and your sensitivity like any other camera movement.
 *
 * <p>How hard it pulls: a base speed, plus a variable part that grows with how far the target is from the crosshair,
 * never more than the cap, eased in over a moment after a new target is picked, and softened once the crosshair is on
 * them. A share of the target's own movement across the view is added (tracking), within the same cap. Human-like
 * variation keeps it from looking mechanical: speed drifts slowly with focus and comes in short effort bursts, and
 * the aim point sways on posture with quick small corrections toward its middle ({@link HumanAim}). Both keep a zero
 * mean and the configured spread, so the pull's average speed, cap and ramp are unchanged.
 *
 * <p>One instance per user: it keeps the variation, the tracking and the sub-count remainder from frame to frame.
 */
final class AimPull {
    /**
     * One frame's settings. Speeds in degrees per second ({@code variable} per degree of distance), shares from 0 to 1,
     * times in seconds.
     */
    record Tuning(double base, double variable, double cap, double ramp, double tracking, double onTarget,
                  double horizontal, double vertical, double speedSpread, double speedSmooth, double pointSpread,
                  double pointSmooth) {
    }

    private final Minecraft mc = Minecraft.getInstance();
    private long lastFrame = System.nanoTime();
    private long acquiredAt;
    private double carryX, carryY;
    /** Slow drift, bursts and small corrections around 0 with a spread of about 1 (pure, see HumanAim). */
    private final HumanAim human = new HumanAim();
    /** How fast the target crosses the view (degrees per second, smoothed), for tracking. */
    private LivingEntity trackFor;
    private boolean havePrev;
    private double prevYaw, prevPitch, angYaw, angPitch;

    /** Starts a frame: the seconds since the last one (at most 50 ms), with the noise moved on; 0 if none passed. */
    double frame(Tuning t) {
        long now = System.nanoTime();
        double dt = Math.min(0.05, (now - lastFrame) / 1e9);
        lastFrame = now;
        if (dt <= 0) return 0;
        human.step(dt, t.speedSmooth(), t.pointSmooth(), ThreadLocalRandom.current());
        return dt;
    }

    /** A new target: the pull eases in again from nothing. */
    void restartRamp() {
        acquiredAt = System.nanoTime();
    }

    /** No pull this frame: drop the sub-count remainder and the tracking, so the next pull starts clean. */
    void idle() {
        carryX = carryY = 0;
        havePrev = false;
    }

    /**
     * Follows how fast the target's centre moves across the view, in degrees per second, smoothed over about 80 ms. The
     * centre, not the aim point: the aim point depends on where you look, so it would chase the turn itself.
     */
    void track(LivingEntity t, Vec3 eye, float pt, double dt) {
        Vec3 d = lerpedBox(t, pt).getCenter().subtract(eye);
        double yaw = Math.toDegrees(Math.atan2(d.z, d.x)) - 90.0;
        double pitch = -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        if (t != trackFor || !havePrev) {
            trackFor = t;
            angYaw = angPitch = 0;
        } else {
            double a = 1 - Math.exp(-dt / 0.08);
            angYaw += (Mth.wrapDegrees(yaw - prevYaw) / dt - angYaw) * a;
            angPitch += ((pitch - prevPitch) / dt - angPitch) * a;
        }
        prevYaw = yaw;
        prevPitch = pitch;
        havePrev = true;
    }

    /**
     * Where in the target's hitbox to aim: {@code aimAt} (Nearest: the point of the hitbox nearest the line the player
     * looks along; or Head, Chest, Body, Legs), with the drift kept inside the hitbox and a lead of {@code prediction}
     * ticks of their movement relative to yours. With {@code leadOnBox} the lead stays on the hitbox they have now,
     * which is what the attack raycast checks.
     */
    Vec3 point(LivingEntity t, Vec3 eye, float pt, String aimAt, double spread, double prediction, boolean leadOnBox) {
        AABB box = lerpedBox(t, pt);
        double w = (box.maxX - box.minX) / 2, h = box.maxY - box.minY;
        AABB inner = box.deflate(w * 0.15, h * 0.08, w * 0.15);
        Vec3 look = mc.player.getViewVector(pt);
        Vec3 p = switch (aimAt) {
            case "Head" -> new Vec3(inner.getCenter().x, box.minY + h * 0.88, inner.getCenter().z);
            case "Chest" -> new Vec3(inner.getCenter().x, box.minY + h * 0.68, inner.getCenter().z);
            case "Body" -> new Vec3(inner.getCenter().x, box.minY + h * 0.5, inner.getCenter().z);
            case "Legs" -> new Vec3(inner.getCenter().x, box.minY + h * 0.25, inner.getCenter().z);
            default -> { // the point of the hitbox nearest the line you're looking along
                Vec3 c = inner.getCenter();
                double along = Math.max(0, c.subtract(eye).dot(look));
                yield clamp(eye.add(look.scale(along)), inner);
            }
        };
        // the slow hand drift and small corrections, across the view and up and down, kept inside the hitbox
        if (spread > 0) {
            Vec3 right = look.cross(new Vec3(0, 1, 0));
            right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
            p = clamp(p.add(right.scale(human.pointX() * spread * w))
                    .add(0, human.pointY() * spread * h / 2, 0), inner);
        }
        if (prediction > 0) {
            // their movement relative to yours moves them across your view (you strafing with them cancels out)
            Vec3 rel = new Vec3((t.getX() - t.xo) - (mc.player.getX() - mc.player.xo),
                    ((t.getY() - t.yo) - (mc.player.getY() - mc.player.yo)) * 0.5,
                    (t.getZ() - t.zo) - (mc.player.getZ() - mc.player.zo));
            p = p.add(rel.scale(prediction));
            if (leadOnBox) p = clamp(p, box.deflate(w * 0.05, h * 0.03, w * 0.05));
        }
        return p;
    }

    /**
     * The turn for this frame toward a point {@code dYaw, dPitch} degrees away, in degrees: the pull and the tracking,
     * eased in after a new target, softened on target, scaled per axis and capped. Null when there is nothing to turn.
     */
    double[] turn(double dYaw, double dPitch, boolean onIt, double dt, Tuning t) {
        double dist = Math.hypot(dYaw, dPitch);
        if (dist < 1e-4) return null;
        // their own movement across your view, this frame: the part of the turn that keeps up with them
        double fYaw = angYaw * dt * t.tracking(), fPitch = angPitch * dt * t.tracking();
        double speed = Math.min(t.cap(), t.base() + t.variable() * dist);
        speed *= Math.max(0, 1 + human.speed() * t.speedSpread());
        speed = Math.min(speed, t.cap());
        double ramp = t.ramp() <= 0 ? 1 : Math.min(1, (System.nanoTime() - acquiredAt) / (t.ramp() * 1e9));
        double eased = ramp * ramp * (3 - 2 * ramp);
        speed *= eased;
        fYaw *= eased; // tracking eases in with the pull, so a new target never gets a sudden turn
        fPitch *= eased;
        if (onIt) speed *= t.onTarget();
        double move = Math.min(speed * dt, dist);
        double mx = (dYaw / dist * move + fYaw) * t.horizontal();
        double my = (dPitch / dist * move + fPitch) * t.vertical();
        double total = Math.hypot(mx, my), cap = t.cap() * dt;
        if (total > cap) { // the cap holds for the pull and the tracking together
            mx *= cap / total;
            my *= cap / total;
        }
        return new double[]{mx, my};
    }

    /**
     * A turn in degrees as whole mouse counts, the rest kept for the next frame, with inverted axes undone. One that
     * isn't a number is no turn: kept as a remainder it would make every later frame one too, and as the counts are
     * added to your own movement the mouse would be dead until the pull next lets go.
     */
    double[] counts(double yaw, double pitch) {
        if (!Double.isFinite(yaw) || !Double.isFinite(pitch)) {
            idle();
            return new double[]{0, 0};
        }
        double perCount = MouseSim.degreesPerCount();
        double sx = yaw / perCount + carryX, sy = pitch / perCount + carryY;
        double cx = Math.rint(sx), cy = Math.rint(sy); // a mouse reports whole counts
        carryX = sx - cx;
        carryY = sy - cy;
        if (mc.options.invertMouseX().get()) cx = -cx;
        if (mc.options.invertMouseY().get()) cy = -cy;
        return new double[]{cx, cy};
    }

    /** Yaw and pitch from {@code eye} to {@code aim}. */
    static float[] rotation(Vec3 eye, Vec3 aim) {
        Vec3 d = aim.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90f;
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z)));
        return new float[]{yaw, pitch};
    }

    /** Whether the line from {@code eye} along {@code look} meets the target's hitbox within {@code reach}. */
    static boolean onTarget(LivingEntity t, Vec3 eye, Vec3 look, float pt, double reach) {
        AABB box = lerpedBox(t, pt).inflate(t.getPickRadius());
        return box.clip(eye, eye.add(look.scale(reach))).isPresent();
    }

    static AABB lerpedBox(Entity t, float pt) {
        Vec3 d = t.getPosition(pt).subtract(t.position());
        return t.getBoundingBox().move(d.x, d.y, d.z);
    }

    private static Vec3 clamp(Vec3 p, AABB b) {
        return new Vec3(Math.clamp(p.x, b.minX, b.maxX), Math.clamp(p.y, b.minY, b.maxY), Math.clamp(p.z, b.minZ, b.maxZ));
    }
}
