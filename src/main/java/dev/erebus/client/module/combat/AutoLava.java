package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.pot.PotMath;
import dev.erebus.client.module.combat.trap.FightLog;
import dev.erebus.client.module.combat.trap.Hands;
import dev.erebus.client.module.combat.trap.Motion;
import dev.erebus.client.module.combat.trap.OwnLiquid;
import dev.erebus.client.module.combat.trap.Placing;
import dev.erebus.client.module.combat.trap.Spots;
import dev.erebus.client.module.combat.trap.TrapMath;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.util.Ping;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;

/**
 * Pours lava on an opponent from a lava bucket in your hotbar, only when it is likely to land on them and it is a good
 * moment: while they are stuck in a cobweb (on top of them, so the web holds), right after your hit where they land,
 * or as they run at you. It keeps lava away from you, leaves opponents who can't burn and spots water would quench,
 * and scoops the lava back up with the emptied bucket once they are out of it.
 *
 * <p>Real input only: the camera turns, the number key picks the bucket and the use key is clicked once the view as it
 * is would pour it in the right cell.
 */
public final class AutoLava extends Module {
    private static final int AIM_TICKS = 15;
    private static final int MAX_CLICKS = 2;
    private static final int ANSWER_SLACK = 4;
    private static final int WINDOW = 6;
    private static final double RUSH_SPEED = 0.15;
    /**
     * Ticks after your hit in which pouring where they land still counts as following it up: a knockback's flight. The
     * flight only shows two or three ticks after the hit, as other players and mobs are drawn a little behind.
     */
    private static final int AFTER_HIT_TICKS = 12;
    /** How close to your own lava you may get before it is scooped up whatever else, as a share of Keep away. */
    private static final double TOO_CLOSE = 0.6;
    private static final float EASE = 18f;
    /** How much of their speed someone keeps in a cobweb (the game's own stuck multiplier, flat). */
    private static final double WEB_PACE = 0.25;

    private enum Phase { IDLE, WAIT, AIM, CONFIRM, SCOOP, SCOOPED, AFTER }

    /** Lava it poured and may scoop up: where, when, who for, and when they were last in it. */
    private static final class Poured {
        final BlockPos pos;
        final long at;
        final int targetId;
        /** Milliseconds after they leave it that it is scooped up, rolled once. */
        final long wait;
        long lastIn;

        Poured(BlockPos pos, long at, int targetId, long wait) {
            this.pos = pos;
            this.at = at;
            this.targetId = targetId;
            this.wait = wait;
            this.lastIn = at;
        }
    }

    private final NumberSetting range;
    private final NumberSetting minChance;
    private final BoolSetting webbed;
    private final BoolSetting afterHit;
    private final NumberSetting maxPing;
    private final BoolSetting rush;
    private final NumberSetting keepAway;
    private final BoolSetting skipBurning;
    private final BoolSetting pickUp;
    private final RangeSetting pickUpAfter;
    private final NumberSetting leaveAtMost;
    private final RangeSetting reaction;
    private final RangeSetting cooldown;
    private final RangeSetting turnSpeed;
    private final BoolSetting keepView;
    private final BoolSetting lookBack;
    private final BoolSetting swapBack;
    private final RangeSetting swapBackAfter;

    private static AutoLava instance;

    private final Hands hands = new Hands(this);
    private final Motion motion = new Motion();
    private final List<Poured> poured = new ArrayList<>();
    private Phase phase = Phase.IDLE;
    private int ticks, clicks;
    private long dueAt, readyAt, swapAt;
    private LivingEntity target;
    private BlockPos cell;
    private Poured scooping;
    private String why;

    /**
     * Whether Auto Lava will pour on this opponent once a web holds them: it is on, set to, has lava, is free to, and
     * has a cell for it there (far enough from you, no water at hand). Auto Web then leaves the view where it is for
     * it instead of looking back up in between.
     */
    public static boolean followsWeb(LivingEntity t) {
        AutoLava lava = instance;
        return lava != null && lava.isEnabled() && lava.webbed.get() && mc.player != null
                && Hands.slotOf(mc.player, Items.LAVA_BUCKET) >= 0 && lava.valid(t)
                && System.currentTimeMillis() >= lava.readyAt && lava.spot(mc.player, t) != null;
    }

    public AutoLava() {
        super("Auto Lava", "Pours lava on your opponent when it's likely to land on them and it's a good moment, and "
                + "picks it back up.", Category.COMBAT);
        group("Targets");
        range = add(new NumberSetting("Range", "How far away an opponent can be. The lava also has to be within your "
                + "reach.", 5, 2, 6, 0.5).unit(" blocks"));
        minChance = add(new NumberSetting("Min chance", "How likely the lava has to be to land on them, from where "
                + "they are going and how fast.", 75, 30, 100, 5).unit("%"));

        group("When");
        webbed = add(new BoolSetting("Webbed", "When they are stuck in a cobweb: lava over them burns them while "
                + "they can't get out.", true));
        afterHit = add(new BoolSetting("After your hit", "Right after you hit them, where they land.", true));
        maxPing = add(new NumberSetting("Max ping", "After your hit only with a ping up to this: with more, the lava "
                + "lands where they were.", 150, 20, 400, 10).unit(" ms").visibleWhen(afterHit::get));
        rush = add(new BoolSetting("They rush you", "When they run at you from outside hitting range, in their way.",
                true));

        group("Safety");
        keepAway = add(new NumberSetting("Keep away", "How far from you the lava has to be. More when it's above you, "
                + "since it runs down, and in the Nether, where it runs further.", 3, 1.5, 6, 0.5).unit(" blocks"));
        skipBurning = add(new BoolSetting("Skip burning", "Leave opponents who are already on fire.", false));

        group("Pick up");
        pickUp = add(new BoolSetting("Pick back up", "Scoop the lava back up with the emptied bucket once they are "
                + "out of it, to use it again and keep it from spreading.", true));
        pickUpAfter = add(new RangeSetting("Pick up after", "How long after they leave the lava it is scooped up. "
                + "Each time is random in this range.", 300, 600, 0, 3000, 50).unit(" ms").visibleWhen(pickUp::get));
        leaveAtMost = add(new NumberSetting("Leave at most", "How long the lava may stay at all, even with them still "
                + "in it. Left a few seconds, lava runs up to 3 blocks.", 3, 1, 20, 0.5).unit(" s")
                .visibleWhen(pickUp::get));

        group("Timing");
        reaction = add(new RangeSetting("Reaction", "How long after a good moment shows it starts to turn. Each time "
                + "is random in this range.", 60, 140, 0, 600, 10).unit(" ms"));
        cooldown = add(new RangeSetting("Between pours", "How long it waits after pouring before the next one. Each "
                + "time is random in this range.", 1.5, 3, 0, 10, 0.5).unit(" s"));

        group("Camera");
        turnSpeed = add(new RangeSetting("Turn speed", "How fast the camera turns, in degrees per second.",
                700, 1000, 100, 1800, 10).unit("°/s"));
        keepView = add(new BoolSetting("Keep view", "Keep your screen where you're looking while your player turns to "
                + "the spot and back. You still walk the way you're looking.", true));
        lookBack = add(new BoolSetting("Look back", "Turn back to where you were looking afterwards.", true)
                .visibleWhen(() -> !keepView.get()));
        swapBack = add(new BoolSetting("Swap back", "Switch back to the item you held afterwards.", true));
        swapBackAfter = add(new RangeSetting("Swap back after", "How long after the pour it switches back. Each time "
                + "is random in this range.", 50, 150, 0, 500, 10).unit(" ms").visibleWhen(swapBack::get));
        advanced("Min chance", "Max ping", "Keep away", "Skip burning", "Pick up after", "Leave at most", "Reaction",
                "Between pours", "Turn speed", "Swap back after");
        instance = this;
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
        target = null;
        cell = null;
        scooping = null;
        readyAt = 0;
        why = null;
        for (Poured lava : poured) OwnLiquid.unmark(lava.pos);
        poured.clear();
        motion.clear();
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
        Hands.tickShared();
        hands.keepView(keepView.get());
        motion.tick();
        notePoured(p);
        ticks++;
        if (phase != Phase.IDLE && phase != Phase.WAIT
                && (mc.gui.screen() != null || Freecam.active() != null || hands.lost())) {
            hands.release(false, swapBack.get(), lookBack.get(), profile());
            enter(Phase.IDLE);
            return;
        }
        switch (phase) {
            case IDLE -> idle(p);
            case WAIT -> waiting(p);
            case AIM -> aim(p);
            case CONFIRM -> confirm(p);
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
        if (!canAct(p)) return;
        if (pickUp.get() && startScoop(p)) return;
        if (System.currentTimeMillis() < readyAt) return;
        LivingEntity t = pick(p);
        if (t == null) return;
        if (Hands.slotOf(p, Items.LAVA_BUCKET) < 0) {
            why = "no lava";
            return;
        }
        if (spot(p, t) == null) return;
        target = t;
        dueAt = System.currentTimeMillis() + Math.round(gaussMs(reaction));
        enter(Phase.WAIT);
    }

    private void waiting(LocalPlayer p) {
        if (System.currentTimeMillis() < dueAt) return;
        if (!canAct(p) || !valid(target) || !goodMoment(p, target)) {
            enter(Phase.IDLE);
            return;
        }
        Spots.Spot spot = spot(p, target);
        if (spot == null || Hands.slotOf(p, Items.LAVA_BUCKET) < 0) {
            enter(Phase.IDLE);
            return;
        }
        if (!hands.claim(p)) {
            why = "hands busy";
            enter(Phase.IDLE);
            return;
        }
        cell = spot.cell();
        clicks = 0;
        enter(Phase.AIM);
        aim(p);
    }

    private static boolean canAct(LocalPlayer p) {
        return !mc.gameMode.getPlayerMode().isBlockPlacingRestricted() && mc.gui.screen() == null
                && Freecam.active() == null && !p.isUsingItem() && InputLock.holder() == null;
    }

    /** The opponent to pour on: the nearest one in range at a good moment for it. */
    private LivingEntity pick(LocalPlayer p) {
        TargetFilter rules = TargetFilter.current();
        boolean mobs = rules != null && rules.mobs.get();
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (var e : mobs ? mc.level.entitiesForRendering() : mc.level.players()) {
            if (!(e instanceof LivingEntity le) || le == p || !valid(le)) continue;
            if (!(le instanceof Player) && !(le instanceof Enemy)) continue;
            if (rules != null && rules.skips(le)) continue;
            double d = p.distanceTo(le);
            if (d < bestDist && goodMoment(p, le)) {
                best = le;
                bestDist = d;
            }
        }
        return best;
    }

    /**
     * Whether lava would do anything to them: in range, not immune to fire (fire resistance shows on other players only
     * where the server sends it), not in water or lava already, and not on fire when that is skipped.
     */
    private boolean valid(LivingEntity le) {
        return le != null && le.isAlive() && !le.isSpectator() && !le.isPassenger() && !le.isFallFlying()
                && mc.player.distanceTo(le) <= range.get() && !le.fireImmune()
                && !le.hasEffect(MobEffects.FIRE_RESISTANCE) && !le.isInWater() && !le.isInLava()
                && !(skipBurning.get() && le.isOnFire());
    }

    private boolean goodMoment(LocalPlayer p, LivingEntity t) {
        if (webbed.get() && Spots.webbed(t)) return true;
        int since = FightLog.sinceHit(t);
        if (afterHit.get() && since >= 1 && since <= AFTER_HIT_TICKS && Ping.ms() <= maxPing.get()) return true;
        double[] v = motion.velocity(t);
        double dx = p.getX() - t.getX(), dz = p.getZ() - t.getZ();
        return rush.get() && TrapMath.rushing(Math.hypot(dx, dz), TrapMath.closing(dx, dz, v[0], v[1]), RUSH_SPEED,
                range.get());
    }

    private Spots.Spot spot(LocalPlayer p, LivingEntity t) {
        double[] v = motion.velocity(t);
        if (Spots.webbed(t)) {
            // a web holds them to a quarter of their pace at once; the last ticks' speed still has the run up to it
            v = new double[]{v[0] * WEB_PACE, v[1] * WEB_PACE};
        }
        float[] toFeet = Hands.viewTo(p, t.position());
        int lead = TrapMath.leadTicks(Hands.turnTo(p, toFeet[0], toFeet[1]), turnSpeed.low(), Ping.ms());
        if (!Ping.measured()) lead += 2;
        double min = minChance.get() / 100;
        // one holding a water bucket is ready to put it out at once: the lava is worth less, so be surer of it
        if (t.getMainHandItem().is(Items.WATER_BUCKET) || t.getOffhandItem().is(Items.WATER_BUCKET)) {
            min = Math.min(1, min + 0.15);
        }
        return Spots.best(p, t, v, lead, WINDOW, min, Placing.Kind.LAVA, c -> fits(p, c), 0);
    }

    /**
     * Whether lava can go in this cell: empty (a cobweb stays, so the cell over it is used instead), no water at hand
     * to quench it, and far enough from you.
     */
    private boolean fits(LocalPlayer p, BlockPos c) {
        BlockState s = mc.level.getBlockState(c);
        if (s.is(Blocks.COBWEB) || !s.canBeReplaced(Fluids.LAVA) || !mc.level.getFluidState(c).isEmpty()) return false;
        if (Spots.waterNear(c)) return false;
        boolean fast = mc.level.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES, c);
        // how high the lava stands is the ground it falls to, not the cell: lava over a webbed head lands at their feet
        double keep = TrapMath.lavaKeep(keepAway.get(), groundUnder(c) - Mth.floor(p.getY()), fast);
        return TrapMath.flatDistance(p.getX(), p.getZ(), c.getX(), c.getZ()) >= keep
                && !Spots.inYourWay(p, c, WINDOW, 0.5);
    }

    /** The y of the first cell at or under this one that stands on something solid, a few blocks down at most. */
    private static int groundUnder(BlockPos c) {
        BlockPos.MutableBlockPos below = c.mutable();
        for (int i = 0; i < 4; i++) {
            below.setY(c.getY() - i - 1);
            if (!mc.level.getBlockState(below).getCollisionShape(mc.level, below).isEmpty()) return c.getY() - i;
        }
        return c.getY() - 4;
    }

    // ------------------------------------------------------------------------------------------------ pouring

    private void aim(LocalPlayer p) {
        why = "pouring";
        int slot = Hands.slotOf(p, Items.LAVA_BUCKET);
        if (slot < 0 || ticks > AIM_TICKS || !valid(target) || !fits(p, cell)) {
            finish(false);
            return;
        }
        Hands.Step step = hands.aimAndClick(p, cell, Placing.Kind.LAVA, slot, profile());
        if (step == Hands.Step.CLICKED) {
            clicks++;
            hands.lookBackNow(lookBack.get(), profile());
            enter(Phase.CONFIRM);
        } else if (step == Hands.Step.NO_VIEW) {
            finish(false);
        }
    }

    private void confirm(LocalPlayer p) {
        FluidState f = mc.level.getFluidState(cell);
        if (f.isSource() && f.is(FluidTags.LAVA)) {
            poured.add(new Poured(cell, System.currentTimeMillis(), target.getId(), Math.round(gaussMs(pickUpAfter))));
            OwnLiquid.mark(cell);
            finish(true);
            return;
        }
        if (ticks <= Ping.ticks(2) + ANSWER_SLACK) return;
        if (clicks >= MAX_CLICKS) {
            finish(false);
            return;
        }
        phase = Phase.AIM;
        ticks = 0;
    }

    private void finish(boolean placed) {
        swapAt = System.currentTimeMillis() + Math.round(gaussMs(swapBackAfter));
        readyAt = System.currentTimeMillis() + Math.round(gauss(cooldown) * 1000) + (placed ? 0 : 500);
        enter(Phase.AFTER);
    }

    private void after() {
        why = null;
        if (System.currentTimeMillis() < swapAt) return;
        hands.release(true, swapBack.get(), lookBack.get(), profile());
        target = null;
        cell = null;
        scooping = null;
        enter(Phase.IDLE);
    }

    // ------------------------------------------------------------------------------------------------ picking up

    /** Forgets lava that is gone, and notes when each opponent was last in theirs. */
    private void notePoured(LocalPlayer p) {
        long now = System.currentTimeMillis();
        poured.removeIf(lava -> {
            FluidState f = mc.level.getFluidState(lava.pos);
            boolean gone = !f.isSource() || !f.is(FluidTags.LAVA);
            if (gone) OwnLiquid.unmark(lava.pos);
            return gone;
        });
        for (Poured lava : poured) {
            if (mc.level.getEntity(lava.targetId) instanceof LivingEntity le && le.isAlive()
                    && le.getBoundingBox().intersects(new AABB(lava.pos).inflate(1, 0, 1))) {
                lava.lastIn = now; // still in it or by it: it may flow onto them yet
            }
        }
    }

    /** Starts scooping up a lava that is due, when there is an empty bucket and it is in reach. */
    private boolean startScoop(LocalPlayer p) {
        long now = System.currentTimeMillis();
        for (Poured lava : poured) {
            boolean close = TrapMath.flatDistance(p.getX(), p.getZ(), lava.pos.getX(), lava.pos.getZ())
                    < keepAway.get() * TOO_CLOSE;
            boolean due = close || now - lava.at >= leaveAtMost.get() * 1000
                    || now - lava.lastIn >= lava.wait;
            if (!due || Placing.solve(p, lava.pos, Placing.Kind.SCOOP) == null) continue;
            if (Hands.slotOf(p, Items.BUCKET) < 0) {
                why = "no bucket";
                return false;
            }
            if (!hands.claim(p)) return false;
            scooping = lava;
            clicks = 0;
            enter(Phase.SCOOP);
            scoop(p);
            return true;
        }
        return false;
    }

    private void scoop(LocalPlayer p) {
        why = "picking up";
        int slot = Hands.slotOf(p, Items.BUCKET);
        FluidState f = mc.level.getFluidState(scooping.pos);
        if (slot < 0 || ticks > AIM_TICKS || !f.isSource() || !f.is(FluidTags.LAVA)) {
            leave();
            return;
        }
        Hands.Step step = hands.aimAndClick(p, scooping.pos, Placing.Kind.SCOOP, slot, profile());
        if (step == Hands.Step.CLICKED) {
            clicks++;
            hands.lookBackNow(lookBack.get(), profile());
            enter(Phase.SCOOPED);
        } else if (step == Hands.Step.NO_VIEW) {
            leave();
        }
    }

    private void scooped(LocalPlayer p) {
        FluidState f = mc.level.getFluidState(scooping.pos);
        if (!f.isSource() || !f.is(FluidTags.LAVA)) {
            OwnLiquid.unmark(scooping.pos);
            poured.remove(scooping);
            leave();
            return;
        }
        if (ticks <= Ping.ticks(2) + ANSWER_SLACK) return;
        if (clicks >= MAX_CLICKS) {
            leave();
            return;
        }
        phase = Phase.SCOOP;
        ticks = 0;
    }

    /** Done with a scoop, picked up or not: one that failed isn't tried again, and is no longer kept from others. */
    private void leave() {
        if (scooping != null) {
            poured.remove(scooping);
            OwnLiquid.unmark(scooping.pos);
        }
        swapAt = System.currentTimeMillis() + Math.round(gaussMs(swapBackAfter));
        enter(Phase.AFTER);
    }

    // ------------------------------------------------------------------------------------------------ helpers

    private static double gaussMs(RangeSetting r) {
        return Jitter.ms(gauss(r));
    }

    private static double gauss(RangeSetting r) {
        return PotMath.gaussianIn(r.low(), r.high(), ThreadLocalRandom.current().nextGaussian());
    }

    private MouseSim.Profile profile() {
        return new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), EASE, 0.06f, 0f, 0f, 1e9f).promptly();
    }
}
