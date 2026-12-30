package dev.erebus.client.module.blatant;

import dev.erebus.client.input.InputSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.phys.Vec3;

/**
 * Free flight at the speeds the player picks. Vanilla's own abilities carry the flight, so the server is never told
 * anything about it directly; the module turns flying on for the player, sets the game's flying speed to zero (so
 * vanilla adds no acceleration of its own) and writes the exact velocity for the next tick: forward and strafe from
 * WASD along the view, up and down from jump and sneak, and no gravity at all when neither is held. That makes the
 * speed the player sets the speed they get, with no drift to fight against.
 */
public final class Flight extends Module {
    private static Flight instance;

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
        instance = this;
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

        Vec3 way = screen ? null : Heading.held(p, horizontal.get() / 20.0); // blocks per second to blocks per tick
        double vs = vertical.get() / 20.0;
        double vy = jump && !down ? vs : down && !jump ? -vs : 0;
        if (p.onGround()) vy = Math.max(0, vy); // sneaking on the ground does not push into it
        p.setDeltaMovement(way == null ? 0 : way.x, vy, way == null ? 0 : way.z);
    }

    /**
     * Whether this module is carrying the player through the air. The server knows nothing of it and counts every block
     * down as falling, so {@link NoFall#spoofs} tells it otherwise or a gentle landing would hurt like a drop.
     */
    static boolean carries(LocalPlayer p) {
        Flight m = instance;
        return m != null && m.isEnabled() && p == m.tracked && p.getAbilities().flying && !p.getAbilities().mayfly;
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
