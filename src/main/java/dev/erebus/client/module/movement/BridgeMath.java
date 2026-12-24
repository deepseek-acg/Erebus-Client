package dev.erebus.client.module.movement;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The geometry of a block clutch: where a player knocked off a bridge goes, which empty cells under that path would
 * catch them, and the shortest run of blocks from something solid out to one of those cells, placed one per tick
 * before the player gets there. Pure, so it can be tested without a game.
 *
 * <p>The flight is vanilla's ({@code LivingEntity.travelInAir}): each tick the input pushes the motion along, the player
 * moves, then gravity comes off the vertical motion and it is scaled by 0.98, and the horizontal motion is scaled by
 * 0.91 in the air, or by the block's slipperiness times 0.91 on the tick that starts on the ground (0.546 on most
 * blocks: the tick a hit lands, the player is still standing).
 *
 * <p>A block can go into a cell only from a face of a block next to it ({@code BlockItem.place} places it on the clicked
 * face), and only while it doesn't overlap the player's hitbox ({@code CollisionGetter.isUnobstructed}). The click is
 * handled before the player's move in a tick ({@code Minecraft.tick}: {@code handleKeybinds} before
 * {@code tickEntities}), so a block placed on tick {@code t} must not overlap the hitbox at {@code path[t]}, and it can
 * already stop the move that takes the player from {@code path[t]} to {@code path[t + 1]}.
 */
public final class BridgeMath {
    private BridgeMath() {
    }

    /** Hitbox height of a standing player. */
    public static final double HEIGHT = 1.8;
    /** Vertical drag ({@code travelInAir}, 0.98F). */
    public static final double DRAG = 0.98;
    /** Horizontal drag in the air (0.91F). */
    public static final double AIR_DRAG = 0.91;
    /**
     * Rounding room for a fall measured against Min fall. The game's fall distance and the forecast's rest of the
     * fall are summed from many small moves, and a drop of exactly Min fall came out a hair short of it: the catch let
     * such a fall go one tick into it, and then picked it up again on the next, while the player fell.
     */
    public static final double FALL_SLACK = 1.0E-3;
    /** The faces of a cube, in the order of the game's {@code Direction}: down, up, north, south, west, east. */
    public static final int[][] FACES = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    /** Whether a fall of this many blocks is one of at least {@code min}: within {@link #FALL_SLACK} of it counts. */
    public static boolean fallsFar(double fall, double min) {
        return fall >= min - FALL_SLACK;
    }

    /** The world as the planner needs it. */
    public interface World {
        /** Whether a block can be placed in this cell: nothing there, or something a placement replaces (grass, snow). */
        boolean empty(int x, int y, int z);

        /** Whether a click on a face of this block places a block next to it: a full block that doesn't open or react. */
        boolean support(int x, int y, int z);

        /**
         * The highest top of anything that stops a fall in the columns under this footprint, at most {@code fromY},
         * searching down past {@code toY}; negative infinity for none (see {@link ClutchMath.Floor}).
         */
        double floor(double minX, double minZ, double maxX, double maxZ, double fromY, double toY);

        /**
         * How far of {@code by} a box {minX, minY, minZ, maxX, maxY, maxZ} gets along an axis (0 x, 1 y, 2 z) before a
         * side or a ceiling stops it. All of it, unless this world knows its walls: a floor is all that most forecasts
         * need.
         */
        default double slide(int axis, double[] box, double by) {
            return by;
        }

        /** The height below which there is nothing to land on, so a flight need not be followed any further. */
        default double bottom() {
            return Double.NEGATIVE_INFINITY;
        }
    }

    /**
     * How far the camera is from clicking a face: the ticks the turn to it takes, or -1 to leave the face out. Only
     * asked about the first block of a run; the turns between the blocks of a run are short and counted by
     * {@link #time}.
     */
    public interface Turn {
        int ticks(int x, int y, int z, int face);
    }

    /**
     * Ticks the simulated mouse takes to bring a turn of {@code angle} degrees within {@code tol} of its target, the
     * way MouseSim.frameDelta moves it: each frame closes {@code 1 - e^(-ease*dt)} of the gap, at least {@code min} and
     * at most {@code max} degrees per second. The frames of one tick compound to {@code 1 - e^(-ease/20)} of the gap
     * per tick at any frame rate; the speed limits add up per tick the same way. The turn is counted until the
     * crosshair is on the face, not on its middle: {@code tol} is how far off the middle that still is.
     *
     * <p>This is the law of a {@code MouseSim.Profile.promptly()} turn. Any other turn also gets the hand's slower
     * start and can land up to two ticks later than this says.
     */
    public static int turnTicks(double angle, double tol, double ease, double min, double max) {
        if (angle <= tol) return 0;
        double close = 1 - Math.exp(-ease / 20.0);
        double gap = angle;
        int ticks = 0;
        while (gap > tol && ticks < 100) {
            gap -= Math.min(gap, Math.min(Math.max(gap * close, min / 20.0), max / 20.0));
            ticks++;
        }
        return ticks;
    }

    /** How far inside a face's edges {@link #nearestOnFace} keeps the aim, so a small miss is still on the face. */
    public static final double FACE_INSET = 0.2;

    /**
     * The point of a block's face nearest where the view already points: where the view ray from {@code eye} along
     * {@code dir} meets the face's plane, kept {@code inset} inside the face's edges. The middle of the face when the
     * ray runs along the plane or away from it. A run's next face is the side of the block just placed, a block nearer
     * than the last face; aimed at its middle, the camera has a long way to go across it and misses the tick it is due.
     */
    public static double[] nearestOnFace(double ex, double ey, double ez, double dx, double dy, double dz, int x, int y,
                                         int z, int face, double inset) {
        int[] n = FACES[face];
        double[] e = {ex, ey, ez};
        double[] d = {dx, dy, dz};
        double[] lo = {x, y, z};
        double[] mid = {x + 0.5 + n[0] * 0.5, y + 0.5 + n[1] * 0.5, z + 0.5 + n[2] * 0.5};
        int axis = n[0] != 0 ? 0 : n[1] != 0 ? 1 : 2;
        if (Math.abs(d[axis]) < 1e-6) return mid;
        double t = (mid[axis] - e[axis]) / d[axis];
        if (t <= 0) return mid;
        double[] at = new double[3];
        for (int i = 0; i < 3; i++) {
            at[i] = i == axis ? mid[axis] : Math.max(lo[i] + inset, Math.min(lo[i] + 1 - inset, e[i] + d[i] * t));
        }
        return at;
    }

    /** A face to click, the eye it is clicked from and how far that reaches. */
    public record Sight(double ex, double ey, double ez, int x, int y, int z, int face, double reach) {
        /** Whether the point a direction from the eye leads to is close enough to click. */
        boolean within(double x, double y, double z) {
            return (x - ex) * (x - ex) + (y - ey) * (y - ey) + (z - ez) * (z - ez) <= reach * reach;
        }
    }

    /** How far inside a face's edges a view must meet it to be left where it is ({@link #steadyView}). */
    public static final double KEEP_INSET = 0.06;

    /** How far inside its edges a view goes to a face whose click is overdue. */
    private static final double LATE_INSET = 0.4;
    /** {@link #KEEP_INSET} for a face still to come, where the eye can be a little off the forecast by then. */
    private static final double AHEAD_INSET = 0.08;

    /** Whether a view along (dx, dy, dz) meets the sight's face from outside, {@code inset} in, and in reach. */
    public static boolean onFace(Sight s, double dx, double dy, double dz, double inset) {
        return onFace(s, dx, dy, dz, inset, inset);
    }

    /** {@link #onFace} with a margin of its own, {@code upright}, at the top and bottom of a side face. */
    private static boolean onFace(Sight s, double dx, double dy, double dz, double inset, double upright) {
        int[] n = FACES[s.face()];
        if (dx * n[0] + dy * n[1] + dz * n[2] > -1e-6) return false;
        double[] e = {s.ex(), s.ey(), s.ez()}, d = {dx, dy, dz}, lo = {s.x(), s.y(), s.z()};
        int axis = n[0] != 0 ? 0 : n[1] != 0 ? 1 : 2;
        double t = (lo[axis] + 0.5 + n[axis] * 0.5 - e[axis]) / d[axis];
        if (t <= 0) return false;
        for (int i = 0; i < 3; i++) {
            double at = e[i] + d[i] * t - lo[i];
            double in = i == 1 || axis == 1 ? upright : inset;
            if (i != axis && (at < in || at > 1 - in)) return false;
        }
        return s.within(e[0] + d[0] * t, e[1] + d[1] * t, e[2] + d[2] * t);
    }

    /**
     * The point of a sight's face to aim at from a view, as {@link #nearestOnFace}; the point nearest the eye where
     * that one is too far to click. A block goes in from the moment any of its face is in reach, and aimed at the
     * middle of a face on the far side of a gap the click missed for as long as only its near edge was.
     */
    private static double[] aimPoint(Sight s, double dx, double dy, double dz, double inset) {
        double[] at = nearestOnFace(s.ex(), s.ey(), s.ez(), dx, dy, dz, s.x(), s.y(), s.z(), s.face(), inset);
        return s.within(at[0], at[1], at[2]) ? at : closest(s.ex(), s.ey(), s.ez(), s.x(), s.y(), s.z(), s.face());
    }

    /** The point of a face nearest an eye, {@link #KEEP_INSET} inside its edges: the easiest one to reach. */
    private static double[] closest(double ex, double ey, double ez, int x, int y, int z, int face) {
        int[] n = FACES[face];
        double[] e = {ex, ey, ez}, lo = {x, y, z}, at = new double[3];
        for (int i = 0; i < 3; i++) {
            at[i] = n[i] != 0 ? lo[i] + 0.5 + n[i] * 0.5 : clamp(e[i], lo[i] + KEEP_INSET, lo[i] + 1 - KEEP_INSET);
        }
        return at;
    }

    /**
     * The direction to look in for the first of these faces, with as few moves of the camera as the run allows. The
     * view stays as it is when it meets that face anyway. When it has to move it goes to where it also meets the faces
     * after it, as many in a row as it can, and of those the nearest. Aimed at the nearest point of each face in turn, the
     * pitch shifted by a few degrees for every block of a run.
     *
     * @param dx      the view as it is, a unit vector (with dy, dz)
     * @param maxTurn the furthest it may turn for the faces after the first, in degrees: what there is time for
     * @param late    whether the first face's click is overdue: the face slides out of view by a good part of its
     *                height every tick then, so the view goes well inside it, not just past its edge
     */
    public static double[] steadyView(List<Sight> run, double dx, double dy, double dz, double maxTurn, boolean late) {
        Sight first = run.get(0);
        if (onFace(first, dx, dy, dz, late ? FACE_INSET : KEEP_INSET)) return new double[]{dx, dy, dz};
        double[] near = aimPoint(first, dx, dy, dz, late ? LATE_INSET : FACE_INSET);
        double[] best = unit(near[0] - first.ex(), near[1] - first.ey(), near[2] - first.ez());
        int most = ahead(run, best);
        double least = 0;
        if (late || most == run.size() - 1) return best;
        for (double[] to : views(first, 12, FACE_INSET, FACE_INSET)) {
            double cos = Math.max(-1, Math.min(1, to[0] * dx + to[1] * dy + to[2] * dz));
            double turn = Math.toDegrees(Math.acos(cos));
            int count = ahead(run, to);
            if (turn > maxTurn || count < most || count == most && (least == 0 || turn >= least)) continue;
            most = count;
            least = turn;
            best = to;
        }
        return best;
    }

    /**
     * Directions from a sight's eye all over its face as far as it can be reached, {@code inset} in from its edges and
     * {@code upright} from the top and bottom of a side face.
     */
    private static List<double[]> views(Sight s, int cells, double inset, double upright) {
        int[] n = FACES[s.face()];
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i <= cells; i++) {
            for (int j = 0; j <= cells; j++) {
                double in = n[1] != 0 ? upright : inset;
                double u = in + (1 - 2 * in) * i / cells;
                double v = upright + (1 - 2 * upright) * j / cells;
                double x = n[0] != 0 ? 0.5 + n[0] * 0.5 : u, z = n[2] != 0 ? 0.5 + n[2] * 0.5 : n[0] != 0 ? u : v;
                double y = n[1] != 0 ? 0.5 + n[1] * 0.5 : v;
                if (!s.within(s.x() + x, s.y() + y, s.z() + z)) continue;
                out.add(unit(s.x() + x - s.ex(), s.y() + y - s.ey(), s.z() + z - s.ez()));
            }
        }
        return out;
    }

    /**
     * How far inside the sides of a face {@link #bridgingView} goes. Your motion runs along the view, so little margin
     * is needed there, and nearly above the face the yaw swings by 45 degrees and more for a tenth of a block sideways.
     */
    private static final double SIDE_INSET = 0.12;

    /** The degrees off the line back that {@link #bridgingView} accepts for a view to meet one more face of the run. */
    private static final double AHEAD_WORTH = 8;

    /**
     * What a degree of pitch counts for in {@link #bridgingView}, next to one of yaw. Taking the nearest view that will
     * do made a small move of nearly every block; once the view has to move, a longer one that lasts is better.
     */
    private static final double NEARER = 0.25;

    /** The degrees off that a view at the top or bottom of the face counts for, against one through its middle. */
    private static final double OFF_MIDDLE = 8;

    /**
     * {@link #steadyView} while you go on over the edge of your own accord: the view keeps to {@code backYaw}, straight
     * back along the way you go, and only its pitch follows the blocks, as when bridging by hand. Looking nearly
     * straight down, the nearest view that meets a face can be half a turn of yaw away though it is only a few degrees
     * off, and the screen spins by all of it; and with the yaw off that line the movement keys, 45 degrees apart, no
     * longer push the way you go, so you drift sideways and the view has to follow. The yaw leaves the line only for
     * a face it can't meet from there, by as little as does, or by a few degrees to meet the faces after it as well.
     */
    static double[] bridgingView(List<Sight> run, double dx, double dy, double dz, double maxTurn, boolean late,
                                 double backYaw) {
        Sight first = run.get(0);
        if (onFace(first, dx, dy, dz, late ? FACE_INSET : KEEP_INSET)) return new double[]{dx, dy, dz};
        double inset = late ? LATE_INSET : FACE_INSET;
        double pitch = Math.toDegrees(-Math.asin(Math.max(-1, Math.min(1, dy))));
        double[] best = null;
        double least = Double.MAX_VALUE;
        List<double[]> views = views(first, 12, SIDE_INSET, inset);
        // in steps fine enough for a face seen from nearly above, which is a fraction of a degree high from there
        for (double down = 30; down < 90; down += 0.05) {
            double[] to = direction(backYaw, down);
            if (onFace(first, to[0], to[1], to[2], SIDE_INSET, inset)) views.add(to);
        }
        for (double[] to : views) {
            if (angle(dx, dy, dz, to) > maxTurn) continue;
            double yaw = Math.toDegrees(Math.atan2(-to[0], to[2]));
            double turn = Math.toDegrees(-Math.asin(to[1])) - pitch;
            double cost = Math.hypot(Math.IEEEremainder(yaw - backYaw, 360), turn * NEARER);
            // overdue, only the face itself matters
            if (!late) cost += OFF_MIDDLE * offMiddle(first, to) - AHEAD_WORTH * ahead(run, to);
            if (cost >= least) continue;
            least = cost;
            best = to;
        }
        // no time for any of that: the nearest way onto the face
        return best != null ? best : steadyView(run, dx, dy, dz, maxTurn, late);
    }

    /** How far up or down from the middle of a side face a view meets it: 0 to 0.5 (0 for a top or bottom face). */
    private static double offMiddle(Sight s, double[] to) {
        int[] n = FACES[s.face()];
        if (n[1] != 0) return 0;
        double t = n[0] != 0 ? (s.x() + 0.5 + n[0] * 0.5 - s.ex()) / to[0]
                : (s.z() + 0.5 + n[2] * 0.5 - s.ez()) / to[2];
        return Math.min(0.5, Math.abs(s.ey() + to[1] * t - s.y() - 0.5));
    }

    /**
     * Whether a view from this eye crosses a block at all, on any side and with anything in between: what Grim asks of
     * the view it has when a block comes in against {@code (x, y, z)}.
     */
    static boolean crosses(double ex, double ey, double ez, double[] view, int x, int y, int z, double reach) {
        double[] e = {ex, ey, ez}, lo = {x, y, z};
        double in = 0, out = reach;
        for (int i = 0; i < 3; i++) {
            double a = (lo[i] - e[i]) / view[i], b = (lo[i] + 1 - e[i]) / view[i];
            if (Math.abs(view[i]) < 1e-9) {
                if (e[i] < lo[i] || e[i] > lo[i] + 1) return false;
                continue;
            }
            in = Math.max(in, Math.min(a, b));
            out = Math.min(out, Math.max(a, b));
        }
        return in <= out;
    }

    /** The unit vector a yaw and a pitch look along, in degrees. */
    static double[] direction(double yaw, double pitch) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch), flat = Math.cos(p);
        return new double[]{-Math.sin(y) * flat, -Math.sin(p), Math.cos(y) * flat};
    }

    /** The angle between a direction and another, in degrees. */
    private static double angle(double dx, double dy, double dz, double[] to) {
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, to[0] * dx + to[1] * dy + to[2] * dz))));
    }

    /** How many of the faces after the first a view meets, in a row. */
    private static int ahead(List<Sight> run, double[] to) {
        int n = 0;
        while (n + 1 < run.size() && onFace(run.get(n + 1), to[0], to[1], to[2], AHEAD_INSET)) n++;
        return n;
    }

    private static double[] unit(double x, double y, double z) {
        double len = Math.max(1e-9, Math.sqrt(x * x + y * y + z * z));
        return new double[]{x / len, y / len, z / len};
    }

    /**
     * Where the player is and how they move: {@code ax} and {@code az} are the push of the movement keys in the air,
     * and {@code keys} the ticks they are held on for.
     */
    public record Body(double x, double y, double z, double vx, double vy, double vz, double gravity, double halfWidth,
                       double height, double eye, double fallSoFar, boolean onGround, double groundDrag, double ax,
                       double az, int keys) {
        /** With the keys held on. */
        public Body(double x, double y, double z, double vx, double vy, double vz, double gravity, double halfWidth,
                    double height, double eye, double fallSoFar, boolean onGround, double groundDrag, double ax,
                    double az) {
            this(x, y, z, vx, vy, vz, gravity, halfWidth, height, eye, fallSoFar, onGround, groundDrag, ax, az,
                    Integer.MAX_VALUE);
        }

        /** The same with the keys let go of after that many ticks. */
        Body letGoAfter(int ticks) {
            return new Body(x, y, z, vx, vy, vz, gravity, halfWidth, height, eye, fallSoFar, onGround, groundDrag, ax,
                    az, ticks);
        }
    }

    /**
     * A flight: the feet at each tick, the tick the player stands still on (-1: not in time), the longest fall of any of
     * its landings (each is counted on its own; with no landing, what is fallen so far), and the first tick that touches
     * down (-1: none).
     */
    public record Flight(double[][] path, int land, double fall, int touch) {
        public boolean lands() {
            return land >= 0;
        }

        public double[] at(int tick) {
            return path[Math.min(tick, path.length - 1)];
        }
    }

    /** One block of a run: the cell it goes in, the block it is placed on, the face of that block, and the tick. */
    public record Step(int x, int y, int z, int sx, int sy, int sz, int face, int tick) {
        Step at(int tick) {
            return new Step(x, y, z, sx, sy, sz, face, tick);
        }
    }

    /** A run of blocks to place, first one first, and the flight that ends on it. */
    public record Plan(List<Step> steps, Flight flight) {
        public Step first() {
            return steps.get(0);
        }
    }

    /**
     * Follows the player for up to {@code maxTicks}: through the air, onto the world's floor or any of {@code placed}
     * that is there by then, and along the ground after (a knock off a bridge often lands still moving outwards, or
     * starts as a slide along the bridge), until the player stops or is in the air again over nothing.
     *
     * <p>As {@code Entity.collide} does, the vertical part of each move is taken first with the hitbox where it was, so
     * a player sliding off an edge stays up on the tick they move off it and drops from the next. The body's input
     * ({@code ax, az}) pushes while in the air, until the first landing. In a world that knows its walls
     * ({@link World#slide}) they stop the player as well.
     */
    public static Flight fly(Body b, World w, List<Step> placed, int maxTicks) {
        return fly(b, w, placed, maxTicks, b.keys(), 0, 0, 0, 0);
    }

    /** The flight when the keys behind the body's input are let go of after {@code keyTicks} ticks. */
    public static Flight fly(Body b, World w, int maxTicks, int keyTicks) {
        return fly(b, w, List.of(), maxTicks, keyTicks, 0, 0, 0, 0);
    }

    /**
     * The flight if the player steered back the way they came from now on: pushing against their sideways motion until
     * it has turned round, with the air's push ({@code air}) while in the air and the ground's ({@code ground}, much
     * more) while on it. Nothing else they could press does better against a fall off an edge, so while this lands
     * safely the fall is still theirs to stop. The body's own input is left out: they would be pressing this instead.
     */
    public static Flight steerBack(Body b, World w, int maxTicks, double air, double ground) {
        double h = Math.sqrt(b.vx() * b.vx() + b.vz() * b.vz());
        Body coast = new Body(b.x(), b.y(), b.z(), b.vx(), b.vy(), b.vz(), b.gravity(), b.halfWidth(), b.height(), b.eye(),
                b.fallSoFar(), b.onGround(), b.groundDrag(), 0, 0);
        if (h < 1.0E-4) return fly(coast, w, List.of(), maxTicks);
        return fly(coast, w, List.of(), maxTicks, 0, -b.vx() / h, -b.vz() / h, air, ground);
    }

    private static Flight fly(Body b, World w, List<Step> placed, int maxTicks, int keyTicks, double ux, double uz,
                              double air, double ground0) {
        double[][] path = new double[maxTicks + 1][];
        double x = b.x(), y = b.y(), z = b.z(), vx = b.vx(), vy = b.vy(), vz = b.vz();
        path[0] = new double[]{x, y, z};
        double fall = b.fallSoFar(), worst = 0;
        double hw = b.halfWidth();
        boolean ground = b.onGround();
        int touch = -1;
        for (int i = 1; i <= maxTicks; i++) {
            // the ticks that start on the ground take its slipperiness: the block's under the player now, the usual
            // 0.6 elsewhere (travelInAir); the air's 0.91 otherwise
            double drag = ground ? (i == 1 ? b.groundDrag() : GROUND_DRAG) : AIR_DRAG;
            // the keys held now push while in the air: once down, nobody holds them on forever
            if (!ground && i <= keyTicks) {
                vx += b.ax();
                vz += b.az();
            }
            if (vx * ux + vz * uz < 0) { // still moving the way the steering pushes against
                double push = ground ? ground0 : air;
                vx += ux * push;
                vz += uz * push;
            }
            double ny = y + vy;
            boolean down = false;
            if (vy < 0) {
                double top = w.floor(x - hw, z - hw, x + hw, z + hw, y, ny);
                // the move of tick i - 1 already stops on a block placed on that tick
                top = Math.max(top, placedTop(placed, i - 1, x - hw, z - hw, x + hw, z + hw, y, ny));
                if (top != Double.NEGATIVE_INFINITY && top >= ny) {
                    fall += y - top;
                    worst = Math.max(worst, fall);
                    fall = 0;
                    ny = top;
                    vy = 0;
                    down = true;
                    if (touch < 0) touch = i;
                } else {
                    fall += y - ny; // only the way down counts (Entity.checkFallDamage)
                }
            } else if (vy > 0) {
                double up = w.slide(1, box(x, y, z, hw, b.height()), vy);
                if (up < vy) {
                    ny = y + up;
                    vy = 0;
                }
            }
            y = ny;
            // sideways the longer way first, as Direction.axisStepOrder has it; a wall takes the speed into it
            boolean zFirst = Math.abs(vx) < Math.abs(vz);
            for (int part = 0; part < 2; part++) {
                if (zFirst == (part == 0)) {
                    double to = vz == 0 ? 0 : w.slide(2, box(x, y, z, hw, b.height()), vz);
                    z += to;
                    if (to != vz) vz = 0;
                } else {
                    double to = vx == 0 ? 0 : w.slide(0, box(x, y, z, hw, b.height()), vx);
                    x += to;
                    if (to != vx) vx = 0;
                }
            }
            path[i] = new double[]{x, y, z};
            if (vy < 0 && y < w.bottom()) {
                return new Flight(java.util.Arrays.copyOf(path, i + 1), -1, Math.max(worst, fall), touch);
            }
            vx *= drag;
            vz *= drag;
            vy = (vy - b.gravity()) * DRAG;
            ground = down;
            // standing still: the game zeroes motion this small (LivingEntity.aiStep)
            if (ground && Math.abs(vx) < 0.003 && Math.abs(vz) < 0.003) {
                double[][] used = new double[i + 1][];
                System.arraycopy(path, 0, used, 0, i + 1);
                return new Flight(used, i, worst, touch);
            }
        }
        return new Flight(path, -1, Math.max(worst, fall), touch);
    }

    /** The hitbox with the feet at (x, y, z), as {minX, minY, minZ, maxX, maxY, maxZ}. */
    private static double[] box(double x, double y, double z, double hw, double height) {
        return new double[]{x - hw, y, z - hw, x + hw, y + height, z + hw};
    }

    private static double placedTop(List<Step> placed, int byTick, double minX, double minZ, double maxX, double maxZ,
                                    double fromY, double toY) {
        double best = Double.NEGATIVE_INFINITY;
        for (Step s : placed) {
            if (s.tick() > byTick) continue;
            double top = s.y() + 1;
            if (top > fromY + 1.0E-6 || top < toY - 1) continue;
            if (maxX <= s.x() + 1.0E-7 || minX >= s.x() + 1 || maxZ <= s.z() + 1.0E-7 || minZ >= s.z() + 1) continue;
            best = Math.max(best, top);
        }
        return best;
    }

    /**
     * The best run of at most {@code maxBlocks} that catches the player with a fall under {@code okFall}. A run that
     * leaves {@link #FAIR_MARGIN} to spare beats any run that doesn't, however many blocks it takes, since a landing
     * short of that is one the player can step or slide off; of those, more room up to {@link #GOOD_MARGIN},
     * the fewest blocks and the shortest fall (see {@link #LOWER}), then the earliest landing. With none that good, the one that leaves the most room. Null if no
     * run lands.
     *
     * @param horizon how many ticks of the flight to look for cells under
     * @param reach   block reach from the eye, to the nearest point of the face each block is clicked on
     */
    public static Plan plan(Body b, World w, Turn turn, int maxBlocks, double okFall, double reach, int horizon, int maxTicks) {
        return plan(b, w, turn, maxBlocks, okFall, reach, horizon, maxTicks, false, Double.NaN);
    }

    /**
     * {@link #plan(Body, World, Turn, int, double, double, int, int)}, and with {@code spare} up to {@link #MAX_SPARES}
     * blocks more where the best run leaves less than {@link #GOOD_MARGIN} to spare (see {@link #widen}).
     */
    public static Plan plan(Body b, World w, Turn turn, int maxBlocks, double okFall, double reach, int horizon, int maxTicks,
                            boolean spare) {
        return plan(b, w, turn, maxBlocks, okFall, reach, horizon, maxTicks, spare, Double.NaN);
    }

    /**
     * How far above the take-off a step may be and still count as the same level: a little over a block boundary for
     * floating-point noise from the step itself. A take-off on a slab is at 64.5, so a block top at 65 is still above it.
     */
    public static final double REST_EPS = 0.05;

    /**
     * Whether this tick is the first one off the ground after standing on it, going up: a jump (the game's own, a
     * buffered one, or a wind charge jump) whose key press may have been missed. A landing is the other way round, a
     * knock is caught as a knock, and water, lava, a ladder and a vehicle are not a jump off an edge. The velocity is
     * the one the game left at the end of the tick that started on the ground: 0.3332 up after a plain jump.
     */
    static boolean tookOff(boolean leftGround, double vy, boolean knocked, boolean inWater, boolean inLava,
                           boolean onClimbable, boolean passenger) {
        return leftGround && !knocked && vy > 0.02 && !inWater && !inLava && !onClimbable && !passenger;
    }

    /** How far below the height the player left the ground a lower step may be: one block, with a little room. */
    public static final double STEP_DOWN = 1.05;

    /**
     * Whether the player is only stepping down a block: off the ground, no more than one step below the height they
     * left it at, with a floor within that step under their hitbox. Walking down stairs, or off one block onto the next
     * step, is their own movement and not a fall to catch. A jump has risen above its take-off height, and a walk or
     * jump off a bridge over the void has nothing below it within that step, so neither is held back by this.
     */
    public static boolean stepsDown(Body b, World w, double takeOffY) {
        if (b.onGround() || Double.isNaN(takeOffY)) return false;
        double drop = takeOffY - b.y();
        if (drop < -0.05 || drop > STEP_DOWN) return false;
        double hw = b.halfWidth();
        double top = w.floor(b.x() - hw, b.z() - hw, b.x() + hw, b.z() + hw, b.y(), takeOffY - STEP_DOWN);
        return top != Double.NEGATIVE_INFINITY && top < takeOffY - 0.05;
    }

    /**
     * Whether a fall of your own is still only walking, so it must not be caught yet: on the ground (no fall has begun),
     * or off it but only stepping down within one block ({@link #stepsDown}). A leap is never held back here: a jump
     * off an edge is caught at take-off when its arc comes down in the void.
     */
    public static boolean ownFallIsWalked(boolean onGround, boolean leap, Body b, World w, double takeOffY) {
        return !leap && (onGround || stepsDown(b, w, takeOffY));
    }

    /**
     * Whether a landing is so far below where you left the ground that it is no better than the void: from the fall
     * that would kill you ({@code deadly}), or half of it once you are {@code bridging}, so that a pit whose floor
     * rises and falls doesn't let go of you halfway over; never less than Min fall. It goes by the drop and not by the
     * fall: a wind charge or a Wind Burst throws you as high above the ground you come back down to. {@code NaN} for
     * no take-off.
     */
    static boolean deepDrop(double takeOffY, double landY, double deadly, double minFall, boolean bridging) {
        return takeOffY - landY >= Math.max(minFall, bridging ? deadly / 2 : deadly); // false for NaN
    }

    /** The body with nothing pressed: the flight once the movement keys are let go. */
    public static Body coast(Body b) {
        if (b.ax() == 0 && b.az() == 0) return b;
        return new Body(b.x(), b.y(), b.z(), b.vx(), b.vy(), b.vz(), b.gravity(), b.halfWidth(), b.height(),
                b.eye(), b.fallSoFar(), b.onGround(), b.groundDrag(), 0, 0);
    }

    /**
     * The body a catch plans for: the coast when it lets the movement keys go (Let go of movement), else the real one,
     * which goes on with the push of the keys held.
     */
    public static Body catchBody(Body real, boolean letGo) {
        return letGo ? coast(real) : real;
    }

    /**
     * {@link #plan(Body, World, Turn, int, double, double, int, int, boolean)}, with no run whose blocks or landing are
     * above {@code takeOffY} (the feet height the player left the ground at). A run above it is often already below the
     * player by the time its first block can go in, so it is too high to land on; if no run at or below it can be timed
     * the plan is null. {@code NaN} for no such height.
     */
    public static Plan plan(Body b, World w, Turn turn, int maxBlocks, double okFall, double reach, int horizon, int maxTicks,
                            boolean spare, double takeOffY) {
        return plan(b, w, turn, maxBlocks, okFall, reach, horizon, maxTicks, spare, takeOffY, null);
    }

    /**
     * {@link #plan(Body, World, Turn, int, double, double, int, int, boolean, double)}, counting into {@code stats}
     * (when not null) why each cell and run was left out, for Block Clutch's catch log.
     */
    public static Plan plan(Body b, World w, Turn turn, int maxBlocks, double okFall, double reach, int horizon,
                            int maxTicks, boolean spare, double takeOffY, Stats stats) {
        Flight now = fly(b, w, List.of(), maxTicks);
        Plan best = null;
        double bestScore = Double.MAX_VALUE;
        Memo turns = new Memo(stats);
        // a block whose top is already lower than a safe fall from where the player is cannot land them safely
        double lowestTop = b.y() + b.fallSoFar() - okFall;
        Set<Long> cells = catchCells(b, w, now, horizon);
        if (stats != null) stats.cells = cells.size();
        for (long cell : cells) {
            int cx = unpackX(cell), cy = unpackY(cell), cz = unpackZ(cell);
            if (cy + 1 <= lowestTop) {
                if (stats != null) stats.tooLow++;
                continue;
            }
            List<List<int[]>> found = runs(w, cx, cy, cz, maxBlocks);
            if (stats != null && found.isEmpty()) stats.noRun++;
            for (List<int[]> run : found) {
                Plan p = consider(run, b, w, turn, turns, okFall, reach, maxTicks, takeOffY, now);
                if (p != null) {
                    double score = score(p, b, w);
                    if (score < bestScore) {
                        bestScore = score;
                        best = p;
                    }
                }
                // the shortest run can stop just short of where the slide after the landing ends, or leave too little
                // room there: the same run, a block or two longer, is one of its own to choose from
                if (p == null ? !turns.edge : !spare || margin(p.flight(), b, w, p.steps()) >= GOOD_MARGIN) continue;
                for (List<int[]> longer : longer(run, b, w, maxBlocks)) {
                    Plan q = consider(longer, b, w, turn, turns, okFall, reach, maxTicks, takeOffY, now);
                    if (q == null || tooLate(q)) continue;
                    double score = score(q, b, w);
                    if (score < bestScore) {
                        bestScore = score;
                        best = q;
                    }
                }
            }
        }
        if (spare && best != null && best.steps().size() < maxBlocks) {
            best = widen(best, b, w, turn, turns, okFall, reach, maxTicks, maxBlocks);
        }
        return best;
    }

    /** A run timed and checked, or null if it can't go down in time, lands too hard or is above the take-off. */
    private static Plan consider(List<int[]> run, Body b, World w, Turn turn, Memo turns, double okFall, double reach,
                                 int maxTicks, double takeOffY, Flight now) {
        Stats stats = turns.stats;
        if (stats != null) stats.runs++;
        Plan p = time(b, w, turn, turns, run, reach, maxTicks, now);
        if (p == null) return null;
        if (p.flight().fall() >= okFall) {
            if (stats != null) stats.fall++;
            return null;
        }
        // a run above the take-off is often below the player by the time its first block can go in, so it is too high
        // to land on: leave it out, and let Auto MLG have the fall instead
        if (raised(p, takeOffY)) {
            if (stats != null) stats.raised++;
            return null;
        }
        if (stats != null) stats.timed++;
        return p;
    }

    /**
     * The run with one and with two blocks more on its end, the way the body is moving (each flat axis it moves along
     * at all, the main one first), within {@code maxBlocks}.
     */
    static List<List<int[]>> longer(List<int[]> run, Body b, World w, int maxBlocks) {
        List<List<int[]>> out = new ArrayList<>();
        double speed = Math.hypot(b.vx(), b.vz());
        if (speed < 1.0E-3) return out;
        int[][] ways = {{(int) Math.signum(b.vx()), 0}, {0, (int) Math.signum(b.vz())}};
        double[] share = {Math.abs(b.vx()) / speed, Math.abs(b.vz()) / speed};
        int main = share[0] >= share[1] ? 0 : 1;
        for (int k : new int[]{main, 1 - main}) {
            if (share[k] < 0.3) continue;
            List<int[]> more = run;
            for (int i = 0; i < MAX_SPARES && more.size() < maxBlocks; i++) {
                int[] end = more.get(more.size() - 1);
                int x = end[0] + ways[k][0], y = end[1], z = end[2] + ways[k][1];
                if (!w.empty(x, y, z) || more.stream().anyMatch(c -> c[0] == x && c[1] == y && c[2] == z)) break;
                more = new ArrayList<>(more);
                more.add(new int[]{x, y, z, end[0], end[1], end[2], faceTowards(ways[k][0], 0, ways[k][1])});
                out.add(more);
            }
        }
        return out;
    }

    /**
     * Times the rest of an existing run from {@code from} on, from the body where the player is now. Used when the
     * planned time for a block has gone: a fresh plan may be shorter or gone, while the rest of the first run can still
     * catch once its clicks are timed afresh.
     */
    static Plan retime(Body b, World w, Turn turn, List<Step> steps, int from, double reach, int maxTicks) {
        if (from < 0 || from >= steps.size()) return null;
        List<int[]> run = new ArrayList<>(steps.size() - from);
        for (int i = from; i < steps.size(); i++) {
            Step s = steps.get(i);
            run.add(new int[]{s.x(), s.y(), s.z(), s.sx(), s.sy(), s.sz(), s.face()});
        }
        return time(b, w, turn, new Memo(), run, reach, maxTicks, fly(b, w, List.of(), maxTicks));
    }

    /**
     * The same run with its first block going in at {@code firstTick}, for a camera that would like more time to turn to
     * it; null when that would make the catch any worse: more fall, less room, a last block too close to the landing.
     */
    static Plan later(Plan p, Body b, World w, int firstTick, double reach, int maxTicks) {
        Plan q = retime(b, w, (x, y, z, face) -> firstTick, p.steps(), 0, reach, maxTicks);
        return q != null && noFurther(q, p) && score(q, b, w) <= score(p, b, w) + 1.0E-6 ? q : null;
    }

    /**
     * Whether a run timed afresh doesn't fall further than the one it would replace. The score can't tell: with little
     * room on the landing it goes by the room alone, and the floor of a pit far below, where the run is missed
     * altogether, has all the room there is.
     */
    private static boolean noFurther(Plan q, Plan p) {
        return q.flight().fall() <= p.flight().fall() + 1.0E-6;
    }

    /** The longest {@link #steady} lets a block after the first wait, in ticks. */
    private static final int STEADY_WAIT = 4;
    /** The ticks before the landing a block timed to a view that stays may still go in: that click needs no turn. */
    private static final int HELD_SLACK = 2;
    /** The ticks a turn needs until its click: two to get there, and one for the server to have the view as well. */
    static final int TURN_TICKS = 3;
    /** How many ways to wait {@link #steady} flies, best first, before it leaves the run as it is. */
    private static final int STEADY_TRIES = 40;
    /** A face seen under a smaller angle than this, in degrees, is a sliver: a small error of the aim misses it. */
    private static final double SLIVER = 1.5;
    /**
     * The same while you bridge of your own accord, with time to wait: a face seen this large stays under a camera that
     * holds still for more than a tick, and leaves it room for the next one.
     */
    private static final double ROOMY = 3;

    /**
     * The same run with its blocks after the first a few ticks later where that lets the camera stay still: clicked as
     * soon as each comes into view, every face is seen steeper than the last and most as a sliver, so the pitch had to
     * change for each block. A tick or two later the next face has often moved to where the view already points. The
     * run itself when nothing is gained, or when it would make the catch any worse (as {@link #later}).
     */
    static Plan steady(Plan p, Body b, World w, double reach, int maxTicks) {
        return steady(p, b, w, reach, maxTicks, null, Onto.STAND);
    }

    /**
     * {@link #steady(Plan, Body, World, double, int)} from the view there is, a unit vector: the first block waits as
     * well, for the tick its face comes to where the camera already points. Bridging, that is how a hand does it too:
     * the view stays, and the clicks are timed to it. With {@code view} null the first block keeps its tick.
     *
     * @param onto what is enough of a landing on the run
     */
    static Plan steady(Plan p, Body b, World w, double reach, int maxTicks, double[] view, Onto onto) {
        int n = p.steps().size(), wide = STEADY_WAIT + 1;
        if (n < 2 && view == null) return p;
        // which of these views meet each block's face at each tick it could go in
        List<double[]> views = new ArrayList<>();
        if (view != null) views.add(view);
        for (Step s : p.steps()) {
            for (int d = 0; d < wide; d++) views.addAll(views(sight(p, b, s, s.tick() + d, reach), 6, FACE_INSET,
                    FACE_INSET));
        }
        BitSet[][] meets = new BitSet[n][wide];
        int[][] sliver = new int[n][wide];
        for (int i = 0; i < n; i++) {
            for (int d = 0; d < wide; d++) {
                Sight sight = sight(p, b, p.steps().get(i), p.steps().get(i).tick() + d, reach);
                BitSet met = meets[i][d] = new BitSet(views.size());
                for (int k = 0; k < views.size(); k++) {
                    double[] v = views.get(k);
                    if (onFace(sight, v[0], v[1], v[2], AHEAD_INSET)) met.set(k);
                }
                double seen = seen(sight);
                sliver[i][d] = view == null ? seen < SLIVER ? 1 : 0 : seen < SLIVER ? 2 : seen < ROOMY ? 1 : 0;
                if (view != null && !wasPast(p, b, p.steps().get(i), d)) sliver[i][d]++;
            }
        }
        // bridging, a move with too little time for it counts (see rushed): the pitches that meet each face then
        double[][][] pitches = view == null ? null : pitchRanges(meets, views);
        List<int[]> waits = new ArrayList<>();
        if (view == null) {
            waits(p, b, meets, sliver, null, Double.NaN, 1, new int[n], meets[0][0], 0, waits);
        } else {
            double pitch = pitchOf(view);
            for (int d = 0; d < wide && inTime(p, p.steps().get(0), d, sliver[0][0] > 0); d++) {
                int[] wait = new int[n];
                wait[0] = d;
                boolean stays = meets[0][d].get(0);
                BitSet kept = (BitSet) meets[0][d].clone();
                if (stays) kept.clear(1, Math.max(1, kept.length())); // a view that meets the face is left alone
                int hurried = !stays && p.steps().get(0).tick() + d < TURN_TICKS ? 1 : 0;
                waits(p, b, meets, sliver, pitches, stays ? pitch : nearest(pitch, pitches[0][d]), 1, wait, kept,
                        (stays ? 0 : 1) + hurried + sliver[0][d], waits);
            }
        }
        waits.sort(Comparator.comparingInt((int[] o) -> o[n]).thenComparingInt(o -> Arrays.stream(o, 0, n).sum()));
        double worst = (view == null ? score(p, b, w) : loose(p, b, w)) + STEADY_WAIT;
        int spare = view == null ? slack(p, b) : Math.min(HELD_SLACK, slack(p, b)), tries = 0;
        for (int[] wait : waits) {
            List<Step> steps = new ArrayList<>();
            for (int i = 0; i < n; i++) steps.add(p.steps().get(i).at(p.steps().get(i).tick() + wait[i]));
            if (steps.equals(p.steps()) || tries >= STEADY_TRIES) return p;
            if (slack(new Plan(steps, p.flight()), b) < spare) continue;
            tries++;
            Flight f = fly(b, w, steps, maxTicks);
            Plan q = new Plan(List.copyOf(steps), f);
            if (placeable(steps, f, b, reach, null) && goesOn(f, b, w, steps, height(p), onto)) return q;
            if (!works(steps, f, b, w, reach, null)) continue;
            if (noFurther(q, p) && (view == null ? score(q, b, w) : loose(q, b, w)) <= worst) return q;
        }
        return p;
    }

    /**
     * Whether the feet were already out past a step's face the tick before it is clicked, {@code d} ticks later than
     * planned. The server can still have the player there, and NoCheatPlus refuses a side face to someone in the column
     * of the block it is on.
     */
    static boolean wasPast(Plan p, Body b, Step s, int d) {
        int[] out = FACES[s.face()];
        if (out[1] != 0) return true;
        int tick = s.tick() + d - 1;
        double x = tick < 0 ? b.x() - b.vx() : p.flight().at(tick)[0];
        double z = tick < 0 ? b.z() - b.vz() : p.flight().at(tick)[2];
        return out[0] != 0 ? (Math.floor(x) - s.sx()) * out[0] > 0 : (Math.floor(z) - s.sz()) * out[2] > 0;
    }

    /**
     * The run with one of its blocks put off to {@code tick}, for a turn that came out a little off, when that is still
     * {@link #HELD_SLACK} ticks before the feet are down and the block can go in from there; else null.
     */
    static Plan putOff(Plan p, Body b, int i, int tick, double reach) {
        int touch = p.flight().touch();
        Step s = p.steps().get(i).at(tick);
        double[] feet = p.flight().at(tick);
        if (touch < 0 || tick > touch - HELD_SLACK || overlaps(feet, b, s.x(), s.y(), s.z())
                || !reaches(feet, b, s, reach)) return null;
        List<Step> steps = new ArrayList<>(p.steps());
        steps.set(i, s);
        return new Plan(List.copyOf(steps), p.flight());
    }

    /**
     * The run without the blocks at its end that only give the landing more room, for someone who goes on: they walk or
     * jump off it at once, and the next catch places the same block. Placed on the way down it is right under the
     * eye, where only a view straight down meets it, and the camera went down to it and back up every hop.
     *
     * @param onto as in {@link #steady(Plan, Body, World, double, int, double[], Onto)}
     */
    static Plan needed(Plan p, Body b, World w, double reach, int maxTicks, Onto onto) {
        Plan best = p;
        for (int n = p.steps().size() - 1; n > 0; n--) {
            List<Step> steps = List.copyOf(p.steps().subList(0, n));
            Flight f = fly(b, w, steps, maxTicks);
            Plan q = new Plan(steps, f);
            if (!(placeable(steps, f, b, reach, null) && goesOn(f, b, w, steps, height(p), onto))
                    && !(works(steps, f, b, w, reach, null) && noFurther(q, p))) break;
            best = q;
        }
        return best;
    }

    /** How far onto a block the hitbox must come down for a hop to go on from it, at least. */
    private static final double FOOTHOLD = 0.1;

    /**
     * Whether a flight touches down no lower than {@code y} with a foothold there, wherever it would slide to after:
     * enough for someone holding jump, who is in the air again on the next tick.
     */
    static boolean hops(Flight f, Body b, World w, List<Step> placed, double y) {
        int t = f.touch();
        if (t <= 0 || f.at(t)[1] < y - 1.0E-6) return false;
        double[] at = f.at(t - 1); // the sideways part of the last move comes after the landing
        return holdsAt(at[0], f.at(t)[1], at[2], b, w, placed, FOOTHOLD)
                && holdsAt(f.at(t)[0], f.at(t)[1], f.at(t)[2], b, w, placed, 0);
    }

    /** What someone does where they come down: stop there, walk on (the bridge guard has the edge), or jump on. */
    enum Onto { STAND, WALK, JUMP }

    /**
     * Whether a flight comes down where someone who goes on can go on from ({@link #hops}). Never for one who stops:
     * that takes the whole landing. One who walks on needs a foothold after the landing's own move as well, since only
     * the tick after it is the bridge guard's.
     */
    static boolean goesOn(Flight f, Body b, World w, List<Step> placed, double y, Onto onto) {
        if (onto == Onto.STAND || !hops(f, b, w, placed, y)) return false;
        double[] at = f.at(f.touch());
        return onto == Onto.JUMP || holdsAt(at[0], at[1], at[2], b, w, placed, FOOTHOLD);
    }

    /** The height a run is first touched down on, or no height at all when it isn't. */
    private static double height(Plan p) {
        return p.flight().touch() > 0 ? p.flight().at(p.flight().touch())[1] : Double.POSITIVE_INFINITY;
    }

    /**
     * Every way to let a run's blocks from {@code i} on wait, with how often the view has to move for it in the last
     * place (a sliver counts as a move, or as two while bridging, where anything short of {@link #ROOMY} is one).
     *
     * @param pitches the lowest and highest pitch that meets each face on each tick, to count a rushed move
     *                ({@link #rushed}); null not to
     * @param pitch   the pitch the camera is at after the blocks before {@code i}, as it moves: no further than each
     *                face needs
     * @param kept    the views that have met every face since the view last moved
     */
    private static void waits(Plan p, Body b, BitSet[][] meets, int[][] sliver, double[][][] pitches, double pitch,
                              int i, int[] wait, BitSet kept, int moves, List<int[]> out) {
        int n = p.steps().size();
        if (i == n) {
            int[] done = Arrays.copyOf(wait, n + 1);
            done[n] = moves;
            out.add(done);
            return;
        }
        Step s = p.steps().get(i), before = p.steps().get(i - 1);
        int soonest = before.tick() + wait[i - 1] + (before.face() == s.face() ? 1 : 2);
        for (int d = Math.max(0, soonest - s.tick()); d < meets[i].length; d++) {
            if (!inTime(p, s, d, sliver[i][0] > 0)) break;
            wait[i] = d;
            BitSet both = (BitSet) kept.clone();
            both.and(meets[i][d]);
            boolean moved = both.isEmpty();
            double next = pitches == null ? pitch : nearest(pitch, pitches[i][d]);
            int gap = s.tick() + d - before.tick() - wait[i - 1];
            int rush = pitches != null && rushed(pitch, next, gap) ? RUSH_WORTH : 0;
            waits(p, b, meets, sliver, pitches, next, i + 1, wait, moved ? meets[i][d] : both,
                    moves + (moved ? 1 : 0) + rush + sliver[i][d], out);
        }
    }

    /** The degrees of pitch a tick that a move between two clicks may take without counting as rushed. */
    private static final double RUSH_PITCH = 4;
    /** What a rushed move counts for in {@link #waits}, on top of the move itself. */
    private static final int RUSH_WORTH = 2;

    /**
     * Whether the pitch moves further between two clicks {@code gap} ticks apart than {@link #RUSH_PITCH} a tick, the
     * first of them given to the server having the view. Bridging with the keys held, the hop is fast and the block
     * under the landing goes in a tick or two after the one before it, only from nearly straight down. The block before
     * it waited for its face to come to the view as it was, which counted as no move, and left the camera ten degrees
     * and more to drop in one tick for the next click: a snap and a click at once, as Intave's Scaffold check sees it.
     * Counted, the block before goes in a little earlier from a steeper view, and the camera glides down for the rest.
     */
    static boolean rushed(double from, double to, int gap) {
        return Math.abs(to - from) > RUSH_PITCH * Math.max(0, gap - 1);
    }

    /** The pitch nearest {@code pitch} in a range, {low, high}; the pitch itself for an empty range (none meets). */
    private static double nearest(double pitch, double[] range) {
        return range[0] > range[1] ? pitch : Math.max(range[0], Math.min(range[1], pitch));
    }

    /** The pitch of a view, a unit vector, in degrees: down is positive. */
    private static double pitchOf(double[] v) {
        return Math.toDegrees(-Math.asin(Math.max(-1, Math.min(1, v[1]))));
    }

    /** For each block and wait, the lowest and highest pitch of the views that meet its face then. */
    private static double[][][] pitchRanges(BitSet[][] meets, List<double[]> views) {
        double[][][] out = new double[meets.length][][];
        for (int i = 0; i < meets.length; i++) {
            out[i] = new double[meets[i].length][];
            for (int d = 0; d < meets[i].length; d++) {
                double lo = 90, hi = -90;
                BitSet met = meets[i][d];
                for (int k = met.nextSetBit(0); k >= 0; k = met.nextSetBit(k + 1)) {
                    double pitch = pitchOf(views.get(k));
                    lo = Math.min(lo, pitch);
                    hi = Math.max(hi, pitch);
                }
                out[i][d] = new double[]{lo, hi};
            }
        }
        return out;
    }

    /** A view further down than this, in degrees, is one straight down at your feet, not one back at the bridge. */
    static final double STEEP = 83;
    /** What a click with such a view counts for in {@link #effort}, next to a move of the camera. */
    private static final int STEEP_WORTH = 3;
    /** What each tick short of {@link #SLACK} counts for there: a late click then is a fall, not only a look. */
    private static final int LATE_WORTH = 2;
    /** The degrees off the line back from which a view counts as one more move there. */
    private static final double OFF_LINE = 10;

    /**
     * How much the camera has to do for a run while you bridge along {@code backYaw}: one for each move, and more for
     * each block that only a view nearly straight down or well off that line can place. A block that goes in just
     * before the feet are down counts as well, and so does one that goes in as soon as the player is past its face.
     */
    static int effort(Plan p, Body b, double[] view, double backYaw, double reach) {
        int cost = LATE_WORTH * Math.max(0, SLACK - slack(p, b));
        double[] v = view;
        for (int i = 0; i < p.steps().size(); i++) {
            List<Sight> run = new ArrayList<>();
            for (Step s : p.steps().subList(i, p.steps().size())) run.add(sight(p, b, s, s.tick(), reach));
            double[] to = bridgingView(run, v[0], v[1], v[2], 180, false, backYaw);
            if (to != v && angle(v[0], v[1], v[2], to) > 0.01) cost++;
            if (Math.toDegrees(-Math.asin(to[1])) > STEEP) cost += STEEP_WORTH;
            // the movement keys are 45 degrees apart: with the view off that line they push you off it too
            double off = Math.abs(Math.IEEEremainder(Math.toDegrees(Math.atan2(-to[0], to[2])) - backYaw, 360));
            if (off > OFF_LINE) cost++;
            if (!wasPast(p, b, p.steps().get(i), 0)) cost++;
            v = to;
        }
        return cost;
    }

    /**
     * How a hop along a bridge goes on: the run to place, null when it needs none, and the ticks the movement keys stay
     * held for until they are let go of.
     */
    public record Hop(Plan plan, int keys) {
    }

    /** The ticks {@link #hop} tries to let go of the keys after, the longest first. */
    private static final int LONGEST_HOLD = 11;

    /**
     * How to go on with a hop along a bridge so that the camera has the least to do: with the keys held, or let go of
     * after a few ticks where that is better. Where the feet come down decides what the next click looks like. Just
     * past the end of a block they need the one after it, whose face is then right under the eye, and only a view
     * straight down meets it. A few ticks without the keys and they come down on the block there is; held on, the next
     * face is far enough behind by the time its block goes in. Null when no block can go in in time.
     *
     * @param b     the body with the keys pushing it
     * @param y     the height the player took off at, to come down on again
     * @param onto  how they go on from there
     * @param view  the view there is, a unit vector
     */
    static Hop hop(Body b, World w, Turn turn, int maxBlocks, double okFall, double reach, int horizon, int maxTicks,
                   double y, Onto onto, double[] view, double backYaw) {
        Hop best = null;
        int least = Integer.MAX_VALUE;
        for (int keys = LONGEST_HOLD + 1; keys >= 0 && least > 0; keys--) {
            int held = keys > LONGEST_HOLD ? Integer.MAX_VALUE : keys;
            Body k = b.letGoAfter(held);
            Plan p = plan(k, w, turn, maxBlocks, okFall, reach, horizon, maxTicks, false, y);
            if (p != null) {
                p = steady(needed(p, k, w, reach, maxTicks, onto), k, w, reach, maxTicks, view, onto);
                int effort = effort(p, k, view, backYaw, reach);
                if (effort < least && goesOn(p.flight(), k, w, p.steps(), y, onto)) {
                    least = effort;
                    best = new Hop(p, held);
                }
            }
            if (keys <= LONGEST_HOLD || least == 0) continue;
            // no block at all is the least to do, and quickly seen
            for (int t = LONGEST_HOLD; t >= 0; t--) {
                Body c = b.letGoAfter(t);
                if (goesOn(fly(c, w, List.of(), maxTicks), c, w, List.of(), y, onto)) return new Hop(null, t);
            }
        }
        return best;
    }

    /**
     * The rest of a run, from its step {@code next} on and {@code gone} ticks after it was planned, with the flight
     * from where the player is now. The keys are theirs on a hop: a step to the side moves where each block is clicked
     * from.
     */
    static Plan rest(Plan p, int next, int gone, Body b, World w, int maxTicks) {
        List<Step> steps = new ArrayList<>();
        for (Step s : p.steps().subList(next, p.steps().size())) steps.add(s.at(Math.max(0, s.tick() - gone)));
        return new Plan(List.copyOf(steps), fly(b, w, steps, maxTicks));
    }

    /** Whether a view, a unit vector, meets the face of a run's first block on that block's tick. */
    static boolean meets(Plan p, Body b, double[] view, double reach) {
        return onFace(sight(p, b, p.first(), p.first().tick(), reach), view[0], view[1], view[2], KEEP_INSET);
    }

    /**
     * Whether a block can wait that many ticks: it should be down before the feet are, and the last tick before that is
     * only for one seen as a sliver.
     */
    private static boolean inTime(Plan p, Step s, int wait, boolean sliver) {
        int touch = p.flight().touch() < 0 ? Integer.MAX_VALUE : p.flight().touch();
        return wait == 0 || s.tick() + wait <= touch - (wait == 1 && sliver ? 1 : 2);
    }

    /** A step's face as seen at a tick of the plan's flight. */
    static Sight sight(Plan p, Body b, Step s, int tick, double reach) {
        double[] at = p.flight().at(Math.max(1, tick));
        return new Sight(at[0], at[1] + b.eye(), at[2], s.sx(), s.sy(), s.sz(), s.face(), reach);
    }

    /** The angle between the far and near edge of a face as seen from its sight's eye, in degrees, the smaller way. */
    private static double seen(Sight s) {
        double least = 180;
        for (int axis = 0; axis < 3; axis++) {
            if (FACES[s.face()][axis] != 0) continue;
            double[] a = new double[3], c = new double[3], e = {s.ex(), s.ey(), s.ez()}, lo = {s.x(), s.y(), s.z()};
            for (int i = 0; i < 3; i++) {
                a[i] = c[i] = lo[i] + 0.5 + FACES[s.face()][i] * 0.5 - e[i];
            }
            a[axis] -= 0.5;
            c[axis] += 0.5;
            double[] u = unit(a[0], a[1], a[2]), v = unit(c[0], c[1], c[2]);
            double cos = u[0] * v[0] + u[1] * v[1] + u[2] * v[2];
            least = Math.min(least, Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, cos)))));
        }
        return least;
    }

    /**
     * How good a run is: lower is better. Any run that leaves {@link #FAIR_MARGIN} beats any that doesn't, however many
     * blocks it takes; among those, room short of {@link #GOOD_MARGIN} costs up to about two blocks; then the fewest
     * blocks, where landing a block lower counts for a little more than one block placed ({@link #LOWER}), and about as
     * much for each tick the block landed on goes in too close to the landing ({@link #SLACK}: a burst at the very end
     * is lost with one late click); then the earliest landing. A run without that much room is rated by the room it
     * does leave, then by its blocks.
     */
    private static double score(Plan p, Body b, World w) {
        return loose(p, b, w) + (margin(p.flight(), b, w, p.steps()) >= FAIR_MARGIN
                ? 1000 * Math.max(0, SLACK - slack(p, b)) : 0);
    }

    /** {@link #score} whatever the {@link #slack}. */
    private static double loose(Plan p, Body b, World w) {
        double m = margin(p.flight(), b, w, p.steps());
        double fall = p.flight().fall(), land = p.flight().land();
        if (m >= FAIR_MARGIN) {
            return p.steps().size() * 1000 + fall * LOWER + (GOOD_MARGIN - m) * SHORT_OF_ROOM + land;
        }
        return 1_000_000 - m * 1000 + p.steps().size() + fall * 0.01;
    }

    /** Ticks the block landed on should be down before the feet get there: a click a tick or two late still lands. */
    private static final int SLACK = 3;

    /** How many ticks before touching down the first block under the feet there goes in, up to {@link #SLACK}. */
    static int slack(Plan p, Body b) {
        int touch = p.flight().touch();
        if (touch <= 0) return SLACK;
        double[] at = p.flight().at(touch - 1); // the sideways part of the last move comes after the landing
        double y = p.flight().at(touch)[1], hw = b.halfWidth();
        int first = Integer.MAX_VALUE;
        for (Step s : p.steps()) {
            if (Math.abs(s.y() + 1 - y) > 1.0E-6 || at[0] - hw >= s.x() + 1 || at[0] + hw <= s.x()
                    || at[2] - hw >= s.z() + 1 || at[2] + hw <= s.z()) continue;
            first = Math.min(first, s.tick());
        }
        return first == Integer.MAX_VALUE ? SLACK : Math.min(SLACK, touch - first);
    }

    /**
     * Whether a run has a block whose top, or a landing, is above the height the player left the ground at. The block a
     * step places has its top at {@code y + 1}; the feet land at that top (or on the ground below). A take-off on a slab
     * is measured from the feet, so a full block in the cell above it is still above.
     */
    static boolean raised(Plan p, double takeOffY) {
        if (Double.isNaN(takeOffY)) return false;
        for (Step s : p.steps()) {
            if (s.y() + 1 > takeOffY + REST_EPS) return true;
        }
        return p.flight().lands() && p.flight().at(p.flight().land())[1] > takeOffY + REST_EPS;
    }

    /**
     * The room a landing should leave to spare: how much further the player could still go the way they were going and
     * stop on blocks. Less than this is a landing on the edge, where a key pressed a moment later, a slide the forecast
     * missed or a small nudge drops them into the void.
     */
    public static final double GOOD_MARGIN = 0.45;
    /**
     * What a landing one block lower costs, against 1000 for a block placed. Landed level you can go on (or jump on to
     * the far side), two blocks down you are stuck; and the blocks of a level run go in one after the other as you fly
     * over them, while those of a lower one all wait for the end of the fall, with nothing left to try after them.
     */
    private static final double LOWER = 1100;
    /** Room that will do if it must: a spare block after the landing and the bridge guard see to the rest. */
    private static final double FAIR_MARGIN = 0.15;
    /** What each block of room short of {@link #GOOD_MARGIN} costs, against 1000 for a block placed. */
    private static final double SHORT_OF_ROOM = 7000;
    /** Ticks after touching down a spare block may still go in. */
    public static final int SPARE_TICKS = 3;
    /** Blocks the spare step may add, one at a time, while each leaves more room. */
    public static final int MAX_SPARES = 2;
    /** The least a spare block must add to the room to be worth placing. */
    private static final double SPARE_GAIN = 0.05;

    /**
     * How far past where it comes to rest the player could still end up, the way they were going, and stop on what they
     * land on all the same ({@link #HOLD} in from the sides): up to {@link #GOOD_MARGIN}, in steps of 0.05. 0 for a
     * flight that doesn't land, {@link #GOOD_MARGIN} for one that comes straight down.
     */
    public static double margin(Flight f, Body b, World w, List<Step> placed) {
        if (!f.lands()) return 0;
        double[] dir = travel(f);
        if (dir == null) return GOOD_MARGIN;
        double[] c = f.path()[f.land()];
        double m = 0;
        for (int i = 1; i <= Math.round(GOOD_MARGIN / 0.05); i++) {
            double d = i * 0.05;
            if (!holdsAt(c[0] + dir[0] * d, c[1], c[2] + dir[1] * d, b, w, placed)) return m;
            m = d;
        }
        return GOOD_MARGIN;
    }

    /**
     * The way the flight was going when it came down, flat and of length 1: its last move before touching down, or from
     * where it started to where it stops. Null if it hardly moved sideways.
     */
    static double[] travel(Flight f) {
        double[][] path = f.path();
        int t = f.touch() > 0 ? f.touch() : f.land();
        double dx = path[t][0] - path[Math.max(0, t - 1)][0], dz = path[t][2] - path[Math.max(0, t - 1)][2];
        double len = Math.hypot(dx, dz);
        if (len < 0.02) {
            dx = path[f.land()][0] - path[0][0];
            dz = path[f.land()][2] - path[0][2];
            len = Math.hypot(dx, dz);
            if (len < 0.05) return null;
        }
        return new double[]{dx / len, dz / len};
    }

    /**
     * The best run with up to {@link #MAX_SPARES} blocks more, each past the block the flight comes to rest on, the way
     * it was going, while it leaves more room and Max blocks allows it. Each block goes on the side of that block (one
     * of the run, or the bridge itself), timed like the rest, so it never goes into the hitbox or after it can be
     * reached.
     */
    static Plan widen(Plan p, Body b, World w, Turn turn, Memo turns, double okFall, double reach,
                      int maxTicks, int maxBlocks) {
        Plan best = p;
        double have = margin(best.flight(), b, w, best.steps());
        for (int i = 0; i < MAX_SPARES && best.steps().size() < maxBlocks && have < GOOD_MARGIN; i++) {
            Plan q = widenOnce(best, b, w, turn, turns, okFall, reach, maxTicks);
            if (q == best) break;
            double m = margin(q.flight(), b, w, q.steps());
            if (m < have + SPARE_GAIN) break;
            best = q;
            have = m;
        }
        return best;
    }

    /** One block more, if it leaves more room (see {@link #widen}). */
    private static Plan widenOnce(Plan p, Body b, World w, Turn turn, Memo turns, double okFall,
                                  double reach, int maxTicks) {
        double have = margin(p.flight(), b, w, p.steps());
        if (have >= GOOD_MARGIN) return p;
        double[] dir = travel(p.flight());
        int[] on = restingOn(p.flight(), b, w, p.steps(), dir);
        if (dir == null || on == null) return p;
        List<int[]> run = new ArrayList<>();
        for (Step s : p.steps()) run.add(new int[]{s.x(), s.y(), s.z(), s.sx(), s.sy(), s.sz(), s.face()});
        Plan best = p;
        double bestMargin = have + SPARE_GAIN; // worth a block only if it gains something
        for (int[] extra : beyond(w, on, dir, p.steps())) {
            List<int[]> more = new ArrayList<>(run);
            more.add(extra);
            // timed along the flight with the run down: the same as the free one until it lands, then the slide on it
            Plan q = time(b, w, turn, turns, more, reach, maxTicks, p.flight());
            if (q == null || q.flight().fall() >= okFall) continue;
            if (tooLate(q)) continue;
            double m = margin(q.flight(), b, w, q.steps());
            if (m >= bestMargin) {
                bestMargin = m;
                best = q;
            }
        }
        return best;
    }

    /**
     * Whether the last block would go in later than the first ticks of the slide: the eye only gets past the last
     * block's outer face as the player slides out over its edge, and Block Clutch hands everything back soon after
     * touching down.
     */
    private static boolean tooLate(Plan p) {
        return p.steps().get(p.steps().size() - 1).tick() > Math.max(0, p.flight().touch()) + SPARE_TICKS;
    }

    /**
     * Blocks more for a run that is already down: past the block the player will come to rest on, if the landing leaves
     * less than {@link #GOOD_MARGIN} to spare and each block leaves more. Null if it needn't or can't.
     *
     * @param maxBlocks how many blocks the catch may still place
     */
    public static Plan pad(Body b, World w, Turn turn, double okFall, double reach, int maxTicks, int maxBlocks) {
        return pad(b, w, turn, okFall, reach, maxTicks, maxBlocks, Double.NaN);
    }

    /**
     * {@link #pad(Body, World, Turn, double, double, int, int)}, with no spare whose block or landing is above
     * {@code takeOffY} (see {@link #plan(Body, World, Turn, int, double, double, int, int, boolean, double)}).
     */
    public static Plan pad(Body b, World w, Turn turn, double okFall, double reach, int maxTicks, int maxBlocks,
                           double takeOffY) {
        Flight now = fly(b, w, List.of(), maxTicks);
        if (!holds(now, b, w, List.of())) return null;
        Plan p = new Plan(List.of(), now);
        Plan q = widen(p, b, w, turn, new Memo(), okFall, reach, maxTicks, maxBlocks);
        return q == p || raised(q, takeOffY) ? null : q;
    }

    /**
     * The block under the hitbox where the flight comes to rest that is furthest along the way it was going: the edge it
     * would go over. Null if none is under it.
     */
    static int[] restingOn(Flight f, Body b, World w, List<Step> placed, double[] dir) {
        if (dir == null) return null;
        double[] c = f.path()[f.land()];
        double hw = b.halfWidth();
        int y = floor(c[1] - 0.5);
        int[] best = null;
        double far = Double.NEGATIVE_INFINITY;
        for (int x = floor(c[0] - hw); x <= floor(c[0] + hw - 1.0E-7); x++) {
            for (int z = floor(c[2] - hw); z <= floor(c[2] + hw - 1.0E-7); z++) {
                if (!w.support(x, y, z) && !isStep(placed, x, y, z)) continue;
                double along = (x + 0.5) * dir[0] + (z + 0.5) * dir[1];
                if (along > far) {
                    far = along;
                    best = new int[]{x, y, z};
                }
            }
        }
        return best;
    }

    /**
     * The cells next to {@code on} the way the flight was going, along each flat axis it moved along at all: a block in
     * one, placed on {@code on}'s side (cell, support, face, as {@link #runs} gives them).
     */
    static List<int[]> beyond(World w, int[] on, double[] dir, List<Step> placed) {
        List<int[]> out = new ArrayList<>();
        int[][] steps = {{(int) Math.signum(dir[0]), 0}, {0, (int) Math.signum(dir[1])}};
        double[] amount = {Math.abs(dir[0]), Math.abs(dir[1])};
        // the axis it moved along most first
        int first = amount[0] >= amount[1] ? 0 : 1;
        for (int k : new int[]{first, 1 - first}) {
            if (amount[k] < 0.3) continue;
            int x = on[0] + steps[k][0], y = on[1], z = on[2] + steps[k][1];
            if (!w.empty(x, y, z) || isStep(placed, x, y, z)) continue;
            out.add(new int[]{x, y, z, on[0], on[1], on[2], faceTowards(x - on[0], 0, z - on[2])});
        }
        return out;
    }

    private static boolean isStep(List<Step> placed, int x, int y, int z) {
        for (Step s : placed) if (s.x() == x && s.y() == y && s.z() == z) return true;
        return false;
    }

    /**
     * The empty cells whose top the feet pass down through, under the hitbox, in the first {@code horizon} ticks of the
     * flight (up to where it lands).
     */
    static Set<Long> catchCells(Body b, World w, Flight f, int horizon) {
        Set<Long> cells = new LinkedHashSet<>();
        int last = Math.min(f.lands() ? f.land() : f.path().length - 1, horizon);
        double hw = b.halfWidth();
        for (int i = 1; i <= last; i++) {
            double[] a = f.path()[i - 1], c = f.path()[i];
            if (c[1] >= a[1]) continue;
            int x0 = floor(Math.min(a[0], c[0]) - hw), x1 = floor(Math.max(a[0], c[0]) + hw - 1.0E-7);
            int z0 = floor(Math.min(a[2], c[2]) - hw), z1 = floor(Math.max(a[2], c[2]) + hw - 1.0E-7);
            // a cell whose top is between the two heights (the lower one included: landing exactly on it)
            for (int top = (int) Math.ceil(c[1] - 1.0E-9); top <= floor(a[1] + 1.0E-9); top++) {
                for (int x = x0; x <= x1; x++) {
                    for (int z = z0; z <= z1; z++) {
                        if (w.empty(x, top - 1, z)) cells.add(pack(x, top - 1, z));
                    }
                }
            }
        }
        return cells;
    }

    /**
     * The shortest runs of empty cells from one next to a support out to {@code (cx, cy, cz)}, at most {@code maxBlocks}
     * long, the cell next to the support first. All the runs of the shortest length that reach the cell (up to a cap),
     * so the timing can pick between them; sideways first, then down, then up.
     */
    static List<List<int[]>> runs(World w, int cx, int cy, int cz, int maxBlocks) {
        List<List<int[]>> out = new ArrayList<>();
        // breadth first from the target cell back towards something to place on; a cell keeps every parent at the
        // previous depth, so every shortest run that reaches the target can be timed
        final int cap = 64;
        Map<Long, List<Long>> from = new HashMap<>();
        Map<Long, Integer> depth = new HashMap<>();
        ArrayDeque<Long> queue = new ArrayDeque<>();
        long start = pack(cx, cy, cz);
        from.put(start, List.of());
        depth.put(start, 1);
        queue.add(start);
        int found = Integer.MAX_VALUE;
        int[] order = {2, 3, 4, 5, 0, 1}; // sideways, down, up
        while (!queue.isEmpty() && out.size() < cap) {
            long cur = queue.poll();
            int d = depth.get(cur);
            if (d > found) break;
            int x = unpackX(cur), y = unpackY(cur), z = unpackZ(cur);
            for (int f : order) {
                int[] o = FACES[f];
                int sx = x + o[0], sy = y + o[1], sz = z + o[2];
                if (w.support(sx, sy, sz)) {
                    found = d;
                    // the block goes on the face of the support turned towards this cell
                    int face = opposite(f);
                    List<Long> chain = new ArrayList<>();
                    chain.add(cur);
                    addRuns(out, start, cur, chain, from, new int[]{x, y, z, sx, sy, sz, face}, cap);
                }
            }
            if (d >= maxBlocks || found != Integer.MAX_VALUE) continue;
            for (int f : order) {
                int[] o = FACES[f];
                int nx = x + o[0], ny = y + o[1], nz = z + o[2];
                long n = pack(nx, ny, nz);
                Integer nd = depth.get(n);
                if (nd != null) {
                    if (nd == d + 1 && from.get(n).size() < cap) from.get(n).add(cur);
                    continue;
                }
                if (!w.empty(nx, ny, nz)) continue;
                depth.put(n, d + 1);
                List<Long> parents = new ArrayList<>();
                parents.add(cur);
                from.put(n, parents);
                queue.add(n);
            }
        }
        return out;
    }

    /** Builds one run for each shortest chain from {@code cur} back to {@code start}, with the first cell on its support. */
    private static void addRuns(List<List<int[]>> out, long start, long cur, List<Long> chain, Map<Long, List<Long>> from,
                                int[] first, int cap) {
        if (out.size() >= cap) return;
        if (cur == start) {
            List<int[]> run = new ArrayList<>(chain.size());
            long at = chain.get(0);
            run.add(new int[]{unpackX(at), unpackY(at), unpackZ(at), first[3], first[4], first[5], first[6]});
            for (int i = 1; i < chain.size(); i++) {
                long next = chain.get(i);
                int ax = unpackX(at), ay = unpackY(at), az = unpackZ(at);
                int nx = unpackX(next), ny = unpackY(next), nz = unpackZ(next);
                run.add(new int[]{nx, ny, nz, ax, ay, az, faceTowards(nx - ax, ny - ay, nz - az)});
                at = next;
            }
            out.add(run);
            return;
        }
        for (long parent : from.get(cur)) {
            chain.add(parent);
            addRuns(out, start, parent, chain, from, first, cap);
            chain.remove(chain.size() - 1);
            if (out.size() >= cap) return;
        }
    }

    /**
     * Puts ticks on a run. The first block goes once the camera is there; each next one a tick after the one before
     * (two where the run turns, as the view moves further), and no block before the eye is on the outer side of the
     * face it is clicked on and within reach of it: knocked off a bridge, the player has to fly out past each block's
     * outer face before the next one can go on it. Null if a block would go into the hitbox, would knock the player
     * sideways, or can't be down before the landing it is for.
     */
    static Plan time(Body b, World w, Turn turn, Memo memo, List<int[]> run, double reach, int maxTicks,
                     Flight free) {
        int[] first = run.get(0);
        long key = pack(first[3], first[4], first[5]) * 6 + first[6];
        Integer t0 = memo.turns.get(key);
        if (t0 == null) {
            t0 = turn.ticks(first[3], first[4], first[5], first[6]);
            memo.turns.put(key, t0);
        }
        Stats stats = memo.stats;
        memo.edge = false;
        if (stats != null && t0 >= 0 && (stats.minTurn < 0 || t0 < stats.minTurn)) stats.minTurn = t0;
        if (t0 < 0) {
            if (stats != null) stats.turnOut++;
            return null;
        }
        // Each block placed changes the flight from its tick on: it can hold the player up or stop a slide, so the
        // next block is timed against the flight with the blocks before it already there, not the empty flight.
        Flight sofar = free;
        List<Step> steps = new ArrayList<>();
        int t = t0;
        int lastFace = -1;
        for (int i = 0; i < run.size(); i++) {
            int[] c = run.get(i);
            if (lastFace >= 0) t += c[6] == lastFace ? 1 : 2;
            lastFace = c[6];
            int end = sofar.path().length - 1;
            Step s = null;
            boolean clear = false;
            for (; t <= end; t++) {
                Step at = new Step(c[0], c[1], c[2], c[3], c[4], c[5], c[6], t);
                double[] feet = sofar.path()[t];
                // now the hitbox is where it is; later it can be a little off the forecast
                if (t > 0 ? overlaps(feet, b, c[0], c[1], c[2]) : inside(feet, b, at)) continue;
                clear = true;
                if (reaches(feet, b, at, reach)) {
                    s = at;
                    break;
                }
            }
            if (s == null) {
                if (stats != null) {
                    if (clear) stats.reach++;
                    else stats.hitbox++;
                }
                return null;
            }
            steps.add(s);
            if (i + 1 < run.size()) sofar = memo.flight(b, w, steps, Math.min(maxTicks, STEP_TICKS), true);
        }
        Flight f = memo.flight(b, w, steps, maxTicks, false);
        if (!holds(f, b, w, steps)) memo.edge = true;
        return works(steps, f, b, w, reach, stats) ? new Plan(List.copyOf(steps), f) : null;
    }

    /** Whether a run with its ticks set can be placed that way and ends with the player on blocks. */
    private static boolean works(List<Step> steps, Flight f, Body b, World w, double reach, Stats stats) {
        if (!holds(f, b, w, steps)) {
            if (stats != null) stats.edge++;
            return false;
        }
        return placeable(steps, f, b, reach, stats);
    }

    /** Whether each block of a run can be placed on its tick, and none is run into on the way. */
    private static boolean placeable(List<Step> steps, Flight f, Body b, double reach, Stats stats) {
        for (int j = 0; j < steps.size(); j++) {
            Step s = steps.get(j);
            // where the player really is then, the blocks before this one taken into account
            double[] feet = f.at(s.tick());
            if (s.tick() > 0 && overlaps(feet, b, s.x(), s.y(), s.z()) || inside(feet, b, s) || !reaches(feet, b, s, reach)) {
                if (stats != null) stats.late++;
                return false;
            }
        }
        // nothing placed may be run into from the side on the way (standing on a top is fine)
        for (int i = 0; i < f.path().length - 1; i++) {
            for (Step s : steps) {
                if (s.tick() > i) continue;
                if (inside(f.path()[i], b, s) || inside(f.path()[i + 1], b, s)) {
                    if (stats != null) stats.sideways++;
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Ticks of flight a run's next block is looked for in: well past the planner's horizon, since a catch has to land
     * within that, and a quarter of the full flight that decides where the player comes to rest.
     */
    static final int STEP_TICKS = 48;

    /**
     * What one planning pass works out once and asks again and again: the turn to each first face, and the flight with
     * each run's first blocks down. Runs to different cells share their first blocks (the ones next to the bridge), so
     * the same flights came up hundreds of times in one plan, each a hundred ticks of physics: on a lone block over the
     * void a plan took a fifth of a second, and the camera, which turns between ticks, stood still for it.
     */
    /**
     * Why one plan found nothing, counted: the cells under the flight, those too low for a safe fall, cells no
     * support is near enough to, the runs timed, and why each run was left out. Read by Block Clutch's catch log,
     * which a player can send with a bug report; the planner works the same with or without it.
     */
    public static final class Stats {
        /** Cells under the flight, and those whose top is already below a safe fall. */
        public int cells, tooLow;
        /** Cells with no run to a support within Max blocks, and the runs tried. */
        public int noRun, runs;
        /** Runs whose first face the camera leaves out, and the quickest turn to a first face (-1: none asked). */
        public int turnOut, minTurn = -1;
        /** Runs with a block that is never clear of the hitbox, and blocks that are clear but never in reach. */
        public int hitbox, reach;
        /** Runs that stop on the edge, a block the real flight runs into or out of reach, and side hits on the way. */
        public int edge, late, sideways;
        /** Runs with too long a fall, runs above the take-off, and runs that passed everything. */
        public int fall, raised, timed;

        @Override
        public String toString() {
            return "cells=" + cells + " tooLow=" + tooLow + " noRun=" + noRun + " runs=" + runs + " turnOut=" + turnOut
                    + " minTurn=" + minTurn + " hitbox=" + hitbox + " reach=" + reach + " edge=" + edge
                    + " late=" + late + " sideways=" + sideways + " fall=" + fall + " raised=" + raised
                    + " timed=" + timed;
        }
    }

    static final class Memo {
        final Map<Long, Integer> turns = new HashMap<>();
        /** Where a plan counts why runs were left out, or null. */
        final Stats stats;
        /** Whether the run timed last could go down but does not hold the player where they come to rest. */
        boolean edge;

        Memo() {
            this(null);
        }

        Memo(Stats stats) {
            this.stats = stats;
        }
        private final Map<List<Step>, Flight> partial = new HashMap<>();
        private final Map<List<Step>, Flight> whole = new HashMap<>();

        Flight flight(Body b, World w, List<Step> placed, int maxTicks, boolean part) {
            Map<List<Step>, Flight> m = part ? partial : whole;
            List<Step> key = List.copyOf(placed);
            Flight f = m.get(key);
            if (f == null) {
                f = fly(b, w, key, maxTicks);
                m.put(key, f);
            }
            return f;
        }
    }

    /** Drag on the ground of most blocks (slipperiness 0.6 × 0.91): what the slide after landing on a new block takes. */
    public static final double GROUND_DRAG = 0.6 * 0.91;
    /** How far onto what it stops on the hitbox must be, at least (see {@link #holds}). */
    static final double HOLD = 0.15;

    /**
     * Whether the player stops well on what they land on: {@link #HOLD} in from each side of the hitbox, where the flight
     * comes to rest, there is still something under it. Resting on the last few hundredths of a block, a forecast a
     * little off is a fall after all.
     */
    public static boolean holds(Flight f, Body b, World w, List<Step> placed) {
        if (!f.lands()) return false;
        double[] c = f.path()[f.land()];
        return holdsAt(c[0], c[1], c[2], b, w, placed);
    }

    /** Whether, resting with the feet at (x, y, z), something is under the hitbox {@link #HOLD} in from each side. */
    static boolean holdsAt(double x, double y, double z, Body b, World w, List<Step> placed) {
        return holdsAt(x, y, z, b, w, placed, HOLD);
    }

    private static boolean holdsAt(double x, double y, double z, Body b, World w, List<Step> placed, double inset) {
        double hw = b.halfWidth() - inset;
        double top = Math.max(w.floor(x - hw, z - hw, x + hw, z + hw, y + 1.0E-6, y - 1.0E-6),
                placedTop(placed, Integer.MAX_VALUE, x - hw, z - hw, x + hw, z + hw, y + 1.0E-6, y - 1.0E-6));
        return top >= y - 1.0E-6;
    }

    /**
     * How close to a block the hitbox may be planned to come while it is placed: the forecast a few ticks ahead can be a
     * little off (a frame late, a key the player pressed), and a block that would go into the hitbox is refused.
     */
    static final double CLEARANCE = 0.05;

    /** Whether the hitbox with its feet at {@code at} comes within {@link #CLEARANCE} of the cell. */
    static boolean overlaps(double[] at, Body b, int x, int y, int z) {
        double hw = b.halfWidth() + CLEARANCE;
        // feet down on the cell's top (landed on that level): nothing can drop them into it, and the game allows a block
        // that only touches the hitbox
        double below = Math.abs(at[1] - (y + 1)) < 1.0E-9 ? 0 : CLEARANCE;
        return at[0] - hw < x + 1 && at[0] + hw > x
                && at[1] - below < y + 1 && at[1] + b.height() + CLEARANCE > y
                && at[2] - hw < z + 1 && at[2] + hw > z;
    }

    /** Whether the hitbox with its feet at {@code at} is inside the block (touching isn't). */
    static boolean inside(double[] at, Body b, Step s) {
        double hw = b.halfWidth();
        return at[0] - hw < s.x() + 1 - 1.0E-7 && at[0] + hw > s.x() + 1.0E-7
                && at[1] < s.y() + 1 - 1.0E-7 && at[1] + b.height() > s.y() + 1.0E-7
                && at[2] - hw < s.z() + 1 - 1.0E-7 && at[2] + hw > s.z() + 1.0E-7;
    }

    /**
     * The body at the take-off of a jump from the ground: the game's jump power up, this tick's input push at the
     * ground's speed and a sprint's boost along the view folded into the motion, and the air's push to come while a key
     * is held. The jump tick still moves with the ground's friction (the player leaves on it), so the body is marked on
     * the ground: {@link #fly} then takes that friction for the first tick and the air's drag after it. Kept to plain
     * arithmetic: this class carries no game state.
     *
     * <p>The push is taken as if the keys stay held: a forecast a little further out than the jump really goes is one a
     * catch leaves more room on, never one that comes up short.
     */
    public static Body jump(Body b, float forward, float strafe, float yaw, boolean sprinting, double groundSpeed,
                            double airSpeed, double jumpPower) {
        // KeyboardInput normalises the key vector, so a diagonal is no faster than a straight line (see Edges.push)
        double len = Math.sqrt(forward * forward + strafe * strafe);
        double vx = b.vx(), vz = b.vz();
        if (len >= 1.0E-4) {
            double sx = strafe / len * groundSpeed, sz = forward / len * groundSpeed;
            double rad = Math.toRadians(yaw), sin = Math.sin(rad), cos = Math.cos(rad);
            vx += sx * cos - sz * sin;
            vz += sz * cos + sx * sin;
        }
        if (sprinting) { // LivingEntity.jumpFromGround: the boost goes along the view
            double rad = Math.toRadians(yaw);
            vx -= Math.sin(rad) * 0.2;
            vz += Math.cos(rad) * 0.2;
        }
        double ax = 0, az = 0;
        if (len >= 1.0E-4) {
            double sx = strafe / len * airSpeed, sz = forward / len * airSpeed;
            double rad = Math.toRadians(yaw), sin = Math.sin(rad), cos = Math.cos(rad);
            ax = sx * cos - sz * sin;
            az = sz * cos + sx * sin;
        }
        return new Body(b.x(), b.y(), b.z(), vx, jumpPower, vz, b.gravity(), b.halfWidth(), b.height(), b.eye(),
                b.fallSoFar(), true, b.groundDrag(), ax, az);
    }

    /** Whether the eye with the feet at {@code at} faces the support's face and is within reach of it. */
    static boolean reaches(double[] at, Body b, Step s, double reach) {
        double ex = at[0], ey = at[1] + b.eye(), ez = at[2];
        int[] o = FACES[s.face()];
        // the plane of the face, and the eye on its outer side
        double px = s.sx() + (o[0] > 0 ? 1 : 0), py = s.sy() + (o[1] > 0 ? 1 : 0), pz = s.sz() + (o[2] > 0 ? 1 : 0);
        double side = o[0] != 0 ? (ex - px) * o[0] : o[1] != 0 ? (ey - py) * o[1] : (ez - pz) * o[2];
        if (side <= 0) return false;
        // the nearest point of the face the camera can be sure to hit
        double[] near = closest(ex, ey, ez, s.sx(), s.sy(), s.sz(), s.face());
        double dx = ex - near[0], dy = ey - near[1], dz = ez - near[2];
        return dx * dx + dy * dy + dz * dz <= reach * reach;
    }

    static int opposite(int face) {
        return face ^ 1;
    }

    /** The face index whose offset is (dx, dy, dz). */
    static int faceTowards(int dx, int dy, int dz) {
        for (int f = 0; f < 6; f++) {
            if (FACES[f][0] == dx && FACES[f][1] == dy && FACES[f][2] == dz) return f;
        }
        throw new IllegalArgumentException("not a neighbour");
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static int floor(double v) {
        return (int) Math.floor(v);
    }

    static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    static int unpackX(long p) {
        return (int) (p >> 38);
    }

    static int unpackY(long p) {
        return (int) (p << 52 >> 52);
    }

    static int unpackZ(long p) {
        return (int) (p << 26 >> 38);
    }
}
