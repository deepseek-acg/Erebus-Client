package dev.erebus.client.module.combat.pearl;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The view that brings a pearl's thrower out at a wanted spot: {@link PearlPhysics} flown over and over, with no
 * game state.
 *
 * <p>You come out where the last tick of the flight began, so a throw that only just clears the floor for one tick more
 * comes out a whole tick's drop higher once the game's spread has pushed it a little. Every throw that could win is
 * therefore flown with typical deviations too ({@link #SPREAD}). One that comes out right with all of them is sure, and
 * goes before any that isn't.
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
    /**
     * Deviations tried, along the axes of the world as the game spreads a throw, in units of
     * {@link PearlPhysics#SPREAD}. They are fixed, so that the same question gets the same answer. The game's stay
     * within 0.7 on an axis nine times in ten. The two directions {@link PearlPhysics#launch} spreads in lie across the
     * throw, so they wouldn't show that one straight down gets faster or slower.
     */
    private static final double[][] SPREAD =
            {{0, -0.7, 0}, {0, 0.7, 0}, {-0.7, 0, 0}, {0.7, 0, 0}, {0, 0, -0.7}, {0, 0, 0.7}};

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
     * The throw that comes out within {@link #MISS} flat blocks of the spot and not much above it: the surest, of those
     * the quickest, and then the nearest. Null for none.
     */
    public static @Nullable Throw to(Thrower from, Vec3 spot, PearlPhysics.World world, int maxTicks) {
        return new Search(from, spot, MISS, null, world, maxTicks).run();
    }

    /**
     * The way out of the air: the surest throw to the floor at height {@code floor}, of those the one that lands
     * soonest, and then the one that comes out nearest to under the thrower; null when none gets there in a few ticks.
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
        private final int longest;
        /** Shrinks to the flight time of the best throw once that is sure: a slower one can't win any more. */
        private int maxTicks;
        private @Nullable Throw best;
        /** How many of the deviations the best throw holds for. */
        private int bestHolds;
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
            this.longest = maxTicks;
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
                PearlPhysics.Flight f = fly(v, maxTicks);
                if (!f.landed()) return;
                consider(yaw, pitch, v, f);
                aimX += spot.x - f.landX();
                aimZ += spot.z - f.landZ();
            }
        }

        private PearlPhysics.Flight fly(double[] v, int ticks) {
            Vec3 eye = from.eye();
            return PearlPhysics.fly(eye.x, eye.y - PearlPhysics.EYE_DROP, eye.z, v, ticks, world, false);
        }

        private double miss(PearlPhysics.Flight f) {
            double dx = f.landX() - spot.x, dz = f.landZ() - spot.z;
            return Math.sqrt(dx * dx + dz * dz);
        }

        private double over(PearlPhysics.Flight f) {
            return f.landY() - spot.y - ABOVE;
        }

        private void consider(float yaw, float pitch, double[] v, PearlPhysics.Flight f) {
            double miss = miss(f), over = over(f);
            if (over <= 0 && miss <= reach) {
                boolean better = best == null || f.ticks() < best.ticks()
                        || f.ticks() == best.ticks() && miss < bestMiss;
                int least = best == null ? 0 : better ? bestHolds : bestHolds + 1;
                int holds = holds(v, least);
                if (holds < least) return;
                best = new Throw(yaw, pitch, new Vec3(f.landX(), f.landY(), f.landZ()), f.ticks());
                bestMiss = miss;
                bestHolds = holds;
                if (holds == SPREAD.length) maxTicks = f.ticks();
                nearPitch = pitch;
            } else if (best == null && miss + Math.max(0, over) < nearMiss) {
                nearMiss = miss + Math.max(0, over);
                nearPitch = pitch;
            }
        }

        /** For how many deviations this launch still comes out right; the count ends once it is under {@code least}. */
        private int holds(double[] v, int least) {
            int holds = SPREAD.length;
            double scale = PearlPhysics.SPREAD * PearlPhysics.SPEED;
            for (int i = 0; i < SPREAD.length && holds >= least; i++) {
                double[] off = SPREAD[i];
                PearlPhysics.Flight f = fly(new double[]{v[0] + off[0] * scale, v[1] + off[1] * scale,
                        v[2] + off[2] * scale}, longest);
                if (!f.landed() || over(f) > 0 || miss(f) > reach) holds--;
            }
            return holds;
        }
    }
}
