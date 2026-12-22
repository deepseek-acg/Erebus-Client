package dev.erebus.client.module.movement.antivoid;

import dev.erebus.client.module.movement.BridgeMath;
import dev.erebus.client.module.movement.ClutchMath;
import java.util.List;

/**
 * Forecasts your own fall: where the feet go tick by tick with the game's air physics ({@link BridgeMath#fly}), and how
 * many ticks are left before they pass the height that kills you. A fall that comes down on anything first is no void
 * fall: any collision shape counts, so slabs, stairs, carpet, farmland, chests and beds do, and water does too.
 */
public final class VoidFall {
    private VoidFall() {
    }

    /** Ground a pearl may land you on: a solid top at block (x, y, z) with two free blocks above it. */
    public interface Ground {
        /** What {@link #next} says for a column with nothing in it. */
        int NONE = Integer.MIN_VALUE;

        boolean standable(int x, int y, int z);

        /** The highest standable block of the column at or below {@code fromY}, not under {@code toY}, or NONE. */
        default int next(int x, int z, int fromY, int toY) {
            for (int y = fromY; y >= toY; y--) {
                if (standable(x, y, z)) return y;
            }
            return NONE;
        }
    }

    /**
     * A void fall: {@code ticksToVoid} is the first tick the feet are below the kill height; {@code path[t]} is where
     * the feet are after {@code t} ticks as {x, y, z}, the start first.
     */
    public record Result(int ticksToVoid, double[][] path) {
    }

    /**
     * The fall of this body with its own push (the keys it holds, or none) until the feet pass {@code killY}. Null when
     * it comes down on something above that height first, or is still falling after {@code maxTicks}.
     */
    public static Result forecast(BridgeMath.Body b, ClutchMath.Floor floor, double killY, int maxTicks) {
        int ticks = ticksTo(b, killY, maxTicks);
        if (ticks < 0) return null;
        BridgeMath.Flight f = BridgeMath.fly(b, world(floor, killY), List.of(), ticks);
        return f.touch() >= 0 ? null : new Result(ticks, f.path());
    }

    /** Whether pushing back the way you came, at {@code air} a tick, would still bring the fall down on something. */
    public static boolean steersBack(BridgeMath.Body b, ClutchMath.Floor floor, double killY, int maxTicks,
                                     double air) {
        int ticks = ticksTo(b, killY, maxTicks);
        return ticks < 0 || BridgeMath.steerBack(b, world(floor, killY), ticks, air, air).touch() >= 0;
    }

    /** Ticks until the feet are below {@code killY} with nothing in the way, or -1 if not within {@code maxTicks}. */
    private static int ticksTo(BridgeMath.Body b, double killY, int maxTicks) {
        double y = b.y(), vy = b.vy();
        for (int tick = 1; tick <= maxTicks; tick++) {
            y += vy;
            vy = (vy - b.gravity()) * BridgeMath.DRAG;
            if (y < killY) return tick;
        }
        return -1;
    }

    /** The world as a falling body meets it: only its floors, and none that lie below the kill height. */
    static BridgeMath.World world(ClutchMath.Floor floor, double killY) {
        return new BridgeMath.World() {
            @Override
            public boolean empty(int x, int y, int z) {
                return false;
            }

            @Override
            public boolean support(int x, int y, int z) {
                return false;
            }

            @Override
            public double floor(double minX, double minZ, double maxX, double maxZ, double fromY, double toY) {
                double top = floor.below(minX, minZ, maxX, maxZ, fromY, toY);
                return top < killY ? Double.NEGATIVE_INFINITY : top;
            }
        };
    }
}
