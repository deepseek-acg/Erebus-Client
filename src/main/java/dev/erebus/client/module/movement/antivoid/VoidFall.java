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
    /** Half sides of rectangles that fill a circle of radius 1. */
    private static final double[][] CIRCLE = {{1, 0}, {0.924, 0.383}, {0.707, 0.707}, {0.383, 0.924}, {0, 1}};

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

    /**
     * The fall when the keys this body holds are let go of after {@code keyTicks} more ticks: what a throw that starts
     * then is made from. Null as for {@link #forecast(BridgeMath.Body, ClutchMath.Floor, double, int)}.
     */
    public static Result forecast(BridgeMath.Body b, int keyTicks, ClutchMath.Floor floor, double killY,
                                  int maxTicks) {
        if (keyTicks <= 0 || b.ax() == 0 && b.az() == 0) {
            return forecast(BridgeMath.coast(b), floor, killY, maxTicks);
        }
        BridgeMath.Flight held = BridgeMath.fly(b, world(floor, killY), List.of(), keyTicks);
        if (held.touch() >= 0) return null;
        double[] at = held.path()[keyTicks], before = held.path()[keyTicks - 1];
        BridgeMath.Body then = new BridgeMath.Body(at[0], at[1], at[2], (at[0] - before[0]) * BridgeMath.AIR_DRAG,
                (at[1] - before[1] - b.gravity()) * BridgeMath.DRAG, (at[2] - before[2]) * BridgeMath.AIR_DRAG,
                b.gravity(), b.halfWidth(), b.height(), b.eye(), b.fallSoFar(), false, b.groundDrag(), 0, 0);
        Result rest = forecast(then, floor, killY, maxTicks - keyTicks);
        if (rest == null) return null;
        double[][] path = new double[keyTicks + rest.path().length][];
        System.arraycopy(held.path(), 0, path, 0, keyTicks);
        System.arraycopy(rest.path(), 0, path, keyTicks, rest.path().length);
        return new Result(keyTicks + rest.ticksToVoid(), path);
    }

    /**
     * Whether any use of the movement keys could still bring this fall down on something: holding them, letting go now
     * or later, pushing back, or anything between. A push of {@code push} a tick, whichever way and for however long,
     * reaches every place inside a circle around the fall without keys, and the circle grows with each tick; so the
     * ground in that circle at the height you pass is all that has to be looked for. Walls in between are not seen.
     */
    public static boolean reaches(BridgeMath.Body b, ClutchMath.Floor floor, double killY, int maxTicks, double push) {
        BridgeMath.World world = world(floor, killY);
        double x = b.x(), y = b.y(), z = b.z(), vx = b.vx(), vy = b.vy(), vz = b.vz();
        double reach = 0, spread = 0;
        for (int tick = 1; tick <= maxTicks; tick++) {
            double to = y + vy;
            if (to < y && inReach(world, x, z, b.halfWidth(), reach, y, to)) return true;
            if (to < killY) return false;
            x += vx;
            y = to;
            z += vz;
            vx *= BridgeMath.AIR_DRAG;
            vz *= BridgeMath.AIR_DRAG;
            vy = (vy - b.gravity()) * BridgeMath.DRAG;
            spread += push;
            reach += spread;
            spread *= BridgeMath.AIR_DRAG;
        }
        return true; // still falling: no void fall
    }

    /** Whether a box this wide, anywhere within {@code reach} of (x, z), comes down on something on this tick. */
    private static boolean inReach(BridgeMath.World world, double x, double z, double half, double reach, double from,
                                   double to) {
        // first the square around the circle, as there is nearly never anything in it, then the circle by the
        // rectangles that fit in it
        if (!meets(world, x, z, half + reach, half + reach, from, to)) return false;
        for (double[] part : CIRCLE) {
            if (meets(world, x, z, half + reach * part[0], half + reach * part[1], from, to)) return true;
        }
        return false;
    }

    private static boolean meets(BridgeMath.World world, double x, double z, double dx, double dz, double from,
                                 double to) {
        return world.floor(x - dx, z - dz, x + dx, z + dz, from, to) >= to;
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
