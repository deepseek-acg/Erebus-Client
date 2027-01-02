package dev.erebus.client.bot;

import dev.erebus.client.input.HeldView;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.MouseSim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Turns the camera back to an opponent who got out of view, while nothing else uses it. Aim Assist only takes up
 * somebody in its cone, so with them behind you nothing else ever would.
 *
 * <p>It turns with the simulated mouse only and never takes the hands ({@link InputLock}), so no module has to wait for
 * it: when one of them, a screen or the player's own mouse needs the camera it lets go.
 */
public final class Look {
    /**
     * Degrees off the crosshair from which it turns. Aim Assist's widest cone takes up opponents within 90. Somebody
     * who runs past close by moves about 6 degrees a tick, so this leaves it a few ticks to take over before it is too
     * late, and still leaves an opponent who is merely beside the crosshair to it.
     */
    private static final double FAR = 60;
    /**
     * Degrees off the crosshair at which the turn is done and Aim Assist pulls on alone. Far below {@link #FAR}, so the
     * two don't take turns.
     */
    private static final double NEAR = 15;
    /** More than this much turning by the player's own hand lately, in degrees, and the camera is theirs. */
    private static final double HAND_DEG = 1;
    private static final long HAND_MS = 250;
    /** Auto Hit Crystal's turn as it is by default, 400 to 2000 degrees a second: it turns to an opponent too. */
    private static final MouseSim.Profile TURN = new MouseSim.Profile(2000, 400, 16, 0.06f, 0, 0, 1e9f);

    enum Act {TURN, STOP, NOTHING}

    /**
     * Who uses the camera.
     *
     * @param handsTaken  a module has the hands, or holds the view
     * @param screenOpen  the mouse moves a cursor and not the camera
     * @param mouseMoving the player's own hand turns the camera
     * @param turning     a simulated turn runs
     * @param ours        it is the one asked for here
     */
    record Camera(boolean handsTaken, boolean screenOpen, boolean mouseMoving, boolean turning, boolean ours) {
        private boolean free() {
            return !handsTaken && !screenOpen && !mouseMoving && (!turning || ours);
        }
    }

    private final Minecraft mc = Minecraft.getInstance();
    private boolean going;
    /** The number of the turn asked for last ({@link MouseSim#asked}). */
    private int asked;

    /**
     * Once a client tick.
     *
     * @param foe the opponent, or null while out of sight
     */
    public void tick(@Nullable Player foe) {
        LocalPlayer p = mc.player;
        Vec3 to = p == null || foe == null ? null : direction(p, foe);
        Act act = decide(going, camera(), to == null ? Double.NaN : angle(p.getViewVector(1), to));
        going = act == Act.TURN;
        if (going) {
            MouseSim.aim((float) Math.toDegrees(Math.atan2(-to.x, to.z)),
                    (float) Math.toDegrees(-Math.atan2(to.y, Math.hypot(to.x, to.z))), TURN, false);
            asked = MouseSim.asked();
        } else if (act == Act.STOP) {
            MouseSim.stop();
        }
    }

    /** Lets go of the camera and is done, until the next {@link #tick}. */
    public void release() {
        going = false;
        if (ours()) MouseSim.stop();
    }

    /**
     * What to do this tick.
     *
     * @param going whether it turned the tick before
     * @param off   degrees between the crosshair and the opponent, or NaN without one
     */
    static Act decide(boolean going, Camera camera, double off) {
        // NaN is not more than anything, so without an opponent there is nothing to turn to
        if (camera.free() && off > (going ? NEAR : FAR)) return Act.TURN;
        return camera.ours() ? Act.STOP : Act.NOTHING;
    }

    private Camera camera() {
        return new Camera(InputLock.holder() != null || HeldView.engaged() || MouseSim.gliding(),
                mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed(), MouseSim.userMoved(HAND_DEG, HAND_MS),
                MouseSim.active(), ours());
    }

    /** Whether the running turn is the one asked for here: any other call for a turn since then has a later number. */
    private boolean ours() {
        return asked != 0 && MouseSim.active() && MouseSim.asked() == asked;
    }

    /** From our eye to the middle of their body, which Aim Assist measures its cone to as well. Null without one. */
    private static @Nullable Vec3 direction(LocalPlayer p, Player foe) {
        if (!p.isAlive() || foe.isRemoved() || !foe.isAlive()) return null;
        AABB body = foe.getBoundingBox();
        Vec3 eye = p.getEyePosition();
        // standing in them, every direction is as good as another
        return body.contains(eye) ? null : body.getCenter().subtract(eye);
    }

    private static double angle(Vec3 look, Vec3 to) {
        return Math.toDegrees(Math.acos(Math.clamp(look.dot(to.normalize()), -1, 1)));
    }
}
