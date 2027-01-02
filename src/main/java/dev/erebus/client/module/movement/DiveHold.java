package dev.erebus.client.module.movement;

/**
 * Whether a fall can still end in a mace smash, which {@link AutoClutch} stands aside for. A smash resets the fall, so
 * a dive that gets there needs no saving, and one that can't is saved however hard the player is trying: what they look
 * at and click on says what they want, not whether the fall gets there. So both are asked, and the fall decides.
 *
 * <p>Kept apart from the module, and without a game, so it is tested.
 */
public final class DiveHold {
    /**
     * The share of the steering left that a smash may still take, on top of the keys held now, and be the player's: half
     * of it leaves them room to be a little late or a little off. Above it the catch only waits for its last moment.
     */
    public static final double EASY = 0.5;
    /** The fall a smash needs (MaceItem.canSmashAttack), and a little. */
    private static final double SMASH_FALL = 1.51;
    /** Ticks an opponent's walk is carried on for: past it they have turned, or stopped. */
    private static final int WALK_TICKS = 20;
    /** Ticks of a fall looked at: past the ground from any height you see. */
    private static final int HORIZON = 200;
    private static final double DRAG = 0.98;

    private DiveHold() {
    }

    /**
     * A fall from here.
     *
     * @param x      the eye
     * @param vx     the movement, blocks a tick
     * @param fallen the fall distance the server has so far
     * @param land   the eye's height when the feet are on the ground
     * @param pushX  what the movement keys held now add each tick
     */
    public record Fall(double x, double y, double z, double vx, double vy, double vz, double gravity, double fallen,
                       double land, double pushX, double pushZ) {
    }

    /** Someone to hit: the middle of their feet, half their width, their height, and their walk in blocks a tick. */
    public record Mark(double x, double y, double z, double half, double height, double vx, double vz) {
    }

    /** Whether nothing solid is between an eye here and the opponent. */
    public interface Sight {
        boolean clear(double x, double y, double z);
    }

    /**
     * How much of the steering left a smash on them takes: 0 when the fall passes in reach of them as it is going, 1
     * when it needs every tick of steering there is, more when it can't get there. Infinity when no tick of it has them
     * in reach at all: under the floor, behind a wall, above it, or before it has fallen far enough for a smash.
     */
    public static double effort(Fall f, Mark o, double reach, Sight sight) {
        double x = f.x(), y = f.y(), z = f.z(), vx = f.vx() + f.pushX(), vy = f.vy(), vz = f.vz() + f.pushZ(), fallen = f.fallen();
        double best = Double.POSITIVE_INFINITY, push = 0, steer = 0;
        for (int t = 0; t < HORIZON && y > f.land() + 1.0E-3; t++) {
            double gap = Math.max(0, Math.max(o.y() - y, y - o.y() - o.height()));
            if (fallen > SMASH_FALL && gap < reach) {
                int walked = Math.min(t, WALK_TICKS);
                double dx = o.x() + o.vx() * walked - x, dz = o.z() + o.vz() * walked - z;
                double side = Math.hypot(dx, dz);
                double off = Math.max(0, side - Math.sqrt(reach * reach - gap * gap) - o.half());
                double effort = off == 0 ? 0 : steer > 0 ? off / steer : Double.POSITIVE_INFINITY;
                if (effort < best && sight.clear(side > 0 ? x + dx / side * off : x, y,
                        side > 0 ? z + dz / side * off : z)) {
                    best = effort;
                }
                if (best == 0) return 0;
            }
            x += vx;
            y += vy;
            z += vz;
            if (vy < 0) fallen -= vy;
            vx = vx * AIR_KEEP + f.pushX();
            vz = vz * AIR_KEEP + f.pushZ();
            vy = (vy - f.gravity()) * DRAG;
            push += AIR_PUSH;
            steer += push;
            push *= AIR_KEEP;
        }
        return best;
    }

    /** Whether the movement keys push ({@code px}, {@code pz}) at someone this far to the side, within 60 degrees. */
    public static boolean towards(double px, double pz, double dx, double dz) {
        double push = Math.hypot(px, pz), side = Math.hypot(dx, dz);
        return push > 1.0E-6 && side > 1.0E-6 && (px * dx + pz * dz) / (push * side) >= 0.5;
    }

    /** What a tick of steering in the air adds to the sideways speed (Player.getFlyingSpeed, sprinting). */
    private static final double AIR_PUSH = 0.026;
    /** How much of the sideways speed a tick in the air keeps. */
    private static final double AIR_KEEP = 0.91;
    /** How far to the side a hit still reaches: an attack's 3 blocks. */
    private static final double STRIKE = 3;

    /** How far to the side steering can take a fall in this many ticks, on top of where it is going. */
    public static double steer(int ticks) {
        double speed = 0, way = 0;
        for (int i = 0; i < ticks; i++) {
            speed += AIR_PUSH;
            way += speed;
            speed *= AIR_KEEP;
        }
        return way;
    }

    /**
     * Whether a fall can still be brought down on someone: {@code side} is how far they are to the side of where it
     * comes level with them, {@code ticks} from now. Where the player looks says nothing about it: high over someone
     * after a smash or a caught pearl they have not turned to them yet.
     */
    public static boolean within(double side, int ticks) {
        return ticks > 0 && side <= steer(ticks) + STRIKE;
    }

    /** Ticks a catch needs besides its turn: for the slot key, a late frame, and a crouch the server has to hear of. */
    public static final int CLICK_SPARE = 3;

    /**
     * How many more ticks a catch can wait when the player may still dive on someone: until the turn to it, taking
     * {@code turn} ticks, and {@link #CLICK_SPARE} are all that is left before its click. 0 is now. Never later than
     * that, so waiting does not cost the save.
     */
    public static int spare(int clickIn, int turn) {
        return Math.max(0, clickIn - turn - CLICK_SPARE);
    }
}
