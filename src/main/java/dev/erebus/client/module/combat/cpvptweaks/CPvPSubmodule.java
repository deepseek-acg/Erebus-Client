package dev.erebus.client.module.combat.cpvptweaks;

import dev.erebus.client.input.Jitter;
import dev.erebus.client.mixin.ContainerScreenAccess;
import dev.erebus.client.module.combat.pot.PotMath;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;

import java.util.concurrent.ThreadLocalRandom;

/** Shared helpers for the submodules inside {@link CPvPTweaks}. Each submodule keeps its own settings and state. */
abstract class CPvPSubmodule {
    protected static final Minecraft mc = Minecraft.getInstance();
    protected final CPvPTweaks parent;

    protected CPvPSubmodule(CPvPTweaks parent) {
        this.parent = parent;
    }

    protected static double gauss() {
        return ThreadLocalRandom.current().nextGaussian();
    }

    protected static double clamp(double v, double m) {
        return Math.max(-m, Math.min(m, v));
    }

    /** A Gaussian time in a range's milliseconds, with the client-wide sub-tick jitter on top. */
    protected static double gaussMs(RangeSetting r) {
        return Jitter.ms(PotMath.gaussianIn(r.low(), r.high(), gauss()));
    }

    /** A Gaussian time in a range, as whole ticks (at least one). */
    protected static int ticks(RangeSetting r) {
        return Math.max(1, PotMath.ticks(gaussMs(r), ThreadLocalRandom.current().nextDouble()));
    }

    /** A millisecond time as whole ticks, rounded at random, at least one. */
    protected static int ticksMs(double ms) {
        return Math.max(1, PotMath.ticks(Jitter.ms(ms), ThreadLocalRandom.current().nextDouble()));
    }

    protected boolean carriedEmpty() {
        return mc.player != null && mc.player.containerMenu.getCarried().isEmpty();
    }

    /** Whether the player can act: in a world, alive, and not in creative or spectator mode. */
    protected boolean canAct() {
        return mc.player != null && mc.level != null && mc.gameMode != null
                && !mc.player.isDeadOrDying() && !mc.player.isSpectator() && !mc.player.isCreative();
    }

    /** Screen position (GUI coordinates) of the middle of the slot holding inventory index {@code index}, or null. */
    protected double[] slotCenter(int index) {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen) || mc.player == null) return null;
        var acc = (ContainerScreenAccess) screen;
        for (Slot s : screen.getMenu().slots) {
            if (s.container == mc.player.getInventory() && s.getContainerSlot() == index) {
                return new double[]{acc.erebus$leftPos() + s.x + 8, acc.erebus$topPos() + s.y + 8};
            }
        }
        return null;
    }
}
