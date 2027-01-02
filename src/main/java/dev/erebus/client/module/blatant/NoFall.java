package dev.erebus.client.module.blatant;

import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import net.minecraft.client.player.LocalPlayer;

/**
 * No fall damage.
 *
 * <p>The server counts fall distance from the movement packets it receives: every packet adds that tick's downward
 * movement, and landing hurts once the total passes 3 blocks. While the player is falling, the movement packet is
 * built with its on-ground flag set ({@code NoFallMixin} does that around {@code LocalPlayer.sendPosition}); the
 * server reads every tick as a landing, resets the fall distance, and never hurts, however long the fall. The client
 * writes and sends no packet of its own for this: vanilla's movement packet, already on its way every tick, just says
 * on the ground instead of in the air. Because the server sees the player standing while they fall, fall crits and
 * mace smashes do not land while NoFall is on.
 */
public final class NoFall extends Module {
    private static NoFall instance;

    public NoFall() {
        super("NoFall", "Stops fall damage. Your movement packets say you are on the ground while you fall, so landing never hurts.", Category.BLATANT);
        instance = this;
    }

    @Override
    public String warning() {
        return "While you fall the server sees you standing on the ground, so fall crits and mace smashes do not land while NoFall is on.";
    }

    /**
     * Whether the movement packet being built for this player should claim they are on the ground: NoFall's falls, and
     * any height lost while Flight carries them, so its landings don't hurt.
     */
    public static boolean spoofs(LocalPlayer p) {
        if (p == null) return false;
        if (Flight.carries(p)) return !p.onGround();
        NoFall m = instance;
        if (m == null || !m.isEnabled()) return false;
        if (p.onGround() || p.getAbilities().flying || p.isFallFlying() || p.isPassenger() || p.isSpectator()) return false;
        if (p.isInWater() || p.isInLava() || p.onClimbable()) return false; // these end the fall themselves
        // only while actually falling or already carrying fall distance: a jump going up is left alone
        return p.fallDistance > 0 || p.getDeltaMovement().y < 0;
    }
}
