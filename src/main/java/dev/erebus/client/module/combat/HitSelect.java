package dev.erebus.client.module.combat;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.legacy.LegacyCombat;
import dev.erebus.client.module.combat.legacy.LegacyHitMemory;
import dev.erebus.client.module.combat.select.SelectMath;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.util.Ping;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * Hit selecting: only the attack clicks that do something go out. In 1.8 a hit inside the half-second hurt window
 * another hit opened is ignored unless it's stronger; an equal hit does nothing, and it does not reset your sprint
 * there. In 1.9+ the swing also spends the weapon's charge. Timing the next click for the end of the window is what
 * keeps a combo going. Good selection keeps the click for the tick the window ends, counts your ping so it lands then on
 * the server, can let the opponent swing first in a fresh trade (their hit leaves you in i-frames, so your counter lands
 * while theirs is the one with no answer), and can wait for the sprint to come back so the hit that lands is a sprint
 * hit. It remembers the window each opponent has from your last hit, not only the last opponent hit.
 *
 * <p>On the legacy (1.8) side the hurt window is the whole clock: the click goes out on the first tick it can land,
 * timed by the low end of the round trip measured from your own actions and rounded down, because a click that leaves a
 * tick early arrives inside the window and does nothing while one that leaves a tick late still lands. So a low Max hold can't cut
 * a hurt-window hold short: the window ends on its own. A held click still swings your arm there (the arm animation
 * only, no attack), so a fast click stream keeps its rhythm and the hold never feels dead.
 *
 * <p>A held click doesn't reach the game's attack step, the same as if you hadn't clicked: no attack is sent. With
 * Buffer click on, the last held click goes out the moment the hold ends, at the opponent it was made on, so a click
 * made a tick early isn't lost and can't land on someone else. It covers every attack click, yours and Trigger Bot's,
 * Auto Clicker's and Auto P Crit's; Trigger Bot also asks it first, so it waits instead of spending a click. Spear
 * stabs aren't held (their knockback lands even into a hurt window). A held streak never lasts longer than Max hold,
 * so you can't be left unable to hit (except a 1.8 hurt-window hold, which ends with the window).
 */
public final class HitSelect extends Module {
    private static HitSelect instance;

    /** You hurt by a player, or a hit of yours, this recently (ticks): the trade is on. */
    private static final int FIGHT_TICKS = 30;
    /** A gap this long (ns) between held clicks starts a new streak, with a fresh Max hold. */
    private static final long STREAK_GAP = 400_000_000L;
    /** A 1.8 hurt window is ten ticks: a click held for it is kept for that long, so its edge still gets the click. */
    private static final long LEGACY_WINDOW_BUFFER = 600_000_000L;
    /** Attack charge the game needs for a crit, and a hit's full knockback. */
    private static final float FULL_CHARGE = 0.9f;
    /** Ticks after your hit, beyond your ping, in which their hurt window counts as opened by it. */
    private static final int OWN_WINDOW_SLACK = 2;

    private final BoolSetting skipHurt;
    private final BoolSetting swingHeld;
    private final NumberSetting releaseEarly;
    private final BoolSetting countPing;
    private final NumberSetting minCharge;
    private final BoolSetting letThemFirst;
    private final NumberSetting counterWait;
    private final NumberSetting counterRange;
    private final BoolSetting sprintHits;
    private final BoolSetting allowCrits;
    private final BoolSetting buffer;
    private final NumberSetting bufferTime;
    private final NumberSetting maxHold;
    private final BoolSetting playersOnly;

    private int ticks;
    /** When the current streak of held clicks started (ns), or 0 when nothing is being held. */
    private long holdStart;
    private long lastHeld;
    /** When the wait for their first hit started in this trade (ns), or 0: not reset by gaps between clicks. */
    private long counterSince;
    /** Why the last click was held, shown for a moment in the module list. */
    private String why;
    /** The tick a capped hold was let go on: the click that follows in the same tick isn't held again. */
    private int passTick = -1;
    /** The tick a held click last swung the arm, so a burst of held clicks swings once per tick. */
    private int lastSwingTick = -1;
    /** The last tick you were hurt by a player or hit one: the fight is on while this is recent. */
    private int lastExchange = -1000;
    /** Your last hit on each opponent, by entity id: their hurt window and how much of it is left come from the entity. */
    private final Map<Integer, Hit> hits = new HashMap<>();
    /** A held click waiting to go out when the hold ends (ns), or 0. */
    private long bufferedAt;
    /** Whether that click was held for a 1.8 hurt window, so it is kept until the window ends, not just Buffer time. */
    private boolean bufferedForWindow;
    /** The sub-tick jitter on Buffer time, the hold caps and Release early, each rolled once per click, hold or window. */
    private final Jitter.Held bufferRoll = new Jitter.Held(), capRoll = new Jitter.Held(), releaseRoll = new Jitter.Held();
    /** The opponent the waiting click was made on: it is never sent at anyone else. */
    private int bufferedTarget = -1;

    public HitSelect() {
        super("Hit Select", "Holds back attack clicks that would be wasted: a hit into the hurt window your own last hit opened (the "
                + "server ignores an equal hit, so the click does nothing) or, on the modern side, a weak, uncharged hit. Optionally waits for the opponent "
                + "to swing first in a new trade so yours is the counter, or for the sprint to come back so the next hit is a "
                + "sprint hit. Covers your clicks and the other combat modules'; a held click is not made (on the 1.8 side it "
                + "still swings your arm), and can go out as soon as the hold ends.", Category.COMBAT);
        group("Wasted hits");
        skipHurt = add(new BoolSetting("Skip hurt targets", "Hold a hit while the opponent is still in the hurt window your own full hit "
                + "opened. The server ignores an equal hit there, so the click does nothing; on 1.9+ it also spends your "
                + "charge. A window from fire, a fall or a weak hit isn't held: a full hit still lands into it.", true));
        swingHeld = add(new BoolSetting("Swing held clicks", "On the 1.8 side a held click still swings your arm on your "
                + "screen (and sends the arm animation, the same as a click that misses), so a fast click stream keeps its "
                + "rhythm and the hold never feels dead. No attack goes out.", true).visibleWhen(LegacyMode::active));
        releaseEarly = add(new NumberSetting("Release early", "Let the hit go this many ticks before the window looks over. 0 is exact "
                + "with Count your ping on; raise it if your hits still come out a tick late.", 0, 0, 5, 1).unit(" ticks")
                .visibleWhen(skipHurt::get));
        countPing = add(new BoolSetting("Count your ping", "You see their hurt window late and your click reaches the server late: "
                + "release the hit earlier by your ping, so it lands as the window ends on the server. On the 1.8 side the "
                + "round trip is measured from your own actions and rounded down: a click a tick early does nothing, one a "
                + "tick late still lands. Elsewhere it is the tab-list ping, which the server updates only now and then.", true)
                .visibleWhen(skipHurt::get));
        minCharge = add(new NumberSetting("Min charge", "Hold a hit until the weapon is charged at least this much. 0 turns it off; "
                + "hidden on the legacy side, since there is no charge there.", 0, 0, 100, 5).unit("%")
                .visibleWhen(() -> !LegacyMode.active()));
        group("Counter");
        letThemFirst = add(new BoolSetting("Let them hit first", "When a new trade starts (nobody hit for a moment), hold your first hit "
                + "until they hit you, so yours is the counter. Only while they're close and facing you.", false));
        counterWait = add(new NumberSetting("Counter wait", "Longest to wait for their hit before swinging anyway, counted from the "
                + "first held click of the trade.", 600, 100, 2000, 50).unit(" ms").visibleWhen(letThemFirst::get));
        counterRange = add(new NumberSetting("Counter range", "Only wait for their hit while they're this close (their reach is 3, plus "
                + "a step).", 3.6, 2, 6, 0.1).unit(" blocks").visibleWhen(letThemFirst::get));
        group("Timing");
        sprintHits = add(new BoolSetting("Wait for sprint", "Hold a hit while you're actually moving forward on the ground and not "
                + "sprinting: a sprint hit knocks back more than twice as far as a standing one, so a tick or two for the "
                + "sprint to come back after your last hit beats the weak hit. It only waits while the sprint can come back "
                + "(the sprint key or Auto Sprint is engaged, or your hit just reset it), so standing still never holds. "
                + "Capped by Max hold; a crit never waits. Off: hit as soon as their hurt window allows.", false));
        group("Limits");
        allowCrits = add(new BoolSetting("Always allow crits", "A charged falling crit goes out whatever else would hold it, unless "
                + "your last hit was a crit too (an equal hit into its window does nothing).", true));
        buffer = add(new BoolSetting("Buffer click", "Remember the last held click and send it the moment the hold ends, at the same "
                + "opponent, so a click made a tick too early still lands and can't reach anyone else. On the 1.8 side a click "
                + "held for a hurt window is kept until the window ends (up to 600 ms), so its edge still gets it.", true));
        bufferTime = add(new NumberSetting("Buffer time", "How long a held click is remembered.", 150, 50, 400, 10).unit(" ms")
                .visibleWhen(buffer::get));
        maxHold = add(new NumberSetting("Max hold", "The longest a streak of held clicks lasts before the next one goes through anyway, so "
                + "you're never left unable to hit. Min charge isn't limited by it: the charge always comes.", 700, 100, 3000, 50).unit(" ms"));
        playersOnly = add(new BoolSetting("Players only", "Only select hits on players; mobs are hit as you click.", true));
        instance = this;
    }

    @Override
    protected void onEnable() {
        holdStart = 0;
        counterSince = 0;
        bufferedAt = 0;
        bufferedForWindow = false;
        why = null;
        lastExchange = -1000;
        lastSwingTick = -1;
        hits.clear();
        bufferedTarget = -1;
    }

    @Override
    public String suffix() {
        return why != null && System.nanoTime() - lastHeld < 600_000_000L ? why : null;
    }

    @Override
    public String warning() {
        return DEVELOPMENT_NOTE;
    }

    @Override
    public void onPreTick() {
        ticks++;
        hits.values().removeIf(hit -> ticks - hit.at() > 60); // their windows last half a second
        if (mc.player == null) return;
        if (mc.player.hurtTime > 0 && hurtByPlayer(mc.player)) { // they hit you: the trade is on
            lastExchange = ticks;
            counterSince = 0;
        }
        replayBuffered();
    }

    /** Sends the held click once the hold is over, while it's still recent and the crosshair is still on its target. */
    private void replayBuffered() {
        if (bufferedAt == 0) return;
        long now = System.nanoTime();
        long memory = bufferedForWindow ? LEGACY_WINDOW_BUFFER
                : (long) (bufferRoll.ms(bufferTime.get(), bufferedAt) * 1e6);
        if (!buffer.get() || now - bufferedAt > memory || mc.screen != null) {
            bufferedAt = 0;
            bufferedTarget = -1;
            bufferedForWindow = false;
            return;
        }
        // the crosshair has to still be on the living opponent the click was for: sending it at whoever else is under
        // it now would be a click the player never made
        if (!(mc.hitResult instanceof EntityHitResult e) || e.getEntity().getId() != bufferedTarget
                || !e.getEntity().isAlive()) return;
        if (holdReason(e.getEntity()) != null) return; // still held
        // another module has the hands (Crystal Aura may have queued its own click this tick): a second action in the
        // same tick, against a crosshair aimed for that one, is the one thing not to add. Kept until it expires.
        if (dev.erebus.client.input.InputLock.heldByOther(this)) return;
        bufferedAt = 0;
        bufferedTarget = -1;
        bufferedForWindow = false;
        InputSim.click(mc.options.keyAttack); // goes through the game's attack step this tick, like the original click
    }

    private static boolean hurtByPlayer(LivingEntity le) {
        DamageSource src = le.getLastDamageSource();
        return src != null && src.getEntity() instanceof Player p && p != le;
    }

    /** Called by the attack mixin as an attack on an entity goes out (before the game resets the charge). */
    public static void attacked(Entity target) {
        HitSelect m = instance;
        if (m == null || mc.player == null) return;
        float charge = LegacyMode.charge(mc.player); // full on the legacy side: there is no charge there to waste
        boolean full = charge > FULL_CHARGE;
        boolean crit = full && critNow();
        if (target instanceof LivingEntity le) {
            // every target, including a mob Hit Select leaves alone: Trigger Bot may still click it. The memory keeps
            // its own window state, so a disabled Hit Select's frozen tick cannot leak into it.
            LegacyHitMemory.remember(le, crit);
        }
        if (m.playersOnly.get() && !(target instanceof Player)) return; // a mob is no trade
        int window = m.ticks;
        if (target instanceof LivingEntity le) {
            // A hit into a window that is still running (a crit let through into your full hit's window) opens no new
            // one: the server only raises lastHurt. Recording it as a fresh hit lost the window it is in, since that
            // window started before it, and every click for the rest of it went out as a wasted hit. It keeps the
            // window's start, and the strongest hit in it decides what still lands there.
            Hit prev = m.hits.get(le.getId());
            int ping = m.pingTicks();
            window = SelectMath.windowOf(m.ticks, le.hurtDuration, le.hurtTime, prev == null ? SelectMath.NO_HIT : prev.window(),
                    ping, OWN_WINDOW_SLACK);
            if (prev != null && window == prev.window()) {
                full |= prev.full();
                crit |= prev.crit();
            }
        }
        m.hits.put(target.getId(), new Hit(window, m.ticks, full, crit));
        m.lastExchange = m.ticks;
        m.counterSince = 0;
    }

    /**
     * Whether an attack click on {@code target} may go out now. False holds it: the game's attack step doesn't run, as if
     * the click hadn't been made. A hold starts (or continues) the streak that Max hold limits. {@code fromGame} is the
     * game's own attack step (a real click, which Buffer click may keep), not Trigger Bot asking ahead.
     */
    public static boolean allows(Entity target, boolean fromGame) {
        HitSelect m = instance;
        if (m == null || !m.isEnabled() || mc.player == null) return true;
        // Trigger Bot asks before it clicks and the game's attack step asks again for the same click: a hold that ran
        // out stays let go for the rest of the tick
        if (m.passTick == m.ticks) return true;
        String reason = m.holdReason(target);
        long now = System.nanoTime();
        if (reason == null) {
            m.holdStart = 0;
            return true;
        }
        if (m.holdStart == 0 || now - m.lastHeld > STREAK_GAP) m.holdStart = now;
        m.lastHeld = now;
        m.why = reason;
        // the charge always comes, and a 1.8 hurt window is a ticking clock: its edge is the click that lands, so
        // neither is capped
        boolean windowHold = LegacyMode.active() && reason.equals("they're hurt");
        if (!reason.equals("charging") && !windowHold) {
            boolean counter = reason.equals("their hit first");
            if (counter && m.counterSince == 0) m.counterSince = now;
            long since = counter ? m.counterSince : m.holdStart;
            // rolled once per hold (Jitter.Held): the client-wide sub-tick jitter on Counter wait / Max hold
            long cap = (long) (m.capRoll.ms(counter ? m.counterWait.get() : m.maxHold.get(), since) * 1e6);
            if (SelectMath.heldLongEnough(since, now, cap)) {
                m.holdStart = 0;
                m.passTick = m.ticks;
                m.why = null;
                if (counter) m.lastExchange = m.ticks; // waited long enough: the trade is on
                return true;
            }
        }
        if (fromGame && m.buffer.get()) {
            m.bufferedAt = now;
            m.bufferedTarget = target.getId();
            // a 1.8 hurt window lasts ten ticks: a click held for it is kept for the edge, not just Buffer time
            m.bufferedForWindow = windowHold;
        }
        if (fromGame && LegacyMode.active() && m.swingHeld.get() && m.lastSwingTick != m.ticks) {
            // a 1.8 player clicking fast still swings the arm on every click: one swing a tick is that rhythm, and the
            // arm animation packet goes out without an attack. Without it a hold makes the sword look frozen.
            m.lastSwingTick = m.ticks;
            mc.player.swing(InteractionHand.MAIN_HAND);
        }
        return false;
    }

    /** Why a click on {@code target} would be held now, or null to let it go. */
    private String holdReason(Entity target) {
        if (!(target instanceof LivingEntity le) || !le.isAlive()) return null;
        if (playersOnly.get() && !(le instanceof Player)) return null;
        // a spear's stab knocks back even into a hurt window, and the game already refuses an uncharged one
        if (mc.player.getMainHandItem().has(DataComponents.PIERCING_WEAPON)) return null;
        // Shield Breaker's axe hit: the raised shield takes it, and the disable comes before the hurt-window check and
        // with any charge (MC LivingEntity.java:1182 runs applyItemBlocking, whose blockUsingItem at :1314 disables the
        // shield, Player.java:725). Holding it for a window or a charge (the swap to the axe has just reset the charge)
        // left the shield up while Shield Breaker swapped back as if it had broken it.
        if (ShieldBreaker.busyWith(le) && disablesShields(mc.player.getMainHandItem())) return null;
        // Auto Stun Slam's two hits: the axe disables the shield whatever its charge, and the blocked hit leaves a hurt
        // window with nothing taken, so the mace a tick later lands in full. Holding either would leave the shield up
        // for the smash.
        if (AutoStunSlam.handles(le)) return null;
        float charge = LegacyMode.charge(mc.player); // full on the legacy side: there is no charge there to waste
        boolean crit = charge > FULL_CHARGE && critNow();
        Hit mine = hits.get(le.getId());
        boolean ownWindow = skipHurt.get() && (SelectMath.stillHurt(le.hurtTime, hurtAllowance(le))
                && openedByOwnHit(le, mine) || windowOnTheWay(le, mine));
        // a crit beats the window of a normal hit (it's stronger), not the window of another crit
        if (allowCrits.get() && crit && !(ownWindow && mine != null && mine.crit())) return null;
        if (minCharge.get() > 0 && charge * 100f < minCharge.get()) return "charging";
        if (ownWindow) return "they're hurt";
        if (letThemFirst.get() && ticks - lastExchange > FIGHT_TICKS && le.hurtTime == 0 && facingYou(le)) {
            return "their hit first";
        }
        // a sprint hit knocks back more than twice as far as a standing one: after the last hit reset the sprint, a
        // tick or two for it to come back is worth more than the weak hit. A crit is airborne, so canSprintHit is
        // false for it: it never waits.
        if (sprintHits.get() && !mc.player.isSprinting() && canSprintHit(mine)) return "no sprint";
        return null;
    }

    /**
     * Whether their current hurt window was opened by your own full hit: it started within your ping (plus a little) of
     * that hit. A window from fire, a fall or your own weak hit is one a full hit still lands into, so it isn't held.
     */
    private boolean openedByOwnHit(LivingEntity le, Hit mine) {
        if (mine == null || !mine.full()) return false;
        int started = SelectMath.windowStart(ticks, le.hurtDuration, le.hurtTime); // the tick the client saw the hurt start
        return SelectMath.openedByHit(started, mine.window(), pingTicks(), OWN_WINDOW_SLACK);
    }

    /**
     * Whether your full hit has just gone out and its hurt window hasn't reached you yet: the server answers a round
     * trip later, and a second click in between (a buffered click and Auto Clicker's in the same tick) is wasted too.
     */
    private boolean windowOnTheWay(LivingEntity le, Hit mine) {
        return mine != null && mine.full()
                && SelectMath.windowOnTheWay(ticks, mine.window(), le.hurtTime, pingTicks(), OWN_WINDOW_SLACK);
    }

    /** Whether they could swing at you now: close and looking roughly your way. */
    private boolean facingYou(LivingEntity le) {
        if (le.distanceTo(mc.player) > counterRange.get()) return false;
        Vec3 look = le.getViewVector(1f);
        Vec3 toYou = mc.player.getEyePosition().subtract(le.getEyePosition()).normalize();
        return look.dot(toYou) > 0.5; // within 60 degrees
    }

    /**
     * Hurt ticks they may still have left for the hit to go: what you see of their hurt window is late by half your
     * ping, and the click reaches the server late by the other half, so the window on the server ends about a whole
     * round trip earlier than it looks.
     */
    private int hurtAllowance(LivingEntity le) {
        // Release early with the sub-tick jitter, rolled once per hurt window (the tick it began keys it)
        long window = le.getId() * 1_000_003L + (le.tickCount - (le.hurtDuration - le.hurtTime));
        return SelectMath.allowance(releaseRoll.ticks(releaseEarly.intValue(), window), pingTicks(), countPing.get());
    }

    /**
     * Whether a sprint can actually come back here: you're moving forward on the ground, and the sprint is engaged
     * (the sprint key, Auto Sprint or W Tap's restore) or your own hit just reset it. Standing still with W held would
     * otherwise hold every click for Max hold with no sprint ever coming.
     */
    private boolean canSprintHit(Hit mine) {
        Player p = mc.player;
        boolean moving = p.getDeltaMovement().horizontalDistanceSqr() > 1e-4;
        boolean sprintComing = mc.options.keySprint.isDown() || dev.erebus.client.module.movement.AutoSprint.holding()
                || mine != null && ticks - mine.at() <= 10;
        return moving && sprintComing && p.onGround() && mc.options.keyUp.isDown() && !p.isCrouching()
                && !p.isUsingItem() && !p.isPassenger() && !p.isInWater() && !p.isFallFlying()
                && p.getFoodData().getFoodLevel() > 6;
    }

    /**
     * Whether a hit with this item disables a raised shield: its weapon component says how long for, the rule the game
     * reads in getSecondsToDisableBlocking (MC LivingEntity.java:3821). Axes have it.
     */
    private static boolean disablesShields(ItemStack stack) {
        Weapon weapon = stack.get(DataComponents.WEAPON);
        return weapon != null && weapon.disableBlockingForSeconds() > 0;
    }

    /**
     * Your round trip to the server in ticks. On the 1.8 side it is the low end of the measured round trip, rounded
     * down: the tab list reads 0 for its first half minute and some servers show a made-up number, and a click that
     * leaves a tick early arrives inside the hurt window and does nothing, while one that leaves late still lands.
     */
    private int pingTicks() {
        if (LegacyMode.active()) return LegacyCombat.pingTicks(Ping.lowMs());
        if (mc.getConnection() == null) return 0;
        PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? 0 : Math.round(info.getLatency() / 50f);
    }

    /**
     * Your last hit on one opponent: the tick the hurt window it is in counts from (its own tick, unless it went into a
     * window already running), the tick it went out, and whether the strongest of your hits in that window was full,
     * and a crit.
     */
    private record Hit(int window, int at, boolean full, boolean crit) {
    }

    /**
     * The game's crit rule for a click now: falling, not sprinting, not in water or on a ladder, not blind or riding. A
     * 1.8 server's rule has no sprint condition (1.8's EntityPlayer.attackTargetEntityWithCurrentItem), so on the legacy side a
     * sprinting fall is a crit too, and its 1.5x lands into a normal hit's window.
     */
    static boolean critNow() {
        Player p = mc.player;
        return !p.onGround() && p.fallDistance > 0 && !p.onClimbable() && !p.isInWater()
                && (!p.isSprinting() || LegacyMode.active())
                && !p.isPassenger() && !p.hasEffect(MobEffects.BLINDNESS) && !p.getAbilities().flying;
    }
}
