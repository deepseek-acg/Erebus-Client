package dev.erebus.client.module.combat.pearl;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The view that brings a pearl's thrower out at a wanted spot: {@link PearlPhysics} flown over and over for the aimed
 * throw (no spread), with no game state.
 */
public final class PearlAim {
    /**
     * How far from the spot, counted flat, a throw may come out: half of what a flight covers in a tick, as you come
     * out where a tick began. A sprinting thrower adds 0.28 to the pearl's 1.5, so no closer fit can be asked for.
     */
    public static final double MISS = 0.9;
    /** How far over the spot's height a throw may come out. */
    private static final double ABOVE = 0.3;
    private static final int DOWN_TICKS = 4;

    /** Pitches tried: from straight down to a lob, in whole degrees first. */
    private static final int STEEPEST = 90;
    private static final int HIGHEST = -35;
    private static final float FINE = 0.25f;

    private PearlAim() {
    }

    /**
     * Who throws.
     *
     * @param known the thrower's last movement, which the pearl takes with it
     */
    public record Thrower(Vec3 eye, Vec3 known, boolean onGround) {
    }

    /**
     * A throw worth making.
     *
     * @param lands where the thrower comes out
     * @param ticks ticks of flight until they do
     */
    public record Throw(float yaw, float pitch, Vec3 lands, int ticks) {
    }

    /**
     * The quickest throw that comes out within {@link #MISS} flat blocks of the spot and not much above it, and of
     * those the nearest; null for none.
     */
    public static @Nullable Throw to(Thrower from, Vec3 spot, PearlPhysics.World world, int maxTicks) {
        return new Search(from, spot, MISS, null, world, maxTicks).run();
    }

    /**
     * The way out of the air: the throw that lands soonest on the floor at height {@code floor}, and of those the one
     * that comes out nearest to under the thrower; null when none gets there in a few ticks.
     *
     * @param yaw where the thrower looks now; it is kept, as turning would cost the ticks this throw is meant to save
     */
    public static @Nullable Throw down(Thrower from, float yaw, double floor, PearlPhysics.World world) {
        Vec3 under = new Vec3(from.eye().x, floor, from.eye().z);
        return new Search(from, under, Double.POSITIVE_INFINITY, yaw, world, DOWN_TICKS).run();
    }

    /** One search over the pitches, remembering the best flight seen. */
    private static final class Search {
        private final Thrower from;
        private final Vec3 spot;
        private final double reach;
        /** The one yaw to throw with; null to aim at the spot. */
        private final @Nullable Float heldYaw;
        private final PearlPhysics.World world;
        /** Shrinks to the best throw's flight time: a slower one can't win, so none is flown further. */
        private int maxTicks;
        private @Nullable Throw best;
        private double bestMiss = Double.POSITIVE_INFINITY;
        /** The pitch to look around in the fine pass: the best throw's, or else that of the closest try. */
        private float nearPitch = STEEPEST;
        private double nearMiss = Double.POSITIVE_INFINITY;

        Search(Thrower from, Vec3 spot, double reach, @Nullable Float heldYaw, PearlPhysics.World world, int maxTicks) {
            this.from = from;
            this.spot = spot;
            this.reach = reach;
            this.heldYaw = heldYaw;
            this.world = world;
            this.maxTicks = maxTicks;
        }

        @Nullable Throw run() {
            for (int pitch = STEEPEST; pitch >= HIGHEST; pitch--) {
                attempt(pitch);
            }
            float around = nearPitch;
            for (float off = -1 + FINE; off < 1; off += FINE) {
                float pitch = around + off;
                if (off != 0 && pitch <= STEEPEST && pitch >= HIGHEST) attempt(pitch);
            }
            return best;
        }

        /**
         * Flies one pitch. A free yaw is turned against the thrower's own movement: aim, fly, add the miss to the aim.
         */
        private void attempt(float pitch) {
            Vec3 eye = from.eye(), known = from.known();
            double aimX = spot.x, aimZ = spot.z;
            int corrections = heldYaw != null || known.x == 0 && known.z == 0 ? 0 : 2;
            for (int i = 0; i <= corrections; i++) {
                float yaw = heldYaw != null ? heldYaw
                        : (float) (Mth.atan2(eye.x - aimX, aimZ - eye.z) * Mth.RAD_TO_DEG);
                double[] v = PearlPhysics.launch(yaw, pitch, 0, 0, known.x, known.y, known.z, from.onGround());
                double y = eye.y - PearlPhysics.EYE_DROP;
                PearlPhysics.Flight f = PearlPhysics.fly(eye.x, y, eye.z, v, maxTicks, world, false);
                if (!f.landed()) return;
                consider(yaw, pitch, f);
                aimX += spot.x - f.landX();
                aimZ += spot.z - f.landZ();
            }
        }

        private void consider(float yaw, float pitch, PearlPhysics.Flight f) {
            double dx = f.landX() - spot.x, dz = f.landZ() - spot.z;
            double miss = Math.sqrt(dx * dx + dz * dz);
            double over = f.landY() - spot.y - ABOVE;
            if (over <= 0 && miss <= reach) {
                if (best == null || f.ticks() < best.ticks() || f.ticks() == best.ticks() && miss < bestMiss) {
                    best = new Throw(yaw, pitch, new Vec3(f.landX(), f.landY(), f.landZ()), f.ticks());
                    bestMiss = miss;
                    maxTicks = f.ticks();
                    nearPitch = pitch;
                }
            } else if (best == null && miss + Math.max(0, over) < nearMiss) {
                nearMiss = miss + Math.max(0, over);
                nearPitch = pitch;
            }
        }
    }
}
