package dev.erebus.client.module.player;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.util.BreakTime;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Picks the fastest tool in your hotbar for the block you are mining, a moment after you start on it, and goes back to
 * the item you had once you stop. What is fastest is the game's own sum ({@link BreakTime}): tool and tier,
 * Efficiency, and whether the block needs the right tool.
 *
 * <p>Swapping starts the block over, so it stays on what is in hand when that would finish it sooner. It also stays
 * out of the way: a slot you pick yourself while mining is kept until you let go of left click, a hit on someone
 * keeps your weapon in hand for {@link #FIGHT_TICKS}, and it waits while another module has the hands. Slots are picked
 * with their number keys.
 */
public final class AutoTool extends Module {
    /** After a hit on someone, ticks in which a click that lands on a block is a missed hit rather than mining. */
    private static final int FIGHT_TICKS = 20;
    /** Uses a tool must have left for Save tools to use it. */
    private static final int KEEP_USES = 5;

    private static AutoTool instance;

    private final RangeSetting delay;
    private final BoolSetting swapBack;
    private final RangeSetting backDelay;
    private final BoolSetting saveTools;

    /** The slot you had before the first tool, and the tool's slot; -1 while no tool is out. */
    private int own = -1, ours = -1;
    /** The slot waiting for its delay, and when that is over ({@link System#currentTimeMillis}). */
    private int wanted = -1;
    private long dueAt;
    /** When to go back to your own slot, 0 while still mining. */
    private long backAt;
    /** You picked a slot yourself while mining: hands off until left click is up. */
    private boolean overruled;
    private int hitAt = Integer.MIN_VALUE / 2;

    public AutoTool() {
        super("Auto Tool", "Switches to the best tool in your hotbar when you start mining a block.", Category.PLAYER);
        instance = this;
        delay = add(new RangeSetting("Switch delay", "How long you mine before it switches. Each switch takes a random "
                + "time in this range.", 50, 150, 0, 1000, 10).unit(" ms"));
        swapBack = add(new BoolSetting("Swap back", "Go back to the item you were holding when you stop mining.",
                true));
        backDelay = add(new RangeSetting("Swap back delay", "How long after you stop mining it goes back. Also a "
                + "random time in this range.", 150, 300, 0, 2000, 10).unit(" ms").visibleWhen(swapBack::get));
        saveTools = add(new BoolSetting("Save tools", "Don't switch to a tool that's about to break.", true));
        advanced("Swap back delay");
    }

    /** You hit someone (every attack, simulated or your own). */
    public static void attacked(Player player) {
        if (instance != null && player == mc.player) instance.hitAt = player.tickCount;
    }

    @Override
    protected void onEnable() {
        forget();
        overruled = false;
    }

    @Override
    protected void onDisable() {
        if (ours >= 0 && swapBack.get() && InputSim.selectedSlot() == ours) InputSim.returnSlot(own);
        forget();
    }

    private void forget() {
        own = ours = wanted = -1;
        backAt = 0;
    }

    @Override
    public void onPreTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null) {
            forget();
            return;
        }
        // another module's slot, or a slot key not handled yet: what is selected now says nothing about you
        if (mc.gui.screen() != null || InputLock.heldByOther(this) || InputSim.clickOrSlotQueued()) {
            wanted = -1;
            return;
        }
        int held = InputSim.selectedSlot();
        if (ours >= 0 && held != ours) {
            forget();
            overruled = true;
        }
        if (!mc.options.keyAttack.isDown()) overruled = false;
        long now = System.currentTimeMillis();
        BlockPos pos = mining(p);
        if (pos == null) {
            wanted = -1;
            back(now);
            return;
        }
        backAt = 0;
        int since = p.tickCount - hitAt; // negative after a respawn, which starts the count over
        int slot = overruled || since >= 0 && since < FIGHT_TICKS ? -1 : best(p, pos, held);
        if (slot != wanted) {
            wanted = slot;
            dueAt = now + roll(delay);
        }
        if (slot < 0 || now < dueAt) return;
        if (own < 0) own = held;
        InputSim.selectSlot(slot);
        ours = slot;
        wanted = -1;
    }

    /** Goes back to your own slot once its delay is over. */
    private void back(long now) {
        if (ours < 0) return;
        if (!swapBack.get()) {
            forget();
            return;
        }
        if (backAt == 0) backAt = now + roll(backDelay);
        if (now < backAt) return;
        InputSim.selectSlot(own);
        forget();
    }

    private static long roll(RangeSetting range) {
        return ToolRules.delay(range.low(), range.high(), ThreadLocalRandom.current().nextDouble());
    }

    /** The block you are mining, or null. */
    private BlockPos mining(LocalPlayer p) {
        if (!mc.options.keyAttack.isDown() || p.isUsingItem() || Freecam.active() != null) return null;
        if (!mc.gameMode.getPlayerMode().isSurvival()) return null;
        return mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && !mc.level.getBlockState(hit.getBlockPos()).isAir() ? hit.getBlockPos() : null;
    }

    private int best(LocalPlayer p, BlockPos pos, int held) {
        BlockState state = mc.level.getBlockState(pos);
        int[] ticks = new int[9];
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getItem(i);
            boolean spared = i != held && saveTools.get()
                    && ToolRules.worn(s.getMaxDamage(), s.getDamageValue(), KEEP_USES);
            ticks[i] = spared ? BreakTime.NEVER : BreakTime.ticks(p, s, state, pos);
        }
        // the game keeps the progress in tenths (the crack stages); before the first there is none to lose
        double done = mc.gameMode.isDestroying() ? Math.max(0, mc.gameMode.getDestroyStage()) / 10.0 : 0;
        return ToolRules.pick(ticks, held, done);
    }
}
