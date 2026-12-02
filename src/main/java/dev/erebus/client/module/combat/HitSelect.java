package dev.erebus.client.module.combat;

import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Hit selecting: only the attack clicks that do something go out. A hit on someone still in their hurt window is
 * ignored by the server (unless it is stronger than the last one) but still resets your weapon's charge and your
 * sprint, so it costs you the next real hit; a weak, uncharged hit does little damage and the same. Optionally it
 * also lets the opponent swing first in a fresh trade, so your hit is the counter.
 *
 * <p>It works by not letting the game's attack step run for a held click, the same as if you hadn't clicked: nothing
 * is sent and nothing is swung. It covers every attack click, yours and Trigger Bot's, Auto Clicker's and Auto P
 * Crit's; Trigger Bot also asks it first, so it waits instead of spending a click. A held streak never lasts longer
 * than Max hold, so you can't be left unable to hit.
 */
public final class HitSelect extends Module {
    private static HitSelect instance;

    /** Your hits within this many ticks of an exchange (either of you hurt) are part of the same fight. */
    private static final int FIGHT_TICKS = 30;
    /** A gap this long (ns) between held clicks starts a new streak, with a fresh Max hold. */
    private static final long STREAK_GAP = 400_000_000L;
    /** Attack charge the game needs for a crit. */
    private static final float CRIT_CHARGE = 0.9f;

    private final BoolSetting skipHurt;
    private final NumberSetting releaseEarly;
    private final BoolSetting countPing;
    private final NumberSetting minCharge;
    private final BoolSetting letThemFirst;
    private final NumberSetting counterWait;
    private final BoolSetting allowCrits;
    private final NumberSetting maxHold;
    private final BoolSetting playersOnly;

    /** When the current streak of held clicks started (ns), or 0 when nothing is being held. */
    private long holdStart;
    private long lastHeld;
    /** Why the last click was held, shown for a moment in the module list. */
    private String why;
    private int ticks;
    /** The tick a capped hold was let go on: the click that follows in the same tick isn't held again. */
    private int passTick = -1;
    /** The last tick you were hurt or landed a hit: the fight is on while this is recent. */
    private int lastExchange = -1000;

    public HitSelect() {
        super("Hit Select", "Holds back attack clicks that would be wasted: a hit on someone still in their hurt window (the server "
                + "ignores it but your charge and sprint reset anyway) or a weak, uncharged hit. Optionally waits for the "
                + "opponent to swing first in a new trade so yours is the counter. Covers your clicks and the other combat "
                + "modules'; a held click is simply not made.", Category.COMBAT);
        group("Wasted hits");
        skipHurt = add(new BoolSetting("Skip hurt targets", "Hold a hit while the opponent is still in the hurt window from the last "
                + "one. The server ignores it (unless it's stronger) but it still resets your charge and sprint.", true));
        releaseEarly = add(new NumberSetting("Release early", "Let the hit go this many ticks before their hurt window looks over, so it "
                + "lands just as it ends.", 1, 0, 5, 1).unit(" ticks").visibleWhen(skipHurt::get));
        countPing = add(new BoolSetting("Count your ping", "You see their hurt window late and your click reaches the server late: "
                + "release the hit earlier by your ping, so it lands as the window ends on the server.", true).visibleWhen(skipHurt::get));
        minCharge = add(new NumberSetting("Min charge", "Hold a hit until the weapon is charged at least this much. 0 turns it off.",
                0, 0, 100, 5).unit("%"));
        group("Counter");
        letThemFirst = add(new BoolSetting("Let them hit first", "When a new trade starts (nobody hurt for a moment), hold your first hit "
                + "until they hit you, so yours is the counter.", false));
        counterWait = add(new NumberSetting("Counter wait", "Longest to wait for their hit before swinging anyway.", 600, 100, 2000, 50)
                .unit(" ms").visibleWhen(letThemFirst::get));
        group("Limits");
        allowCrits = add(new BoolSetting("Always allow crits", "A charged falling crit always goes out, whatever else would hold it.", true));
        maxHold = add(new NumberSetting("Max hold", "The longest a streak of held clicks lasts before the next one goes through anyway, so "
                + "you're never left unable to hit. Min charge isn't limited by it: the charge always comes.", 700, 100, 3000, 50).unit(" ms"));
        playersOnly = add(new BoolSetting("Players only", "Only select hits on players; mobs are hit as you click.", true));
        instance = this;
    }

    @Override
    protected void onEnable() {
        holdStart = 0;
        why = null;
        lastExchange = -1000;
    }

    @Override
    public String suffix() {
        return why != null && System.nanoTime() - lastHeld < 600_000_000L ? why : null;
    }

    @Override
    public void onPreTick() {
        ticks++;
        if (mc.player != null && mc.player.hurtTime > 0) lastExchange = ticks; // they hit you: the fight is on
    }

    /** Called by the attack mixin when an attack on an entity actually goes out. */
    public static void attacked(Entity target) {
        HitSelect m = instance;
        if (m != null) m.lastExchange = m.ticks;
    }

    /**
     * Whether an attack click on {@code target} may go out now. False holds it: the game's attack step doesn't run, as if
     * the click hadn't been made. A hold starts (or continues) the streak that Max hold limits.
     */
    public static boolean allows(Entity target) {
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
            long cap = reason.equals("their hit first") ? (long) (m.counterWait.get() * 1e6) : (long) (m.maxHold.get() * 1e6);
            if (now - m.holdStart >= cap) {
                m.holdStart = 0;
                m.passTick = m.ticks;
                m.why = null;
                if (reason.equals("their hit first")) m.lastExchange = m.ticks; // waited long enough: trade on
                return true;
            }
        }
        return false;
    }

    /** Why a click on {@code target} would be held now, or null to let it go. */
    private String holdReason(Entity target) {
        if (!(target instanceof LivingEntity le) || !le.isAlive()) return null;
        if (playersOnly.get() && !(le instanceof Player)) return null;
        float charge = mc.player.getAttackStrengthScale(0.5f);
        if (allowCrits.get() && charge > CRIT_CHARGE && critNow()) return null;
        if (minCharge.get() > 0 && charge * 100f < minCharge.get()) return "charging";
        if (skipHurt.get() && le.hurtTime > hurtAllowance()) return "they're hurt";
        if (letThemFirst.get() && ticks - lastExchange > FIGHT_TICKS && mc.player.hurtTime == 0 && le.hurtTime == 0) {
            return "their hit first";
        }
        return null;
    }

    /**
     * Hurt ticks they may still have left for the hit to go: what you see of their hurt window is late by your ping, and
     * the click reaches the server late by it too, so the window on the server ends about a ping earlier than it looks.
     */
    private int hurtAllowance() {
        int early = releaseEarly.intValue();
        if (countPing.get() && mc.getConnection() != null) {
            PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
            if (info != null) early += Math.round(info.getLatency() / 50f);
        }
        return early;
    }

    /** The game's crit rule for a click now: falling, not sprinting, not in water or on a ladder, not blind or riding. */
    private static boolean critNow() {
        Player p = mc.player;
        return !p.onGround() && p.fallDistance > 0 && !p.onClimbable() && !p.isInWater() && !p.isSprinting()
                && !p.isPassenger() && !p.hasEffect(MobEffects.BLINDNESS) && !p.getAbilities().flying;
    }
}
