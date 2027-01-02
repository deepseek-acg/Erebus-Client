package dev.erebus.client.bot;

import dev.erebus.client.module.combat.pearl.PearlAim;
import dev.erebus.client.module.combat.pearl.PearlAim.Throw;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntSupplier;

/**
 * The throw that gets away from the opponent: far from them, and not too long in the air. Whether leaving is right is
 * for the fighter to say. No game state, as in {@link PearlMoves}.
 *
 * <p>How to use it: if {@link #affords} allows it, {@link #find} finds the throw. That takes a while, so only ask when
 * a throw can start. The place it lands at is the spot, and while the throw is being aimed {@link #again} works it out
 * anew for that same spot. The best of all would be another one every few ticks, and the camera would chase it.
 *
 * <p>Distances to them are flat and count from the landing, not from the spot that was asked for: a cliff between us
 * is no distance to somebody who walks off it.
 */
public final class AwaySpots {
    private static final int DIRECTIONS = 12;
    private static final double[] DISTANCES = {12, 18, 24};
    /** A landing nearer to them than this isn't away. */
    private static final double LEAST = 10;
    /** Blocks that a tick in the air has to be worth. */
    private static final double TICK = 0.3;
    /** Blocks a pearl covers in a tick at most: its own 1.5, and what somebody on foot or knocked away adds to it. */
    private static final double FASTEST = 2;
    /** A landing never leaves this little health or less. Less than for other pearls, as staying may be worse. */
    private static final double KEPT = 2;
    /** Ticks from a search that found nothing to the next one. */
    private static final int WAIT = 10;

    private final IntSupplier clock;
    private boolean nothing;
    private int nothingAt;

    /** @param clock counts ticks; the wait is over early when it starts again from a lower number */
    public AwaySpots(IntSupplier clock) {
        this.clock = clock;
    }

    /**
     * {@link #best}, but after it found nothing it isn't asked again for {@link #WAIT} ticks: it has then looked at
     * every spot, which takes longest of all, and a tick later hardly anything is different.
     */
    public @Nullable Throw find(Vec3 me, Vec3 foe, PearlMoves.Ask ask) {
        int since = clock.getAsInt() - nothingAt;
        if (nothing && since >= 0 && since < WAIT) return null;
        Throw best = best(me, foe, ask);
        nothing = best == null;
        nothingAt = clock.getAsInt();
        return best;
    }

    /**
     * Whether we live through the landing with something left.
     *
     * @param health ours, in half hearts
     * @param cost   half hearts a landing takes off us. In full, as by the end of such a flight the hurt time of now is
     *               over
     */
    public static boolean affords(double health, double cost) {
        return health - cost > KEPT;
    }

    /**
     * The best throw away from them, or null when none gets far enough. Every question is a search of its own, so the
     * spots that promise most go first, and it ends when none of the others can win any more. Somebody faster than on
     * foot may get a slightly worse spot by that, as their pearls fly faster than {@link #FASTEST}.
     */
    public static @Nullable Throw best(Vec3 me, Vec3 foe, PearlMoves.Ask ask) {
        Throw best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (Spot spot : spots(me, foe, ask)) {
            if (spot.promise() <= most) break;
            Throw toss = again(spot.at(), foe, ask);
            if (toss == null) continue;
            double worth = distance(toss.lands(), foe) - TICK * toss.ticks();
            if (worth > most) {
                best = toss;
                most = worth;
            }
        }
        return best;
    }

    /** @param promise what a throw there can be worth at most */
    private record Spot(Vec3 at, double promise) {
    }

    /** All spots with ground to stand on, the ones that promise most first. */
    private static List<Spot> spots(Vec3 me, Vec3 foe, PearlMoves.Ask ask) {
        // straight away is one of the directions; when they stand right inside us, any will do
        double away = Math.atan2(me.z - foe.z, me.x - foe.x);
        List<Spot> spots = new ArrayList<>();
        for (double distance : DISTANCES) {
            for (int i = 0; i < DIRECTIONS; i++) {
                double angle = away + i * 2 * Math.PI / DIRECTIONS;
                double x = me.x + distance * Math.cos(angle), z = me.z + distance * Math.sin(angle);
                double y = ask.ground(x, z);
                if (Double.isNaN(y)) continue;
                Vec3 at = new Vec3(x, y, z);
                spots.add(new Spot(at, distance(at, foe) + PearlAim.MISS - TICK * distance / FASTEST));
            }
        }
        spots.sort(Comparator.comparingDouble(Spot::promise).reversed());
        return spots;
    }

    /** The throw to this one spot, or null when there is none any more or they are too near to it. */
    public static @Nullable Throw again(Vec3 spot, Vec3 foe, PearlMoves.Ask ask) {
        Throw toss = ask.to(spot);
        return toss == null || distance(toss.lands(), foe) < LEAST ? null : toss;
    }

    private static double distance(Vec3 at, Vec3 foe) {
        return Math.hypot(at.x - foe.x, at.z - foe.z);
    }
}
