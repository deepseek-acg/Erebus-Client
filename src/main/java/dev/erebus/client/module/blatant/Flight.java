package dev.erebus.client.module.blatant;

import dev.erebus.client.input.InputSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Abilities;

/**
 * Free flight at the speeds the player picks. Vanilla's own abilities carry the flight, so the server is never told
 * anything about it directly; the module turns flying on for the player, sets the game's flying speed to zero (so
 * vanilla adds no acceleration of its own) and writes the exact velocity for the next tick: forward and strafe from
 * WASD along the view, up and down from jump and sneak, and no gravity at all when neither is held. That makes the
 * speed the player sets the speed they get, with no drift to fight against.
 */
public final class Flight extends Module {
    private NumberSetting horizontal;
    private NumberSetting vertical;

    /** The player whose abilities were saved before this module changed them. */
    private LocalPlayer tracked;
    private boolean wasFlying;
    private float wasFlyingSpeed = 0.05f;

    public Flight() {
        super("Flight", "Lets you fly freely. Hold jump to rise, sneak to sink, and release both to hover. Works on servers that allow flying and have no anticheat.", Category.BLATANT);
        horizontal = add(new NumberSetting("Horizontal speed", "Top flying speed while a movement key is held, in blocks per second.", 10.0, 1, 150, 0.5).unit(" blocks/s"));
        vertical = add(new NumberSetting("Vertical speed", "Up and down speed while you hold jump or sneak, in blocks per second.", 5.0, 1, 100, 0.5).unit(" blocks/s"));
    }

    @Override
    public void onEnable() {
        restore(); // a leftover from before a reload is not this session's to keep
        tracked = null;
    }

    @Override
    public void onDisable() {
        restore();
        tracked = null;
    }

    @Override
    public void onTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            restore();
            tracked = null;
            return;
        }
        if (p != tracked) remember(p);
        Abilities a = p.getAbilities();
        // dead, in a vehicle, spectator or in Freecam: the player is not flying this tick, and the game's state goes back
        if (!p.isAlive() || p.isPassenger() || p.isSpectator() || Freecam.active() != null) {
            a.flying = wasFlying;
            a.setFlyingSpeed(wasFlyingSpeed);
            return;
        }
        // a screen (inventory, chat, menu) takes the keys: in it the player hovers instead of drifting off
        boolean screen = mc.gui.screen() != null;
        boolean jump = !screen && InputSim.heldPhysically(mc.options.keyJump);
        boolean down = !screen && mc.options.keyShift.isDown();
        if (p.onGround() && !jump) {
            // standing or walking: vanilla flight is given back so the next step and jump are the player's own
            if (a.flying && !wasFlying) a.flying = false;
            a.setFlyingSpeed(wasFlyingSpeed);
            return;
        }
        a.flying = true;
        a.setFlyingSpeed(0f); // no input acceleration from the game: the velocity below is all of it

        double hs = horizontal.get() / 20.0; // blocks per second to blocks per tick
        double vs = vertical.get() / 20.0;
        double forward = screen ? 0 : (InputSim.heldPhysically(mc.options.keyUp) ? 1 : 0) - (InputSim.heldPhysically(mc.options.keyDown) ? 1 : 0);
        double strafe = screen ? 0 : (InputSim.heldPhysically(mc.options.keyLeft) ? 1 : 0) - (InputSim.heldPhysically(mc.options.keyRight) ? 1 : 0);
        double len = Math.hypot(forward, strafe);
        if (len > 0) {
            forward /= len; // diagonals are not faster than straight lines
            strafe /= len;
        }
        float yaw = (float) Math.toRadians(p.getYRot());
        float sin = Mth.sin(yaw), cos = Mth.cos(yaw);
        // the same basis as Entity.getInputVector: at yaw 0 forward is +z and strafe left is -x
        double vx = (strafe * cos - forward * sin) * hs;
        double vz = (forward * cos + strafe * sin) * hs;
        double vy = jump && !down ? vs : down && !jump ? -vs : 0;
        if (p.onGround()) vy = Math.max(0, vy); // sneaking on the ground does not push into it
        p.setDeltaMovement(vx, vy, vz);
    }

    /** Starts tracking a player: saves what vanilla had before this module touches their abilities. */
    private void remember(LocalPlayer p) {
        restore();
        tracked = p;
        Abilities a = p.getAbilities();
        wasFlying = a.flying;
        wasFlyingSpeed = a.getFlyingSpeed();
    }

    /** Gives the tracked player back the flight state they had before the module. */
    private void restore() {
        if (tracked == null) return;
        Abilities a = tracked.getAbilities();
        if (a != null) {
            a.flying = wasFlying;
            a.setFlyingSpeed(wasFlyingSpeed);
        }
    }
}
