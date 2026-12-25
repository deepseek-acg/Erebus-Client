package dev.erebus.client.module.combat.trap;

/**
 * The judgement behind Auto Web, Auto Lava and Anti Fire, kept apart from the game so it can be tested: how likely a
 * block placed in a cell catches someone, and whether now is a good moment for it.
 */
public final class TrapMath {
    private TrapMath() {
    }

    /** Half the width of a player's body. */
    public static final double HALF_WIDTH = 0.3;
    /** How far a player's speed may wander per tick of lead, in blocks per tick, at a standstill and per block/tick. */
    public static final double DRIFT_BASE = 0.03, DRIFT_PER_SPEED = 0.45;
    /** Ticks a walking player keeps their speed before the prediction stops moving them: they turn or stop by then. */
    public static final int COAST_TICKS = 10;

    /** Weights of the 5×5 spread of speeds tried around the measured one, from -1 to 1 on each axis. */
    private static final double[] SPREAD = {-1, -0.5, 0, 0.5, 1};

    /**
     * The chance a body {@code halfWidth} wide, at ({@code x}, {@code z}) moving ({@code vx}, {@code vz}) blocks per
     * tick, overlaps the cell at ({@code cellX}, {@code cellZ}) at some tick from {@code lead} to
     * {@code lead + window}: when the block is in place, or in the few ticks after, as it walks in.
     *
     * <p>The speed is not trusted as it is: a spread of speeds around it, wider the faster and the further ahead, is
     * tried and weighted like a bell curve, so a player standing still in the cell is near certain and one sprinting
     * past it is a long shot.
     */
    public static double chance(double x, double z, double vx, double vz, double halfWidth,
                                int cellX, int cellZ, int lead, int window) {
        double speed = Math.hypot(vx, vz);
        double drift = DRIFT_BASE + DRIFT_PER_SPEED * speed;
        double reach = 0.5 + halfWidth - 1e-3;
        double cx = cellX + 0.5, cz = cellZ + 0.5;
        double total = 0, hit = 0;
        for (double a : SPREAD) {
            for (double b : SPREAD) {
                double w = Math.exp(-2 * (a * a + b * b));
                total += w;
                double sx = vx + drift * a, sz = vz + drift * b;
                for (int t = lead; t <= lead + window; t++) {
                    int moving = Math.min(t, COAST_TICKS);
                    double px = x + sx * moving, pz = z + sz * moving;
                    if (Math.abs(px - cx) < reach && Math.abs(pz - cz) < reach) {
                        hit += w;
                        break;
                    }
                }
            }
        }
        return total == 0 ? 0 : hit / total;
    }

    /**
     * Ticks until a placed block is in the world where the opponent is: the turn to it at the given speed, the trip of
     * the click to the server and the opponent's own lag behind what you see (both half the ping, so the whole ping),
     * and the interpolation the game shows other players with.
     */
    public static int leadTicks(double turnDegrees, double degreesPerSecond, double pingMs) {
        double turn = degreesPerSecond <= 0 ? 0 : turnDegrees / degreesPerSecond * 20;
        return (int) Math.ceil(turn + pingMs / 50 + 2);
    }

    /** How much a cell's distance from you counts when choosing between likely ones. */
    public static final double GAP_WEIGHT = 0.12;
    /** Distance from you past which a cell is no better for being further, in blocks: out of a hit's reach. */
    public static final double GAP_ENOUGH = 3;

    /**
     * How good a likely cell is: its chance, plus a little for every block it is from you up to a hit's reach (an
     * opponent stuck there can't hit you, and lava there won't reach you), less a little for the cell over their feet.
     */
    public static double preference(double chance, double gap, int aboveFeet) {
        return chance + GAP_WEIGHT * Math.min(gap, GAP_ENOUGH) / GAP_ENOUGH - 0.01 * aboveFeet;
    }

    /** How fast someone closes in on you, in blocks per tick: their speed along the line from them to you. */
    public static double closing(double dx, double dz, double vx, double vz) {
        double d = Math.hypot(dx, dz);
        if (d < 1e-6) return 0;
        return (vx * dx + vz * dz) / d;
    }

    /** Whether you move away from someone: your speed along the line from them to you, past {@code min}. */
    public static boolean retreating(double awayX, double awayZ, double vx, double vz, double min) {
        return closing(awayX, awayZ, vx, vz) > min;
    }

    /** Whether an opponent rushing at you is far enough off to place in front of: inside reach, outside a hit. */
    public static boolean rushing(double distance, double closing, double minClosing, double maxDistance) {
        return closing >= minClosing && distance >= 2.2 && distance <= maxDistance;
    }

    /** Whether you are ahead on health by at least {@code margin}, counting absorption on both sides. */
    public static boolean ahead(double yours, double theirs, double margin) {
        return yours - theirs >= margin;
    }

    /**
     * Whether you are in the middle of a combo: you hit them in the last {@code window} ticks and they haven't hit you
     * since. Ticks are the client's own count; -1 or older for never.
     */
    public static boolean comboing(int now, int lastHit, int lastHurt, int window) {
        return now - lastHit <= window && lastHurt < lastHit;
    }

    /**
     * How far from you lava has to go: {@code keep} blocks on flat ground, a block more for every block it sits above
     * your feet (it runs down to you), and half as far again where it spreads further and faster (the Nether).
     */
    public static double lavaKeep(double keep, int aboveYourFeet, boolean fastLava) {
        double d = keep + Math.max(0, aboveYourFeet);
        return fastLava ? d * 1.5 : d;
    }

    /** The distance from a point to the nearest point of a block cell, flat (x and z only). */
    public static double flatDistance(double x, double z, int cellX, int cellZ) {
        double dx = Math.max(0, Math.max(cellX - x, x - (cellX + 1)));
        double dz = Math.max(0, Math.max(cellZ - z, z - (cellZ + 1)));
        return Math.hypot(dx, dz);
    }
}
