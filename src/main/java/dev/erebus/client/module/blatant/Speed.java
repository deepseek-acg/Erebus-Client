package dev.erebus.client.module.blatant;

import dev.erebus.client.input.InputSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Movement at a fixed, blatant speed. Before each tick, if a movement key is held, the horizontal velocity is set
 * straight to the chosen blocks per second along the direction the keys and view give (the same basis as vanilla's
 * input vector). Vanilla then moves the player with it; its own acceleration is tiny next to the set speed. Water,
 * lava, ladders, elytra, vehicles and flight are left to the game, so the module only replaces ordinary running.
 */
public final class Speed extends Module {
    private NumberSetting speed;

    public Speed() {
        super("Speed", "Runs faster than the game allows. While you hold a movement key, your speed jumps to the value you set.", Category.BLATANT);
        speed = add(new NumberSetting("Speed", "How fast you move while holding a movement key, in blocks per second.", 25.0, 5, 150, 1).unit(" blocks/s"));
    }

    @Override
    public void onPreTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gui.screen() != null) return;
        if (!p.isAlive() || p.isPassenger() || p.getAbilities().flying || p.isFallFlying() || p.isSpectator()) return;
        if (p.isInWater() || p.isInLava() || p.onClimbable() || Freecam.active() != null) return;
        double forward = (InputSim.heldPhysically(mc.options.keyUp) ? 1 : 0) - (InputSim.heldPhysically(mc.options.keyDown) ? 1 : 0);
        double strafe = (InputSim.heldPhysically(mc.options.keyLeft) ? 1 : 0) - (InputSim.heldPhysically(mc.options.keyRight) ? 1 : 0);
        double len = Math.hypot(forward, strafe);
        if (len == 0) return;
        forward /= len;
        strafe /= len;
        float yaw = (float) Math.toRadians(p.getYRot());
        float sin = Mth.sin(yaw), cos = Mth.cos(yaw);
        double v = speed.get() / 20.0; // blocks per second to blocks per tick
        Vec3 d = p.getDeltaMovement();
        p.setDeltaMovement((strafe * cos - forward * sin) * v, d.y, (forward * cos + strafe * sin) * v);
    }
}
