package dev.erebus.client.module.combat.pearl;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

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
    /**
     * How far from the planned landing the view we really have may come out: a whole tick of flight, up to 1.78 blocks
     * for a sprinting thrower. The least change of the view can move a landing by that, as you come out where a tick
     * began, so less would turn down throws as good as the plan.
     */
    private static final double NEAR = 2 * MISS;
    /**
     * The same in the air, as a share of the way: each tick of falling turns the plan by about three degrees, and the
     * view only follows a tick later. Waiting doesn't help there, and on 24 blocks that is up to 6.
     */
    private static final double NEAR_IN_AIR = 0.25;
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
     *
     * <p>To where the thrower stands any yaw does, unless somebody is in its way. There the one they look at is tried
     * first, as turning round for nothing costs ticks, and a turn is only taken for a surer throw.
     *
     * @param view where the thrower looks now
     * @param away the yaw that leads away from the opponent
     * @param safe whether a throw's landing will do; a throw it refuses is as good as none, and so is one that the
     *             game's spread may take to such a landing
     */
    public static @Nullable Throw to(Thrower from, Vec3 spot, float view, float away, PearlPhysics.World world,
                                     int maxTicks, Predicate<Throw> safe) {
        Search free = new Search(from, spot, MISS, null, world, maxTicks);
        if (Math.hypot(spot.x - from.eye().x, spot.z - from.eye().z) > MISS) return surest(safe, free);
        return surest(safe, new Search(from, spot, MISS, view, world, maxTicks),
                new Search(from, spot, MISS, away, world, maxTicks), free);
    }

    /**
     * The way out of the air: the surest throw to the floor at height {@code floor}, of those the one that lands
     * soonest, and then the one that comes out nearest to under the thrower; null when none gets there in a few ticks.
     *
     * @param view where the thrower looks now; it is kept if it can be, as turning costs the ticks this throw is meant
     *             to save
     * @param away the yaw that leads away from the opponent, for when somebody is in the way of that one
     * @param safe as in {@link #to}
     */
    public static @Nullable Throw down(Thrower from, float view, float away, double floor, PearlPhysics.World world,
                                       Predicate<Throw> safe) {
        Vec3 under = new Vec3(from.eye().x, floor, from.eye().z);
        return surest(safe, new Search(from, under, Double.POSITIVE_INFINITY, view, world, DOWN_TICKS),
                new Search(from, under, Double.POSITIVE_INFINITY, away, world, DOWN_TICKS));
    }

    /**
     * What a click with this very view throws instead of the planned throw, or null when that won't do: it has to land
     * near the plan, and safely by the same rules. A view a few degrees beside the plan is many blocks off on a long
     * way. This is hardly any work next to a search.
     */
    public static @Nullable Throw real(Thrower from, float yaw, float pitch, Throw planned, PearlPhysics.World world,
                                       int maxTicks, Predicate<Throw> safe) {
        PearlPhysics.Flight f = fly(from, launch(from, yaw, pitch), world, maxTicks);
        if (!f.landed()) return null;
        Throw real = thrown(yaw, pitch, f);
        double way = Math.hypot(planned.lands().x - from.eye().x, planned.lands().z - from.eye().z);
        double near = from.onGround() ? NEAR : Math.max(NEAR, NEAR_IN_AIR * way);
        if (real.lands().distanceTo(planned.lands()) > near) return null;
        return safe(from, real, world, maxTicks, safe) ? real : null;
    }

    /** Whether a throw lands safely, also with every deviation. One that then never lands is no danger. */
    private static boolean safe(Thrower from, Throw t, PearlPhysics.World world, int maxTicks, Predicate<Throw> safe) {
        if (!safe.test(t)) return false;
        double[] v = launch(from, t.yaw(), t.pitch());
        for (double[] off : SPREAD) {
            PearlPhysics.Flight f = fly(from, spread(v, off), world, maxTicks);
            if (f.landed() && !safe.test(thrown(t.yaw(), t.pitch(), f))) return false;
        }
        return true;
    }

    private static double[] launch(Thrower from, float yaw, float pitch) {
        Vec3 known = from.known();
        return PearlPhysics.launch(yaw, pitch, 0, 0, known.x, known.y, known.z, from.onGround());
    }

    /** A launch with one of the deviations. */
    private static double[] spread(double[] v, double[] off) {
        double scale = PearlPhysics.SPREAD * PearlPhysics.SPEED;
        return new double[]{v[0] + off[0] * scale, v[1] + off[1] * scale, v[2] + off[2] * scale};
    }

    private static PearlPhysics.Flight fly(Thrower from, double[] v, PearlPhysics.World world, int ticks) {
        Vec3 eye = from.eye();
        return PearlPhysics.fly(eye.x, eye.y - PearlPhysics.EYE_DROP, eye.z, v, ticks, world, false);
    }

    private static Throw thrown(float yaw, float pitch, PearlPhysics.Flight landed) {
        return new Throw(yaw, pitch, new Vec3(landed.landX(), landed.landY(), landed.landZ()), landed.ticks());
    }

    /** The safe throw that holds for the most deviations, and of equals the first; the search ends at a sure one. */
    private static @Nullable Throw surest(Predicate<Throw> safe, Search... searches) {
        Throw best = null;
        int holds = -1;
        for (Search s : searches) {
            Throw t = s.run();
            if (t == null || s.bestHolds <= holds || !safe(s.from, t, s.world, s.longest, safe)) continue;
            best = t;
            holds = s.bestHolds;
            if (holds == SPREAD.length) break;
        }
        return best;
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
                double[] v = launch(from, yaw, pitch);
                PearlPhysics.Flight f = fly(from, v, world, maxTicks);
                if (!f.landed()) return;
                consider(yaw, pitch, v, f);
                aimX += spot.x - f.landX();
                aimZ += spot.z - f.landZ();
            }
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
                best = thrown(yaw, pitch, f);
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
            for (int i = 0; i < SPREAD.length && holds >= least; i++) {
                PearlPhysics.Flight f = fly(from, spread(v, SPREAD[i]), world, longest);
                if (!f.landed() || over(f) > 0 || miss(f) > reach) holds--;
            }
            return holds;
        }
    }
}
