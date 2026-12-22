package dev.erebus.client.module.combat;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.PlayerActs;
import dev.erebus.client.module.combat.legacy.BlockPlan;
import dev.erebus.client.module.combat.legacy.LegacyCombat;
import dev.erebus.client.module.combat.legacy.LegacyHitMemory;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Blocks with your sword between your hits. In 1.8 a raised sword takes half of a hit. This client can't attack with it
 * up (the game drops the click), so the sword goes up on the tick after your hit and comes down a tick before the next
 * hit counts: the block covers the time in which you couldn't have hurt them anyway.
 *
 * <p>Hold the use key yourself and it does the same for as long as you hold it, so block-hitting works the way it does
 * on a real 1.8 client. A click of yours made while the sword is up lowers it and goes out a tick later.
 *
 * <p>Real input: it presses the use key. The server decides whether a sword can block, by marking it as an item that
 * does; without that the use key does nothing with a sword, and this waits (see Always try). Never pressed at a block
 * that a right click would use, such as a chest or a bed.
 */
public final class SwordBlock extends LegacyModule {
    private static SwordBlock instance;

    /** Ticks after a click of yours in which you still count as fighting, with no Clicker to tell. */
    private static final int CLICKING = 12;
    /** How recently a player has to have hit you for Only in trades. */
    private static final int TRADE = 30;

    private final ModeSetting mode;
    private final RangeSetting length;
    private final NumberSetting chance;
    private final BoolSetting trades;
    private final BoolSetting alwaysTry;

    private final PlayerActs.Watch hands = new PlayerActs.Watch();
    private int ticks;
    /** Whether the use key is down because of this module, or up although you hold it. */
    private boolean pressing, lowered;
    /** Ticks left of the block after your last hit. */
    private int left;
    private int lastClick = -1000;
    /** A click of yours the raised sword would have swallowed: sent as soon as the sword is down. */
    private boolean owed;
    private String why;

    public SwordBlock() {
        super("Sword Block", "Blocks with your sword between hits and lowers it in time for the next one. Works only where "
                + "the server lets swords block. You move slowly while blocking.");
        instance = this;
        mode = add(new ModeSetting("After a hit", "Tap: block for a few ticks. Until next hit: block until your next hit "
                + "counts. Nothing: only while you hold the use key.", "Tap", "Tap", "Until next hit", "Nothing"));
        length = add(new RangeSetting("Tap length", "How long a tap lasts.", 2, 4, 1, 8, 1).unit(" ticks")
                .visibleWhen(() -> mode.is("Tap")));
        chance = add(new NumberSetting("Chance", "Chance to block after a hit.", 100, 0, 100, 5).unit("%")
                .visibleWhen(() -> !mode.is("Nothing")));
        trades = add(new BoolSetting("Only in trades", "Only block after a hit if a player hit you in the last 1.5 "
                + "seconds. Otherwise you would slow down for nothing.", true).visibleWhen(() -> !mode.is("Nothing")));
        alwaysTry = add(new BoolSetting("Always try", "Press use even if the server has not marked your sword as able to "
                + "block. For servers that put a shield in your offhand when you right-click.", false));
    }

    /** Whether the sword is up, or still coming down. */
    static boolean up() {
        return instance != null && instance.isEnabled() && LegacyMode.active() && mc.player != null
                && mc.player.isUsingItem() && blocking();
    }

    /** Whether the sword is up because of this module rather than your own finger on the use key. */
    static boolean raised() {
        return up() && instance.pressing;
    }

    private static boolean blocking() {
        return mc.player.getUseItem().getUseAnimation() == ItemUseAnimation.BLOCK;
    }

    @Override
    protected void onEnable() {
        left = 0;
        owed = false;
        lastClick = -1000;
        why = null;
        hands.reset();
    }

    @Override
    protected void onDisable() {
        letGo();
        left = 0;
        owed = false;
    }

    @Override
    public String suffix() {
        return mc.player != null && up() ? "blocking" : why;
    }

    @Override
    protected void onHit(LivingEntity target, boolean counts) {
        if (!counts || mode.is("Nothing")) return;
        if (trades.get() && !hurtByPlayerWithin(TRADE)) return;
        if (ThreadLocalRandom.current().nextDouble() * 100 >= chance.get()) return;
        int span = length.highInt() - length.lowInt();
        left = mode.is("Tap") ? Math.max(1, Jitter.ticks(length.lowInt() + ThreadLocalRandom.current().nextInt(span + 1)))
                : LegacyCombat.WINDOW;
    }

    @Override
    public void onPreTick() {
        ticks++;
        if (!playing()) {
            letGo();
            left = 0;
            owed = false;
            why = null;
            return;
        }
        hurtByPlayerWithin(TRADE);
        hands.poll();
        if (hands.attacked()) lastClick = ticks;
        if (hands.picked()) left = 0; // you reached for something else
        boolean held = InputSim.heldPhysically(mc.options.keyUse);
        why = handsTaken() != null ? handsTaken() : unable();
        if (why != null) {
            letGo();
            left = 0;
            owed = false;
            return;
        }
        boolean up = blocking() && mc.player.isUsingItem();
        if (up && hands.attacked()) owed = true;
        LivingEntity opponent = opponent();
        boolean fighting = opponent != null && (LegacyClicker.engaged() || ticks - lastClick <= CLICKING);
        int open = opponent == null ? 0 : LegacyHitMemory.ticksToOpen(opponent);
        if (owed) { // your own click comes first, whenever you make it
            if (up) {
                lower();
                return;
            }
            owed = false;
            InputSim.click(mc.options.keyAttack);
            return;
        }
        if (BlockPlan.up(held, left, fighting, open)) raise(held, up);
        else if (up || pressing) lower();
        if (left > 0) left--;
    }

    /** Presses use, unless it is up already or a right click here would use a block. */
    private void raise(boolean held, boolean up) {
        if (up) return;
        if (mc.player.isUsingItem() || !held && usesBlock()) return;
        InputSim.setKey(mc.options.keyUse, true);
        InputSim.click(mc.options.keyUse); // a held key alone waits out the game's four ticks between uses
        pressing = !held;
        lowered = false;
    }

    /** Lets go of use for the hit, also when it is your own finger on it. */
    private void lower() {
        InputSim.setKey(mc.options.keyUse, false);
        pressing = false;
        lowered = true;
    }

    /** Gives the use key back as you hold it. */
    private void letGo() {
        if (!pressing && !lowered) return;
        pressing = lowered = false;
        InputSim.handBack(mc.options.keyUse);
    }

    /** Whoever the crosshair is on in reach: the hit the sword has to come down for. */
    private static LivingEntity opponent() {
        return Crosshair.current() instanceof EntityHitResult e && e.getEntity() instanceof LivingEntity le && le.isAlive()
                ? le : null;
    }

    private static boolean usesBlock() {
        return Crosshair.current() instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && AutoPot.clickable(mc.level.getBlockState(b.getBlockPos()));
    }

    /** Why there is nothing to block with, or null. */
    private String unable() {
        ItemStack sword = mc.player.getMainHandItem();
        if (!sword.is(ItemTags.SWORDS)) return "no sword";
        if (mc.player.isUsingItem() && !blocking()) return "using an item";
        boolean can = sword.getUseAnimation() == ItemUseAnimation.BLOCK
                || mc.player.getOffhandItem().getUseAnimation() == ItemUseAnimation.BLOCK;
        return can || alwaysTry.get() ? null : "swords can't block here";
    }
}
