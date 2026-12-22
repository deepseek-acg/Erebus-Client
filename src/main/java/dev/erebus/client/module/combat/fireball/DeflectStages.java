package dev.erebus.client.module.combat.fireball;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * The fireball deflect's stage machine, as pure logic: {@code IDLE → TURN → HIT → BACK → IDLE}. Each client tick the
 * module reads the game into a {@link Tick} and applies the {@link Step} it gets back: the next stage, whether to
 * click the attack key now, and whether to give the hands back.
 *
 * <p>TURN holds the hands and turns the camera onto the deflect line; the click goes out once the fireball is in
 * reach and under the crosshair and the view the server will use (sent at the end of the previous tick) is on line,
 * or regardless of the line on the last tick it can still be reached. HIT waits for the fireball to turn round,
 * with one retry click; BACK hands the view back. A screen, Block Clutch or another module's hands drop the turn
 * at once.
 */
public final class DeflectStages {
    /** Ticks into HIT at which one more click goes out if the fireball has not turned round. */
    static final int RETRY_TICK = 2;
    /** Ticks into HIT after which the hit is given up on. */
    static final int HIT_TICKS = 3;
    /** Ticks a turn is started early on top of what the slowest turn speed needs: the camera eases in at the end. */
    static final int TURN_MARGIN_TICKS = 2;
    /** Ticks from asking MouseSim for a view to the click the server applies that view to. */
    static final int AIM_LEAD_TICKS = 2;
    private static final double TICKS_PER_SECOND = 20;

    public enum Stage { IDLE, TURN, HIT, BACK }

    /**
     * What the module saw this tick.
     *
     * @param threat              a fireball worth deflecting is being handled (see {@link #turnNeeded} for when one
     *                            far off counts); in HIT: the clicked fireball is still there and still a threat
     * @param inReach             its pick box is within your entity reach now
     * @param sentViewOnLine      the view sent at the end of the previous tick lies on the deflect line
     * @param crosshairOnFireball the game's crosshair is on that fireball
     * @param lastChance          this is the last tick it is within reach
     * @param blocked             a screen is open, Block Clutch is catching, or another module holds the hands
     * @param deflected           the fireball has turned round since the click, or is yours now
     * @param ticksInStage        ticks since the current stage began (0 on the tick it began)
     */
    public record Tick(boolean threat, boolean inReach, boolean sentViewOnLine, boolean crosshairOnFireball,
                       boolean lastChance, boolean blocked, boolean deflected, int ticksInStage) {
    }

    /** What to do: the stage to go to, whether to click the attack key now, whether to give the hands back now. */
    public record Step(Stage next, boolean click, boolean release) {
    }

    private DeflectStages() {
    }

    public static Step step(Stage stage, Tick t) {
        return switch (stage) {
            case IDLE -> new Step(t.threat() && !t.blocked() ? Stage.TURN : Stage.IDLE, false, false);
            case TURN -> {
                if (t.blocked() || !t.threat()) yield new Step(Stage.BACK, false, true);
                yield clickable(t) ? new Step(Stage.HIT, true, false) : new Step(Stage.TURN, false, false);
            }
            case HIT -> {
                if (t.blocked()) yield new Step(Stage.BACK, false, true);
                // turned round, gone (exploded, or no longer coming at you), or given up on: hand the view back
                if (t.deflected() || !t.threat() || t.ticksInStage() >= HIT_TICKS) {
                    yield new Step(Stage.BACK, false, false);
                }
                // the first click can be dropped (the server's view a little off, a swing still recovering): once more
                yield new Step(Stage.HIT, t.ticksInStage() == RETRY_TICK && clickable(t), false);
            }
            // the module hands the view back on entering BACK; the hands are let go at once when the turn is cut
            // short, else on the BACK step
            case BACK -> new Step(Stage.IDLE, false, true);
        };
    }

    private static boolean clickable(Tick t) {
        return t.inReach() && t.crosshairOnFireball() && (t.sentViewOnLine() || t.lastChance());
    }

    /**
     * Whether a threat needs the camera now: it is in reach already, or its reach window opens within the ticks the
     * turn takes at the slowest turn speed ({@code turnDegrees / minTurnSpeed}, in ticks, plus a margin). A threat
     * further off leaves the camera free until then, so a melee trade is not interrupted for a fireball still far
     * away. No window (never in reach within the forecast) means nothing can be clicked, so no turn.
     */
    public static boolean turnNeeded(DeflectMath.Window w, double turnDegrees, double minTurnSpeed) {
        if (w == null) return false;
        if (w.first() <= 0) return true;
        double ticks = turnDegrees / Math.max(1e-3, minTurnSpeed / TICKS_PER_SECOND) + TURN_MARGIN_TICKS;
        return w.first() <= ticks;
    }

    /**
     * Forecast tick to aim at so the view lines up when it is used. The camera turns in the frames after a tick, the
     * view is sent at the end of the next tick, and the server applies it to the click of the tick after that: an aim
     * asked for now serves the click two ticks on. Before reach, aim where the fireball comes into reach; never past
     * the last tick it can be hit.
     */
    public static int aimTick(DeflectMath.Window w) {
        return Math.max(w.first(), Math.min(AIM_LEAD_TICKS, w.last()));
    }

    /**
     * Index of the threat to handle now: the most urgent among those that need the camera now (in reach, or their
     * turn has to start within the turn time), so a fireball still out of reach never hides one that is in reach;
     * -1 when none does. {@code turnDegrees[i]} is the turn from the current view to threat i's aim.
     */
    public static int dueIndex(List<DeflectMath.Threat> threats, List<DeflectMath.Window> windows,
                               double[] turnDegrees, double minTurnSpeed) {
        List<DeflectMath.Threat> due = new ArrayList<>();
        List<Integer> from = new ArrayList<>();
        for (int i = 0; i < threats.size(); i++) {
            if (!turnNeeded(windows.get(i), turnDegrees[i], minTurnSpeed)) continue;
            due.add(threats.get(i));
            from.add(i);
        }
        int picked = DeflectMath.mostUrgent(due);
        return picked < 0 ? -1 : from.get(picked);
    }

    /**
     * Whether to leave a fireball alone because it is your own on its way out (a fireball jump, a throw at a block,
     * a wind charge launch). It counts once its velocity has turned more than 90 degrees from the first one seen for
     * it: an opponent hit it back. The owner alone can't tell, as the client keeps you as owner after that hit. With
     * no first velocity yet there is nothing to show it turned, so it is still left alone.
     */
    public static boolean ignoreOwn(boolean ownedByYou, Vec3 firstVel, Vec3 vel) {
        if (!ownedByYou) return false;
        return firstVel == null || vel.dot(firstVel) >= 0;
    }

    /**
     * Whether a fireball that will not hit you itself may be hit back all the same (its blast, or a pass-by). One of a
     * teammate or friend is theirs to throw, until an opponent has sent it back (as in {@link #ignoreOwn}). One of
     * yours that was sent back at you counts only while it comes: once you have hit it, it is yours again and flying
     * away, and a second hit because it bursts nearby would only turn the camera for nothing.
     *
     * @param leaving whether it is on its way out ({@link DeflectMath#leaving})
     */
    public static boolean nearMissCounts(boolean ownedByYou, boolean ownedByFriend, boolean leaving, Vec3 firstVel,
                                         Vec3 vel) {
        if (ownedByYou && leaving) return false;
        return !ignoreOwn(ownedByFriend, firstVel, vel);
    }

    /**
     * Angle in degrees between two views (yaw, pitch as the game has them): how far apart the two look directions
     * are, which near the poles is much less than the yaw difference.
     */
    public static double offLine(float yawA, float pitchA, float yawB, float pitchB) {
        double[] a = look(yawA, pitchA), b = look(yawB, pitchB);
        double dot = a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, dot))));
    }

    /** The game's look vector: yaw 0 looks along +z, positive pitch looks down. */
    private static double[] look(float yaw, float pitch) {
        double y = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return new double[]{-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p)};
    }
}
