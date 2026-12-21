package dev.erebus.client.input;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Synthetic mouse movement. A target view is turned into mouse counts and fed into Minecraft's own mouse handler
 * every frame (see MouseHandlerMixin), so the camera turns exactly as if the mouse moved: through the sensitivity
 * setting, in whole mouse steps, with inversion applied, and only while the mouse is captured by the game.
 *
 * <p>Each turn from rest is shaped by a {@link HandTurn}: it starts slower than it ends, varies its pace and bend from
 * turn to turn, bows out and back across the straight line, and changes its pace and sideways slope a little every
 * frame, so a turn reads as a hand on a mouse instead of a clean curve. The module's speed range, pull and arrival rule
 * are unchanged.
 *
 * <p>The player's own mouse movement for the frame is taken into account before the synthetic step: the remaining
 * error is measured after it, so the two never overshoot each other, and any movement that is not mostly towards the
 * turn's goal takes the frame's step out ({@link SteerBlend}) instead of fighting it. Synthetic hand noise is calmed while the player is moving
 * their mouse. Banked fractional counts are dropped when an axis changes direction, and a turn that stops and
 * resumes on nearly the same view within {@link #CONTINUE_NANOS} keeps its hand instead of starting a new one.
 *
 * <p>Nothing here writes the player's rotation directly or sends anything; the game does the rest as for real input.
 */
public final class MouseSim {
    /**
     * How a turn moves.
     *
     * @param maxSpeed        fastest turn, degrees per second
     * @param minSpeed        slowest turn near the end, degrees per second (keeps the last few degrees from crawling)
     * @param ease            how quickly the gap closes; higher is snappier, lower glides in
     * @param curve           how far the path bows sideways (0 = straight line), as a fraction of the turn
     * @param overshootChance chance that a turn first goes past the target and comes back
     * @param overshootDeg    how far past it goes, in degrees
     * @param overshootMin    turns smaller than this (degrees) never overshoot
     * @param curvePeak       where the bow turns hardest, as a share of the turn from 0 to 1
     * @param correctionEase  ease for the return from an overshoot; never below {@code ease}
     */
    public record Profile(float maxSpeed, float minSpeed, float ease, float curve, float overshootChance,
                          float overshootDeg, float overshootMin, float curvePeak, float correctionEase) {
        public static final Profile DEFAULT = new Profile(900, 25, 14, 0.15f, 0f, 1.5f, 10f);

        /** A profile with the default bow peak and no quicker correction, for the modules that set their own shape. */
        public Profile(float maxSpeed, float minSpeed, float ease, float curve, float overshootChance,
                       float overshootDeg, float overshootMin) {
            this(maxSpeed, minSpeed, ease, curve, overshootChance, overshootDeg, overshootMin,
                    TurnShape.DEFAULT_CURVE_PEAK, ease);
        }

        /** A profile that sets the bow peak, with the turn's own ease as the correction ease. */
        public Profile(float maxSpeed, float minSpeed, float ease, float curve, float overshootChance,
                       float overshootDeg, float overshootMin, float curvePeak) {
            this(maxSpeed, minSpeed, ease, curve, overshootChance, overshootDeg, overshootMin, curvePeak, ease);
        }

        /** The same turn on its way back from an overshoot: uses the correction ease, never below {@code ease}. */
        public Profile correcting() {
            float fast = Math.max(ease, correctionEase);
            if (fast == ease) return this;
            return new Profile(maxSpeed, minSpeed, fast, curve, overshootChance, overshootDeg, overshootMin, curvePeak,
                    correctionEase);
        }
    }

    private static boolean active;
    private static float targetYaw;
    private static float targetPitch;
    private static Profile profile = Profile.DEFAULT;
    /** While true, the player's own mouse movement is ignored (the aim isn't fought mid-turn). */
    private static boolean holdCamera;
    /** A "look back" turn: ends by itself on arrival, and the player's own mouse movement cancels it. */
    private static boolean returning;
    /** How much of the turn is applied each frame: 1 is the profile's full speed, lower is a weaker pull. */
    private static double pull = 1;
    private static long lastFrame;
    /** When a turn was last asked for, so one nobody is refreshing can let the camera go. */
    private static long lastAimAt;
    private static double carryX;
    private static double carryY;

    // the current turn's shape
    private static double turnStart;      // angular distance when the turn began
    /** The hand for the current turn (ease-in, varied pace, S-shaped bow); null when nothing is turning. */
    private static HandTurn hand;
    /** Seconds into the current turn, summed frame by frame with the same dt the step uses. */
    private static double turnElapsed;
    /** True while the camera returns from an overshoot: that leg keeps the profile's own ease, unvaried. */
    private static boolean correcting;
    private static boolean overshooting;
    private static float finalYaw;
    private static float finalPitch;

    /** How long after a stop a turn may resume with the same hand, nanoseconds. */
    static final long CONTINUE_NANOS = 180_000_000L;
    /** How near the stopped view a resumed turn must be, in degrees. */
    static final float CONTINUE_DEG = 20f;
    /** The last stopped turn's hand and view, for a quick hand-off continuation (see {@link #canResume}). */
    private static HandTurn savedHand;
    private static double savedElapsed;
    private static long savedHandAt;
    private static float savedYaw;
    private static float savedPitch;
    /** This frame's yield and calm envelopes, and the last error signs for dropping stale count carry. */
    private static SteerBlend.State steer = SteerBlend.State.NONE;
    private static double lastErrYaw;
    private static double lastErrPitch;
    /** When the player's own mouse last took a frame from the turn, nanoseconds; 0 when none has. */
    private static long steeredAt;

    private MouseSim() {
    }

    /** Starts (or retargets) a turn towards this view at full pull. */
    public static void aim(float yaw, float pitch, Profile p, boolean hold) {
        aim(yaw, pitch, p, hold, 1);
    }

    /**
     * Starts (or retargets) a turn towards this view. {@code pull} (0.01..1) scales how much of the profile's turn
     * is applied each frame: 1 is the full-speed turn, lower turns the same path into a weaker pull the player's own
     * mouse can steer against. The settle hold ({@code hold}) is a separate, brief freeze before a click.
     */
    public static void aim(float yaw, float pitch, Profile p, boolean hold, double pull) {
        // the shape of the turn: the module's own, or the one recorded from the player's hand when that style is on.
        // The module's two speed ends are kept; only ease, bow, overshoot and the correction pace come from it.
        p = CameraStyle.shaped(p);
        pitch = Mth.clamp(pitch, -90f, 90f);
        long now = System.nanoTime();
        lastAimAt = now;
        MouseSim.pull = Mth.clamp((float) pull, 0.01f, 1f);
        holdCamera = hold;
        returning = false;
        returner = null; // a new turn is not a look back: the old one is gone
        boolean firstAim = !active;
        // a turn stopped moments ago on nearly the same view keeps the hand it already had: the aura lets go of its
        // working view and picks it up again at the edge of the working area, and a fresh ease-in and random bow on
        // every one of those reads as a stutter instead of one steady hand
        boolean resume = firstAim && savedHand != null && canResume(savedHandAt, now, savedYaw, savedPitch, yaw, pitch);
        float goalYaw = overshooting ? finalYaw : targetYaw;
        float goalPitch = overshooting ? finalPitch : targetPitch;
        boolean newTurn = firstAim || Math.abs(Mth.wrapDegrees(yaw - goalYaw)) > 0.75f || Math.abs(pitch - goalPitch) > 0.75f;
        profile = profileFor(profile, p, newTurn);
        if (newTurn) correcting = false;
        if (firstAim) {
            lastFrame = now;
            carryX = carryY = 0;
            steer = SteerBlend.State.NONE;
            lastErrYaw = 0;
            lastErrPitch = 0;
            steeredAt = 0; // a new turn does not inherit steering from the one before it
        }
        active = true;
        if (!newTurn) {
            if (!overshooting) {
                targetYaw = yaw;
                targetPitch = pitch;
            }
            return;
        }
        LocalPlayer pl = Minecraft.getInstance().player;
        double dist = pl == null ? 0 : Math.hypot(Mth.wrapDegrees(yaw - pl.getYRot()), pitch - pl.getXRot());
        if (resume) {
            // continue the same hand at speed, re-shaped to this aim's profile so another module's curve (or a
            // straight return) is not inherited from the stopped turn; no ease-in from rest and no new random draw
            hand = savedHand.withShape(profile.curve(), profile.curvePeak());
            turnElapsed = Math.max(savedElapsed, 0.12);
            overshooting = false;
            finalYaw = yaw;
            finalPitch = pitch;
            targetYaw = yaw;
            targetPitch = pitch;
            turnStart = Math.max(dist, 1e-3);
            return;
        }
        if (firstAim) {
            // the shape of a turn is chosen once, from rest
            turnStart = Math.max(dist, 1e-3);
            hand = HandTurn.rest(profile.curve(), profile.curvePeak(), ThreadLocalRandom.current());
            turnElapsed = 0;
        } else {
            // a target that keeps moving while the same turn runs (a flight's heading drifting, an opponent
            // strafing) keeps the bow it started with: choosing a new random bow on every retarget turned each small
            // step of a tracking turn into a wobble around the line. A farther aim still gets a full bow.
            turnStart = Math.max(turnStart, Math.min(dist, 180));
        }
        finalYaw = yaw;
        finalPitch = pitch;
        if (firstAim) {
            overshooting = pl != null && dist >= p.overshootMin() && p.overshootChance() > 0
                    && ThreadLocalRandom.current().nextFloat() < p.overshootChance();
        }
        if (overshooting) {
            double dy = Mth.wrapDegrees(yaw - pl.getYRot()) / dist, dp = (pitch - pl.getXRot()) / dist;
            double extra = p.overshootDeg() * (0.6 + 0.8 * ThreadLocalRandom.current().nextDouble());
            targetYaw = (float) (yaw + dy * extra);
            targetPitch = Mth.clamp((float) (pitch + dp * extra), -90f, 90f);
        } else {
            targetYaw = yaw;
            targetPitch = pitch;
        }
    }

    /** Chooses the profile for an aim call: a new turn takes the requested one, a running turn keeps its own. */
    static Profile profileFor(Profile running, Profile requested, boolean newTurn) {
        return newTurn ? requested : running;
    }

    /** Turns back to a view, then stops by itself. Moving the mouse cancels it. */
    public static void returnTo(float yaw, float pitch, Profile p) {
        returnTo(yaw, pitch, p, 0, null);
    }

    /** Like {@link #returnTo(float, float, Profile)}, starting after {@code delaySeconds}. */
    public static void returnTo(float yaw, float pitch, Profile p, double delaySeconds) {
        returnTo(yaw, pitch, p, delaySeconds, null);
    }

    /** Like {@link #returnTo(float, float, Profile, double)}, recording who asked, so only that caller can stop it. */
    public static void returnTo(float yaw, float pitch, Profile p, double delaySeconds, Object who) {
        overshooting = false;
        aim(yaw, pitch, new Profile(p.maxSpeed(), p.minSpeed(), p.ease(), p.curve(), 0f, 0f, 1e9f,
                p.curvePeak(), p.correctionEase()), false);
        returning = true;
        returnAt = System.nanoTime() + (long) (delaySeconds * 1e9);
        returner = who;
    }

    /** The caller a look back was started for: another module's turn is not stopped by mistake. */
    private static Object returner;

    private static long returnAt;

    // the player's own mouse movement, measured before anything synthetic is added: when, and how far it would turn
    // the view (yaw, pitch degrees), for the last moments
    private static final int SAMPLES = 512;
    private static final long[] moveAt = new long[SAMPLES];
    private static final double[] moveYaw = new double[SAMPLES];
    private static final double[] movePitch = new double[SAMPLES];
    private static int moveHead;

    /** Called by the mouse handler with the player's own movement this frame (raw mouse counts). */
    public static void noteUserMovement(double dx, double dy) {
        Minecraft mc = Minecraft.getInstance();
        double per = degreesPerCount();
        double dYaw = dx * per * (mc.options.invertMouseX().get() ? -1 : 1);
        double dPitch = dy * per * (mc.options.invertMouseY().get() ? -1 : 1);
        // the player's own hand, at the one point before anything synthetic is added. Recorded only while a
        // recording is armed; with none armed this is a boolean check and the movement below runs exactly as before.
        CameraRecorder.record(System.nanoTime(), (float) dYaw, (float) dPitch, (float) per, scoping());
        if (dx == 0 && dy == 0) return;
        moveHead = (moveHead + 1) % SAMPLES;
        moveAt[moveHead] = System.nanoTime();
        moveYaw[moveHead] = dYaw;
        movePitch[moveHead] = dPitch;
    }

    /** The player's own net turn over the last {@code millis} milliseconds: {yaw, pitch} degrees. */
    public static double[] userNet(long millis) {
        long since = System.nanoTime() - millis * 1_000_000L;
        double y = 0, p = 0;
        for (int i = 0, k = moveHead; i < SAMPLES; i++, k = (k - 1 + SAMPLES) % SAMPLES) {
            if (moveAt[k] == 0 || moveAt[k] < since) break;
            y += moveYaw[k];
            p += movePitch[k];
        }
        return new double[]{y, p};
    }

    /**
     * True if the player has turned the view by more than {@code degrees} (net, so steady tracking back and forth
     * doesn't add up) within the last {@code millis} milliseconds, whether or not the camera was held at the time.
     */
    public static boolean userMoved(double degrees, long millis) {
        double[] n = userNet(millis);
        return Math.hypot(n[0], n[1]) > degrees;
    }

    /**
     * Like {@link #userMoved}, but movement towards where the current turn is going doesn't count: only a flick
     * away from it (or sideways past it) does.
     */
    public static boolean userMovedAway(double degrees, long millis) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (!active || p == null) return true;
        float goalYaw = overshooting ? finalYaw : targetYaw, goalPitch = overshooting ? finalPitch : targetPitch;
        return userMovedAway(degrees, millis, goalYaw, goalPitch);
    }

    /**
     * Like {@link #userMovedAway(double, long)}, measured against an explicit view instead of the current turn: for a
     * caller that gives the mouse back between turns but still holds a spot, so a flick towards it doesn't count as
     * a flick away.
     */
    public static boolean userMovedAway(double degrees, long millis, float viewYaw, float viewPitch) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return true;
        return userMovedAway(degrees, millis, viewYaw, viewPitch, p.getYRot(), p.getXRot());
    }

    /**
     * Like {@link #userMovedAway(double, long, float, float)}, measured from an explicit view rather than your player:
     * while a held view is where you look, your hand turns that view, not your player, so a flick has to be judged
     * against the view you see.
     */
    public static boolean userMovedAway(double degrees, long millis, float viewYaw, float viewPitch,
                                        float fromYaw, float fromPitch) {
        double[] n = userNet(millis);
        double len = Math.hypot(n[0], n[1]);
        if (len <= degrees) return false;
        double ty = Mth.wrapDegrees(viewYaw - fromYaw), tp = viewPitch - fromPitch;
        double tl = Math.hypot(ty, tp);
        if (tl < 1e-3) return true; // already there: any big move is leaving it
        return (n[0] * ty + n[1] * tp) / (len * tl) < 0.5; // not mostly towards it
    }

    public static boolean overshooting() {
        return active && overshooting;
    }

    public static boolean returning() {
        return active && returning;
    }

    /** Stops the look back only when it is the one {@code who} began; another module's turn is left alone. */
    public static void stopReturn(Object who) {
        if (returning && returner == who) stop();
    }

    /** Whether the look back running now was begun by {@code who} (and is still turning). */
    public static boolean returningFor(Object who) {
        return returning && returner == who;
    }

    /**
     * Whether a new aim may continue the hand a turn stopped with moments ago: the same view (within
     * {@link #CONTINUE_DEG}) and no longer than {@link #CONTINUE_NANOS} after it stopped. Pure, for tests.
     */
    static boolean canResume(long stoppedAtNanos, long now, float stopYaw, float stopPitch, float yaw, float pitch) {
        if (stoppedAtNanos == 0 || now < stoppedAtNanos || now - stoppedAtNanos > CONTINUE_NANOS) return false;
        return Math.hypot(Mth.wrapDegrees(yaw - stopYaw), pitch - stopPitch) <= CONTINUE_DEG;
    }

    /** Stops turning and gives the mouse back to the player. */
    public static void stop() {
        if (hand != null) {
            // keep the hand it stopped with: a resume on nearly the same view picks it up again (see aim)
            savedHand = hand;
            savedElapsed = turnElapsed;
            savedHandAt = System.nanoTime();
            // where the camera actually stopped, not the solved aim: a working view or an early stop can sit away
            // from the solved point, and a resume must be judged against the view the player sees
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer pl = mc == null ? null : mc.player;
            savedYaw = pl != null ? pl.getYRot() : finalYaw;
            savedPitch = pl != null ? pl.getXRot() : finalPitch;
        }
        active = false;
        holdCamera = false;
        returning = false;
        returner = null;
        overshooting = false;
        pull = 1;
        carryX = carryY = 0;
        hand = null;
        turnElapsed = 0;
        correcting = false;
        steer = SteerBlend.State.NONE;
        lastErrYaw = 0;
        lastErrPitch = 0;
        steeredAt = 0;
    }

    public static boolean active() {
        return active;
    }

    /**
     * Whether the player's own mouse is steering the camera right now: the last frame's movement was not mostly
     * towards the turn, so the aura took no step and the camera followed the player's hand. Callers that time out a
     * turn must not count this time against it; the turn waits for the player's hand to stop.
     */
    public static boolean steering() {
        if (!active) return false;
        if (HeldView.steering()) return true; // Keep view: the player's mouse moves the held view, not the player's yaw
        return steeredAt != 0 && System.nanoTime() - steeredAt <= 120_000_000L;
    }

    /**
     * Whether the current turn has arrived: the camera is on the aim point and only holding it. A caller that clicks
     * can go ahead now; while a turn is still moving the view, a click would land where the crosshair was a frame ago.
     * False for a turn that is overshooting or looking back, and when nothing is turning.
     */
    public static boolean settled() {
        if (!active || overshooting || returning) return false;
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return false;
        double dYaw = Mth.wrapDegrees(targetYaw - p.getYRot());
        double dPitch = targetPitch - p.getXRot();
        return MouseCounts.arrived(dYaw, dPitch, degreesPerCount());
    }

    /** Whether the current turn is going to exactly the view {@code yaw, pitch}, so a module can tell its turn from another's. */
    public static boolean aimingAt(float yaw, float pitch) {
        if (!active || overshooting || returning) return false;
        return Math.abs(Mth.wrapDegrees(yaw - targetYaw)) < 0.01f && Math.abs(pitch - targetPitch) < 0.01f;
    }

    /**
     * Whether the turn now running ends at this view, even while it is on the way past it: an overshoot keeps the same
     * goal, so the module that asked for the turn can stop its own overshoot. {@link #aimingAt} cannot see that, because
     * the turn is then aimed past the view on purpose.
     */
    public static boolean turningTo(float yaw, float pitch) {
        if (!active) return false;
        return Math.abs(Mth.wrapDegrees(yaw - finalYaw)) < 1f && Math.abs(pitch - finalPitch) < 1f;
    }

    public static boolean holdingCamera() {
        return active && holdCamera;
    }

    /** Whether a spyglass is being looked through, which divides the turn per mouse count by eight. */
    public static boolean scoping() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.options.getCameraType().isFirstPerson() && mc.player.isScoping();
    }

    /** Degrees the camera turns for one mouse count, given the current sensitivity (and spyglass). */
    public static double degreesPerCount() {
        return MouseCounts.degreesPerCount(Minecraft.getInstance().options.sensitivity().get(), scoping());
    }

    /**
     * Mouse counts to add this frame, as {x, y}. Called from the mouse handler right before it turns the player.
     * {@code pendingDx, pendingDy} are the player's own raw mouse counts for this same frame, which the game adds
     * after this returns (or zeros when the camera is held, see MouseHandlerMixin). The step is the profile's ease law
     * shaped by this turn's {@link HandTurn}: slower out of rest, varied in pace, never faster than the speed limit,
     * along a path that bows out and back across the line when a curve is set.
     *
     * <p>The remaining error is measured after the player's own movement, so the two steps never overshoot each
     * other. Any player movement that is not mostly towards the turn's goal (against it, sideways or across it)
     * takes the whole frame's synthetic step ({@link SteerBlend}) so the aura cannot fight the player's hand; movement
     * mostly towards it just leaves less for the aura to add. If the player's movement crosses the target this frame,
     * no synthetic counts are added at all: the camera must not pull back against their flick in the same frame.
     */
    public static double[] frameDelta(double pendingDx, double pendingDy) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - lastFrame) / 1e9);
        lastFrame = now;
        if (!active) return null;
        if (p == null) {
            stop();
            return null;
        }
        if (returning && now < returnAt) return new double[]{0, 0};
        // a screen or a free cursor: these counts would move the cursor, not the camera. A turn nobody has asked for
        // in a while ends here, so it can't swing to an old target once the screen closes.
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed()) {
            if (!returning && now - lastAimAt > 500_000_000L) stop();
            return null;
        }
        turnElapsed += dt;
        hand.advance(dt, ThreadLocalRandom.current());
        double perCount = degreesPerCount();
        boolean invX = mc.options.invertMouseX().get();
        boolean invY = mc.options.invertMouseY().get();
        // the player's own movement this frame in degrees, in the same sign the game will apply it (as noteUserMovement)
        double userYaw = pendingDx * perCount * (invX ? -1 : 1);
        double userPitch = pendingDy * perCount * (invY ? -1 : 1);
        double dYaw = Mth.wrapDegrees(targetYaw - p.getYRot());
        double dPitch = targetPitch - p.getXRot();
        double dist = Math.hypot(dYaw, dPitch);
        // whole mouse counts put the view on a grid perCount apart in each axis: arrived is the nearest point of it,
        // the same rule settled() reports (see MouseCounts.arrived)
        if (MouseCounts.arrived(dYaw, dPitch, perCount)) {
            // on target, the player's own mouse movement now steers the camera off it: mark it for the steering hold
            if (pendingDx != 0 || pendingDy != 0) steeredAt = now;
            if (overshooting) { // reached the overshoot point: now come back to the real target
                overshooting = false;
                targetYaw = finalYaw;
                targetPitch = finalPitch;
                profile = profile.correcting();
                correcting = true; // a recorded correction keeps its full ease; the hand's braking draw is skipped
                turnStart = Math.max(Math.hypot(Mth.wrapDegrees(targetYaw - p.getYRot()),
                        targetPitch - p.getXRot()), 1e-3);
                return new double[]{0, 0};
            }
            if (returning) stop();
            // landed, and nobody has asked for this turn in a while: a caller that forgot to stop can't pin the camera.
            // A caller that still needs the settle hold re-aims every tick, so its hold is never stale.
            if (now - lastAimAt > 200_000_000L) stop();
            return new double[]{0, 0};
        }
        // the error the aura has to close after the player's own movement this frame has already turned the view
        double afterYaw = Mth.wrapDegrees(dYaw - userYaw);
        double afterPitch = dPitch - userPitch;
        double userDeg = Math.hypot(userYaw, userPitch);
        double towardX = dYaw / dist, towardY = dPitch / dist;
        double oppose = SteerBlend.opposeDegrees(userYaw, userPitch, towardX, towardY);
        // any movement that is not mostly towards the goal is the player steering the camera themselves: a turn's
        // timeout must wait for their hand instead of giving up on the spot while they aim
        if (oppose > 0) steeredAt = now;
        boolean crossed = afterYaw * dYaw + afterPitch * dPitch < 0;
        if (crossed || MouseCounts.arrived(afterYaw, afterPitch, perCount)) {
            // the player's own movement reached or passed the target: add nothing against it this frame
            if (crossed) carryX = carryY = 0;
            steer = SteerBlend.resetYield(steer, userDeg, perCount, dt); // an old push's yield must not slow the return
            lastErrYaw = afterYaw;
            lastErrPitch = afterPitch;
            return new double[]{0, 0};
        }
        // a banked fraction belongs to the direction it was saved in: when an axis turns around it would fire as a
        // jump the other way, so drop it on that axis
        if (lastErrYaw != 0 && afterYaw * lastErrYaw < 0) carryX = 0;
        if (lastErrPitch != 0 && afterPitch * lastErrPitch < 0) carryY = 0;
        lastErrYaw = afterYaw;
        lastErrPitch = afterPitch;
        // the hand scales the step and varies the braking ease, except on a correction leg, which keeps its own ease;
        // its speed stays at most 1, so the cap still holds
        double ease = correcting ? profile.ease() : hand.ease(profile.ease());
        steer = SteerBlend.step(steer, oppose, userDeg, perCount, dt);
        double noiseScale = 1 - steer.calm();
        double afterDist = Math.hypot(afterYaw, afterPitch);
        double move = Math.max(afterDist * (1 - Math.exp(-ease * dt)), profile.minSpeed() * dt);
        move = Math.min(Math.min(move, profile.maxSpeed() * dt), afterDist) * pull
                * hand.speed(turnElapsed, noiseScale) * (1 - steer.yield());
        if (move <= 0) {
            // the player's own movement has the whole frame: a banked synthetic fraction must not nudge the camera
            carryX = carryY = 0;
            return new double[]{0, 0};
        }
        // direction: toward the target, bowed sideways by this turn's hand (TurnShape, HandTurn): strongest inside the
        // turn, back across the line near the end, and zero at both ends (a zero curve stays a straight line)
        double ux = afterYaw / afterDist, uy = afterPitch / afterDist;
        double progress = 1 - Math.min(1.0, afterDist / turnStart);
        double bend = hand.bend(progress, turnElapsed, noiseScale);
        double vx = ux - uy * bend, vy = uy + ux * bend;
        double vl = Math.hypot(vx, vy);
        vx /= vl;
        vy /= vl;
        if (profile.curve() > 0) {
            // the per-turn yaw/pitch asymmetry tilts the path; renormalised so the step length is unchanged
            double[] tilted = hand.warp(vx, vy);
            double tl = Math.hypot(tilted[0], tilted[1]);
            if (tl > 1e-12) {
                vx = tilted[0] / tl;
                vy = tilted[1] / tl;
            }
        }
        double sx = vx * move / perCount + carryX;
        double sy = vy * move / perCount + carryY;
        // a mouse reports whole counts: the fraction is kept for the next frame (see MouseCounts)
        MouseCounts.Step whole = MouseCounts.step(sx, sy, afterYaw, afterPitch, perCount);
        carryX = whole.carryX();
        carryY = whole.carryY();
        int cx = whole.x(), cy = whole.y();
        if (invX) cx = -cx;
        if (invY) cy = -cy;
        return new double[]{cx, cy};
    }
}
