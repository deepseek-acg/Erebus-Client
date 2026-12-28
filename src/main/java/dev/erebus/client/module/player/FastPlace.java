package dev.erebus.client.module.player;

import dev.erebus.client.Erebus;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.mixin.MinecraftAccess;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.ClickRhythm;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.Locale;

/**
 * Places faster while you hold right click. Held, the game uses an item every 4 ticks (5 a second). <b>No delay</b>
 * takes that wait away, so it uses one every tick. <b>Clicker</b> clicks instead, with Auto Clicker's rhythm, and keeps
 * the game's own repeat from adding uses of its own in between.
 *
 * <p>It only works while your own finger is on the button and no other module has the hands: a use another module holds
 * down is timed by that module. A respawn anchor under the crosshair is left at the game's speed, since a use too many
 * there blows it up.
 */
public final class FastPlace extends Module {
    private static final String NO_DELAY = "No delay", CLICKER = "Clicker";

    private final ModeSetting mode;
    private final ClickRhythm.Knobs knobs;
    private final BoolSetting blocksOnly;
    private final ClickRhythm rhythm;
    /** Whether right click was down on the last tick, so a press can be told from a hold. */
    private boolean held = true;

    public FastPlace() {
        super("Fast Place", "Places blocks faster while you hold right click.", Category.PLAYER);
        mode = add(new ModeSetting("Mode", "No delay: place every tick. Clicker: click for you at a set speed, like "
                + "Auto Clicker but for right click.", NO_DELAY, NO_DELAY, CLICKER));
        knobs = new ClickRhythm.Knobs(() -> mode.is(CLICKER));
        add(knobs.cps);
        add(knobs.jitter);
        add(knobs.drift);
        blocksOnly = add(new BoolSetting("Blocks only", "Only speed up placing blocks. Turn it off to also throw "
                + "XP bottles, snowballs and other items faster.", true));
        rhythm = new ClickRhythm(knobs);
        advanced("Jitter", "Speed change");
    }

    @Override
    protected void onEnable() {
        held = true; // turning it on mid-hold is a hold, not a press
        rhythm.reset();
    }

    @Override
    public String suffix() {
        if (mode.is(NO_DELAY)) return NO_DELAY;
        return rhythm.running() ? String.format(Locale.ROOT, "%.1f cps", rhythm.cps()) : CLICKER;
    }

    @Override
    public void onPreTick() {
        boolean down = InputSim.heldPhysically(mc.options.keyUse);
        boolean press = down && !held; // the finger went down on this tick: the game uses the item for it itself
        held = down;
        if (!down || !ready()) {
            rhythm.stop();
            return;
        }
        MinecraftAccess game = (MinecraftAccess) mc;
        if (mode.is(NO_DELAY)) {
            game.erebus$setRightClickDelay(0);
            return;
        }
        // the game counts it down once before it looks at it this tick
        if (game.erebus$rightClickDelay() < 2) game.erebus$setRightClickDelay(2);
        long now = System.nanoTime();
        if (press) rhythm.pressed(now);
        else if (rhythm.due(now, false) && InputSim.use()) rhythm.clicked(now);
    }

    private boolean ready() {
        if (mc.player == null || mc.level == null || mc.gui.screen() != null || Freecam.active() != null) return false;
        if (InputLock.heldByOther(this) || mc.player.isUsingItem() || mc.player.isHandsBusy()) return false;
        // Block Clutch's clicks are timed to its turns: extra ones of ours in between, even with no hands held, are
        // blocks it didn't plan for and clicks an anticheat sees without a matching look
        if (dev.erebus.client.module.movement.BlockClutch.busy()) return false;
        return !anchorAhead() && wanted(mc.player.getMainHandItem(), mc.player.getOffhandItem());
    }

    private boolean anchorAhead() {
        return mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && mc.level.getBlockState(hit.getBlockPos()).is(Blocks.RESPAWN_ANCHOR);
    }

    private boolean wanted(ItemStack main, ItemStack off) {
        if (blocksOnly.get()) {
            // the main hand's item is used first, so blocks in the off hand only count next to one with no use
            return main.getItem() instanceof BlockItem || off.getItem() instanceof BlockItem
                    && (main.isEmpty() || main.isDamageableItem() && main.getUseAnimation() == ItemUseAnimation.NONE);
        }
        XpOptimizer mend = Erebus.modules().get(XpOptimizer.class); // it throws bottles at a speed of its own
        return !(main.is(Items.EXPERIENCE_BOTTLE) && mend != null && mend.isEnabled());
    }
}
