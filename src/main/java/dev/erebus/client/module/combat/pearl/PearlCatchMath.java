package dev.erebus.client.module.combat.pearl;

/**
 * The upward pearl catch: throw the ender pearl straight up, then a wind charge straight up after it.
 *
 * <p>This is the Nyx pearl-up way: both throws are made with the view at pitch −90, so they leave on almost the same
 * vertical line. The charge has no gravity and keeps all of its speed; the pearl falls and slows. The rising charge
 * therefore runs into the pearl from below.
 *
 * <p>Two throws, tick for tick as the server flies them (1.21.11):
 *
 * <ul>
 * <li>The pearl starts 0.1 below the eyes, falls 0.03 a tick, keeps 99% of its speed, then moves
 * ({@code ThrowableProjectile.tick}). The ender pearl's flight is the one in {@link PearlPhysics}.</li>
 * <li>The wind charge starts at the eyes, has no gravity and keeps all of its speed
 * ({@code AbstractWindCharge.getInertia} is 1 and its acceleration power is 0), so it flies in a straight line at
 * 1.5 a tick.</li>
 * <li>Both throws add the thrower's movement: the horizontal part always, the vertical part only when the thrower is
 * airborne ({@code Projectile.shootFromRotation}).</li>
 * <li>Both carry the game's random spread: every velocity axis gets a triangle-distributed error of up to ±0.026 a
 * tick ({@code Projectile.getMovementToShoot}, inaccuracy 1 at speed 1.5).</li>
 * </ul>
 *
 * <p>The catch is the pearl's, not the charge's. A wind charge can't hit a pearl (a pearl isn't pickable), but a pearl
 * hits a wind charge (a redirectable projectile is). On each of its ticks the pearl clips its one move against the
 * charge's box where the charge stands then: the pearl was spawned first, so it ticks before the charge in the same
 * server tick. That box is grown by the pearl's entity margin ({@code ProjectileUtil.computeMargin}), and
 * {@code AABB.clip} only counts a move that enters it from outside. The charge comes up from below, faster than the
 * pearl, so the pearl is caught on the tick it starts under the charge's box and rises into it. A slow pearl (high in
 * its flight, under about 0.75 a tick) moves less in a tick than the charge gains on it, so the box can pass it between
 * two ticks without the pearl ever entering: a charge on a dead-straight line can still miss, and whether it catches is
 * decided by the timing to the tick. Near that edge the spread decides it. So every plan is scored by its chance of
 * catching over the spread ({@link Plan#chance}), not by how close the two lines pass, and an early charge, which meets
 * the pearl while it is still fast, is the reliable one. The chance also covers a charge the server runs a tick early
 * or late ({@link #TIMING_SHIFT}).
 *
 * <p>The straight-up throw is tried first, with no camera solve at all, and it is used when it is {@link #SURE}.
 * Moving, a lean of the charge along the yaw you have comes next, since your keys move you along your view and a
 * turned yaw turns your run. Last, one direct point-at aim at each tick's point of the pearl's future path is tried. A plan that moves the camera more is used only when it is clearly more likely to catch. A plan is never
 * returned unless the throw as aimed catches in the replay.
 *
 * <p>Air only: a pearl in water keeps 80% of its speed a tick instead of 99%, which is not modelled here. A catch
 * started in water is not solved correctly. Nothing here reads the game; the world is asked through {@link World} and
 * the state is passed in, so the whole thing can be tested on its own.
 */
public final class PearlCatchMath {
    /** Blocks a tick both throws leave at ({@code EnderpearlItem.PROJECTILE_SHOOT_POWER}). */
    public static final double SPEED = 1.5;
    /** The pearl's speed kept each tick in air ({@code ThrowableProjectile.applyInertia}). */
    public static final double PEARL_DRAG = PearlPhysics.AIR_DRAG;
    /** The pearl's fall each tick ({@code ThrowableProjectile.getDefaultGravity}). */
    public static final double PEARL_GRAVITY = PearlPhysics.GRAVITY;
    /** The pearl starts this far below the thrower's eyes ({@code ThrowableItemProjectile}). */
    public static final double PEARL_DROP = PearlPhysics.EYE_DROP;
    /** Half the wind charge's width ({@code EntityType.WIND_CHARGE} is 0.3125 wide and tall). */
    public static final double CHARGE_HALF_WIDTH = 0.15625;
    /** The wind charge's height. */
    public static final double CHARGE_HEIGHT = 0.3125;
    /** The wind charge's box starts this far below its position ({@code AbstractWindCharge.makeBoundingBox}). */
    public static final double CHARGE_BOX_DROP = 0.15;
    /**
     * The pearl's entity margin, which grows the charge's box for the pearl's clip: 0.3 from the pearl's 8th tick on
     * ({@code ProjectileUtil.computeMargin}). No catch comes sooner than that: the charge is thrown at least a tick
     * after the pearl and needs several more to come up to it.
     */
    public static final double PEARL_MARGIN = 0.3;
    /** The most a throw's velocity is off the aimed line, per axis, in blocks a tick: the triangle's half-width. */
    public static final double SPREAD = PearlPhysics.SPREAD * SPEED;
    /** The longest pearl path solved. A catch that needs more is not one the pearl will still be in the air for. */
    public static final int MAX_TICKS = 45;
    /**
     * A plan this likely to catch is as good as it gets: the straight throw is used as it is when it is this sure,
     * because it needs no turn of the camera.
     */
    public static final double SURE = 0.9;
    /**
     * Moving, a plan that keeps the yaw is used down to this chance before a turn is tried: below it, a turn that also
     * turns the run is the better bet.
     */
    public static final double FAIR = 0.5;
    /**
     * The least likely catch that is thrown when the throw needs a turn of the camera. Below it the pearl and charge
     * are not spent on a coin flip: the module keeps looking and says it found no sure catch. The early charge (3 ticks
     * by default) is well above it. A view kept where it is, because the turn could not finish in time, is thrown at
     * {@link #FAIR} instead: the pearl is already in the air, and waiting for the turn lets it slow past every plan.
     */
    public static final double MIN_CHANCE = 0.7;
    /** The least likely catch the charge still goes out for once the pearl has slowed for several ticks. */
    public static final double LAST_CHANCE = 0.3;
    /** A thrower slower than this (blocks a tick) counts as still. */
    public static final double STILL_SPEED = 0.02;
    /**
     * The horizontal speed (blocks a tick) at which a turn of the yaw starts to cost the throw: above it, a fair plan
     * that keeps the yaw is used before the point-at turn is tried, since the turn turns the run too; below it, the
     * drift is too small to move the charge's start, so a fair plan must not stop the point-at rescue.
     */
    public static final double TURN_COST_SPEED = 0.1;
    /**
     * How much less likely than the best plan the view in hand may be and still be thrown with, and how much more
     * likely an aimed plan must be than the straight one to be worth its turn. A turn takes ticks while the pearl
     * slows, and a later catch is the less reliable one.
     */
    public static final double VIEW_SLACK = 0.1;
    /** Two plans closer than this in chance count as equal. */
    private static final double TIE = 0.02;
    /**
     * How likely the server is to run the charge a tick earlier, and as likely a tick later, than it ran the pearl
     * plus the ticks between the two clicks. Both clicks travel the same road, but each waits for the server's next
     * tick, so a little jitter in the connection, an uneven frame on your side or a lagging server moves one of them
     * across a tick boundary. A catch that only works on the exact tick is then a coin toss, so every plan is scored over
     * the three: the pearl is a tick further along, or a tick behind, when the charge appears.
     */
    public static final double TIMING_SHIFT = 0.1;

    /**
     * The spread is replayed at the middles of equal bins of the triangle, in half-widths, each weighted with the
     * triangle's mass in its bin. Vertically the bins are fine: whether the pearl slips between two of the charge's
     * ticks is decided by bands of the charge's vertical error a few thousandths of a block a tick wide, which coarse
     * bins step over. Across, the box is wide and three bins do. 189 cheap replays a plan.
     */
    private static final double[][] ACROSS = bins(3);
    private static final double[][] UP = bins(21);

    private PearlCatchMath() {
    }

    /** What a flight asks of the world. */
    public interface World {
        /**
         * Where along the move {@code from → to} the world stops it, as the fraction travelled (0..1), or a negative
         * number for a clear move. A block or an entity counts: the pearl and the charge stop on either.
         */
        double hit(double fx, double fy, double fz, double tx, double ty, double tz);
    }

    /** The pearl as it is now: its position and its velocity after its last tick. */
    public record Pearl(double x, double y, double z, double vx, double vy, double vz) {
        /**
         * The pearl as {@code EnderpearlItem} throws it: the thrower's feet x/z at eye height − 0.1, the look vector at
         * 1.5, plus the thrower's movement.
         */
        public static Pearl launch(double eyeX, double eyeY, double eyeZ, float yaw, float pitch,
                                   double mx, double my, double mz, boolean onGround) {
            double[] v = PearlPhysics.launch(yaw, pitch, 0, 0, mx, my, mz, onGround);
            return new Pearl(eyeX, eyeY - PEARL_DROP, eyeZ, v[0], v[1], v[2]);
        }

        /** The state after one more tick: gravity, then drag, then the move. */
        public Pearl step() {
            double nvx = vx * PEARL_DRAG;
            double nvy = (vy - PEARL_GRAVITY) * PEARL_DRAG;
            double nvz = vz * PEARL_DRAG;
            return new Pearl(x + nvx, y + nvy, z + nvz, nvx, nvy, nvz);
        }

        /** The state a tick earlier: {@link #step} undone (for a pearl that has flown at least one tick). */
        public Pearl back() {
            return new Pearl(x - vx, y - vy, z - vz, vx / PEARL_DRAG, vy / PEARL_DRAG + PEARL_GRAVITY, vz / PEARL_DRAG);
        }

        /** Whether an explosion at this point that pushes things up to {@code reach} blocks away pushes the pearl. */
        public boolean reachedBy(double bx, double by, double bz, double reach) {
            double dx = x - bx, dy = y - by, dz = z - bz;
            return dx * dx + dy * dy + dz * dz <= reach * reach;
        }
    }

    /**
     * A throw that catches the pearl.
     *
     * @param yaw    the view to throw the wind charge with
     * @param pitch  the view to throw the wind charge with
     * @param tick   the pearl's ticks after the charge's throw until it enters the charge
     * @param x      where the pearl enters the charge's box: where the thrower is teleported
     * @param y      the same, vertically
     * @param z      the same, horizontally
     * @param chance how likely the throw is to catch over the throws' random spread, 0 to 1 (the throw as aimed always
     *               catches)
     * @param offset how far from the charge's centre the pearl enters, horizontally: of two plans about as likely, the
     *               one nearer the middle has more room
     */
    public record Plan(float yaw, float pitch, int tick, double x, double y, double z, double chance, double offset) {
        /** True when this plan is the untouched straight-up throw, so the camera does not need to move. */
        public boolean straight() {
            return pitch == -90f;
        }
    }

    /**
     * The spread to replay a charge with: the charge's own, or, while the pearl hasn't been seen and its own spread is
     * still unknown, the two together (the sum of two such triangles has √2 the spread).
     */
    public static double spread(boolean pearlKnown) {
        return pearlKnown ? SPREAD : SPREAD * Math.sqrt(2);
    }

    /** {@link #solve(Pearl, double, double, double, double, double, double, boolean, float, double, World)} with the charge's own spread. */
    public static Plan solve(Pearl pearl, double eyeX, double eyeY, double eyeZ,
                             double mx, double my, double mz, boolean onGround, float yaw, World world) {
        return solve(pearl, eyeX, eyeY, eyeZ, mx, my, mz, onGround, yaw, SPREAD, world);
    }

    /**
     * The best throw from the eyes to catch this pearl, or null when nothing reaches it before it lands.
     *
     * <p>The straight-up throw is the first plan, used as it is when it is {@link #SURE}. A moving thrower next gets a
     * lean along the yaw they have, kept while it or the straight throw has a {@link #FAIR} chance, since a turned yaw
     * turns their run with it. Last, a direct point-at turn is solved for each tick of the pearl's path. A plan that
     * moves the camera more is used only when it beats the one that moves it less by {@link #VIEW_SLACK}.
     *
     * @param pearl    the pearl's position and velocity now
     * @param eyeX     the thrower's eyes now
     * @param eyeY     the thrower's eyes now
     * @param eyeZ     the thrower's eyes now
     * @param mx       the thrower's movement now (the server's {@code getKnownMovement})
     * @param my       the same, vertically (added only when airborne)
     * @param mz       the same, horizontally
     * @param onGround whether the thrower is on the ground
     * @param yaw      the thrower's own yaw, which the straight plan keeps
     * @param spread   the velocity error to score the throw over ({@link #spread})
     * @param world    the blocks the pearl and the charge can hit
     */
    public static Plan solve(Pearl pearl, double eyeX, double eyeY, double eyeZ,
                             double mx, double my, double mz, boolean onGround, float yaw, double spread, World world) {
        if (onGround) my = 0; // the game adds no vertical movement to a throw from the ground
        Paths paths = Paths.of(pearl, world);
        int ticks = paths.ticks();
        if (ticks < 1) return null;
        double[] xs = paths.on()[0], ys = paths.on()[1], zs = paths.on()[2];

        // 1. The Nyx throw: straight up, no camera solve.
        Plan straight = replay(yaw, -90f, eyeX, eyeY, eyeZ, mx, my, mz, spread, world, paths);
        if (straight != null && straight.chance() >= SURE) return straight;

        if (mx * mx + mz * mz > STILL_SPEED * STILL_SPEED) {
            // 2. Moving: the keys move you along your view, so a turned yaw turns your run too, and the charge leaves
            // from somewhere other than planned (in the game, that is what missed). Lean the charge along the yaw you
            // have, by its pitch alone, and keep that or the straight throw while either has a fair chance.
            Plan lean = null;
            for (float l = LEAN_STEP; l <= MAX_LEAD + 1e-4f; l += LEAN_STEP) {
                lean = better(lean, replay(yaw, -90f + l, eyeX, eyeY, eyeZ, mx, my, mz, spread, world, paths));
            }
            Plan kept = preferred(straight, lean);
            // Below TURN_COST_SPEED the drift is too small for a turn to take the run anywhere: a fair plan here
            // must not stop the point-at rescue, which may be clearly better.
            if (kept != null && kept.chance() >= FAIR && Math.hypot(mx, mz) >= TURN_COST_SPEED) return kept;
            straight = kept; // a turn has to beat this
        }

        // 3. Point the charge at where the pearl will be, from where the charge would be without a throw: one direct
        // aim (the Nyx point-at rotation) per tick of the path, each replayed over the spread. Every tick's point is
        // tried, not only the one the charge reaches on that very tick: aimed exactly at the pearl, the charge often
        // meets it where it is already slow and passes it between two ticks, while the line to a later point, a
        // fraction of a degree off, makes it overtake the pearl from below and catch (a pearl 8 blocks up after a stop
        // was caught by none of the exact meetings and by 7 lines in 10 of the others).
        Plan best = null;
        for (int n = 1; n <= ticks; n++) {
            double ax = eyeX + mx * n;
            double ay = eyeY + my * n;
            double az = eyeZ + mz * n;
            double dx = xs[n] - ax, dy = ys[n] - ay, dz = zs[n] - az;
            double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (len < 1e-9) continue;
            best = better(best, replay(toYaw(dx / len, dz / len), toPitch(dy / len),
                    eyeX, eyeY, eyeZ, mx, my, mz, spread, world, paths));
        }
        return preferred(straight, best);
    }

    /** The plan that moves the camera less ({@code kept}), unless the other one is clearly more likely to catch. */
    private static Plan preferred(Plan kept, Plan moved) {
        if (moved != null && (kept == null || moved.chance() > kept.chance() + VIEW_SLACK)) return moved;
        return kept;
    }

    /** {@link #check(Pearl, double, double, double, double, double, double, boolean, float, float, double, World)} with the charge's own spread. */
    public static Plan check(Pearl pearl, double eyeX, double eyeY, double eyeZ,
                             double mx, double my, double mz, boolean onGround, float yaw, float pitch, World world) {
        return check(pearl, eyeX, eyeY, eyeZ, mx, my, mz, onGround, yaw, pitch, SPREAD, world);
    }

    /**
     * The catch a charge thrown with exactly this view would make, replayed like the plans {@link #solve} hands out,
     * or null when it misses. The game throws with the view the use click carries, which is the camera as it is at
     * the click, not the view a turn was heading for.
     */
    public static Plan check(Pearl pearl, double eyeX, double eyeY, double eyeZ, double mx, double my, double mz,
                             boolean onGround, float yaw, float pitch, double spread, World world) {
        if (onGround) my = 0;
        Paths paths = Paths.of(pearl, world);
        if (paths.ticks() < 1) return null;
        return replay(yaw, pitch, eyeX, eyeY, eyeZ, mx, my, mz, spread, world, paths);
    }

    /** The steepest lean the pearl and a moving charge try: anything flatter is thrown away, not up. */
    public static final float MAX_LEAD = 6f;
    /** The steps a moving charge's lean, and the pearl's first search, are tried in, in degrees. */
    private static final float LEAN_STEP = 0.25f;
    /** The steps the pearl's lean is refined in, around the best one of the first search. */
    private static final float FINE_STEP = 0.05f;
    /**
     * The soonest the charge can follow the pearl, in ticks. The game handles a tick's hotbar key before its use click,
     * so the charge can come into the hand and go out in the tick after the pearl.
     */
    public static final int FIRST_CHARGE = 1;
    /**
     * The soonest the charge can follow when the server drops the move after the pearl ({@link SkippedMove}): on the
     * tick after it the server has you standing still, on the second moving twice as fast, and on the third as you are.
     */
    public static final int AFTER_SKIP = 3;
    /** About how many ticks a charge needs to come up to the pearl, to tell which way the pearl will fall behind. */
    private static final int MEET_TICKS = 12;

    /** The thrower on a tick: the eyes, the movement the server adds to a throw then, and whether they stand. */
    public record Thrower(double x, double eyeY, double z, double mx, double my, double mz, boolean onGround) {
    }

    /**
     * A pearl to throw now, and when the charge follows.
     *
     * @param delay  the ticks between the pearl and the charge
     * @param chance how likely a charge thrown straight up then catches it, over both throws' spread
     * @param offset how far from the charge's middle the pearl enters it
     */
    public record Throw(float yaw, float pitch, int delay, double chance, double offset) {
    }

    /**
     * The pearl to throw now, so that a wind charge thrown straight up a few ticks later meets it, or null when none
     * does.
     *
     * <p>A pearl keeps the thrower's movement of its own tick and loses 1% of it a tick to drag, while the charge
     * gets the movement of a later tick and keeps all of it. Running, the charge gets ahead of the pearl; knocked away,
     * the thrower slows and the pearl gets ahead of them. A degree or two of lean gives the pearl the speed it is off
     * by. Running forward, that lean is along the yaw they have and costs no turn. A knock pushes any way, so the yaw
     * that leans the pearl onto the charge's line is tried as well, and used when it is clearly likelier.
     *
     * <p>The tick matters as much as the lean. In the air the charge also gets the thrower's rise or fall, which
     * moves the ticks it can catch on: halfway through a jump a charge two ticks behind the pearl is all but
     * certain, one three ticks behind catches seven times in ten and one four ticks behind never does. So the latest
     * delay up to the one asked for (a later catch is a higher one) is used while it is as sure as {@code wanted}, and
     * the surest one otherwise.
     *
     * @param self   the thrower now (index 0) and on each tick up to the longest delay, as {@link SelfMotion} predicts
     * @param yaw    the thrower's own yaw
     * @param delay  the delay asked for
     * @param wanted the chance at which a later charge is preferred over a surer one ({@link #wanted})
     * @param turn   whether another yaw may be tried: not while the keys run them along their own on the ground,
     *               where a turn takes the run with it and the plan it was made for is gone
     * @param world  the blocks the throws can hit
     */
    public static Throw planThrow(Thrower[] self, float yaw, int delay, double wanted, boolean turn, World world) {
        return planThrow(self, yaw, FIRST_CHARGE, delay, wanted, turn, world);
    }

    private static Throw planThrow(Thrower[] self, float yaw, int first, int delay, double wanted, boolean turn,
                                   World world) {
        Throw best = null;
        for (int d = Math.min(delay, self.length - 1); d >= first; d--) {
            Throw t = bestLean(self, d, yaw, world);
            if (turn && (t == null || t.chance() < wanted)) {
                Throw turned = bestLean(self, d, lagYaw(self, d, yaw), world);
                if (turned != null && (t == null || turned.chance() > t.chance() + VIEW_SLACK)) t = turned;
            }
            if (t == null) continue;
            if (t.chance() >= wanted) return t;
            if (best == null || t.chance() > best.chance() + TIE) best = t;
        }
        return best;
    }

    /** The throw a pearl with exactly this view makes, on the delay {@link #planThrow} would choose for it. */
    public static Throw throwNow(Thrower[] self, float yaw, float pitch, int delay, double wanted, World world) {
        return throwNow(self, yaw, pitch, FIRST_CHARGE, delay, wanted, world);
    }

    /** {@link #throwNow} with the charge no sooner than {@code first} ticks after the pearl. */
    public static Throw throwNow(Thrower[] self, float yaw, float pitch, int first, int delay, double wanted,
                                 World world) {
        Throw best = null;
        for (int d = Math.min(delay, self.length - 1); d >= first; d--) {
            Plan p = score(self[0], self[d], d, yaw, pitch, world);
            if (p == null || best != null && p.chance() <= best.chance() + TIE) continue;
            best = new Throw(yaw, pitch, d, p.chance(), p.offset());
            if (p.chance() >= wanted) return best;
        }
        return best;
    }

    /**
     * The pearl to throw right now, whatever the movement: {@link #planThrow}'s when that is likely to catch, and
     * otherwise one whose charge is tilted to meet it. Pushed along the ground or falling, a charge that goes straight
     * up often has nothing to meet while one a few degrees off is all but certain, and a press that waits for the
     * straight one to come round again is a press that does nothing. Null only when nothing at all catches, under a
     * roof for one.
     */
    public static Throw throwAtOnce(Thrower[] self, float yaw, int delay, double wanted, boolean turn, World world) {
        return throwAtOnce(self, yaw, FIRST_CHARGE, delay, wanted, turn, world);
    }

    /** {@link #throwAtOnce} with the charge no sooner than {@code first} ticks after the pearl. */
    public static Throw throwAtOnce(Thrower[] self, float yaw, int first, int delay, double wanted, boolean turn,
                                    World world) {
        return orTilted(planThrow(self, yaw, first, delay, wanted, turn, world), self, yaw, -90f, first, delay, world);
    }

    /** The throw a pearl with exactly this view makes, its charge tilted when that is what it takes. */
    public static Throw viewAtOnce(Thrower[] self, float yaw, float pitch, int delay, double wanted, World world) {
        return viewAtOnce(self, yaw, pitch, FIRST_CHARGE, delay, wanted, world);
    }

    /** {@link #viewAtOnce} with the charge no sooner than {@code first} ticks after the pearl. */
    public static Throw viewAtOnce(Thrower[] self, float yaw, float pitch, int first, int delay, double wanted,
                                   World world) {
        return orTilted(throwNow(self, yaw, pitch, first, delay, wanted, world), self, yaw, pitch, first, delay, world);
    }

    private static Throw orTilted(Throw straight, Thrower[] self, float yaw, float pitch, int first, int delay,
                                  World world) {
        if (straight != null && straight.chance() >= MIN_CHANCE) return straight;
        Throw best = null;
        // the tilt needs a tick or two of turning after the pearl, so never on the tick right behind it
        for (int d = Math.min(delay, self.length - 1); d >= Math.max(first, FIRST_CHARGE + 1); d--) {
            Thrower now = self[0], then = self[d];
            Pearl p = Pearl.launch(now.x(), now.eyeY(), now.z(), yaw, pitch, now.mx(), now.my(), now.mz(),
                    now.onGround());
            for (int k = 0; k < d; k++) p = p.step();
            Plan plan = solve(p, then.x(), then.eyeY(), then.z(), then.mx(), then.my(), then.mz(), then.onGround(),
                    yaw, spread(false), world);
            if (plan == null || best != null && plan.chance() <= best.chance() + TIE) continue;
            best = new Throw(yaw, pitch, d, plan.chance(), plan.offset());
        }
        return best != null && (straight == null || best.chance() > straight.chance() + VIEW_SLACK) ? best : straight;
    }

    /** How many ticks a pearl that is ready to go may wait for a fair catch. */
    public static final int PATIENCE = 3;

    /**
     * The least likely catch the pearl goes out for, {@code waited} ticks after it could have. Falling at
     * about a block a tick nothing catches, whatever is thrown, and three ticks later something does; past that the
     * press matters more, and the charge can still be aimed at the pearl.
     */
    public static double pearlFloor(int waited) {
        return waited < PATIENCE ? FAIR : 0;
    }

    /** The chance to ask of a delay: {@link #SURE}, or what the delay the player set has standing still. */
    public static double wanted(int delay) {
        Thrower still = new Thrower(0, 0, 0, 0, 0, 0, true);
        Plan p = score(still, still, delay, 0f, -90f, (fx, fy, fz, tx, ty, tz) -> -1);
        return Math.min(SURE, (p == null ? 0 : p.chance()) - TIE);
    }

    /** The catch a pearl thrown with this view makes with a charge thrown straight up {@code delay} ticks later. */
    public static Plan score(Thrower now, Thrower then, int delay, float yaw, float pitch, World world) {
        Pearl p = Pearl.launch(now.x(), now.eyeY(), now.z(), yaw, pitch, now.mx(), now.my(), now.mz(), now.onGround());
        for (int k = 0; k < delay; k++) p = p.step();
        return check(p, then.x(), then.eyeY(), then.z(), then.mx(), then.my(), then.mz(), then.onGround(), yaw, -90f,
                spread(false), world);
    }

    /**
     * The lean along this yaw that is most likely to catch; of leans about as likely, the one the pearl enters nearest
     * the charge's middle.
     */
    private static Throw bestLean(Thrower[] self, int delay, float yaw, World world) {
        Throw best = null;
        for (float lean = 0; lean <= MAX_LEAD + 1e-4f; lean += LEAN_STEP) {
            best = likelier(best, self, delay, yaw, lean, world);
        }
        if (best == null) return null;
        float around = best.pitch() + 90f;
        for (float lean = around - LEAN_STEP + FINE_STEP; lean < around + LEAN_STEP - 1e-4f; lean += FINE_STEP) {
            if (lean >= 0) best = likelier(best, self, delay, yaw, lean, world);
        }
        return best;
    }

    private static Throw likelier(Throw best, Thrower[] self, int delay, float yaw, float lean, World world) {
        Plan up = score(self[0], self[delay], delay, yaw, -90f + lean, world);
        if (up == null) return best;
        boolean wins = best == null || up.chance() > best.chance() + TIE
                || up.chance() >= best.chance() - TIE && up.offset() < best.offset() - 1e-6;
        return wins ? new Throw(yaw, -90f + lean, delay, up.chance(), up.offset()) : best;
    }

    /** The yaw a lean has to point along for a pearl thrown straight up to be on the charge's line when they meet. */
    private static float lagYaw(Thrower[] self, int delay, float yaw) {
        Thrower now = self[0], then = self[delay];
        double flown = 0, kept = 1; // how many ticks' worth of its first move the pearl has made by the meeting
        for (int k = 0; k < delay + MEET_TICKS; k++) {
            kept *= PEARL_DRAG;
            flown += kept;
        }
        double dx = then.x() - now.x() + then.mx() * MEET_TICKS - now.mx() * flown;
        double dz = then.z() - now.z() + then.mz() * MEET_TICKS - now.mz() * flown;
        return dx * dx + dz * dz < 1e-4 ? yaw : toYaw(dx, dz);
    }

    /**
     * The least likely throw of the charge to accept this many ticks after it was due: the pearl is already in the air
     * and slows every tick, so a fair catch now is worth more than a better one that doesn't come.
     */
    public static double floor(int late) {
        return late < 2 ? MIN_CHANCE : late < 5 ? FAIR : LAST_CHANCE;
    }

    /**
     * Whether the chance of the view in hand ({@code now}) is close enough to the best plan's to throw on it: about
     * as likely to catch, within {@link #VIEW_SLACK}, or {@link #SURE} on its own, and never below {@code floor}.
     */
    public static boolean goodEnough(double now, double best, double floor) {
        return now >= Math.max(floor, Math.min(SURE, best - VIEW_SLACK));
    }

    /**
     * Whether a charge that is due has nothing surer to wait for: no throw of the next ticks ({@code later}, null where
     * there is none) beats the one in hand. Holding a 67% catch back for a 70% one that never came ended at 53%.
     */
    public static boolean nothingBetter(Plan now, Plan... later) {
        if (now == null || now.chance() < LAST_CHANCE) return false;
        for (Plan p : later) if (p != null && p.chance() > now.chance() + TIE) return false;
        return true;
    }

    /**
     * Whether waiting a tick is worth it: the throw the next tick offers ({@code next}) is much more likely to catch
     * than the one in hand. A late charge is usually the worse one (the pearl slows, and a slow pearl can slip
     * between two ticks of the charge), but the timing to the tick also decides it, and one tick on can land a catch
     * on a better phase.
     */
    public static boolean worthWaiting(Plan now, Plan next) {
        if (next == null) return false;
        double have = now == null ? 0 : now.chance();
        return next.chance() >= have + 2 * VIEW_SLACK;
    }

    /**
     * The pearl the server will have when a charge thrown now reaches it, from the one this client shows.
     *
     * <p>The client's pearl runs behind the server's: it starts from the spawn packet, which reaches the client half a
     * round trip after the server spawned it, and a charge thrown now reaches the server half a round trip later
     * again. The throw flown from its own launch state ({@code launched}, {@code elapsed} ticks on) is where the
     * server's pearl is when the charge arrives, but it can't know the throw's random spread, which the real pearl's
     * velocity carries. So the seen pearl is matched to the flown path by its position and its velocity together, and
     * flown on from there for the ticks it is behind. A seen pearl ahead of the path is taken as it is.
     *
     * <p>Position alone is not enough: near the top of the flight one tick's move is smaller than the spread the
     * throw has accumulated, so the nearest point can be a tick or two out (a pearl at tick 30 with a 0.02 spread was
     * nearest the path's tick 32). Velocity alone is not enough either: one tick's change is about 0.03 vertically,
     * the same size as the spread. Together they pick the tick: the spread moves a whole flight, but not its shape.
     */
    public static Pearl catchUp(Pearl seen, Pearl launched, int elapsed) {
        return catchUp(seen, Math.max(0, behind(seen, launched, elapsed)));
    }

    /** The seen pearl flown on for the ticks it is behind. */
    public static Pearl catchUp(Pearl seen, int behind) {
        Pearl out = seen;
        for (int k = 0; k < behind; k++) out = out.step();
        return out;
    }

    /** {@link #behind}: the pearl is on no point of the path it was thrown on. */
    public static final int PUSHED = -1;
    /** A match worse than this, in ticks squared, is no spread: an explosion pushed the pearl. */
    private static final double PUSHED_MATCH = 12;

    /**
     * How many ticks the seen pearl is behind the server's, {@code elapsed} ticks after the throw, or {@link #PUSHED}.
     * Crystals and anchors push a pearl in reach like anything else, and the nearest point of the old path is then any
     * tick at all: what it was behind before that still holds.
     */
    public static int behind(Pearl seen, Pearl launched, int elapsed) {
        Pearl p = launched;
        int at = 0;
        double best = match(p, seen);
        for (int k = 1; k <= elapsed; k++) {
            p = p.step();
            double d = match(p, seen);
            if (d < best) {
                best = d;
                at = k;
            }
        }
        return best > PUSHED_MATCH ? PUSHED : elapsed - at;
    }

    /**
     * The position error, in blocks, that counts as one tick in the catch-up match: the spread can move the seen pearl
     * this far from the path, so a point this close is as good as on it.
     */
    private static final double MATCH_POSITION = 0.75;
    /**
     * The velocity error, in blocks a tick, that counts as one tick in the catch-up match: the spread is about this
     * size, and one tick changes the velocity by about as much.
     */
    private static final double MATCH_VELOCITY = 0.03;

    /** Position and velocity together, in ticks: how far a path point is from the seen pearl. */
    private static double match(Pearl a, Pearl b) {
        double dx = a.x() - b.x(), dy = a.y() - b.y(), dz = a.z() - b.z();
        double dvx = a.vx() - b.vx(), dvy = a.vy() - b.vy(), dvz = a.vz() - b.vz();
        return (dx * dx + dy * dy + dz * dz) / (MATCH_POSITION * MATCH_POSITION)
                + (dvx * dvx + dvy * dvy + dvz * dvz) / (MATCH_VELOCITY * MATCH_VELOCITY);
    }

    /**
     * The pearl's path for a charge that appears on the planned tick ({@code on}), and for one the server runs a tick
     * early (the pearl a tick behind) or late (a tick further along): see {@link #TIMING_SHIFT}.
     */
    private record Paths(double[][] on, double[][] early, double[][] late, int ticks, int earlyTicks, int lateTicks) {
        static Paths of(Pearl pearl, World world) {
            double[][] on = new double[3][MAX_TICKS + 1];
            double[][] early = new double[3][MAX_TICKS + 1];
            double[][] late = new double[3][MAX_TICKS + 1];
            int t = path(pearl, world, on[0], on[1], on[2]);
            int te = path(pearl.back(), world, early[0], early[1], early[2]);
            int tl = path(pearl.step(), world, late[0], late[1], late[2]);
            return new Paths(on, early, late, t, te, tl);
        }
    }

    /** The pearl's positions for the next ticks, stopping where a block does. Returns the ticks it really flies. */
    private static int path(Pearl pearl, World world, double[] xs, double[] ys, double[] zs) {
        xs[0] = pearl.x();
        ys[0] = pearl.y();
        zs[0] = pearl.z();
        double vx = pearl.vx(), vy = pearl.vy(), vz = pearl.vz();
        int ticks = 0;
        for (int k = 1; k <= MAX_TICKS; k++) {
            double nvx = vx * PEARL_DRAG;
            double nvy = (vy - PEARL_GRAVITY) * PEARL_DRAG;
            double nvz = vz * PEARL_DRAG;
            double nx = xs[k - 1] + nvx, ny = ys[k - 1] + nvy, nz = zs[k - 1] + nvz;
            if (world.hit(xs[k - 1], ys[k - 1], zs[k - 1], nx, ny, nz) >= 0) break;
            xs[k] = nx;
            ys[k] = ny;
            zs[k] = nz;
            vx = nvx;
            vy = nvy;
            vz = nvz;
            ticks = k;
        }
        return ticks;
    }

    /**
     * Flies the charge from this view and finds the pearl's tick that enters it, then scores the throw over the spread.
     *
     * <p>The pearl's tick {@code k} moves it from {@code xs[k-1]} to {@code xs[k]} and clips that move against the
     * charge where the charge stood when the tick began: the charge thrown now stands at the eyes for the pearl's first
     * tick and moves after it. The charge is gone once a block or an entity stops it. The spread is a constant error in
     * the charge's velocity, so it grows with the charge's flight; it is replayed on the bins of {@link #ACROSS} and {@link #UP}.
     * The chance is the on-time path's, blended with the paths for a charge the server runs a tick early or late
     * ({@link #TIMING_SHIFT}); the throw as aimed has to catch on time.
     */
    private static Plan replay(float yaw, float pitch, double eyeX, double eyeY, double eyeZ,
                               double mx, double my, double mz, double spread, World world, Paths paths) {
        double[] xs = paths.on()[0], ys = paths.on()[1], zs = paths.on()[2];
        int ticks = Math.max(paths.ticks(), Math.max(paths.earlyTicks(), paths.lateTicks()));
        double[] look = PearlPhysics.look(yaw, pitch);
        double vx = look[0] * SPEED + mx;
        double vy = look[1] * SPEED + my;
        double vz = look[2] * SPEED + mz;
        double[] cx = new double[ticks];
        double[] cy = new double[ticks];
        double[] cz = new double[ticks];
        cx[0] = eyeX;
        cy[0] = eyeY;
        cz[0] = eyeZ;
        // The charge is a straight line: one clip over the whole line finds the first block or entity on it, where a
        // clip a tick cost 45 of them per plan and made the solve tens of thousands of clips a tick in the game. The
        // line ends where the last needed charge position is, so the first hit is at the same tick the steps found.
        double farX = eyeX + vx * (ticks - 1), farY = eyeY + vy * (ticks - 1), farZ = eyeZ + vz * (ticks - 1);
        double first = world.hit(eyeX, eyeY, eyeZ, farX, farY, farZ);
        int there = first < 0 ? ticks : Math.max(1, Math.min(ticks, (int) Math.ceil(first * (ticks - 1))));
        for (int k = 1; k < there; k++) {
            cx[k] = eyeX + vx * k;
            cy[k] = eyeY + vy * k;
            cz[k] = eyeZ + vz * k;
        }
        double[] at = new double[4];
        int tick = enters(xs, ys, zs, cx, cy, cz, Math.min(there, paths.ticks()), 0, 0, 0, at);
        if (tick < 0) return null;
        double chance = (1 - 2 * TIMING_SHIFT) * chance(paths.on(), paths.ticks(), cx, cy, cz, there, spread)
                + TIMING_SHIFT * chance(paths.early(), paths.earlyTicks(), cx, cy, cz, there, spread)
                + TIMING_SHIFT * chance(paths.late(), paths.lateTicks(), cx, cy, cz, there, spread);
        return new Plan(yaw, pitch, tick, at[0], at[1], at[2], Math.min(1, chance), at[3]);
    }

    /** The share of the spread's replays in which the pearl on this path enters the charge. */
    private static double chance(double[][] path, int pathTicks, double[] cx, double[] cy, double[] cz, int there,
                                 double spread) {
        int n = Math.min(there, pathTicks);
        if (n < 1) return 0;
        double chance = 0;
        for (int i = 0; i < ACROSS[0].length; i++) {
            for (int k = 0; k < ACROSS[0].length; k++) {
                for (int j = 0; j < UP[0].length; j++) {
                    if (enters(path[0], path[1], path[2], cx, cy, cz, n,
                            ACROSS[0][i] * spread, UP[0][j] * spread, ACROSS[0][k] * spread, null) >= 0) {
                        chance += ACROSS[1][i] * UP[1][j] * ACROSS[1][k];
                    }
                }
            }
        }
        return chance;
    }

    /**
     * The first of the pearl's ticks whose move enters the charge's box, with the charge's velocity off by
     * ({@code ex}, {@code ey}, {@code ez}), or −1. When {@code at} is given it gets the entry point and its horizontal
     * distance from the charge's centre.
     */
    private static int enters(double[] xs, double[] ys, double[] zs, double[] cx, double[] cy, double[] cz, int there,
                              double ex, double ey, double ez, double[] at) {
        double half = CHARGE_HALF_WIDTH + PEARL_MARGIN;
        for (int k = 1; k <= there; k++) {
            double ox = cx[k - 1] + ex * (k - 1);
            double oy = cy[k - 1] + ey * (k - 1);
            double oz = cz[k - 1] + ez * (k - 1);
            double minY = oy - CHARGE_BOX_DROP - PEARL_MARGIN;
            double maxY = oy - CHARGE_BOX_DROP + CHARGE_HEIGHT + PEARL_MARGIN;
            if (Math.max(ys[k - 1], ys[k]) < minY || Math.min(ys[k - 1], ys[k]) > maxY) continue;
            double t = enter(ox - half, minY, oz - half, ox + half, maxY, oz + half,
                    xs[k - 1], ys[k - 1], zs[k - 1], xs[k], ys[k], zs[k]);
            if (t < 0) continue;
            if (at != null) {
                at[0] = xs[k - 1] + (xs[k] - xs[k - 1]) * t;
                at[1] = ys[k - 1] + (ys[k] - ys[k - 1]) * t;
                at[2] = zs[k - 1] + (zs[k] - zs[k - 1]) * t;
                at[3] = Math.hypot(at[0] - ox, at[2] - oz);
            }
            return k;
        }
        return -1;
    }

    /**
     * Where the move {@code from → to} enters the box, as the fraction travelled, or −1: {@code AABB.clip}, which only
     * counts a face the move crosses from outside, so a move that starts inside the box doesn't hit it.
     */
    static double enter(double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
                        double fx, double fy, double fz, double tx, double ty, double tz) {
        double dx = tx - fx, dy = ty - fy, dz = tz - fz;
        double t = 1;
        boolean hit = false;
        if (Math.abs(dx) > 1e-7) {
            double o = ((dx > 0 ? minX : maxX) - fx) / dx;
            if (o > 0 && o < t && within(fy + o * dy, minY, maxY) && within(fz + o * dz, minZ, maxZ)) {
                t = o;
                hit = true;
            }
        }
        if (Math.abs(dy) > 1e-7) {
            double o = ((dy > 0 ? minY : maxY) - fy) / dy;
            if (o > 0 && o < t && within(fz + o * dz, minZ, maxZ) && within(fx + o * dx, minX, maxX)) {
                t = o;
                hit = true;
            }
        }
        if (Math.abs(dz) > 1e-7) {
            double o = ((dz > 0 ? minZ : maxZ) - fz) / dz;
            if (o > 0 && o < t && within(fx + o * dx, minX, maxX) && within(fy + o * dy, minY, maxY)) {
                t = o;
                hit = true;
            }
        }
        return hit ? t : -1;
    }

    /** {@code n} equal bins of the triangle on −1..1: their middles, then the triangle's mass in each. */
    private static double[][] bins(int n) {
        double[] middle = new double[n];
        double[] mass = new double[n];
        for (int i = 0; i < n; i++) {
            double lo = -1 + 2.0 * i / n, hi = -1 + 2.0 * (i + 1) / n;
            middle[i] = (lo + hi) / 2;
            mass[i] = triangle(hi) - triangle(lo);
        }
        return new double[][]{middle, mass};
    }

    /** The share of a triangle on −1..1 (peak at 0) that lies below {@code u}. */
    private static double triangle(double u) {
        return u < 0 ? (1 + u) * (1 + u) / 2 : 1 - (1 - u) * (1 - u) / 2;
    }

    private static boolean within(double v, double min, double max) {
        return min - 1e-7 < v && v < max + 1e-7;
    }

    private static Plan better(Plan best, Plan p) {
        if (p == null) return best;
        if (best == null) return p;
        if (Math.abs(p.chance() - best.chance()) > TIE) return p.chance() > best.chance() ? p : best;
        // about as likely: the one that puts the thrower higher, which is the point of a pearl catch
        return p.y() > best.y() + 1e-9 ? p : best;
    }

    private static float toYaw(double ux, double uz) {
        return (float) Math.toDegrees(Math.atan2(-ux, uz));
    }

    private static float toPitch(double uy) {
        return (float) Math.toDegrees(-Math.asin(Math.max(-1, Math.min(1, uy))));
    }
}
