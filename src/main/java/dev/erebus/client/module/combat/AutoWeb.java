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
import dev.erebus.client.module.combat.trap.Placing;
import dev.erebus.client.module.combat.trap.Spots;
import dev.erebus.client.module.combat.trap.TrapMath;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.util.Ping;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Webs an opponent with a cobweb from your hotbar, only when it is likely to catch them and it is a good moment: as
 * they run at you from outside hitting range (block reach is longer than a hit, so they are stuck before they can
 * swing), as you run from them low on health, under your mace smash so they can't step out of it, or after your hit.
 *
 * <p>The chance comes from where they are going: their speed over the last ticks, spread wider the faster they move,
 * against the time the turn, the ping and the game's smoothing of other players take.
 *
 * <p>Real input only: the camera turns to a face beside the cell, the number key picks the web and the use key is
 * clicked once the view as it is would place it there.
 */
public final class AutoWeb extends Module {
    /** Ticks the turn may take before the web is given up. */
    private static final int AIM_TICKS = 15;
    private static final int MAX_CLICKS = 2;
    private static final int ANSWER_SLACK = 4;
    /** Ticks after the web is in place in which walking into it still counts towards its chance. */
    private static final int WINDOW = 6;
    /** How close you may get to your own web, in blocks past your body. */
    private static final double SELF_MARGIN = 0.4;
    /** Closing speed that counts as running at you, blocks per tick (walking is about 0.22, sprinting 0.28). */
    private static final double RUSH_SPEED = 0.15;
    /** Your speed away from them that counts as running, blocks per tick. */
    private static final double RUN_SPEED = 0.1;
    /** Ticks after your hit in which webbing where they land still follows it up: a knockback's flight. */
    private static final int AFTER_HIT_TICKS = 12;
    /** How far you must have fallen for a mace smash. */
    private static final double MACE_FALL = 2.5;
    private static final float EASE = 18f;
    /** How long Auto Lava has to take over the view after a web before it is looked back from anyway. */
    private static final long HAND_OFF_MS = 400;
    /** Ticks a view picked mid-turn has to stay clear of the opponent's body: the rest of the turn, and the click. */
    private static final int CLICK_TICKS = 3;

    private enum Phase { IDLE, WAIT, AIM, CONFIRM, AFTER }

    private final NumberSetting range;
    private final NumberSetting minChance;
    private final BoolSetting rush;
    private final BoolSetting run;
    private final NumberSetting runHealth;
    private final BoolSetting mace;
    private final BoolSetting afterHit;
    private final RangeSetting reaction;
    private final RangeSetting cooldown;
    private final RangeSetting turnSpeed;
    private final BoolSetting keepView;
    private final BoolSetting lookBack;
    private final BoolSetting swapBack;
    private final RangeSetting swapBackAfter;

    private final Hands hands = new Hands(this);
    private final Motion motion = new Motion();
    private Phase phase = Phase.IDLE;
    private int ticks, clicks;
    private long dueAt, readyAt, swapAt;
    private LivingEntity target;
    private BlockPos cell;
    private String why;

    public AutoWeb() {
        super("Auto Web", "Webs your opponent with a cobweb when it's likely to catch them and it's a good moment.",
                Category.COMBAT);
        group("Targets");
        range = add(new NumberSetting("Range", "How far away an opponent can be. The web also has to be within your "
                + "reach.", 5, 2, 6, 0.5).unit(" blocks"));
        minChance = add(new NumberSetting("Min chance", "How likely the web has to be to catch them, from where they "
                + "are going and how fast. Lower webs more often and misses more.", 75, 30, 100, 5).unit("%"));

        group("When");
        rush = add(new BoolSetting("They rush you", "When they run at you from outside hitting range: block reach is "
                + "longer than a hit, so they are stuck before they can swing.", true));
        run = add(new BoolSetting("You run", "When you are low and run from someone chasing you, to get away.", true));
        runHealth = add(new NumberSetting("Low at", "How low your health has to be for You run.", 8, 1, 20, 1)
                .unit(" hp").visibleWhen(run::get));
        mace = add(new BoolSetting("Under your mace", "When you fall onto them holding a mace, so they can't step out "
                + "of the smash.", true));
        afterHit = add(new BoolSetting("After your hit", "Right after you hit them, so they stay in reach for the next "
                + "hits.", false));

        group("Timing");
        reaction = add(new RangeSetting("Reaction", "How long after a good moment shows it starts to turn. Each time "
                + "is random in this range.", 80, 160, 0, 600, 10).unit(" ms"));
        cooldown = add(new RangeSetting("Between webs", "How long it waits after a web before the next one. Each time "
                + "is random in this range.", 1.5, 3, 0, 10, 0.5).unit(" s"));

        group("Camera");
        turnSpeed = add(new RangeSetting("Turn speed", "How fast the camera turns, in degrees per second.",
                700, 1000, 100, 1800, 10).unit("°/s"));
        keepView = add(new BoolSetting("Keep view", "Keep your screen where you're looking while your player turns to "
                + "the spot and back. You still walk the way you're looking.", true));
        lookBack = add(new BoolSetting("Look back", "Turn back to where you were looking afterwards.", true)
                .visibleWhen(() -> !keepView.get()));
        swapBack = add(new BoolSetting("Swap back", "Switch back to the item you held afterwards.", true));
        swapBackAfter = add(new RangeSetting("Swap back after", "How long after the web it switches back. Each time "
                + "is random in this range.", 50, 150, 0, 500, 10).unit(" ms").visibleWhen(swapBack::get));
        advanced("Min chance", "Low at", "Reaction", "Between webs", "Turn speed", "Swap back after");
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
        readyAt = 0;
        why = null;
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
        if (System.currentTimeMillis() < readyAt || !canAct(p)) return;
        LivingEntity t = pick(p);
        if (t == null) return;
        if (Hands.slotOf(p, Items.COBWEB) < 0) {
            why = "no webs";
            return;
        }
        Spots.Spot spot = spot(p, t);
        if (spot == null) return;
        target = t;
        dueAt = System.currentTimeMillis() + Math.round(gaussMs(reaction));
        enter(Phase.WAIT);
    }

    /** The reaction: the moment is looked at again once it has passed, as it may be gone by then. */
    private void waiting(LocalPlayer p) {
        if (System.currentTimeMillis() < dueAt) return;
        if (!canAct(p) || !valid(target) || !goodMoment(p, target)) {
            enter(Phase.IDLE);
            return;
        }
        Spots.Spot spot = spot(p, target);
        int slot = Hands.slotOf(p, Items.COBWEB);
        if (spot == null || slot < 0) {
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

    /** Whether you are free to web at all: a world you can build in, no screen, not eating or blocking. */
    private static boolean canAct(LocalPlayer p) {
        return !mc.gameMode.getPlayerMode().isBlockPlacingRestricted() && mc.gui.screen() == null
                && Freecam.active() == null && !p.isUsingItem() && InputLock.holder() == null;
    }

    /** The opponent to web: the nearest one in range at a good moment for it. */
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

    private boolean valid(LivingEntity le) {
        return le != null && le.isAlive() && !le.isSpectator() && !le.isPassenger() && !le.isFallFlying()
                && mc.player.distanceTo(le) <= range.get() && !Spots.webbed(le) && !le.isInLiquid();
    }

    /** Whether one of the chosen moments is now, for this opponent. */
    private boolean goodMoment(LocalPlayer p, LivingEntity t) {
        double[] v = motion.velocity(t);
        double dx = p.getX() - t.getX(), dz = p.getZ() - t.getZ();
        double distance = Math.hypot(dx, dz);
        if (rush.get() && TrapMath.rushing(distance, TrapMath.closing(dx, dz, v[0], v[1]), RUSH_SPEED,
                range.get())) {
            return true;
        }
        if (run.get() && p.getHealth() + p.getAbsorptionAmount() <= runHealth.get()
                && TrapMath.retreating(dx, dz, p.getDeltaMovement().x, p.getDeltaMovement().z, RUN_SPEED)
                && TrapMath.closing(dx, dz, v[0], v[1]) > 0) {
            return true;
        }
        if (mace.get() && p.getMainHandItem().is(Items.MACE) && p.fallDistance >= MACE_FALL
                && p.getDeltaMovement().y < 0 && p.getY() > t.getY() + 1 && distance < 3) {
            return true;
        }
        int since = FightLog.sinceHit(t);
        return afterHit.get() && since >= 1 && since <= AFTER_HIT_TICKS;
    }

    /** The best cell to web, or null when none is likely enough. */
    private Spots.Spot spot(LocalPlayer p, LivingEntity t) {
        double[] v = motion.velocity(t);
        float[] toFeet = Hands.viewTo(p, t.position());
        double turn = Hands.turnTo(p, toFeet[0], toFeet[1]);
        int lead = TrapMath.leadTicks(turn, turnSpeed.low(), Ping.ms());
        if (!Ping.measured()) lead += 2;
        return Spots.best(p, t, v, lead, WINDOW, minChance.get() / 100, Placing.Kind.BLOCK,
                c -> fits(p, c), TrapMath.leadTicks(turn, turnSpeed.low(), 0) - 1);
    }

    /** Whether a web can go in this cell, and you won't walk into it yourself. */
    private static boolean fits(LocalPlayer p, BlockPos c) {
        BlockState s = mc.level.getBlockState(c);
        return s.canBeReplaced() && mc.level.getFluidState(c).isEmpty() && !s.is(Blocks.COBWEB)
                && !Spots.inYourWay(p, c, WINDOW, SELF_MARGIN);
    }

    // ------------------------------------------------------------------------------------------------ hands

    /** Turns to the cell, and clicks the web once the view as it is would place it there. */
    private void aim(LocalPlayer p) {
        why = "webbing";
        int slot = Hands.slotOf(p, Items.COBWEB);
        if (slot < 0 || ticks > AIM_TICKS || !valid(target) || !fits(p, cell)) {
            finish(false);
            return;
        }
        // where they'll be over the rest of the turn: a point their body is about to cover isn't picked
        Placing.Body body = Spots.ahead(target, motion.velocity(target), CLICK_TICKS);
        Hands.Step step = hands.aimAndClick(p, cell, Placing.Kind.BLOCK, slot, profile(), body);
        if (step == Hands.Step.CLICKED) {
            clicks++;
            // Auto Lava pouring over this web next wants the view where it is: no look back up in between
            if (!AutoLava.followsWeb(target)) hands.lookBackNow(lookBack.get(), profile());
            enter(Phase.CONFIRM);
        } else if (step == Hands.Step.NO_VIEW) {
            finish(false);
        }
    }

    /** Waits for the server to show the web, and clicks again when it didn't. */
    private void confirm(LocalPlayer p) {
        if (mc.level.getBlockState(cell).is(Blocks.COBWEB)) {
            hands.handOff(lookBack.get(), profile(), HAND_OFF_MS); // nothing left to look back from when it did already
            finish(true);
            return;
        }
        if (ticks <= Ping.ticks(2) + ANSWER_SLACK) return;
        if (clicks >= MAX_CLICKS) {
            finish(false);
            return;
        }
        phase = Phase.AIM; // the same turn goes on
        ticks = 0;
    }

    /** Waits a moment before the slot and the view go back, then rests until the next web may go. */
    private void finish(boolean placed) {
        swapAt = System.currentTimeMillis() + Math.round(gaussMs(swapBackAfter));
        // a miss rests a little longer: the moment that failed is likely to come straight back
        readyAt = System.currentTimeMillis() + Math.round(gauss(cooldown) * 1000) + (placed ? 0 : 500);
        enter(Phase.AFTER);
    }

    private void after() {
        why = null;
        if (System.currentTimeMillis() < swapAt) return;
        hands.release(true, swapBack.get(), lookBack.get(), profile());
        target = null;
        cell = null;
        enter(Phase.IDLE);
    }

    /** A Gaussian time in a range's milliseconds, with the client-wide sub-tick jitter on top. */
    private static double gaussMs(RangeSetting r) {
        return Jitter.ms(gauss(r));
    }

    /** A Gaussian value in a range, in its own unit. */
    private static double gauss(RangeSetting r) {
        return PotMath.gaussianIn(r.low(), r.high(), ThreadLocalRandom.current().nextGaussian());
    }

    private MouseSim.Profile profile() {
        return new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), EASE, 0.06f, 0f, 0f, 1e9f).promptly();
    }
}
