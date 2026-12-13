package dev.erebus.client.input;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Where the movement keys go while a module holds your view.
 *
 * <p>The game turns the keys by your player's yaw ({@code Entity.moveRelative} calls {@code Entity.getInputVector}
 * with {@code getYRot}). While a module holds your view for an aim (Keep view in Crystal Aura, Auto Pearl Catch and
 * Block Clutch),
 * your player's yaw is not where you are looking: the camera is drawn from the held view. Turning the keys by that
 * yaw would make W walk the way your body was turned, which can be sideways or backwards on the screen. Turning them
 * by the view's yaw instead makes W walk where you look, A and D strafe across the screen, and a diagonal keeps its
 * length, exactly as when your player and your view are one.
 *
 * <p>This is the one place the game-facing side asks for those yaws, so the mixins and the modules cannot drift
 * apart. The arithmetic itself is kept free of game state so it can be tested.
 */
public final class HeldViewMove {
    private HeldViewMove() {
    }

    /** The yaw the movement keys go by: {@code viewYaw} while a view is held, else {@code playerYaw}. */
    static float yaw(float playerYaw, float viewYaw, boolean held) {
        return held ? viewYaw : playerYaw;
    }

    /**
     * The yaw the keys go by for this player: the held view's for the client player while one is held, else the
     * player's own. The mixins call this for the game's own turn of the keys and for the sprint jump's boost.
     */
    public static float yawFor(LocalPlayer player) {
        if (player != Minecraft.getInstance().player) return player.getYRot();
        return yaw(player.getYRot(), HeldView.yaw(), HeldView.engaged());
    }

    /**
     * The view this player looks along: the held view for the client player while one is held, else the player's
     * own look. Swimming's up and down follows this.
     */
    public static Vec3 lookFor(LocalPlayer player) {
        if (player != Minecraft.getInstance().player || !HeldView.engaged()) return player.getLookAngle();
        return Vec3.directionFromRotation(HeldView.pitch(), HeldView.yaw());
    }
}
