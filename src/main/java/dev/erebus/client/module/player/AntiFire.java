package dev.erebus.client.module.player;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.pot.PotMath;
import dev.erebus.client.module.combat.trap.FightLog;
import dev.erebus.client.module.combat.trap.Hands;
import dev.erebus.client.module.combat.trap.OwnLiquid;
import dev.erebus.client.module.combat.trap.Placing;
import dev.erebus.client.module.combat.trap.TrapMath;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.util.Ping;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;

/**
 * Puts you out with a water bucket from your hotbar when you are on fire: water at your feet, scooped back up once the
 * fire is out. It waits while you eat or drink, and while you have the upper hand in a fight (ahead on health, or in
 * the middle of a combo), when the turn would cost you more than a little burning; low on health it goes anyway.
 *
 * <p>Real input only: the camera turns down, the number key picks the bucket and the use key is clicked.
 */
public final class AntiFire extends Module {
    private static final int AIM_TICKS = 15;
    private static final int MAX_CLICKS = 2;
    private static final int ANSWER_SLACK = 4;
    /** Ticks after your hit in which you count as mid-combo, as long as they haven't hit back. */
    private static final int COMBO_TICKS = 15;
    /** How far the opponent you are ahead of can be, in blocks. */
    private static final double FIGHT_RANGE = 8;
    private static final float EASE = 22f;

    private enum Phase { IDLE, WAIT, AIM, CONFIRM, OUT, SCOOP, SCOOPED, AFTER }

    private final BoolSetting notAhead;
    private final NumberSetting aheadBy;
    private final BoolSetting notCombo;
    private final NumberSetting alwaysBelow;
    private final RangeSetting reaction;
    private final BoolSetting pickUp;
    private final RangeSetting pickUpAfter;
    private final RangeSetting turnSpeed;
    private final BoolSetting lookBack;
    private final BoolSetting swapBack;
    private final RangeSetting swapBackAfter;

    private final Hands hands = new Hands(this);
    private Phase phase = Phase.IDLE;
    private int ticks, clicks;
    private long dueAt, scoopAt, swapAt;
    private BlockPos cell;
    private String why;

    public AntiFire() {
        super("Anti Fire", "Puts you out with a water bucket when you're on fire.", Category.PLAYER);
        group("When");
        notAhead = add(new BoolSetting("Not while ahead", "Wait while you have more health than the player you fight: "
                + "a hit is worth more than a little burning.", true));
        aheadBy = add(new NumberSetting("Ahead by", "How much more health you need to count as ahead, absorption "
                + "included.", 4, 1, 20, 1).unit(" hp").visibleWhen(notAhead::get));
        notCombo = add(new BoolSetting("Not mid combo", "Wait while you are comboing someone: you hit them just now "
                + "and they haven't hit back.", true));
        alwaysBelow = add(new NumberSetting("Always below", "Below this much health it puts the fire out even while "
                + "you are ahead.", 8, 1, 20, 1).unit(" hp"));

        group("Timing");
        reaction = add(new RangeSetting("Reaction", "How long after you catch fire it starts to turn. Each time is "
                + "random in this range.", 150, 300, 0, 1000, 10).unit(" ms"));
        pickUp = add(new BoolSetting("Pick back up", "Scoop the water back up once the fire is out.", true));
        pickUpAfter = add(new RangeSetting("Pick up after", "How long after the fire is out the water is scooped up. "
                + "Each time is random in this range.", 100, 250, 0, 1500, 10).unit(" ms").visibleWhen(pickUp::get));

        group("Camera");
        turnSpeed = add(new RangeSetting("Turn speed", "How fast the camera turns, in degrees per second.",
                700, 1000, 100, 1800, 10).unit("°/s"));
        lookBack = add(new BoolSetting("Look back", "Turn back to where you were looking afterwards.", true));
        swapBack = add(new BoolSetting("Swap back", "Switch back to the item you held afterwards.", true));
        swapBackAfter = add(new RangeSetting("Swap back after", "How long after the last click it switches back. Each "
                + "time is random in this range.", 50, 150, 0, 500, 10).unit(" ms").visibleWhen(swapBack::get));
        advanced("Ahead by", "Always below", "Reaction", "Pick up after", "Turn speed", "Swap back after");
    }

    @Override
    public String suffix() {
        return why;
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        hands.release(true, swapBack.get(), lookBack.get(), profile());
        reset();
    }

    private void reset() {
        phase = Phase.IDLE;
        if (cell != null) OwnLiquid.unmark(cell);
        cell = null;
        why = null;
    }

    @Override
    public void onPreTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || p.isDeadOrDying()) {
            if (hands.claimed()) hands.release(false, false, false, profile());
            reset();
            return;
        }
        FightLog.tick();
        ticks++;
        if (phase != Phase.IDLE && phase != Phase.WAIT
                && (mc.screen != null || Freecam.active() != null || hands.lost())) {
            hands.release(false, swapBack.get(), lookBack.get(), profile());
            reset();
            return;
        }
        switch (phase) {
            case IDLE -> idle(p);
            case WAIT -> waiting(p);
            case AIM -> aim(p);
            case CONFIRM -> confirm(p);
            case OUT -> out(p);
            case SCOOP -> scoop(p);
            case SCOOPED -> scooped(p);
            case AFTER -> after();
        }
    }

    private void enter(Phase next) {
        phase = next;
        ticks = 0;
    }

    // ------------------------------------------------------------------------------------------------ the moment

    private void idle(LocalPlayer p) {
        why = null;
        if (!burning(p)) return;
        if (Hands.slotOf(p, Items.WATER_BUCKET) < 0) {
            why = "no water";
            return;
        }
        dueAt = System.currentTimeMillis() + Math.round(gaussMs(reaction));
        enter(Phase.WAIT);
    }

    private void waiting(LocalPlayer p) {
        if (!burning(p)) {
            enter(Phase.IDLE);
            return;
        }
        if (System.currentTimeMillis() < dueAt) return;
        String wait = holdOff(p);
        if (wait != null) {
            why = wait; // still burning: it goes as soon as that changes
            return;
        }
        int slot = Hands.slotOf(p, Items.WATER_BUCKET);
        BlockPos c = slot < 0 ? null : spot(p);
        if (c == null) {
            why = slot < 0 ? "no water" : "no spot";
            return;
        }
        if (!hands.claim(p)) {
            why = "hands busy";
            return;
        }
        cell = c;
        clicks = 0;
        enter(Phase.AIM);
        aim(p);
    }

    /**
     * Whether you are burning and water would help: on fire, not immune to it, not in water, rain or lava already, and
     * where water stays (not the Nether).
     */
    private static boolean burning(LocalPlayer p) {
        return p.isOnFire() && !p.fireImmune() && !p.hasEffect(MobEffects.FIRE_RESISTANCE) && !p.isInWaterOrRain()
                && !p.isInLava() && !p.getAbilities().invulnerable
                && !mc.level.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES,
                p.blockPosition());
    }

    /** Why it holds off for now, or null to go: a screen, eating, another module's hands, or the upper hand. */
    private String holdOff(LocalPlayer p) {
        if (mc.screen != null || Freecam.active() != null) return "waiting";
        if (p.isUsingItem()) return "item in use";
        if (InputLock.holder() != null) return "hands busy";
        if (mc.gameMode.getPlayerMode().isBlockPlacingRestricted()) return "can't place";
        double health = p.getHealth() + p.getAbsorptionAmount();
        if (health < alwaysBelow.get()) return null;
        int now = p.tickCount;
        if (notCombo.get() && TrapMath.comboing(now, FightLog.lastHit(), FightLog.lastHurt(), COMBO_TICKS)) {
            return "mid combo";
        }
        LivingEntity foe = FightLog.lastTarget();
        if (notAhead.get() && FightLog.fighting() && foe != null && foe.distanceTo(p) <= FIGHT_RANGE
                && TrapMath.ahead(health, foe.getHealth() + foe.getAbsorptionAmount(), aheadBy.get())) {
            return "ahead";
        }
        return null;
    }

    /** The cell to pour into: the one your feet are in, or the one above, whichever a view reaches. */
    private static BlockPos spot(LocalPlayer p) {
        BlockPos feet = BlockPos.containing(p.getX(), p.getY() + 1e-3, p.getZ());
        for (BlockPos c : new BlockPos[]{feet, feet.above()}) {
            if (!holdsWater(p, c) || !p.getBoundingBox().intersects(new AABB(c))) continue;
            if (Placing.solve(p, c, Placing.Kind.WATER) != null) return c;
        }
        return null;
    }

    /** Whether water can go in this cell: empty enough, or a block that holds water (a slab, a fence). */
    private static boolean holdsWater(LocalPlayer p, BlockPos c) {
        BlockState s = mc.level.getBlockState(c);
        if (s.getBlock() instanceof LiquidBlockContainer box && box.canPlaceLiquid(p, mc.level, c, s, Fluids.WATER)) {
            return true;
        }
        return s.canBeReplaced(Fluids.WATER) && !mc.level.getFluidState(c).is(FluidTags.LAVA);
    }

    // ------------------------------------------------------------------------------------------------ hands

    private void aim(LocalPlayer p) {
        why = "putting out";
        int slot = Hands.slotOf(p, Items.WATER_BUCKET);
        if (!burning(p) && clicks == 0) {
            done(); // out by itself on the way
            return;
        }
        if (slot < 0 || ticks > AIM_TICKS) {
            done();
            return;
        }
        hands.holdClicks();
        if (cell.equals(Placing.landing(p, p.getYRot(), p.getXRot(), Placing.Kind.WATER)) && Hands.free(p)) {
            if (!hands.click(slot)) return;
            clicks++;
            enter(Phase.CONFIRM);
            return;
        }
        float[] view = Placing.solve(p, cell, Placing.Kind.WATER);
        if (view == null) {
            BlockPos other = spot(p); // you moved: the other cell may do
            if (other == null) {
                done();
                return;
            }
            cell = other;
            return;
        }
        hands.turn(p, view[0], view[1], profile());
    }

    private void confirm(LocalPlayer p) {
        if (water(cell)) {
            OwnLiquid.mark(cell);
            scoopAt = Long.MAX_VALUE;
            enter(Phase.OUT);
            return;
        }
        if (ticks <= Ping.ticks(2) + ANSWER_SLACK) return;
        if (clicks >= MAX_CLICKS || !burning(p)) {
            done();
            return;
        }
        phase = Phase.AIM;
        ticks = 0;
    }

    /** The water is down: waits for the fire to go out, then a moment more before it is scooped up. */
    private void out(LocalPlayer p) {
        if (!water(cell)) {
            done();
            return;
        }
        if (!pickUp.get()) {
            OwnLiquid.unmark(cell);
            done();
            return;
        }
        if (p.isOnFire()) return;
        if (scoopAt == Long.MAX_VALUE) scoopAt = System.currentTimeMillis() + Math.round(gaussMs(pickUpAfter));
        if (System.currentTimeMillis() < scoopAt) return;
        clicks = 0;
        enter(Phase.SCOOP);
        scoop(p);
    }

    private void scoop(LocalPlayer p) {
        why = "picking up";
        int slot = Hands.slotOf(p, Items.BUCKET);
        if (slot < 0 || ticks > AIM_TICKS || !water(cell)) {
            done();
            return;
        }
        hands.holdClicks();
        if (cell.equals(Placing.landing(p, p.getYRot(), p.getXRot(), Placing.Kind.SCOOP)) && Hands.free(p)) {
            if (!hands.click(slot)) return;
            clicks++;
            enter(Phase.SCOOPED);
            return;
        }
        float[] view = Placing.solve(p, cell, Placing.Kind.SCOOP);
        if (view == null) {
            done(); // walked away from it: it stays where it is
            return;
        }
        hands.turn(p, view[0], view[1], profile());
    }

    private void scooped(LocalPlayer p) {
        if (!water(cell)) {
            done();
            return;
        }
        if (ticks <= Ping.ticks(2) + ANSWER_SLACK) return;
        if (clicks >= MAX_CLICKS) {
            done();
            return;
        }
        phase = Phase.SCOOP;
        ticks = 0;
    }

    private void done() {
        if (cell != null) OwnLiquid.unmark(cell);
        swapAt = System.currentTimeMillis() + Math.round(gaussMs(swapBackAfter));
        enter(Phase.AFTER);
    }

    private void after() {
        why = null;
        if (System.currentTimeMillis() < swapAt) return;
        hands.release(true, swapBack.get(), lookBack.get(), profile());
        cell = null;
        enter(Phase.IDLE);
    }

    private static boolean water(BlockPos c) {
        FluidState f = mc.level.getFluidState(c);
        return f.isSource() && f.is(FluidTags.WATER);
    }

    private static double gaussMs(RangeSetting r) {
        return Jitter.ms(PotMath.gaussianIn(r.low(), r.high(), ThreadLocalRandom.current().nextGaussian()));
    }

    private MouseSim.Profile profile() {
        return new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), EASE, 0.06f, 0f, 0f, 1e9f).promptly();
    }
}
