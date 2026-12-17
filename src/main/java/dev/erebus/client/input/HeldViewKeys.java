package dev.erebus.client.input;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Movement keys while a module holds your view (Keep view): the keys you press mean "go this way on my screen", but
 * the game and the server move your player by the player's own yaw, which the module has turned for its aim. Turning
 * the movement itself by the view's yaw would make the server's replay of your move disagree with it, and an anticheat
 * (Grim and the like) would pull you back. So the keys themselves are translated instead: of the eight key
 * combinations, the one that walks your player closest to the way you mean on screen is the one the game reads and
 * sends. The server sees ordinary key presses that match the move exactly.
 *
 * <p>The eight combinations are 45 degrees apart, so the walk is within 22.5 degrees of the way you mean, and exact
 * when the view and your player are a multiple of 45 degrees apart. A sprint needs a forward key, so a translation
 * without one (the view more than about 67 degrees from your player) walks instead. A sprint jump's boost goes the way
 * your player faces, as the server has it.
 *
 * <p>The arithmetic is free of game state so it can be tested; {@code HeldViewKeysMixin} applies it to the game's
 * input.
 */
public final class HeldViewKeys {
    private HeldViewKeys() {
    }

    /**
     * The key combination (forward and left, each -1, 0 or 1) that walks a player at {@code playerYaw} closest to the
     * way {@code forward} and {@code strafe} would walk one at {@code viewYaw}. No keys stay no keys.
     */
    public static int[] translate(int forward, int strafe, float playerYaw, float viewYaw) {
        if (forward == 0 && strafe == 0) return new int[]{0, 0};
        // the game turns the key vector (strafe, forward) by the yaw (Entity.getInputVector); the keys that, turned by
        // the player's yaw, point where these do turned by the view's are these turned by the difference
        double rad = Math.toRadians(viewYaw - playerYaw);
        double sin = Math.sin(rad), cos = Math.cos(rad);
        double sx = strafe * cos - forward * sin;
        double sz = forward * cos + strafe * sin;
        // the nearest of the eight directions the keys can make
        long step = Math.round(Math.atan2(sz, sx) / (Math.PI / 4));
        double snapped = step * (Math.PI / 4);
        return new int[]{(int) Math.round(Math.sin(snapped)), (int) Math.round(Math.cos(snapped))};
    }

    /**
     * The keys the game will read for this player: translated while a view is held, else as they are. The modules that
     * forecast your walk use this, so the forecast is the walk you really make.
     */
    public static int[] effective(LocalPlayer player, int forward, int strafe) {
        if (!active(player)) return new int[]{forward, strafe};
        return translate(forward, strafe, player.getYRot(), HeldView.yaw());
    }

    /** Whether the keys are translated for this player now: the client player, while a view is held. */
    public static boolean active(LocalPlayer player) {
        return player != null && player == Minecraft.getInstance().player && HeldView.engaged();
    }
}
