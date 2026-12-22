package dev.erebus.client.module.movement.antivoid;

import dev.erebus.client.module.combat.pearl.PearlPhysics;
import dev.erebus.client.module.movement.BridgeMath;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Searches pearl throws for the earliest landing on standable ground that comes before the void kills you.
 *
 * <p>Ground first, throws second: the columns around you are looked through from the nearest outwards, and for each
 * standable top the view that reaches it is solved directly (without anything in the way a pearl's flight is linear in
 * its launch speed), once flat and once high. The throw starts from where you will be on the forecast fall when the
 * camera has got to that view. The throws are then flown through the world, soonest landing first, with
 * {@link PearlPhysics}, and the search ends as soon as nothing further out can be sooner.
 *
 * <p>A landing counts when it comes before the void and you would come to rest there: the server puts you where the
 * pearl was on the tick before it hit, and you keep the speed of your fall. So a pearl against the side of an island
 * puts you beside it, and you fall on. One that also does with the pearl's random spread at its worst is
 * {@link Landing#sure}. A view that is on a block within reach may never throw: servers see a click on that block, and
 * some cancel it. So the throw with the most {@link Landing#worth} wins, among equals the earliest, and within
 * {@value #TIE_TICKS} ticks of it the one nearer your last safe ground and further from enemy players. The work is
 * split by {@link #step}, and {@link #best()} is the best so far. Of the ground so chosen {@link #roomier} then finds
 * the spot with the most {@link Landing#room} for a server that has your speed wrong.
 */
public final class VoidPearlPlanner {
    /** The longest pearl flight considered, in ticks, unless the player sets another. */
    public static final int DEFAULT_MAX_FLIGHT = 40;
    /**
     * The views searched, in the game's pitch (negative is up): once you have dropped, only a high throw gets back, and
     * a layer below you may be under your feet.
     */
    private static final float MIN_PITCH = -80f, MAX_PITCH = 85f;
    static final int TIE_TICKS = 5;
    private static final double ENEMY_RANGE = 6;
    private static final double ENEMY_WEIGHT = 8;
    /** No throw rises further than this above where it starts. */
    private static final int MAX_RISE = 36;
    /** Ticks after the teleport in which you have to come to rest. */
    private static final int REST_TICKS = 30;
    /**
     * How far you may drop from where the pearl puts you, in blocks: beside an island you fall on, and what is far
     * below is no landing. The game forgets the fall before it.
     */
    private static final double MAX_DROP = 8;
    /**
     * How much worse a landing may be by its side score, in blocks further from home, and still do for the planned one:
     * another spot of the same ground, but not another island.
     */
    private static final double SAME_GROUND = 3;
    /** The scattered throws a landing is tried with, and one for coming to rest well in from the edge. */
    public static final int SAMPLES = 9;
    /**
     * The speeds the server may add to the pearl in place of your last move: the move before it, the one after it, or
     * both of the last two at once, as when it has missed one of them.
     */
    private static final int SLIPS = 3;
    /** The throws the room of a landing is tried with: each slip with the spread at its worst in four directions. */
    public static final int ROOM = 4 * SLIPS;
    /** How far around the planned spot one with more room is looked for while the camera turns, in blocks. */
    private static final int AROUND = 5;
    /** How many ticks later than the soonest spot of its ground a landing with more room may be. */
    static final int DEEPER_TICKS = 4;
    /**
     * What a view clear of blocks is worth, in odds. A clear one that saves you with more than 5 of its
     * {@value #SAMPLES} sampled throws goes before one on a block that does with all of them.
     */
    private static final int CLEAR_WORTH = 4;
    /** The longest flight worked out ahead, in ticks. */
    private static final int TABLE = 128;
    /**
     * With nothing in the way, a pearl is after n ticks {@code CARRIED[n]} times its launch speed on, less
     * {@code DROPPED[n]} down for gravity.
     */
    private static final double[] CARRIED = new double[TABLE + 1], DROPPED = new double[TABLE + 1];

    static {
        double share = 1, fall = 0;
        for (int n = 1; n <= TABLE; n++) {
            share *= PearlPhysics.AIR_DRAG;
            fall = (fall + PearlPhysics.GRAVITY) * PearlPhysics.AIR_DRAG;
            CARRIED[n] = CARRIED[n - 1] + share;
            DROPPED[n] = DROPPED[n - 1] + fall;
        }
    }

    /** Columns looked through in one piece of the search. */
    private static final int COLUMNS = 16;
    /** Rounds in which the turn a view needs and the place it is thrown from are made to agree. */
    private static final int TURN_ROUNDS = 6;

    /** Ticks the camera needs to get to a view from where it is now. */
    @FunctionalInterface
    public interface Turn {
        int ticks(float yaw, float pitch);
    }

    /** What a view has under its crosshair within block reach: nothing, a block, or one a use click would go to. */
    public enum Sight { CLEAR, BLOCK, USED }

    /** Looks along a view from an eye at (x, y, z), by the outlines of the blocks as the game and servers do. */
    @FunctionalInterface
    public interface Views {
        Sight along(double x, double y, double z, float yaw, float pitch);
    }

    /**
     * A landing throw.
     *
     * @param yaw   the view to throw with
     * @param x     the middle of the block top it goes to
     * @param ticks the pearl's flight
     * @param turn  the ticks from now until the click
     * @param odds  how many of {@value #SAMPLES} ways the pearl can scatter save you
     * @param clear whether the view has no block under its crosshair within reach
     * @param room  how many of {@value #ROOM} throws at a speed that is a move off save you; 0 as long as nobody has
     *              asked for it, and when it isn't {@link #sure}
     */
    public record Landing(float yaw, float pitch, double x, double y, double z, int ticks, int turn, int odds,
                          boolean clear, int room) {
        /** Whether it saves you however the pearl scatters. */
        public boolean sure() {
            return odds == SAMPLES;
        }

        /** Its odds, and more for a clear view: what throws are ranked by before anything else. */
        public int worth() {
            return odds + (clear ? CLEAR_WORTH : 0);
        }

        /** Whether no throw is worth more: it saves you for sure, along a clear view. */
        public boolean good() {
            return sure() && clear;
        }

        /** Whether it still saves you when the server has your speed wrong by a move. */
        public boolean roomy() {
            return room == ROOM;
        }

        /** Ticks from now until you are there. */
        public int time() {
            return turn + ticks;
        }
    }

    /**
     * What a plan is made from.
     *
     * @param path        the forecast fall with no key held: the feet after each tick, now first
     * @param before      the feet one tick ago: a pearl takes on your last move, not the speed of your next
     * @param eye         eye height above the feet
     * @param gravity     your own fall's gravity
     * @param ticksToVoid the tick of the path the void kills you on, or on which you come down on something: the pearl
     *                    has to have landed you before either
     * @param homeX       where you last stood on safe ground
     * @param enemies     the feet of the players who are not your teammates
     * @param maxFlight   the longest pearl flight to consider, in ticks
     */
    public record Setup(double[][] path, double[] before, double eye, double gravity, int ticksToVoid, double homeX,
                        double homeZ, List<double[]> enemies, int maxFlight) {
    }

    private final Setup s;
    private final Turn turn;
    private final Views views;
    private final PearlPhysics.World world;
    private final VoidFall.Ground ground;
    private final BridgeMath.World floor;
    private final double killY;
    private final int delay;
    private final PriorityQueue<Landing> open = new PriorityQueue<>(Comparator.comparingInt(Landing::time));
    private final List<Landing> found = new ArrayList<>();
    private final int midX, midZ, lastRing;
    /** The fastest a pearl of yours can go sideways: what the nearest possible landing of a ring is judged by. */
    private final double fastest;
    private int ring;
    private int spot;
    private Landing best;
    private boolean done;

    /** A search for throws whose turn starts now. */
    public VoidPearlPlanner(Setup s, Turn turn, Views views, PearlPhysics.World world, VoidFall.Ground ground,
                            VoidFall.Terrain terrain, double killY) {
        this(s, turn, views, world, ground, terrain, killY, 0);
    }

    /** A search for throws whose turn starts {@code delay} ticks from now: what waiting that long would leave. */
    public VoidPearlPlanner(Setup s, Turn turn, Views views, PearlPhysics.World world, VoidFall.Ground ground,
                            VoidFall.Terrain terrain, double killY, int delay) {
        this.s = s;
        this.delay = delay;
        this.turn = turn;
        this.views = views;
        this.world = world;
        this.ground = ground;
        this.floor = VoidFall.world(terrain, killY);
        this.killY = killY;
        double[] now = s.path()[0];
        midX = (int) Math.floor(now[0]);
        midZ = (int) Math.floor(now[2]);
        double[] v = move(0);
        fastest = PearlPhysics.SPEED + Math.max(Math.hypot(v[0], v[2]), 0.4);
        lastRing = (int) Math.ceil(fastest * Math.min(s.maxFlight(), s.ticksToVoid())) + 1;
    }

    /** Runs the search until the budget is spent (at least one piece of it per call); true when it is finished. */
    public boolean step(PlanBudget budget) {
        while (!done) {
            advance();
            if (budget.spent()) break;
        }
        return done;
    }

    /** One piece of the search: a few columns of blocks looked through, or a throw flown. */
    private void advance() {
        // a throw that lands sooner than anything a ring still to come can offer is flown before looking further out
        boolean flyNow = !open.isEmpty() && (ring > lastRing || open.peek().time() <= soonest(ring));
        if (flyNow) {
            fly(open.poll());
        } else if (ring <= lastRing && (best == null || !best.good()
                || soonest(ring) <= earliest(best.worth()) + TIE_TICKS)) {
            int in = ring; // nearly all columns are empty: looking at the clock after each would take as long again
            for (int i = 0; i < COLUMNS && ring == in; i++) column();
        } else if (!open.isEmpty()) {
            fly(open.poll());
        } else {
            done = true;
        }
    }

    /** The least ticks any column of this ring (a square around you) can take to land on. */
    private double soonest(int r) {
        return (r - 1) / fastest;
    }

    /** Looks through the next column of the ring, and solves a flat and a high throw to each top in it. */
    private void column() {
        int side = 2 * ring;
        int dx, dz;
        if (ring == 0) {
            dx = dz = 0;
        } else {
            int along = spot % side - ring;
            switch (spot / side) {
                case 0 -> {
                    dx = along;
                    dz = -ring;
                }
                case 1 -> {
                    dx = ring;
                    dz = along;
                }
                case 2 -> {
                    dx = -along;
                    dz = ring;
                }
                default -> {
                    dx = -ring;
                    dz = -along;
                }
            }
        }
        if (++spot >= Math.max(1, 4 * side)) {
            spot = 0;
            ring++;
        }
        int x = midX + dx, z = midZ + dz;
        int low = (int) Math.ceil(killY) - 1;
        int y = (int) Math.floor(s.path()[0][1]) + MAX_RISE;
        while ((y = ground.next(x, z, y, low)) != VoidFall.Ground.NONE) {
            for (boolean high : new boolean[]{false, true}) {
                Landing l = solve(x + 0.5, y + 1, z + 0.5, high, delay);
                if (l != null) open.add(l);
            }
            y--;
        }
    }

    /** Flies a solved throw, unless what is found already beats anything it could be. */
    private void fly(Landing l) {
        if (best != null && best.good()) {
            if (l.time() > earliest(best.worth()) + TIE_TICKS) { // and so is every throw after it
                open.clear();
                return;
            }
            if (score(l) <= score(best)) return;
        }
        Landing real = flown(l, best == null ? 0 : best.worth()); // one worth less is never chosen
        if (real == null) return;
        found.add(real);
        pick();
    }

    /** Whether the search has finished (then {@link #best()} will not change any more). */
    public boolean finished() {
        return done;
    }

    /** The best throw so far, or null for none. */
    public Landing best() {
        return best;
    }

    /** Chooses among the throws found: by worth, then time, then side score. */
    private void pick() {
        int worth = 0;
        for (Landing l : found) worth = Math.max(worth, l.worth());
        int soonest = earliest(worth);
        best = null;
        for (Landing l : found) {
            if (l.worth() != worth || l.time() > soonest + TIE_TICKS) continue;
            double by = best == null ? 1 : score(l) - score(best);
            if (by > 0 || by == 0 && l.time() < best.time()) best = l;
        }
    }

    /** The earliest landing found that is worth this much. */
    private int earliest(int worth) {
        int first = Integer.MAX_VALUE;
        for (Landing l : found) {
            if (l.worth() == worth) first = Math.min(first, l.time());
        }
        return first;
    }

    /** Whether a throw may go in place of another for its room: to the same ground, as soon and as far from enemies. */
    boolean deeper(Landing l, Landing than) {
        if (l.time() > than.time() + DEEPER_TICKS || l.y() != than.y() || near(l) > near(than)) return false;
        double dx = l.x() - than.x(), dz = l.z() - than.z();
        int steps = (int) Math.ceil(Math.max(Math.abs(dx), Math.abs(dz)));
        for (int i = 1; i <= steps; i++) {
            int x = (int) Math.floor(than.x() + dx * i / steps), z = (int) Math.floor(than.z() + dz * i / steps);
            if (!ground.standable(x, (int) Math.round(l.y()) - 1, z)) return false;
        }
        return true;
    }

    /**
     * The throw to the same block top as {@code to}, from this setup's place and view, when the turn starts
     * {@code delay} ticks from now, its room not counted. The flat or the high one, whichever is more like {@code to},
     * unless the other is worth more. Null if it is out of reach by then.
     */
    public Landing again(Landing to, int delay) {
        return again(to, delay, SAMPLES + CLEAR_WORTH, 0);
    }

    /** Whether a throw to that top, its turn starting {@code delay} ticks from now, is worth this much. */
    public boolean reaches(Landing to, int delay, int worth) {
        return again(to, delay, worth, worth) != null;
    }

    /** The same, but takes the first worth {@code enough}, and none that is worth less than {@code least}. */
    private Landing again(Landing to, int delay, int enough, int least) {
        Landing one = solve(to.x(), to.y(), to.z(), false, delay), other = solve(to.x(), to.y(), to.z(), true, delay);
        if (one == null || other != null && Math.abs(other.pitch() - to.pitch()) < Math.abs(one.pitch() - to.pitch())) {
            Landing flat = one;
            one = other;
            other = flat;
        }
        if (one != null) one = flown(one, least);
        if (one != null && one.worth() >= enough) return one;
        if (other != null) other = flown(other, least);
        return one == null || other != null && (other.worth() > one.worth()
                || other.worth() == one.worth() && other.time() < one.time()) ? other : one;
    }

    /** The throw with its room counted. */
    Landing counted(Landing l) {
        return with(l, l.sure() ? room(l, 0) : 0);
    }

    private static Landing with(Landing l, int room) {
        return new Landing(l.yaw(), l.pitch(), l.x(), l.y(), l.z(), l.ticks(), l.turn(), l.odds(), l.clear(), room);
    }

    /**
     * The throw planned with its room counted, or one with more room to a spot of the same ground around it. The room
     * of a spot is guessed first, without looking anything up, and the most promising are flown until the budget is
     * spent.
     */
    Landing roomier(Landing planned, PlanBudget budget) {
        Landing out = counted(planned);
        if (out.roomy() || budget.spent()) return out;
        record Spot(Landing at, int guess) {
        }
        List<Spot> spots = new ArrayList<>();
        for (int dx = -AROUND; dx <= AROUND && !budget.spent(); dx++) {
            for (int dz = -AROUND; dz <= AROUND; dz++) {
                for (boolean high : new boolean[]{false, true}) {
                    Landing l = solve(planned.x() + dx, planned.y(), planned.z() + dz, high, 0);
                    if (l == null || !deeper(l, planned)) continue;
                    int guess = guess(l);
                    if (guess > out.room()) spots.add(new Spot(l, guess));
                }
            }
        }
        // the nearest first among equals: the camera is on its way to the planned one
        spots.sort(Comparator.comparingInt((Spot s) -> -s.guess()).thenComparingDouble(
                s -> Math.hypot(s.at().x() - planned.x(), s.at().z() - planned.z())));
        for (Spot s : spots) {
            if (s.guess() <= out.room() || budget.spent()) break;
            int room = room(s.at(), out.room()); // rules a throw out sooner than its odds do
            Landing l = room <= out.room() ? null : flown(s.at(), planned.worth());
            if (l != null && l.sure() && deeper(l, planned)) out = with(l, room);
        }
        return out;
    }

    /** What {@link #room} would count if nothing but the ground the throw goes to were in the way. */
    private int guess(Landing l) {
        double[] from = s.path()[l.turn()];
        int n = 0;
        for (int slip = 0; slip < SLIPS; slip++) {
            double[] v = slipped(l.turn(), slip);
            for (int a = -1; a <= 1; a += 2) {
                for (int b = -1; b <= 1; b += 2) {
                    double[] speed = PearlPhysics.launch(l.yaw(), l.pitch(), a, b, v[0], v[1], v[2], false);
                    if (lands(from, speed, l.y())) n++;
                }
            }
        }
        return n;
    }

    /** Whether a pearl comes down on ground at this height that you would be left on where it was a tick before. */
    private boolean lands(double[] from, double[] speed, double top) {
        double up = top - (from[1] + s.eye() - PearlPhysics.EYE_DROP);
        int last = Math.min(s.maxFlight(), TABLE), n = 1;
        double was = 0, y = 0;
        for (; n <= last; n++) {
            was = y;
            y = speed[1] * CARRIED[n] - DROPPED[n];
            if (y < up && was >= up) break;
        }
        if (n > last) return false;
        double before = CARRIED[n - 1], hit = before + (CARRIED[n] - before) * (was - up) / (was - y);
        int under = (int) Math.round(top) - 1;
        for (double c : new double[]{hit, before}) {
            int x = (int) Math.floor(from[0] + speed[0] * c), z = (int) Math.floor(from[2] + speed[2] * c);
            if (!ground.standable(x, under, z)) return false;
        }
        return true;
    }

    /**
     * What a throw along this exact view right now would do: where the server would put you, or null when it does not
     * save you or a block would take the click. The view at the click is the one the server throws with, as the use
     * packet carries it. Its room is not counted.
     */
    public Landing check(float yaw, float pitch) {
        PearlPhysics.Flight f = launch(yaw, pitch, 0, 0, 0);
        return saves(f, 0) ? judged(yaw, pitch, f.landX(), f.landY(), f.landZ(), f.ticks(), 0, 0) : null;
    }

    /**
     * Whether a throw along the view as it is ({@code here}, from {@link #check}) does what the planned one was chosen
     * for: it is worth as much, is as soon, no further from home or nearer to enemies than another spot of the planned
     * ground would be, and has as much room. While the camera turns it sweeps over the edges of that ground, and over
     * ground nobody chose, an enemy's island as well.
     */
    public boolean asGood(Landing here, Landing planned) {
        return here.worth() >= planned.worth() && here.time() <= planned.time()
                && score(here) >= score(planned) - SAME_GROUND
                && (planned.room() == 0 || counted(here).room() >= planned.room());
    }

    /** Whether a pearl on this flight, begun {@code thrownIn} ticks from now, puts you somewhere you stay, in time. */
    public boolean saves(PearlPhysics.Flight f, int thrownIn) {
        int at = thrownIn + f.ticks();
        if (!f.landed() || at >= s.ticksToVoid() || at >= s.path().length) return false;
        BridgeMath.Body b = arriving(f, at);
        BridgeMath.Flight rest = BridgeMath.fly(b, floor, List.of(), REST_TICKS);
        return rest.lands() && rest.fall() < MAX_DROP;
    }

    /**
     * The view and tick of the throw to a point, or null if it can't be reached: the place it is thrown from depends on
     * how long the camera takes to the view, and the view on the place, so the two are worked out in turn.
     */
    private Landing solve(double x, double y, double z, boolean high, int delay) {
        double[] now = s.path()[0];
        int wait = delay + turn.ticks((float) Math.toDegrees(Math.atan2(-(x - now[0]), z - now[2])), 0);
        for (int i = 1; i <= TURN_ROUNDS; i++) {
            if (wait >= s.ticksToVoid() || wait >= s.path().length) return null;
            double[] a = aim(x, y, z, high, wait);
            if (a == null) { // out of reach by then: the turn may take less than guessed
                if (--wait < delay) return null;
                continue;
            }
            int need = delay + turn.ticks((float) a[0], (float) a[1]);
            if (need == wait || need < wait && i > 2) {
                int ticks = (int) a[2];
                if (wait + ticks >= s.ticksToVoid()) return null; // lands after you are already gone
                return new Landing((float) a[0], (float) a[1], x, y, z, ticks, wait, 0, false, 0);
            }
            wait = need;
        }
        return null;
    }

    /**
     * The view that brings a pearl thrown {@code at} ticks from now to a point with nothing in the way, as {yaw, pitch,
     * flight ticks}: the flat throw, or the high one. The launch speed needed to be there after n ticks is worked out
     * for each n; the pearl's own part of it is always 1.5, so a throw exists where the need passes through that.
     */
    private double[] aim(double x, double y, double z, boolean high, int at) {
        double[] from = s.path()[at];
        double[] v = move(at);
        double dx = x - from[0], dy = y - (from[1] + s.eye() - PearlPhysics.EYE_DROP), dz = z - from[2];
        boolean tooFast = true;
        int last = Math.min(s.maxFlight(), TABLE);
        for (int n = 1; n <= last; n++) {
            boolean fast = tooFast(dx, dy + DROPPED[n], dz, CARRIED[n], v);
            if (fast == tooFast) continue;
            tooFast = fast;
            // the need falls through 1.5 for the flat throw and rises through it for the high one
            if (fast != high) continue;
            double carried0 = CARRIED[n - 1], dropped0 = DROPPED[n - 1];
            double carried = CARRIED[n], dropped = DROPPED[n];
            double lo = 0, hi = 1; // the part of tick n at which it gets there: a tick's move is a straight line
            for (int i = 0; i < 16; i++) {
                double mid = (lo + hi) / 2;
                boolean f = tooFast(dx, dy + dropped0 + (dropped - dropped0) * mid, dz,
                        carried0 + (carried - carried0) * mid, v);
                if (f == fast) hi = mid;
                else lo = mid;
            }
            double c = carried0 + (carried - carried0) * hi, g = dropped0 + (dropped - dropped0) * hi;
            // still going up there: it would meet the side of the block, not its top
            if ((dy + g) / c * (carried - carried0) >= dropped - dropped0) return null;
            double lx = dx / c - v[0], ly = (dy + g) / c - v[1], lz = dz / c - v[2];
            double pitch = -Math.toDegrees(Math.atan2(ly, Math.hypot(lx, lz)));
            if (pitch < MIN_PITCH || pitch > MAX_PITCH) return null;
            return new double[]{Math.toDegrees(Math.atan2(-lx, lz)), pitch, n};
        }
        return null;
    }

    /** Whether covering this way in ticks that carry a pearl {@code c} times its speed takes more than a throw has. */
    private static boolean tooFast(double x, double y, double z, double c, double[] v) {
        double a = x / c - v[0], b = y / c - v[1], d = z / c - v[2];
        return a * a + b * b + d * d > PearlPhysics.SPEED * PearlPhysics.SPEED;
    }

    /**
     * The solved throw flown through the world: with its real flight and odds, or null if it fails or is worth less than
     * {@code worth}. Its room is not counted.
     */
    private Landing flown(Landing l, int worth) {
        PearlPhysics.Flight f = launch(l.yaw(), l.pitch(), 0, 0, l.turn());
        return saves(f, l.turn()) ? judged(l.yaw(), l.pitch(), l.x(), l.y(), l.z(), f.ticks(), l.turn(), worth)
                : null;
    }

    /** A throw whose aimed flight saves you, with its odds and what its view is on (see {@link #flown}). */
    private Landing judged(float yaw, float pitch, double x, double y, double z, int ticks, int at, int worth) {
        double[] from = s.path()[at];
        Sight sight = views.along(from[0], from[1] + s.eye(), from[2], yaw, pitch);
        int need = sight == Sight.CLEAR ? worth - CLEAR_WORTH : worth;
        if (sight == Sight.USED || need > SAMPLES) return null;
        int odds = odds(yaw, pitch, at, need);
        return odds < need ? null : new Landing(yaw, pitch, x, y, z, ticks, at, odds, sight == Sight.CLEAR, 0);
    }

    /**
     * How many of the {@value #ROOM} throws at a speed that is a move off save you. Stops, with a number that isn't
     * over {@code beat}, once that many can't be beaten.
     */
    private int room(Landing l, int beat) {
        int n = 0, left = ROOM;
        for (int slip = SLIPS - 1; slip >= 0; slip--) { // two moves at once is the one that most often fails
            double[] v = slipped(l.turn(), slip);
            for (int a = -1; a <= 1; a += 2) {
                for (int b = -1; b <= 1; b += 2) {
                    if (saves(launch(l.yaw(), l.pitch(), a, b, l.turn(), v), l.turn())) n++;
                    if (n + --left <= beat) return n;
                }
            }
        }
        return n;
    }

    /** What the server may take for your last move at tick {@code at} (see {@link #SLIPS}). */
    private double[] slipped(int at, int slip) {
        double[] v = move(at);
        if (slip == 1) return at + 1 < s.path().length ? move(at + 1) : v;
        double[] older = at > 0 ? move(at - 1) : new double[]{v[0] / BridgeMath.AIR_DRAG,
                v[1] / BridgeMath.DRAG + s.gravity(), v[2] / BridgeMath.AIR_DRAG}; // one tick of a fall undone
        return slip == 0 ? older : new double[]{v[0] + older[0], v[1] + older[1], v[2] + older[2]};
    }

    /**
     * How many of the sampled throws save you: the pearl's spread at its worst and at half of it, each in four
     * directions, and the aimed throw itself bringing you to rest well in from the edge. Half the spread too, as a
     * pearl moves in steps, and one of them can end just under an edge in between. Stops, with less than {@code need},
     * once that many are out of reach.
     */
    private int odds(float yaw, float pitch, int at, int need) {
        int n = holds(launch(yaw, pitch, 0, 0, at), at) ? 1 : 0, left = SAMPLES - 1;
        for (double by : new double[]{0.5, 1}) {
            for (int a = -1; a <= 1; a += 2) {
                for (int b = -1; b <= 1; b += 2) {
                    if (n + left-- < need) return n;
                    if (saves(launch(yaw, pitch, a * by, b * by, at), at)) n++;
                }
            }
        }
        return n;
    }

    /** Whether you come to rest well in from the edge of what the flight lands you on. */
    private boolean holds(PearlPhysics.Flight f, int thrownIn) {
        BridgeMath.Body b = arriving(f, thrownIn + f.ticks());
        return BridgeMath.holds(BridgeMath.fly(b, floor, List.of(), REST_TICKS), b, floor, List.of());
    }

    /** You where the pearl puts you on tick {@code at}, with the speed your fall goes on with: a teleport keeps it. */
    private BridgeMath.Body arriving(PearlPhysics.Flight f, int at) {
        double[] v = move(at);
        boolean down = at + 1 < s.path().length && s.path()[at + 1][1] == s.path()[at][1]; // that took the fall's speed
        return new BridgeMath.Body(f.landX(), f.landY(), f.landZ(), v[0] * BridgeMath.AIR_DRAG,
                ((down ? 0 : v[1]) - s.gravity()) * BridgeMath.DRAG, v[2] * BridgeMath.AIR_DRAG, s.gravity(), 0.3,
                BridgeMath.HEIGHT, s.eye(), 0, false, BridgeMath.GROUND_DRAG, 0, 0);
    }

    private PearlPhysics.Flight launch(float yaw, float pitch, double a, double b, int at) {
        return launch(yaw, pitch, a, b, at, move(at));
    }

    /** The pearl thrown {@code at} ticks from now, with {@code v} for your last move. */
    private PearlPhysics.Flight launch(float yaw, float pitch, double a, double b, int at, double[] v) {
        double[] from = s.path()[at];
        double[] speed = PearlPhysics.launch(yaw, pitch, a, b, v[0], v[1], v[2], false);
        return PearlPhysics.fly(from[0], from[1] + s.eye() - PearlPhysics.EYE_DROP, from[2], speed, s.maxFlight(),
                world, false);
    }

    /** Your move that ended at tick {@code t} of the path: what a pearl thrown then takes on. */
    private double[] move(int t) {
        double[] to = s.path()[t], from = t == 0 ? s.before() : s.path()[t - 1];
        return new double[]{to[0] - from[0], to[1] - from[1], to[2] - from[2]};
    }

    /** Side score: closer to home is better, and every enemy within 6 blocks of the landing costs 8 blocks of home. */
    private double score(Landing l) {
        return -Math.hypot(l.x() - s.homeX(), l.z() - s.homeZ()) - ENEMY_WEIGHT * near(l);
    }

    /** The enemies within {@value #ENEMY_RANGE} blocks of a landing. */
    private int near(Landing l) {
        int near = 0;
        for (double[] e : s.enemies()) {
            if (e == null || e.length < 3) continue;
            double dx = l.x() - e[0], dy = l.y() - e[1], dz = l.z() - e[2];
            if (dx * dx + dy * dy + dz * dz <= ENEMY_RANGE * ENEMY_RANGE) near++;
        }
        return near;
    }

    /** The setup the throws are planned from. */
    public Setup setup() {
        return s;
    }
}
