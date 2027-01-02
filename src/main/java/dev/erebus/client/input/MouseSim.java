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
 * frame, so a turn reads as a hand on a mouse instead of a clean curve. That costs a turn up to two ticks, so one with
 * a deadline asks for a {@link Profile#promptly() prompt} profile, which keeps the bow and leaves the pace alone.
 *
 * <p>A turn always moves by its full step, whatever the player's mouse does ({@link TurnStep}): the player's own
 * movement is added to it, and is only counted first so the two never overshoot the target together. How much of the
 * player's movement reaches the camera is a separate choice of the module ({@link #handShare}). Synthetic hand noise
 * is calmed while the player is moving their mouse ({@link SteerBlend}), and a turn that stops and resumes on nearly
 * the same view within {@link #CONTINUE_NANOS} keeps its hand instead of starting a new one.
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
     * @param prompt          whether the turn has a deadline: it then follows the plain ease law from its first frame
     *                        ({@code BridgeMath.turnTicks} models it), without the hand's slower start and uneven pace
     * @param flow            whether the turn is one movement with what came before it: it starts from the speed the
     *                        hand already has ({@link HandGlide}) instead of from rest, and its top speed goes with
     *                        how wide it is ({@link TurnPace#sized})
     */
    public record Profile(float maxSpeed, float minSpeed, float ease, float curve, float overshootChance,
                          float overshootDeg, float overshootMin, float curvePeak, float correctionEase,
                          boolean prompt, boolean flow) {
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

        /** A profile that sets the bow peak and the correction ease, with the hand's pace. */
        public Profile(float maxSpeed, float minSpeed, float ease, float curve, float overshootChance,
                       float overshootDeg, float overshootMin, float curvePeak, float correctionEase) {
            this(maxSpeed, minSpeed, ease, curve, overshootChance, overshootDeg, overshootMin, curvePeak,
                    correctionEase, false, false);
        }

        /** The same turn as one movement with whatever the hand was doing before it. */
        public Profile flowing() {
            return flow ? this : new Profile(maxSpeed, minSpeed, ease, curve, overshootChance, overshootDeg,
                    overshootMin, curvePeak, correctionEase, prompt, true);
        }

        /** The same turn with a deadline: it leaves at full speed and lands when the plain ease law says. */
        public Profile promptly() {
            return prompt ? this : new Profile(maxSpeed, minSpeed, ease, curve, overshootChance, overshootDeg,
                    overshootMin, curvePeak, correctionEase, true, flow);
        }

        /** The same turn between two other speeds. */
        Profile withSpeeds(float max, float min) {
            return new Profile(max, min, ease, curve, overshootChance, overshootDeg, overshootMin, curvePeak,
                    correctionEase, prompt, flow);
        }

        /** The same turn on its way back from an overshoot: uses the correction ease, never below {@code ease}. */
        public Profile correcting() {
            float fast = Math.max(ease, correctionEase);
            if (fast == ease) return this;
            return new Profile(maxSpeed, minSpeed, fast, curve, overshootChance, overshootDeg, overshootMin, curvePeak,
                    correctionEase, prompt, flow);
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
    /** Plain scale of every step: 1 is the profile's full speed. */
    private static double speed = 1;
    private static long lastFrame;
    /** When a turn was last asked for, so one nobody asks for any more lets the camera go ({@link #abandoned}). */
    private static long lastAimAt;
    /** How many turns have been asked for so far. */
    private static int asked;
    /** The frame-by-frame step, with the count fractions it banks. */
    private static final TurnStep step = new TurnStep();

    // the current turn's shape
    private static double turnStart;      // angular distance when the turn began
    /** The hand for the current turn (ease-in, varied pace, S-shaped bow); null when nothing is turning. */
    static HandTurn hand; // package-private for the tests
    /** Seconds into the current turn, summed frame by frame with the same dt the step uses. */
    private static double turnElapsed;
    /** True while the camera returns from an overshoot: that leg keeps the profile's own ease, unvaried. */
    private static boolean correcting;
    private static boolean overshooting;
    private static float finalYaw;
    private static float finalPitch;

    /** How long a turn that pins the camera (held, or resting on its target) outlives the last call for it: 4 ticks. */
    private static final long PINNED_NANOS = 200_000_000L;
    /** The same for any other turn, and for one waiting behind a screen, nanoseconds. */
    private static final long UNASKED_NANOS = 500_000_000L;

    /** The hand's own speed, kept between the turns of a flowing profile. */
    private static final HandGlide glide = new HandGlide();
    /** Where the hand may move about while its caller works from here, or null when it isn't doing that. */
    private static HandGlide.Room room;
    private static long roomAt;
    /** Whether a glide (or what is left of one after the caller let go) still moves the camera. */
    private static boolean gliding;
    private static double glideCalm;
    /** Fractions of a count the glide has left over, {x, y}. */
    private static final double[] glideCarry = new double[2];
    /** How long a room is good for after the call that gave it: three ticks. */
    static final long ROOM_NANOS = 150_000_000L;
    /** How near a flowing turn has to come to the point past its target before it turns back, degrees. */
    static final double PAST_DEG = 0.9;
    /** Head start on the hand's slower start for a flowing turn, which bends from the speed it has instead, seconds. */
    static final double FLOW_START = 0.06;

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

    /** How long a {@link #handShare} lasts after the call that set it, nanoseconds: three ticks. */
    static final long SHARE_NANOS = 150_000_000L;
    /** Who set the share of the player's own movement that counts, or null for none. */
    private static Object shareOwner;
    private static double share = 1;
    private static long shareAt;
    /** Fractions of the player's own counts left over by the share, {x, y}. */
    private static final double[] shareCarry = new double[2];

    private MouseSim() {
    }

    /** Starts (or retargets) a turn towards this view at the profile's own speed. */
    public static void aim(float yaw, float pitch, Profile p, boolean hold) {
        aim(yaw, pitch, p, hold, 1);
    }

    /**
     * Starts (or retargets) a turn towards this view.
     *
     * @param hold  ignores the player's own mouse movement while it turns and rests on the target
     * @param speed plain scale (0.01..1) of how far the turn moves each frame: at 0.5 the same path takes twice as
     *              long. It says nothing about the player's own mouse, which is what {@link #handShare} is for
     */
    public static void aim(float yaw, float pitch, Profile p, boolean hold, double speed) {
        if (CameraGuard.resting()) return; // the player was just given the camera back
        asked++;
        // the shape of the turn: the module's own, or the one recorded from the player's hand when that style is on.
        // The module's two speed ends are kept; only ease, bow, overshoot and the correction pace come from it.
        p = CameraStyle.shaped(p);
        pitch = Math.clamp(pitch, -90f, 90f);
        long now = System.nanoTime();
        lastAimAt = now;
        MouseSim.speed = Math.clamp((float) speed, 0.01f, 1f);
        holdCamera = hold;
        returning = false;
        returnCarries = false;
        returner = null; // a new turn is not a look back: the old one is gone
        boolean firstAim = !active;
        if (!p.flow()) glide.still(); // another kind of turn: it starts from rest as always
        boolean moving = gliding && p.flow();
        gliding = false;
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
            if (!moving) lastFrame = now; // one that goes on from a glide has no frame to wait for
            step.reset();
        }
        active = true;
        if (!newTurn) {
            // the goal follows an aim that drifts a little every tick: left behind, turningTo() would no longer know
            // the turn for its caller's own, and an overshoot would come back to where the target was
            finalYaw = yaw;
            finalPitch = pitch;
            if (!overshooting) {
                targetYaw = yaw;
                targetPitch = pitch;
            }
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer pl = mc == null ? null : mc.player; // no client in the tests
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
            turnElapsed = profile.flow() ? FLOW_START : 0;
        } else {
            // a target that keeps moving while the same turn runs (a flight's heading drifting, an opponent
            // strafing) keeps the bow it started with: choosing a new random bow on every retarget turned each small
            // step of a tracking turn into a wobble around the line. A farther aim still gets a full bow.
            turnStart = Math.max(turnStart, Math.min(dist, 180));
            // the side it bows to stays, how far is this aim's: another module's turn must not keep the bow of the
            // one it took over from
            hand = hand.withShape(profile.curve(), profile.curvePeak());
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
            targetPitch = Math.clamp((float) (pitch + dp * extra), -90f, 90f);
        } else {
            targetYaw = yaw;
            targetPitch = pitch;
        }
    }

    /** Chooses the profile for an aim call: a new turn takes the requested one, a running turn keeps its own. */
    static Profile profileFor(Profile running, Profile requested, boolean newTurn) {
        return newTurn ? requested : running;
    }

    /**
     * Gives the running turn other speed ends and leaves the rest of it alone, for a caller whose speed limits change
     * while it runs ({@link HeldView}'s catch-up, a turn paced to a deadline): {@link #aim} keeps a running turn's profile while its target stays
     * put.
     */
    public static void retime(float maxSpeed, float minSpeed) {
        profile = profile.withSpeeds(maxSpeed, minSpeed);
    }

    /**
     * Turns back to a view, then stops by itself. Moving the mouse cancels it. A look back has no deadline, so it takes
     * the hand's own pace even with a {@link Profile#promptly() prompt} profile.
     */
    public static void returnTo(float yaw, float pitch, Profile p) {
        returnTo(yaw, pitch, p, 0, null);
    }

    /** Like {@link #returnTo(float, float, Profile)}, starting after {@code delaySeconds}. */
    public static void returnTo(float yaw, float pitch, Profile p, double delaySeconds) {
        returnTo(yaw, pitch, p, delaySeconds, null);
    }

    /** Like {@link #returnTo(float, float, Profile, double)}, recording who asked, so only that caller can stop it. */
    public static void returnTo(float yaw, float pitch, Profile p, double delaySeconds, Object who) {
        if (CameraGuard.resting()) return;
        overshooting = false;
        aim(yaw, pitch, new Profile(p.maxSpeed(), p.minSpeed(), p.ease(), p.curve(), 0f, 0f, 1e9f,
                p.curvePeak(), p.correctionEase()), false);
        returning = true;
        returnAt = System.nanoTime() + (long) (delaySeconds * 1e9);
        returner = who;
    }

    /**
     * Like {@link #returnTo(float, float, Profile, double, Object)}, but the player's own mouse doesn't end it: what
     * they turn meanwhile moves the view it goes back to by as much ({@link #carryReturn}). For a look back that takes
     * its time, which the first count of a hand that is never quite still would otherwise leave half done.
     */
    public static void returnWithHand(float yaw, float pitch, Profile p, Object who) {
        returnTo(yaw, pitch, p, 0, who);
        returnCarries = true;
    }

    /**
     * The player's own movement during a look back, as mouse counts: moves its goal along when it was started by
     * {@link #returnWithHand}. False when it wasn't, and the movement ends the look back instead.
     */
    public static boolean carryReturn(double dx, double dy) {
        if (!returning || !returnCarries) return false;
        Minecraft mc = Minecraft.getInstance();
        double per = degreesPerCount();
        moveGoal(dx * per * (mc.options.invertMouseX().get() ? -1 : 1),
                dy * per * (mc.options.invertMouseY().get() ? -1 : 1));
        return true;
    }

    /** Moves the view the running turn goes to, in degrees. */
    static void moveGoal(double dYaw, double dPitch) {
        targetYaw += (float) dYaw;
        targetPitch = Math.clamp((float) (targetPitch + dPitch), -90f, 90f);
        finalYaw = targetYaw;
        finalPitch = targetPitch;
    }

    /** The view the running turn goes to: {yaw, pitch}. */
    public static float[] goal() {
        return new float[]{finalYaw, finalPitch};
    }

    /** Whether the player's mouse moves the look back's goal instead of ending it. */
    private static boolean returnCarries;

    /** The caller a look back was started for: another module's turn is not stopped by mistake. */
    private static Object returner;

    private static long returnAt;

    /** The player's own mouse movement, measured before anything synthetic is added. */
    private static final HandMoves handMoves = new HandMoves();

    /**
     * Lets only {@code share} (0..1) of the player's own mouse movement turn the camera, whether or not a turn is
     * running: at 0 their mouse does not move it, at 1 all of it counts. Call it every tick it should last: it ends by
     * itself {@link #SHARE_NANOS} after the last call, so a module that stops cannot keep the mouse, and
     * {@link #handShareOff} ends it at once. The latest caller's share is the one that counts, and none does while a
     * module other than its owner has the hands ({@link InputLock}).
     *
     * <p>It doesn't apply in a screen, nor while a view is held ({@link HeldView}), where the player's mouse turns that
     * view. {@link #userNet} and the flick checks built on it still see all of the movement.
     */
    public static void handShare(Object owner, double share) {
        if (shareOwner != owner) shareCarry[0] = shareCarry[1] = 0;
        shareOwner = owner;
        MouseSim.share = Math.clamp(share, 0, 1);
        shareAt = System.nanoTime();
    }

    /** All of the player's own movement counts again, if the share now in force is {@code owner}'s. */
    public static void handShareOff(Object owner) {
        if (shareOwner == owner) shareOwner = null;
    }

    /** The share of the player's own movement that counts at {@code now} ({@link System#nanoTime}). */
    static double handShareAt(long now) {
        if (shareOwner == null || now - shareAt > SHARE_NANOS || InputLock.heldByOther(shareOwner)) return 1;
        return share;
    }

    /** The player's own counts for this frame as the share now in force leaves them. Called by the mouse handler. */
    public static double[] sharedHand(double dx, double dy) {
        return scaledHand(dx, dy, handShareAt(System.nanoTime()), shareCarry);
    }

    /**
     * Mouse counts scaled by {@code share}, as whole counts. What the rounding leaves over is kept in {@code carry}
     * ({x, y}, updated here) for the next frame, so a slow movement of a count a frame still adds up to its share
     * instead of vanishing. A share of 1 passes the counts on untouched.
     */
    static double[] scaledHand(double dx, double dy, double share, double[] carry) {
        if (share >= 1 || share <= 0) {
            carry[0] = carry[1] = 0;
            return share >= 1 ? new double[]{dx, dy} : new double[]{0, 0};
        }
        double wantX = dx * share + carry[0], wantY = dy * share + carry[1];
        long x = Math.round(wantX), y = Math.round(wantY);
        carry[0] = wantX - x;
        carry[1] = wantY - y;
        return new double[]{x, y};
    }

    /**
     * The player's own counts a turn has to reckon with this frame, for {@link #frameDelta}: none while the camera is
     * held, as they are thrown away, and none during a held view's catch-up or a look back that goes along with
     * the hand ({@link #carryReturn}), where they turn the view the turn is closing on by just as much and so leave
     * the gap as it was.
     */
    public static double[] pendingHand(double dx, double dy, boolean held, boolean catchingUp) {
        return held || catchingUp ? new double[]{0, 0} : new double[]{dx, dy};
    }

    /**
     * Called by the mouse handler with the player's own movement this frame: raw mouse counts, before any
     * {@link #handShare}, so a flick away is still seen while the movement is scaled down.
     */
    public static void noteUserMovement(double dx, double dy) {
        Minecraft mc = Minecraft.getInstance();
        double per = degreesPerCount();
        double dYaw = dx * per * (mc.options.invertMouseX().get() ? -1 : 1);
        double dPitch = dy * per * (mc.options.invertMouseY().get() ? -1 : 1);
        // the player's own hand, at the one point before anything synthetic is added. Recorded only while a
        // recording is armed; with none armed this is a boolean check and the movement below runs exactly as before.
        CameraRecorder.record(System.nanoTime(), (float) dYaw, (float) dPitch, (float) per, scoping());
        if (dx == 0 && dy == 0) return;
        LocalPlayer p = mc.player;
        handMoves.note(System.nanoTime(), dYaw, dPitch, p == null ? 0 : p.getYRot(), p == null ? 0 : p.getXRot());
    }

    /** The player's own net turn over the last {@code millis} milliseconds: {yaw, pitch} degrees. */
    public static double[] userNet(long millis) {
        return handMoves.net(System.nanoTime(), millis);
    }

    /**
     * Where the player's hand alone would have turned the view over the last {@code millis} milliseconds, with all of
     * its movement counted ({@link #handShare}) and no module turning: {yaw, pitch}, or null when it didn't move.
     */
    public static float[] handView(long millis) {
        return handMoves.view(System.nanoTime(), millis);
    }

    /**
     * Whether the player's hand moved more than {@code degrees} away from a view (or sideways of it, or on past it)
     * within the last {@code millis} milliseconds. Unlike {@link #userMovedAway} it goes by where the hand was taking
     * the camera and not by where the camera ended up, so it holds while a {@link #handShare} or a turn keeps the
     * camera from following.
     */
    public static boolean handLeaves(double degrees, long millis, float viewYaw, float viewPitch) {
        return handMoves.leaves(degrees, System.nanoTime(), millis, viewYaw, viewPitch);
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

    /**
     * The number of the latest call that asked for a turn. A caller that notes it right after its own call can tell
     * its turn from another module's, even from one to exactly the same view.
     */
    public static int asked() {
        return asked;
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
        glide.still();
        gliding = false;
        endTurn();
    }

    /**
     * Ends the turn without stopping the hand: from here it moves about inside {@code within}, where any view still
     * makes the caller's next click, until the caller turns again, lets go or stops asking. Nothing is turning any
     * more as far as {@link #active} is concerned, and the player's own mouse counts as it does with no turn running.
     */
    public static void glide(HandGlide.Room within) {
        if (CameraGuard.resting()) return; // the player was just given the camera back
        boolean turning = active;
        if (active) endTurn();
        if (!gliding) {
            if (!turning) lastFrame = System.nanoTime();
            glideCarry[0] = glideCarry[1] = 0;
            glideCalm = 0;
        }
        gliding = true;
        room = within;
        roomAt = System.nanoTime();
    }

    /** Lets go of the camera the way a hand does: the turn or glide ends, and its speed runs out by itself. */
    public static void letGo() {
        if (active && !profile.flow()) glide.still();
        if (active) endTurn();
        room = null;
        gliding = glide.speed() > HandGlide.STILL;
    }

    /** Ends a glide at once, for a camera that is the player's from now on. A turn somebody has running stays. */
    public static void stopGlide() {
        if (active) return;
        glide.still();
        gliding = false;
    }

    /** Whether the hand is moving about between two turns. */
    public static boolean gliding() {
        return gliding;
    }

    /**
     * Mouse counts to add this frame while nothing is turning, as {x, y}, or null when the hand is at rest. The
     * player's own counts of the frame go in as the game will apply them: a moving mouse calms the glide, and ends one
     * its caller has already let go of.
     */
    public static double[] glideDelta(double handX, double handY) {
        if (!gliding || active) return null;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        long now = System.nanoTime();
        double dt = Math.min(0.1, (now - lastFrame) / 1e9);
        lastFrame = now;
        boolean asked = room != null && now - roomAt <= ROOM_NANOS;
        if (p == null || mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed() || CameraGuard.resting()
                || !asked && (handX != 0 || handY != 0 || glide.speed() <= HandGlide.STILL)) {
            glide.still();
            gliding = false;
            return null;
        }
        double perCount = degreesPerCount();
        boolean invX = mc.options.invertMouseX().get(), invY = mc.options.invertMouseY().get();
        glideCalm = SteerBlend.calm(glideCalm, Math.hypot(handX, handY) * perCount, perCount, dt);
        double[] move = asked
                ? glide.glide(room, p.getYRot() + handX * perCount * (invX ? -1 : 1),
                        p.getXRot() + handY * perCount * (invY ? -1 : 1), glideCalm, dt, ThreadLocalRandom.current())
                : glide.coast(dt);
        int[] counts = wholeCounts(move, perCount);
        return new double[]{invX ? -counts[0] : counts[0], invY ? -counts[1] : counts[1]};
    }

    /** A glide's movement in whole counts; the fraction is kept for the next frame. */
    private static int[] wholeCounts(double[] degrees, double perCount) {
        double x = degrees[0] / perCount + glideCarry[0], y = degrees[1] / perCount + glideCarry[1];
        int nx = (int) Math.rint(x), ny = (int) Math.rint(y);
        glideCarry[0] = x - nx;
        glideCarry[1] = y - ny;
        return new int[]{nx, ny};
    }

    private static void endTurn() {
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
        speed = 1;
        step.reset();
        hand = null;
        turnElapsed = 0;
        correcting = false;
    }

    public static boolean active() {
        return active;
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
        return MouseCounts.arrived(dYaw, dPitch, degreesPerCount(), p.getYRot());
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

    /** Turns the player by this many mouse counts to the side at once, as the game does with a frame's movement. */
    public static void turnNow(int counts) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) p.turn(counts * degreesPerCount() / 0.15, 0); // Entity.turn takes 0.15 degrees a unit
    }

    /**
     * Whether nobody wants the running turn any more: the module that asked for it has not asked again for
     * {@code sinceAsked} nanoseconds. A module that still wants its turn asks every tick, but one that lost the hands
     * to another mid-turn ({@link InputLock}), or failed, just goes quiet. Whether the turn has landed must not decide
     * it: one that never lands (a yaw the boat won't let you turn to) would otherwise keep the mouse for good. One that
     * pins the camera is let go of soonest, a look back is asked for only once and ends by itself. Pure, for tests.
     */
    static boolean abandoned(long sinceAsked, boolean landed, boolean held, boolean returning) {
        return !returning && sinceAsked > (landed || held ? PINNED_NANOS : UNASKED_NANOS);
    }

    /**
     * Mouse counts to add this frame, as {x, y}. Called from the mouse handler right before it turns the player.
     * {@code pendingDx, pendingDy} are the player's own mouse counts for this same frame as the game will apply them,
     * after any {@link #handShare} (see {@link #pendingHand}). The step itself is {@link TurnStep}'s: the profile's
     * ease law shaped by this turn's {@link HandTurn}, never faster than the speed limit.
     *
     * <p>The remaining error is measured after the player's own movement, so the two never overshoot each other. Beyond
     * that the movement changes nothing: moved sideways or against the turn, the mouse is added to a turn that goes on
     * at its full step. If the player's movement crosses the target this frame, no synthetic counts are added at all:
     * the camera must not pull back against their flick in the same frame.
     *
     * @return null when there is nothing to add, which is also how a turn nobody wants any more ends
     *         ({@link #abandoned})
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
        if (mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed()) {
            if (abandoned(now - lastAimAt, false, false, returning)) stop();
            return null;
        }
        double perCount = degreesPerCount();
        double dYaw = Mth.wrapDegrees(targetYaw - p.getYRot());
        double dPitch = targetPitch - p.getXRot();
        // whole mouse counts put the view on a grid perCount apart in each axis: arrived is the nearest point of it,
        // the same rule settled() reports (see MouseCounts.arrived)
        boolean arrived = MouseCounts.arrived(dYaw, dPitch, perCount, p.getYRot());
        // before anything is turned, whether it got there or not: the mouse is the player's from this frame on
        if (abandoned(now - lastAimAt, arrived && !overshooting, holdCamera, returning)) {
            stop();
            return null;
        }
        turnElapsed += dt;
        hand.advance(dt, ThreadLocalRandom.current());
        boolean invX = mc.options.invertMouseX().get();
        boolean invY = mc.options.invertMouseY().get();
        // the player's own movement this frame in degrees, in the same sign the game will apply it (as noteUserMovement)
        double userYaw = pendingDx * perCount * (invX ? -1 : 1);
        double userPitch = pendingDy * perCount * (invY ? -1 : 1);
        if (arrived || overshooting && profile.flow() && Math.hypot(dYaw, dPitch) <= PAST_DEG) {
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
            if (returning) stop(); // any other turn rests here for as long as its caller asks for it
            return new double[]{0, 0};
        }
        int[] counts = step.frame(new TurnStep.Turn(profile, hand, correcting, turnElapsed, turnStart, speed,
                        profile.flow() ? glide : null),
                dYaw, dPitch, userYaw, userPitch, perCount, p.getYRot(), dt);
        return new double[]{invX ? -counts[0] : counts[0], invY ? -counts[1] : counts[1]};
    }
}
