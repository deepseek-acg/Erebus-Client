package dev.erebus.client.input;

import dev.erebus.client.module.render.Freecam;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Keeps your view where you are looking while a module turns your player for a moment (Keep view in Crystal Aura, Auto
 * Pearl Catch and Block Clutch).
 *
 * <p>The game normally draws the camera from your player's rotation, the one it sends to the server and throws with.
 * While a module holds the view, the camera is drawn from a separate view instead ({@code HeldViewCameraMixin}), your
 * mouse turns only that view, and the module's simulated mouse movement turns your player as before: the server sees
 * exactly the packets the game builds for any camera turn, and nothing is written to the rotation directly. It is a
 * hidden turn all the same, which is why it is an option and off by default.
 *
 * <p>The movement itself always goes by your player's rotation: the server moves you by the rotation it is sent, and an
 * anticheat that replays your movement (Grim and the like) pulls you back for any step that doesn't match it. To still
 * walk where the screen looks, the keys the game reads are translated while the view is held ({@link HeldViewKeys}):
 * the nearest of the eight key combinations to the way you mean on screen.
 *
 * <p>Once the module lets go, your player turns back onto the view, through the same simulated mouse movement at a
 * base speed picked at random for each catch-up plus your own camera movement at the time ({@link HeldViewSync}), and
 * the camera follows your player again when the two meet. The turn is clamped to the gap, so it cannot pass the view.
 * Nothing may keep them apart:
 * <ul>
 *   <li>During the catch-up your mouse turns your player and the view by the same amount, so you can keep looking
 *       around but can't widen the gap the turn is closing.</li>
 *   <li>A module that stops renewing its hold (switched off, an error) is let go of on the next tick.</li>
 *   <li>Another module that takes the camera, Freecam, death, leaving the world, or a catch-up still unfinished after
 *       {@link #SYNC_LIMIT_NANOS} of game time with the mouse in the game, ends the hold at once: the camera jumps to your
 *       player's rotation, the one the server has.</li>
 * </ul>
 */
public final class HeldView {
    /** Package-private so the state rule can be tested without a client. */
    enum State { OFF, HELD, SYNCING }

    /** The catch-up may run this long with the mouse in the game (a menu pauses it) before the view jumps instead. */
    static final long SYNC_LIMIT_NANOS = 2_000_000_000L;

    private static State state = State.OFF;
    private static Object owner;
    private static MouseSim.Profile profile = MouseSim.Profile.DEFAULT;
    private static float viewYaw;
    private static float viewPitch;
    private static long ticks;
    private static long heldAt;
    private static long syncNanos;
    private static long lastFrame;
    /** When the player's own mouse last moved the held view, nanoseconds; 0 when none has since the hold ended. */
    private static long manualAt;
    // the target the catch-up last gave MouseSim, to tell its own turn from another module's
    private static float aimedYaw;
    private static float aimedPitch;
    private static boolean aimed;
    // the catch-up: a base turn for this hold, and the player's own camera speed, which is added while it lasts
    private static float syncBaseSpeed;
    private static double syncManualSpeed;

    private HeldView() {
    }

    /**
     * Holds the view for {@code who}, to be called every tick it needs it. The first call keeps the camera where it is;
     * a call during the catch-up takes the view back as it now is, so the camera doesn't jump.
     */
    public static void hold(Object who, MouseSim.Profile p) {
        LocalPlayer pl = Minecraft.getInstance().player;
        if (pl == null || Freecam.active() != null) return;
        // riding and gliding steer by the mount or the body, not by the walked keys: the view would hide the aim
        // the server gets, so let go at once and the camera shows that turn instead
        if (pl.isPassenger() || pl.isFallFlying()) {
            if (state != State.OFF) end();
            return;
        }
        if (state == State.OFF) {
            viewYaw = pl.getYRot();
            viewPitch = pl.getXRot();
            syncManualSpeed = 0;
            lastFrame = System.nanoTime(); // the first frame's dt is a frame, not the time since the last hold
        }
        if (state == State.SYNCING) stopOwnTurn();
        state = State.HELD;
        owner = who;
        profile = p;
        heldAt = ticks;
    }

    /** {@code who} is done: your player turns back onto the view. */
    public static void release(Object who) {
        if (state == State.HELD && owner == who) startSync();
    }

    /** Whether the camera is drawn from the held view rather than your player's rotation. */
    public static boolean engaged() {
        return state != State.OFF;
    }

    /** Whether your player is turning back onto the view. */
    public static boolean syncing() {
        return state == State.SYNCING;
    }

    /** Who holds the view, or null. */
    public static Object owner() {
        return state == State.OFF ? null : owner;
    }

    public static float yaw() {
        return viewYaw;
    }

    public static float pitch() {
        return viewPitch;
    }

    /**
     * Whether the player's own mouse moved the held view in the last 120 ms. In Keep view the mouse handler gives
     * those counts to the held view instead of the player's yaw, so a turn's timeout must wait for this as it does for
     * ordinary steering ({@link MouseSim#steering}).
     */
    public static boolean steering() {
        return state != State.OFF && manualAt != 0 && System.nanoTime() - manualAt <= 120_000_000L;
    }

    /** Once per client tick, at its start: lets go of a hold nobody renewed, and ends it when it can't go on. */
    public static void tick() {
        ticks++;
        if (state == State.OFF) return;
        LocalPlayer pl = Minecraft.getInstance().player;
        if (pl == null || pl.isDeadOrDying() || Freecam.active() != null) {
            end();
            return;
        }
        // renewed on the last tick at the latest (the module's pre-tick runs after this)
        if (state == State.HELD && ticks - heldAt > 1) startSync();
    }

    /**
     * Called by the mouse handler every frame, before any simulated movement is added, with your own mouse counts.
     * Turns the view by them, and while the view is held returns true: your movement must then not turn your player,
     * which is holding the module's aim. During the catch-up it moves both (returns false) and aims the turn back.
     */
    public static boolean frame(double dx, double dy, boolean inGame) {
        long now = System.nanoTime();
        long dt = Math.min(100_000_000L, now - lastFrame);
        lastFrame = now;
        if (state == State.OFF) return false;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer pl = mc.player;
        if (pl == null) {
            end();
            return false;
        }
        // the view before your movement this frame: during the catch-up that movement turns your player as well, so the
        // gap the turn has to close is the one before it (aiming at the view after it closed it twice, a step past)
        float beforeYaw = viewYaw, beforePitch = viewPitch;
        double per = MouseSim.degreesPerCount();
        if (inGame && (dx != 0 || dy != 0)) manualAt = now;
        if (inGame) {
            viewYaw += (float) (dx * per * (mc.options.invertMouseX().get() ? -1 : 1));
            viewPitch = Mth.clamp(viewPitch + (float) (dy * per * (mc.options.invertMouseY().get() ? -1 : 1)), -90f, 90f);
        }
        // the player's own speed this frame, with a short tail after the mouse stops: the catch-up is never slower
        // than the hand that moves the view, so the view cannot get away from it
        double dtSeconds = dt / 1e9;
        double manual = inGame ? HeldViewSync.manualSpeed(dx, dy, per, dtSeconds) : 0;
        syncManualSpeed = Math.max(manual, syncManualSpeed * Math.exp(-dtSeconds / HeldViewSync.MANUAL_DECAY_SECONDS));
        if (state == State.HELD) return inGame;
        if (!inGame) return false; // a menu: the catch-up waits, and so does its time limit
        // another module turned the camera since our last frame: it has the camera now, and you see what it does
        if (aimed && MouseSim.active() && !MouseSim.overshooting() && !MouseSim.aimingAt(aimedYaw, aimedPitch)) {
            end();
            return false;
        }
        syncNanos += dt;
        double gapYaw = Mth.wrapDegrees(beforeYaw - pl.getYRot());
        double gapPitch = beforePitch - pl.getXRot();
        if (MouseCounts.arrived(gapYaw, gapPitch, MouseSim.degreesPerCount())) { // met: no mouse step brings them closer
            stopOwnTurn();
            state = State.OFF;
            owner = null;
            return false;
        }
        if (syncNanos > SYNC_LIMIT_NANOS) {
            end();
            return false;
        }
        // your movement this frame turns your player and the view alike, so the gap is the same after it: the turn
        // closes the gap as it was, measured in your player's own yaw range
        aimedYaw = pl.getYRot() + (float) gapYaw;
        aimedPitch = beforePitch;
        // a base for this catch-up, plus your own speed; the frame cap keeps it from passing the gap, so it cannot
        // outrun the view it is closing on
        double gap = Math.hypot(gapYaw, gapPitch);
        float top = (float) HeldViewSync.topSpeed(gap, syncBaseSpeed, syncManualSpeed, dtSeconds);
        float low = Math.min(syncBaseSpeed, top);
        MouseSim.aim(aimedYaw, aimedPitch,
                new MouseSim.Profile(top, low, profile.ease(), profile.curve(), 0f, 0f, 1e9f), false);
        aimed = true;
        return false;
    }

    private static void startSync() {
        state = State.SYNCING;
        syncNanos = 0;
        // a base picked for this catch-up; the player's own speed is measured each frame
        syncBaseSpeed = HeldViewSync.baseSpeed(ThreadLocalRandom.current().nextDouble());
        aimed = false;
    }

    /** Ends the hold now: the camera shows your player's rotation again, wherever that is. */
    private static void end() {
        stopOwnTurn();
        state = State.OFF;
        owner = null;
        manualAt = 0;
    }

    private static void stopOwnTurn() {
        if (aimed && MouseSim.aimingAt(aimedYaw, aimedPitch)) MouseSim.stop();
        aimed = false;
    }
}
