package dev.erebus.client.module.combat;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.module.combat.clicker.ClickerMath;
import dev.erebus.client.module.combat.legacy.ClickerPlan;
import dev.erebus.client.module.combat.legacy.LegacyHitMemory;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Clicks for you in a 1.8 fight, in place of Auto Clicker, Trigger Bot and Hit Select. A 1.8 weapon has no charge, so
 * what decides a trade is the ten ticks after a hit in which another one does nothing. This keeps a normal click rhythm,
 * but the click that counts doesn't wait for it: it goes out on the first tick a hit lands again
 * ({@link LegacyHitMemory#ticksToOpen}).
 *
 * <ul>
 * <li>A click that would do nothing only swings your arm, your own clicks included: on the client every hit made while
 * sprinting slows you down and stops the sprint, whether the server counts it or not. One of your own clicks made too
 * early is kept and sent when it counts.</li>
 * <li>One click after a hit still goes through while the server hasn't answered, in case the hit came too early.</li>
 * <li>Someone about to walk into reach gets the click kept for them, as with Auto Clicker's Preemptive.</li>
 * </ul>
 *
 * <p>It clicks while you hold attack, or by itself while the crosshair is on an opponent. Real clicks only: the game's
 * own attack step makes the hit, at its own reach. Its Targets settings are the legacy side's target rules, which Aim
 * Lock and Rod use too.
 */
public final class LegacyClicker extends LegacyModule {
    private static LegacyClicker instance;

    /** How long a click of yours that came too early is kept for the moment it counts: a whole window and a bit (ns). */
    private static final long KEEP = 600_000_000L;
    /** Ticks off an opponent that still count as the same fight, so coming back to them is no new reaction. */
    private static final int SAME_FIGHT = 8;

    private final ModeSetting start;
    private final RangeSetting reaction;
    private final BoolSetting weaponOnly;
    private final ClickRhythm.Knobs knobs = new ClickRhythm.Knobs(() -> true);
    private final ClickRhythm rhythm = new ClickRhythm(knobs);
    private final BoolSetting timeHits;
    private final BoolSetting skipWasted;
    private final BoolSetting spareClick;
    private final BoolSetting preemptive;
    private final NumberSetting lookAhead;
    private final TargetFilter targets = new TargetFilter(true);

    private int ticks;
    /** Whether the attack button was down on the last tick, so a press can be told from a hold. */
    private boolean held = true;
    /** The opponent under the crosshair, and whether a hit on them did nothing when it last looked. */
    private LivingEntity target;
    private boolean shut;
    private int lastSeen;
    /** When the reaction to a new opponent is over (ns). */
    private long readyAt;
    private Approach armed;
    /** Whether the one click after your last hit is still to spend. */
    private boolean spareLeft;
    /** A click of yours that came too early: when, on whom and with which slot. */
    private long keptAt;
    private int keptTarget, keptSlot;
    private int lastSwing = -1;
    private String why;

    public LegacyClicker() {
        super("Auto Clicker (1.8)", "Clicks for you in 1.8 fights, with every hit timed for the moment your opponent can be "
                + "hurt again. Works best together with Sprint Reset.");
        instance = this;
        group("Clicking");
        start = add(new ModeSetting("Click while", "Holding attack: only while you hold left click. Aiming at them: "
                + "whenever your crosshair is on an opponent in reach.", "Holding attack", "Holding attack",
                "Aiming at them"));
        reaction = add(new RangeSetting("Reaction", "Delay before the first click on a new opponent.", 0, 60, 0, 500, 5)
                .unit(" ms").visibleWhen(this::byAim));
        weaponOnly = add(new BoolSetting("Weapon only", "Only click by itself while you hold a weapon.", true)
                .visibleWhen(this::byAim));
        add(knobs.cps);
        add(knobs.jitter);
        add(knobs.drift);
        group("Hits");
        timeHits = add(new BoolSetting("Time the hit", "Click the moment your opponent can be hurt again instead of "
                + "keeping a steady rhythm.", true));
        skipWasted = add(new BoolSetting("Skip wasted clicks", "Only swing your arm when a hit wouldn't count, so you "
                + "don't slow yourself down. This also applies to your own clicks. Crits still go through.",
                true));
        spareClick = add(new BoolSetting("Spare click", "Allow one more click right after a hit, in case the server "
                + "missed the first one.", true).visibleWhen(skipWasted::get));
        group("First hit");
        preemptive = add(new BoolSetting("Preemptive", "Wait for opponents who are about to walk into your reach "
                + "instead of swinging at the air.", true));
        lookAhead = add(new NumberSetting("Look ahead", "How long before an opponent enters reach to keep the click.",
                300, 0, 1000, 10).unit(" ms").visibleWhen(preemptive::get));
        group("Targets");
        add(targets.mobs);
        add(targets.friends);
        add(targets.ignoreTeam);
        add(targets.ignoreInvisible);
        add(targets.ignoreBots);
        add(targets.ignoreCreative);
        advanced("Jitter", "Speed change", "Spare click", "Look ahead");
    }

    @Override
    public String[] formerNames() {
        return new String[]{"Left Clicker", "Clicker"};
    }

    /** Only one side's clicker is ever listed, so on this side it is simply the Auto Clicker. */
    @Override
    public String label() {
        return "Auto Clicker";
    }

    private boolean byAim() {
        return start.is("Aiming at them");
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        reset();
    }

    private void reset() {
        rhythm.putBack(this);
        rhythm.reset();
        held = true; // turning it on mid-hold is a hold, not a press: the first click doesn't wait a gap
        lose();
        lastSeen = -1000;
        spareLeft = false;
        why = null;
    }

    /** Nobody to click at, and nothing kept for anybody. */
    private void lose() {
        rhythm.stop();
        target = null;
        shut = false;
        armed = null;
        keptAt = 0;
    }

    @Override
    public String suffix() {
        Approach a = armed;
        if (a != null) return String.format(Locale.ROOT, "armed · %s %.2fs", a.name(), a.ticks() * 0.05);
        if (why != null) return why;
        return rhythm.running() ? String.format(Locale.ROOT, "%.1f cps", rhythm.cps()) : null;
    }

    /** Whether it is on and clicking, or about to: what Auto Block lowers the sword for. */
    static boolean engaged() {
        LegacyClicker m = instance;
        return m != null && m.isEnabled() && LegacyMode.active() && m.target != null;
    }

    static boolean on() {
        return instance != null && instance.isEnabled() && LegacyMode.active();
    }

    /** The opponent it is clicking at, or null. */
    static LivingEntity aimTarget() {
        return engaged() && instance.target.isAlive() ? instance.target : null;
    }

    @Override
    public void onPreTick() {
        ticks++;
        if (mc.player == null || mc.level == null) {
            rhythm.forgetLast();
            lose();
            return;
        }
        rhythm.endLift(this);
        boolean down = InputSim.heldPhysically(mc.options.keyAttack);
        boolean press = down && !held; // the finger went down on this tick: the game clicks for it itself
        held = down;
        if (!ready()) return;
        long now = System.nanoTime();
        Entity camera = mc.getCameraEntity();
        HitResult look = camera == null ? null : mc.player.raycastHitResult(1f, camera);
        LivingEntity on = look instanceof EntityHitResult e && e.getEntity() instanceof LivingEntity le && le.isAlive()
                ? le : null;
        sendKept(on, now);
        if (byAim() && !down) {
            aimed(on, now);
            return;
        }
        if (!down) {
            why = null;
            long kept = keptAt;
            lose();
            keptAt = kept; // your own early click is still waiting for its moment
            return;
        }
        ClickerMath.Aim aim = on != null || look instanceof EntityHitResult ? ClickerMath.Aim.ENTITY
                : look instanceof BlockHitResult && look.getType() == HitResult.Type.BLOCK ? ClickerMath.Aim.BLOCK
                : ClickerMath.Aim.NOTHING;
        boolean arrived = armed != null && on != null;
        watch(aim == ClickerMath.Aim.NOTHING);
        switch (ClickerMath.action(aim, rhythm.locked(), armed != null)) {
            case PAUSE -> { // the key you hold breaks the block already
                lose();
                why = "block in reach";
            }
            case LIFT -> rhythm.lift();
            case HOLD -> {
                target = null;
                if (press) rhythm.pressed(now);
                else rhythm.hold(now);
            }
            case CLICK -> {
                boolean timed = follow(on);
                boolean due = !press && rhythm.due(now, arrived || timed);
                if (press) rhythm.pressed(now); // the press itself was a click
                else if (due) click(now, on);
                if ((press || due) && ClickerMath.tap(aim)) rhythm.tap();
            }
        }
    }

    /** Aiming at them: clicks at an opponent under the crosshair, after a reaction to a new one. */
    private void aimed(LivingEntity on, long now) {
        if (on == null || !valid(on)) {
            watch(on == null);
            if (on != null) why = targets.why(on);
            if (target != null) rhythm.stop();
            target = null;
            shut = false;
            return;
        }
        if (weaponOnly.get() && !Targets.weapon(mc.player.getMainHandItem())) {
            lose();
            why = "no weapon";
            return;
        }
        if (on != target && !(armed != null) && ticks - lastSeen > SAME_FIGHT) {
            double ms = reaction.low() + ThreadLocalRandom.current().nextDouble() * (reaction.high() - reaction.low());
            readyAt = now + (long) (Jitter.ms(ms) * 1e6);
        }
        boolean arrived = armed != null; // watched coming in: no reaction to somebody you were waiting for
        armed = null;
        why = null;
        lastSeen = ticks;
        boolean timed = follow(on);
        if (now >= readyAt && rhythm.due(now, arrived || timed)) click(now, on);
    }

    /** Notes who is under the crosshair. True on the tick a hit on them counts again. */
    private boolean follow(LivingEntity on) {
        if (on != target) {
            target = on;
            shut = false;
        }
        if (on == null) return false;
        int open = LegacyHitMemory.ticksToOpen(on);
        boolean timed = ClickerPlan.timed(timeHits.get(), shut, open);
        shut = open > 0;
        return timed;
    }

    /** Keeps the click for someone about to come into reach, or lets go of that. */
    private void watch(boolean nobody) {
        Approach a = nobody && preemptive.get() ? Approach.soonest() : null;
        armed = a != null && ClickerMath.loads(a.ticks(), lookAhead.get()) ? a : null;
        why = a == null || armed != null ? null
                : String.format(Locale.ROOT, "closing · %s %.1fs", a.name(), a.ticks() * 0.05);
    }

    private boolean valid(LivingEntity le) {
        return (le instanceof Player || targets.mobs.get() && le instanceof Enemy) && !le.isSpectator()
                && !targets.skips(le);
    }

    private boolean ready() {
        String reason = !playing() ? "" : handsTaken() != null ? handsTaken()
                : SwordBlock.up() ? "blocking"
                : mc.player.isUsingItem() ? "using an item" // the game throws clicks away meanwhile
                : byAim() && MouseSim.active() && !MouseSim.settled() ? "camera busy" : null;
        if (reason == null) return true;
        if (SwordBlock.up() && target != null) { // the sword comes down for the next hit: keep what it is waiting for
            follow(target.isAlive() ? target : null);
            rhythm.hold(System.nanoTime());
        } else {
            lose();
        }
        why = reason.isEmpty() ? null : reason;
        return false;
    }

    private void click(long now, LivingEntity on) {
        if (on != null && !wasted(on)) BlockHit.beforeAttackClick(); // its block goes up around a click that can land
        if (!InputSim.click(mc.options.keyAttack)) {
            lose();
            why = "bind attack";
            return;
        }
        rhythm.clicked(now);
    }

    // ---- the clicks that do nothing

    /** Sends a click of yours that came too early, once it counts and only at the opponent it was made on. */
    private void sendKept(LivingEntity on, long now) {
        if (keptAt == 0) return;
        if (now - keptAt > KEEP || InputSim.selectedSlot() != keptSlot || !timeHits.get()) {
            keptAt = 0;
            return;
        }
        if (on == null || on.getId() != keptTarget || LegacyHitMemory.ticksToOpen(on) > 0) return;
        keptAt = 0;
        click(now, on);
    }

    /**
     * Whether the game's attack step may hit {@code entity} with the click it is handling. False for one that would do
     * nothing: the arm still swings, once a tick, as it does for anyone clicking fast in 1.8.
     */
    public static boolean allows(Entity entity) {
        LegacyClicker m = instance;
        if (!on() || !m.skipWasted.get() || mc.player == null || !(entity instanceof LivingEntity le)) return true;
        if (!wasted(le)) return true;
        if (m.spareClick.get() && ClickerPlan.spare(LegacyHitMemory.unanswered(le), LegacyHitMemory.sinceHit(le),
                m.spareLeft)) {
            m.spareLeft = false;
            return true;
        }
        m.keptAt = System.nanoTime();
        m.keptTarget = le.getId();
        m.keptSlot = InputSim.selectedSlot();
        if (m.lastSwing != m.ticks) {
            m.lastSwing = m.ticks;
            // as the game swings after a click: the arm here, and the punch that shows it to everyone else
            mc.player.swing(InteractionHand.MAIN_HAND, mc.player.getMainHandItem().getAttackAnimation(), false);
            mc.player.connection.send(ServerboundPunchPacket.INSTANCE);
        }
        return false;
    }

    @Override
    protected void onHit(LivingEntity le, boolean counts) {
        if (counts) spareLeft = true;
    }
}
