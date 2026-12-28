package dev.erebus.client.module.blatant;

import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/**
 * Jumps higher than vanilla. When the jump key is held on the ground, before the tick the upward velocity is set to
 * the player's jump strength times the chosen multiplier. Vanilla's jump then keeps the larger of its own 0.42 and
 * the velocity already there, so the boosted jump leaves the ground exactly once per press and nothing else changes.
 */
public final class HighJump extends Module {
    private NumberSetting height;

    public HighJump() {
        super("HighJump", "Jumps higher than normal. The jump power is multiplied by the value you set.", Category.BLATANT);
        height = add(new NumberSetting("Height", "How many times a normal jump's power you get.", 1.5, 1, 4, 0.1).unit("x"));
    }

    @Override
    public void onPreTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gui.screen() != null) return;
        if (!p.isAlive() || p.isPassenger() || p.getAbilities().flying || p.isFallFlying() || p.isSpectator()) return;
        if (!p.onGround() || p.isInWater() || p.isInLava() || p.onClimbable()) return;
        if (!mc.options.keyJump.isDown()) return;
        double power = p.getAttributeValue(Attributes.JUMP_STRENGTH) * height.get();
        Vec3 v = p.getDeltaMovement();
        if (v.y < power) p.setDeltaMovement(v.x, power, v.z);
    }
}
