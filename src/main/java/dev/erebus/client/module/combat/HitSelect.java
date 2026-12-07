package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Hit selecting: only the attack clicks that do something go out. Your charged hit gives the opponent a hurt window
 * in which the server ignores another hit that isn't stronger, yet that click still resets your weapon's charge, so it
 * costs you the next real hit. An uncharged hit does little damage and the same. Optionally it also lets the opponent
 * swing first in a fresh trade, so your hit is the counter.
 *
 * <p>A held click doesn't reach the game's attack step, the same as if you hadn't clicked: nothing is sent and nothing
 * is swung. With Buffer click on, the last held click goes out the moment the hold ends, so a click made a tick early
 * isn't lost. It covers every attack click, yours and Trigger Bot's, Auto Clicker's and Auto P Crit's; Trigger Bot
 * also asks it first, so it waits instead of spending a click. Spear stabs aren't held (their knockback lands even
 * into a hurt window). A held streak never lasts longer than Max hold, so you can't be left unable to hit.
 */
public final class HitSelect extends Module {
    private static HitSelect instance;

    /** You hurt by a player, or a hit of yours, this recently (ticks): the trade is on. */
    private static final int FIGHT_TICKS = 30;
    /** A gap this long (ns) between held clicks starts a new streak, with a fresh Max hold. */
    private static final long STREAK_GAP = 400_000_000L;
    /** Attack charge the game needs for a crit, and a hit's full knockback. */
    private static final float FULL_CHARGE = 0.9f;
    /** Ticks after your hit, beyond your ping, in which their hurt window counts as opened by it. */
    private static final int OWN_WINDOW_SLACK = 2;

    private final BoolSetting skipHurt;
    private final NumberSetting releaseEarly;
    private final BoolSetting countPing;
    private final NumberSetting minCharge;
    private final BoolSetting letThemFirst;
    private final NumberSetting counterWait;
    private final NumberSetting counterRange;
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
    /** The last tick you were hurt by a player or hit one: the fight is on while this is recent. */
    private int lastExchange = -1000;
    /** Your last hit that went out: who, when, and whether it was a full or a crit hit. */
    private int lastHitId = -1;
    private int lastHitTick = -1000;
    private boolean lastHitFull;
    private boolean lastHitCrit;
    /** A held click waiting to go out when the hold ends (ns), or 0. */
    private long bufferedAt;

    public HitSelect() {
        super("Hit Select", "Holds back attack clicks that would be wasted: a hit into the hurt window your own last hit opened (the "
                + "server ignores it, but your charge resets anyway) or a weak, uncharged hit. Optionally waits for the opponent "
                + "to swing first in a new trade so yours is the counter. Covers your clicks and the other combat modules'; a "
                + "held click is not made, and can go out as soon as the hold ends.", Category.COMBAT);
        group("Wasted hits");
        skipHurt = add(new BoolSetting("Skip hurt targets", "Hold a hit while the opponent is still in the hurt window your own full hit "
                + "opened. The server ignores a hit there unless it's stronger, but it still resets your charge. A window from fire, a "
                + "fall or a weak hit isn't held: a full hit still lands into it.", true));
        releaseEarly = add(new NumberSetting("Release early", "Let the hit go this many ticks before the window looks over. 0 is exact "
                + "with Count your ping on; raise it if your hits still come out a tick late.", 0, 0, 5, 1).unit(" ticks")
                .visibleWhen(skipHurt::get));
        countPing = add(new BoolSetting("Count your ping", "You see their hurt window late and your click reaches the server late: "
                + "release the hit earlier by your ping, so it lands as the window ends on the server. The server only updates "
                + "your ping now and then, so a sudden lag spike isn't covered.", true).visibleWhen(skipHurt::get));
        minCharge = add(new NumberSetting("Min charge", "Hold a hit until the weapon is charged at least this much. 0 turns it off.",
                0, 0, 100, 5).unit("%"));
        group("Counter");
        letThemFirst = add(new BoolSetting("Let them hit first", "When a new trade starts (nobody hit for a moment), hold your first hit "
                + "until they hit you, so yours is the counter. Only while they're close and facing you.", false));
        counterWait = add(new NumberSetting("Counter wait", "Longest to wait for their hit before swinging anyway, counted from the "
                + "first held click of the trade.", 600, 100, 2000, 50).unit(" ms").visibleWhen(letThemFirst::get));
        counterRange = add(new NumberSetting("Counter range", "Only wait for their hit while they're this close (their reach is 3, plus "
                + "a step).", 3.6, 2, 6, 0.1).unit(" blocks").visibleWhen(letThemFirst::get));
        group("Limits");
        allowCrits = add(new BoolSetting("Always allow crits", "A charged falling crit goes out whatever else would hold it, unless "
                + "your last hit was a crit too (an equal hit into its window does nothing).", true));
        buffer = add(new BoolSetting("Buffer click", "Remember the last held click and send it the moment the hold ends, so a click "
                + "made a tick too early still lands.", true));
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
        why = null;
        lastExchange = -1000;
        lastHitId = -1;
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
        if (mc.player == null) return;
        if (mc.player.hurtTime > 0 && hurtByPlayer(mc.player)) { // they hit you: the trade is on
            lastExchange = ticks;
            counterSince = 0;
        }
        replayBuffered();
    }

    /** Sends the held click once the hold is over, while it's still recent and the crosshair is still on someone. */
    private void replayBuffered() {
        if (bufferedAt == 0) return;
        long now = System.nanoTime();
        if (!buffer.get() || now - bufferedAt > (long) (bufferTime.get() * 1e6) || mc.screen != null) {
            bufferedAt = 0;
            return;
        }
        if (!(mc.hitResult instanceof EntityHitResult e) || holdReason(e.getEntity()) != null) return; // still held
        // another module has the hands (Crystal Aura may have queued its own click this tick): a second action in the
        // same tick, against a crosshair aimed for that one, is the one thing not to add. Kept until it expires.
        if (dev.erebus.client.input.InputLock.heldByOther(this)) return;
        bufferedAt = 0;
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
        if (m.playersOnly.get() && !(target instanceof Player)) return; // a mob is no trade
        float charge = mc.player.getAttackStrengthScale(0.5f);
        m.lastHitId = target.getId();
        m.lastHitTick = m.ticks;
        m.lastHitFull = charge > FULL_CHARGE;
        m.lastHitCrit = m.lastHitFull && critNow();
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
        if (!reason.equals("charging")) { // the charge always comes: only the other holds are capped
            boolean counter = reason.equals("their hit first");
            if (counter && m.counterSince == 0) m.counterSince = now;
            long since = counter ? m.counterSince : m.holdStart;
            long cap = (long) ((counter ? m.counterWait.get() : m.maxHold.get()) * 1e6);
            if (now - since >= cap) {
                m.holdStart = 0;
                m.passTick = m.ticks;
                m.why = null;
                if (counter) m.lastExchange = m.ticks; // waited long enough: the trade is on
                return true;
            }
        }
        if (fromGame && m.buffer.get()) m.bufferedAt = now;
        return false;
    }

    /** Why a click on {@code target} would be held now, or null to let it go. */
    private String holdReason(Entity target) {
        if (!(target instanceof LivingEntity le) || !le.isAlive()) return null;
        if (playersOnly.get() && !(le instanceof Player)) return null;
        // a spear's stab knocks back even into a hurt window, and the game already refuses an uncharged one
        if (mc.player.getMainHandItem().has(DataComponents.PIERCING_WEAPON)) return null;
        float charge = mc.player.getAttackStrengthScale(0.5f);
        boolean crit = charge > FULL_CHARGE && critNow();
        boolean ownWindow = skipHurt.get() && (le.hurtTime > hurtAllowance() && openedByOwnHit(le) || windowOnTheWay(le));
        // a crit beats the window of a normal hit (it's stronger), not the window of another crit
        if (allowCrits.get() && crit && !(ownWindow && lastHitCrit)) return null;
        if (minCharge.get() > 0 && charge * 100f < minCharge.get()) return "charging";
        if (ownWindow) return "they're hurt";
        if (letThemFirst.get() && ticks - lastExchange > FIGHT_TICKS && le.hurtTime == 0 && facingYou(le)) {
            return "their hit first";
        }
        return null;
    }

    /**
     * Whether their current hurt window was opened by your own full hit: it started within your ping (plus a little) of
     * that hit. A window from fire, a fall or your own weak hit is one a full hit still lands into, so it isn't held.
     */
    private boolean openedByOwnHit(LivingEntity le) {
        if (le.getId() != lastHitId || !lastHitFull) return false;
        int started = ticks - (le.hurtDuration - le.hurtTime); // the tick the client saw the hurt start
        return started >= lastHitTick && started <= lastHitTick + pingTicks() + OWN_WINDOW_SLACK;
    }

    /**
     * Whether your full hit has just gone out and its hurt window hasn't reached you yet: the server answers a round
     * trip later, and a second click in between (a buffered click and Auto Clicker's in the same tick) is wasted too.
     */
    private boolean windowOnTheWay(LivingEntity le) {
        return le.getId() == lastHitId && lastHitFull && le.hurtTime == 0
                && ticks - lastHitTick <= pingTicks() + OWN_WINDOW_SLACK;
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
    private int hurtAllowance() {
        return releaseEarly.intValue() + (countPing.get() ? pingTicks() : 0);
    }

    /** Your round trip to the server in ticks, as the server last reported it. */
    private int pingTicks() {
        if (mc.getConnection() == null) return 0;
        PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? 0 : Math.round(info.getLatency() / 50f);
    }

    /** The game's crit rule for a click now: falling, not sprinting, not in water or on a ladder, not blind or riding. */
    private static boolean critNow() {
        Player p = mc.player;
        return !p.onGround() && p.fallDistance > 0 && !p.onClimbable() && !p.isInWater() && !p.isSprinting()
                && !p.isPassenger() && !p.hasEffect(MobEffects.BLINDNESS) && !p.getAbilities().flying;
    }
}
