package dev.erebus.client.module.combat;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.legacy.LegacyCombat;
import dev.erebus.client.module.combat.legacy.LegacyHitMemory;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.setting.TextSetting;
import dev.erebus.client.util.Ping;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Clicks attack for you while your crosshair is on an opponent inside a distance range, the way a player would: the
 * attack key is pressed and the game's own attack step does the rest, with the view and the crosshair it already has.
 * Nothing is aimed for you, so it never takes the camera.
 *
 * <p>Every click is rolled as one of three shots. On the modern side a <b>hit</b> waits until your weapon is at 90%
 * charge, the game's own sprint-knockback and crit gate, so the click comes a tick before full charge, lands just under
 * full damage, and still counts as a full, sprinting hit. An <b>early</b> shot goes out on its reaction, usually before the charge is full (a
 * weak hit), or at them past your reach (no hit at all; the click is left unspent while Wait for crit or Hit Select
 * holds it). A <b>miss</b> is a swing sent while your crosshair is beside them, inside the Miss cone of their body, or on
 * them but past your reach, so it goes past them. A miss needs the game's own crosshair to be off them: if your aim
 * stays on them for the Miss wait, that click is given up rather than landing as a hit, so a rolled miss is never
 * turned into a hit. A miss or an early swing at air only goes out when the crosshair has nothing else under it (no
 * block to start mining, no other entity to hit), checked with the game's own raycast. The two chances are rolled in
 * that order, and whatever is left is a hit. The reaction to aiming at someone, and every click after, is a fresh
 * random time; someone entering the distance range with the crosshair on them is clicked at once, with no
 * reaction wait.
 *
 * <p>On the legacy (1.8) side the charge is full and the server has no cooldown, but a normal hit into a half-second
 * hurt window you opened is ignored while the window is still running when the click arrives. Such a hit is held until
 * the window has no more ticks left than your round trip, and then goes out on the first tick it can land: the window,
 * not the reaction time, sets that click. The low end of the round trip is measured from your own actions and rounded
 * down, so an estimate that is wrong leaves the click a tick late (it still lands) rather than early (it does nothing). A window opened by fire or someone else is not held: a full hit can
 * be stronger and land. A falling crit goes out unless the strongest hit in the window was also a crit, and an early
 * swing is held out of your own window too (a weak hit there does nothing).
 *
 * <p>With Wait for crit on, a hit or an early swing that could land is also held while the player is in the air and
 * the game could still count a crit: the click waits for the falling part of the jump and for the weapon to charge (the
 * game's own rule), so it lands as a crit instead of a weak hit on the way up. Misses are never held. A crit that
 * cannot happen this airtime (water, climbing, sprinting, blindness, riding or creative flight) does not hold the click.
 * Sprinting can't crit, so let go of sprint before you jump (on the legacy side it can: a 1.8 server's crit has no sprint
 * rule); the hold gives up after 2 s without a crit (levitation), and riding doesn't hold at all.
 */
public final class TriggerBot extends Module {
    private static TriggerBot instance;

    /** What the next click is meant to be; rolled before it is due, so every click has the same chances. */
    private enum Shot { HIT, EARLY, MISS }

    /** The game's own sprint-knockback and crit gate: a click goes out once the charge is above it (Player.attack tests f > 0.9). */
    private static final float CHARGED = 0.9f;

    private final RangeSetting distance;
    private final NumberSetting missChance;
    private final NumberSetting earlyChance;
    private final NumberSetting missCone;
    private final BoolSetting waitForCrit;
    private final NumberSetting critWait;
    private final BoolSetting hitBackFirst;
    private final RangeSetting reaction;
    private final NumberSetting missWait;
    private final NumberSetting clickGap;
    private final BoolSetting weaponsOnly;
    private final BoolSetting mobs;
    private final TextSetting friends;
    private final BoolSetting ignoreTeam;
    private final BoolSetting ignoreInvisible;
    private final BoolSetting ignoreBots;
    private final BoolSetting ignoreCreative;

    private LivingEntity target;
    /** Ids of the opponents inside the distance range on the last tick it looked, so a real entry can be told from a
     * switch or from the aim simply leaving them and coming back. */
    private final Set<Integer> inRange = new HashSet<>();
    private final Set<Integer> nowInRange = new HashSet<>();
    /** Whether the range has been observed once since the module was turned on: the first scan is a baseline, not an
     * entry, so turning the module on with someone already inside doesn't click them at once. */
    private boolean primed;
    /** The player tick the target was picked on, so another module can tell a live target from a stale one. */
    private int targetTick;
    private Shot shot = Shot.HIT;
    /** What the game's crosshair hits this tick, from its own raycast: the attack step's authority. */
    private HitResult look;
    /** Degrees from the crosshair to the picked target's body this tick (0 while it goes through them). */
    private double aimOff;
    /** When the rolled click is due, and when a miss that never got its moment is given up. */
    private long dueAt;
    private long rerollAt;
    /** Ticks left before another click: the Click gap, or the game's longer pause after a swing at nothing. */
    private int gapTicks;
    /** Ticks spent holding a click for a crit this airtime; the hold gives up after Crit wait. */
    private int critWaitTicks;
    /** Crit wait with the sub-tick jitter, rolled again each time the hold starts over. */
    private int critWaitLimit = -1, critWaitBase;
    private String why;
    /** The last target and the tick the crosshair left them, so a flicker off and back doesn't re-roll the reaction. */
    private LivingEntity lostTarget;
    private int lostTick;
    /** Ticks off them that still count as the same engagement: no new reaction when the crosshair comes back. */
    private static final int REACQUIRE_TICKS = 8;

    public TriggerBot() {
        super("Trigger Bot", "Clicks attack for you while your crosshair is on an opponent within a distance range. Someone entering "
                + "it under your crosshair is clicked at once; after that, clicks come after a random reaction time, with adjustable chances of a miss "
                + "or an early swing. A miss is a real swing past them, so while your crosshair stays on them a rolled miss is a skipped "
                + "click instead. Real attack clicks only: it never aims for you. Auto Clicker stands down while Trigger Bot has a target "
                + "(with its Pause for Trigger Bot on). On the 1.8 side a normal hit is held while your own hurt window is "
                + "about to ignore it, then goes out on its first legal tick; a window from fire or someone else is hit at "
                + "once.",
                Category.COMBAT);
        group("Trigger");
        distance = add(new RangeSetting("Distance", "The range where Trigger Bot works, from your eyes to the nearest point of their "
                + "hitbox, the way the game measures reach (so height counts): the low end "
                + "is how close someone may be to count, the high end how far. Someone entering it under your crosshair gets a click "
                + "attempt at once, with no reaction wait; while they stay inside, clicks keep coming after each reaction. A hit still "
                + "waits for the weapon to be charged. A sword or axe reaches 3 blocks, so past that early and miss clicks can't land.",
                0, 3, 0, 12, 0.1).unit(" blocks").legacy("min_distance", "max_distance"));
        missChance = add(new NumberSetting("Miss chance", "Chance that a click is rolled as a miss: a swing beside their body inside the Miss cone, "
                + "with nothing else under the crosshair. A miss is given up if your aim stays on them for Miss wait; it is never "
                + "turned into a hit. A swing at nothing also starts the game's 10-tick pause and resets your charge, so 0 (the "
                + "default) always swings the full hit.", 0, 0, 100, 1).unit("%"));
        earlyChance = add(new NumberSetting("Early chance", "Chance that a click is an early swing: as soon as the reaction has passed and your "
                + "crosshair is on them, usually before the weapon is charged (a weak hit), or at them past your reach (no hit). "
                + "With Wait for crit on in the air, it is held for the charged, falling crit instead. 0 (the default) always waits "
                + "for the full hit, so every click counts.", 0, 0, 100, 1)
                .unit("%"));
        missCone = add(new NumberSetting("Miss cone", "How far off their body your crosshair may be for a miss click: degrees outside the "
                + "hitbox.", 8, 2, 40, 1).unit("°"));
        waitForCrit = add(new BoolSetting("Wait for crit", "Hold a hit or an early swing while you're in the air and a crit is still possible, so a "
                + "jump becomes a full crit when you're falling and the weapon is charged. Misses aren't held; a crit that can't happen this "
                + "airtime (water, climbing, sprinting, blindness, riding or creative flight) doesn't hold the click. Sprinting can't crit, so "
                + "let go of sprint before you jump; riding doesn't hold at all. A 1.8 server has no charge to wait for and lets a "
                + "sprinting hit crit: the legacy side only waits for the fall, sprinting or not.",
                true));
        critWait = add(new NumberSetting("Crit wait", "The longest a click is held for a crit, from the moment it could have gone out. A "
                + "jump falls within about 6 ticks; longer only keeps you from hitting.", 8, 2, 40, 1).unit(" ticks")
                .visibleWhen(waitForCrit::get));
        hitBackFirst = add(new BoolSetting("Hit back first", "Never hold for a crit while a player is hitting you (hurt in the last half "
                + "second): you're in the air because they knocked you there, and waiting for the fall hands them the next hit. "
                + "Hitting back at once is what breaks a combo.", true).visibleWhen(waitForCrit::get));
        group("Timing");
        reaction = add(new RangeSetting("Reaction", "How long after picking someone, or after a click, the next click attempt is due: a "
                + "random time between the two ends, rounded up to the next game tick (50 ms). Someone entering the range under your "
                + "crosshair gets a hit attempt due at once, without this wait; like every hit it still waits for the weapon to charge "
                + "(and for Wait for crit). 0–50 (the default) is the tightest; raise it for a more human rhythm.",
                0, 50, 0, 500, 1).unit(" ms").legacy("min_reaction", "max_reaction"));
        missWait = add(new NumberSetting("Miss wait", "How long a miss waits for your aim to move off them before the click is given up. "
                + "Clicks only go out on game ticks, so it is rounded up to the next 50 ms; it is never turned into a hit.", 250, 0, 500, 5)
                .unit(" ms"));
        clickGap = add(new NumberSetting("Click gap", "Ticks after a click before the next one can go out. While you hold left click "
                + "yourself, a swing at nothing also waits out the game's own 10-tick pause.", 2, 0, 20, 1).unit(" ticks"));
        group("Weapon");
        weaponsOnly = add(new BoolSetting("Weapon only", "Only click with a sword, axe, spear, mace or trident in hand.", true));
        group("Targets");
        mobs = add(new BoolSetting("Target mobs", "Hostile mobs count too (players always do).", false));
        friends = add(new TextSetting("Friends", "Names never clicked for, separated by commas.", "", 256).personal());
        ignoreTeam = add(new BoolSetting("Ignore teammates", "Skip players on your scoreboard team. Name colour isn't used: most servers "
                + "colour names by rank, which would make everyone of your rank a teammate.", true));
        ignoreInvisible = add(new BoolSetting("Ignore invisible", "Skip players you can't see (invisibility).", false));
        ignoreBots = add(new BoolSetting("Ignore bots", "Skip players missing from the tab list: NPCs and the fake players some anticheats spawn "
                + "around you.", true));
        ignoreCreative = add(new BoolSetting("Ignore creative", "Skip players in creative mode (they can't be hurt).", true));
        instance = this;
    }

    /**
     * Whether Trigger Bot is on and has someone in its sights right now. Another click source (Auto Clicker) stands
     * down while this is true, so its spam clicks can't cut short the charged hit Trigger Bot is waiting for.
     */
    public static boolean engaged() {
        TriggerBot bot = instance;
        // A live target from this tick or the last one: another module may read it before Trigger Bot's own pre-tick,
        // and a target that stops being refreshed (an error here) counts as stale after a tick rather than silencing
        // the other click source indefinitely.
        return bot != null && bot.isEnabled() && bot.target != null && bot.target.isAlive()
                && bot.target.level() == mc.level
                && mc.player != null && mc.player.tickCount >= bot.targetTick && mc.player.tickCount - bot.targetTick <= 1;
    }

    @Override
    protected void onEnable() {
        forget();
    }

    @Override
    protected void onDisable() {
        forget();
    }

    private void forget() {
        target = null;
        inRange.clear();
        nowInRange.clear();
        primed = false;
        targetTick = 0;
        shot = Shot.HIT;
        look = null;
        aimOff = 0;
        dueAt = 0;
        rerollAt = 0;
        gapTicks = 0;
        lostTarget = null;
        resetCritWait();
        why = null;
    }

    @Override
    public String suffix() {
        if (mc.player == null) return null;
        LivingEntity t = target;
        if (t != null) {
            String s = String.format(Locale.ROOT, "%s %.1fm", t.getName().getString(), reachTo(t));
            return LegacyMode.mark(holdingCrit() || waitingForCharge() ? s + " · crit" : s);
        }
        return LegacyMode.mark(why);
    }

    // =====================================================================================================
    // Each tick
    // =====================================================================================================

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            forget();
            return;
        }
        if (mc.player.onGround()) resetCritWait(); // only landing starts a new hold over
        long now = System.nanoTime();
        if (gapTicks > 0) {
            gapTicks--;
            if (gapTicks > 0) {
                // cooling down: keep the target and the click already rolled for it, and keep it live, so Auto Clicker
                // doesn't take the gap as the target gone and spend the charge this is waiting for
                if (target != null && target.isAlive()) targetTick = mc.player.tickCount;
                return;
            }
        }
        if (!ready()) {
            target = null;
            return;
        }
        // what the game's own attack step will see when the click lands: its own crosshair raycast, this tick
        Entity camera = mc.getCameraEntity();
        look = camera == null ? null : mc.player.raycastHitResult(1f, camera);
        scanRange(distance.low(), distance.high());
        LivingEntity aim = pick(candidates);
        // they were not inside the range last tick; the first scan after enabling only sets the baseline
        boolean entered = primed && aim != null && !inRange.contains(aim.getId());
        inRange.clear();
        inRange.addAll(nowInRange);
        primed = true;
        if (aim == null) {
            if (target != null) {
                lostTarget = target;
                lostTick = mc.player.tickCount;
            }
            target = null;
            return;
        }
        if (aim != target) {
            // back on the same opponent after a moment off them (a strafe, a knockback): the same engagement, so the
            // click already rolled and its due time carry on; a fresh reaction here delayed every hit after a flicker
            boolean back = aim == lostTarget && mc.player.tickCount - lostTick <= REACQUIRE_TICKS;
            target = aim;
            if (!back) {
                resetCritWait(); // and a fresh crit hold: the last one was for the opponent before them
                if (entered && aimedAt(aim)) enter(now); // walking into the range under the crosshair: no reaction wait
                else roll(now); // someone new under the crosshair: a fresh reaction time and a fresh shot
            }
        }
        targetTick = mc.player.tickCount;
        // the hold only grows while it is on them, or while the crosshair goes through someone just past reach
        // (a freed early swing waits for the crit, so the hold has to expire the same way)
        if (holdingCrit() && (aimedAt(aim) || aimOff <= 0)) critWaitTicks++;
        if (now < dueAt) return;
        if (fire(aim)) {
            click();
            return;
        }
        if (shot == Shot.MISS && now >= rerollAt) {
            // the aim stayed on them, so this shot never got the moment it was rolled for: give the click up
            // rather than landing it, and roll the next one
            roll(now);
        }
    }

    /** Whether the hands and the view are free for a click right now. */
    private boolean ready() {
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed()) return idle("menu open");
        if (mc.player.isSpectator() || mc.player.isDeadOrDying() || mc.player.isHandsBusy()) return idle(null);
        if (Freecam.active() != null) return idle("freecam"); // attack clicks are blocked while the camera is out
        // a turn that is still moving the view: the click would go where the crosshair was a frame ago. A turn that has
        // arrived only holds the view (Aim Lock), so Trigger Bot may click on it.
        if (MouseSim.active() && !MouseSim.settled()) return idle("camera busy");
        if (InputLock.heldByOther(this)) return idle(InputLock.holderName() + " has the hands");
        // the game throws attack clicks away while an item is in use, and for a while after a swing at nothing while
        // left click is held: a click now would be lost without anyone knowing
        if (mc.player.isUsingItem()) return idle("using an item");
        if (((dev.erebus.client.mixin.MinecraftAccess) mc).erebus$missTime() > 0) return idle(null);
        if (weaponsOnly.get() && !Targets.weapon(mc.player.getMainHandItem())) {
            why = "no weapon";
            return false;
        }
        return true;
    }

    private boolean idle(String reason) {
        why = reason;
        return false;
    }

    /** Whether this rolled shot can go out on this tick. */
    private boolean fire(LivingEntity aim) {
        boolean onAim = aimedAt(aim);
        return switch (shot) {
            // a full hit: on them, charged (so the game counts the crit), not held for it, and on the 1.8 side not
            // wasted in a hurt window that will still be running when the click arrives
            case HIT -> onAim && charge() > CHARGED && !holdingCrit() && !legacyWindowHeld(aim)
                    && !ShieldBreaker.busyWith(aim) && HitSelect.allows(aim, false);
            // early: on them, held while Wait for crit holds the click or the swing still has to charge, or at them
            // past your reach. Both halves honour the holds: neither may spend a click Wait for crit or Hit Select is
            // holding (a rolled early swing at someone just past your reach did, because `||` bound looser than `&&`).
            case EARLY -> (onAim && !holdingCrit()
                    && (mc.player.onGround() || !waitForCrit.get() || charge() > CHARGED
                            || !critPossible() || critWaitTicks >= critWaitLimit() || comboed())
                    && !ShieldBreaker.busyWith(aim) // the shield would eat it: the axe hit comes first
                    && !legacyWindowHeld(aim) // a weak 1.8 swing into your own window does nothing
                    && HitSelect.allows(aim, false)) // Hit Select holds it: wait rather than spend the click
                    || (freeSwing() && aimOff <= 0 && !holdingCrit() && HitSelect.allows(aim, false));
            // a miss: a swing beside their body, with nothing else under the crosshair for it to land on
            case MISS -> freeSwing() && aimOff <= missCone.get();
        };
    }

    private void click() {
        if (!InputSim.click(mc.options.keyAttack)) {
            why = "bind attack";
            return;
        }
        gapTicks = Jitter.ticks(clickGap.intValue()); // a swing at nothing while left click is held is waited out in ready()
        roll(System.nanoTime());
    }

    /** Starts the crit hold over, with a fresh roll of Crit wait's sub-tick jitter. */
    private void resetCritWait() {
        // on the ground this is asked every tick: one roll per hold, not one per tick
        if (critWaitTicks == 0 && critWaitLimit >= 0 && critWaitBase == critWait.intValue()) return;
        critWaitTicks = 0;
        critWaitBase = critWait.intValue();
        critWaitLimit = Jitter.ticks(critWaitBase);
    }

    /** Crit wait as rolled for this hold (the setting itself before the first roll). */
    private int critWaitLimit() {
        return critWaitLimit < 0 ? critWait.intValue() : critWaitLimit;
    }

    /** Rolls the next click's kind and its reaction time. */
    private void roll(long now) {
        double miss = Math.max(0, missChance.get()), early = Math.max(0, earlyChance.get());
        double x = ThreadLocalRandom.current().nextDouble() * 100;
        shot = x < miss ? Shot.MISS : x < miss + early ? Shot.EARLY : Shot.HIT;
        double lo = reaction.low(), hi = reaction.high();
        double ms = lo + ThreadLocalRandom.current().nextDouble() * (hi - lo);
        dueAt = now + (long) (Jitter.ms(ms) * 1_000_000L);
        rerollAt = dueAt + (long) (Jitter.ms(Math.max(0, missWait.get())) * 1_000_000L);
        why = null;
    }

    /** Who is inside the distance range this tick: one scan, shared by the entry check and the pick. */
    private final List<LivingEntity> candidates = new ArrayList<>();

    /**
     * Collects who is inside the distance range right now into {@link #candidates} and, by id, {@link #nowInRange}.
     * Only entities around you are looked at (not every loaded one), and each is checked once per tick.
     */
    private void scanRange(double lo, double hi) {
        nowInRange.clear();
        candidates.clear();
        AABB around = mc.player.getBoundingBox().inflate(hi + 2);
        for (LivingEntity le : mc.level.getEntitiesOfClass(LivingEntity.class, around, e -> e != mc.player)) {
            if (valid(le, lo, hi)) {
                candidates.add(le);
                nowInRange.add(le.getId());
            }
        }
    }

    /**
     * The attempt for someone coming into the range under the crosshair: due at once, with no reaction time, so walking
     * into the range is always answered. It is a hit, like every attempt with the crosshair on them, so it still waits
     * for the weapon to charge. The clicks after it roll their kind and reaction as usual while they stay inside.
     */
    private void enter(long now) {
        shot = Shot.HIT;
        dueAt = now;
        why = null;
    }

    /**
     * The opponent the click is for, or null. Whoever the game's crosshair is on comes first: that is exactly who the
     * attack step would hit. With nothing under the crosshair, an opponent near it can still be missed at or swung at
     * past your reach.
     */
    private LivingEntity pick(List<LivingEntity> inRange) {
        HitResult hit = look;
        if (hit == null) {
            why = "no view";
            return null;
        }
        if (hit instanceof EntityHitResult e) {
            if (e.getEntity() instanceof LivingEntity le && inRange.contains(le)) {
                aimOff = 0; // the crosshair goes through them
                why = null;
                return le;
            }
            // on something that isn't a target: say what, so a skipped player isn't a mystery
            why = e.getEntity() instanceof LivingEntity le ? skipWhy(le) : "crosshair busy";
            return null;
        }
        if (hit.getType() != HitResult.Type.MISS) {
            why = "blocked"; // a block under the crosshair: any click here would start mining
            return null;
        }
        // rank everyone near the crosshair first; the line-of-sight raycasts only run down that list until one is seen
        double cone = missCone.get();
        ranked.clear();
        for (LivingEntity le : inRange) {
            double off = offAngle(le);
            if (off > cone) continue; // not near enough to the crosshair to miss at
            ranked.add(new Ranked(le, off, off * 100 + mc.player.distanceTo(le)));
        }
        ranked.sort(java.util.Comparator.comparingDouble(Ranked::score));
        for (Ranked r : ranked) {
            if (!Targets.visible(r.le())) continue;
            aimOff = r.off();
            why = null;
            return r.le();
        }
        aimOff = 0;
        why = "nobody in the crosshair";
        return null;
    }

    private record Ranked(LivingEntity le, double off, double score) {
    }

    private final List<Ranked> ranked = new ArrayList<>();

    /**
     * Whether a player is on your side for Trigger Bot's target rules (Friends, teammates): also used by Auto P Crit,
     * so a friend under the crosshair is never p-critted either.
     */
    public static boolean spared(Player p) {
        TriggerBot bot = instance;
        if (mc.player == null) return false;
        if (mc.player.isAlliedTo(p)) return true;
        if (bot == null) return false;
        if (Targets.named(bot.friends.get(), p)) return true;
        return false;
    }

    /**
     * Whether the module's own filters skip this opponent right now (no distance, no walls): Aim Lock uses the
     * same rules, so the two never disagree on who is a target.
     */
    public static boolean filtered(LivingEntity le) {
        TriggerBot bot = instance;
        if (bot == null || mc.player == null) return false;
        if (le instanceof Player p) {
            if (Targets.named(bot.friends.get(), p)) return true;
            if (bot.ignoreCreative.get() && p.isCreative()) return true;
            if (bot.ignoreBots.get() && mc.getConnection() != null && mc.getConnection().getPlayerInfo(p.getUUID()) == null) return true;
            if (bot.ignoreTeam.get() && mc.player.isAlliedTo(p)) return true;
        }
        return bot.ignoreInvisible.get() && le.isInvisibleTo(mc.player);
    }

    /** Whether Target mobs is on, so Aim Lock aims at the same kinds of opponents the module clicks. */
    public static boolean targetsMobs() {
        TriggerBot bot = instance;
        return bot != null && bot.mobs.get();
    }

    /** The opponent the module is clicking at right now (its live target), or null. */
    public static LivingEntity aimTarget() {
        TriggerBot bot = instance;
        return bot != null && bot.isEnabled() && bot.target != null && bot.target.isAlive() ? bot.target : null;
    }

    /** Whether this opponent is inside the module's Distance range right now, so a click could land on them. */
    public static boolean clickable(LivingEntity le) {
        TriggerBot bot = instance;
        if (bot == null || mc.player == null) return false;
        double d = reachTo(le);
        return d >= bot.distance.low() && d <= bot.distance.high();
    }

    /** From your eyes to the nearest point of their hitbox: how the game measures attack reach. */
    private static double reachTo(LivingEntity le) {
        return Math.sqrt(le.getBoundingBox().distanceToSqr(mc.player.getEyePosition()));
    }

    private boolean valid(LivingEntity le, double lo, double hi) {
        if (!le.isAlive() || le.isDeadOrDying() || le.isRemoved() || le.isSpectator()) return false;
        if (!(le instanceof Player) && !(mobs.get() && le instanceof Enemy)) return false;
        double dist = reachTo(le);
        if (dist < lo || dist > hi) return false;
        return !filtered(le); // the same skips Aim Lock uses, so the two never disagree on who is a target
    }

    /** Whether the game's own crosshair is on them: what its attack step will use when the click goes out. */
    private boolean aimedAt(LivingEntity le) {
        return look instanceof EntityHitResult e && e.getEntity() == le;
    }

    /** Whether the crosshair has nothing under it at all: no block to start mining, no other entity to hit. */
    private boolean freeSwing() {
        return look != null && look.getType() == HitResult.Type.MISS;
    }

    /**
     * Degrees from your crosshair to the nearest point of their hitbox: 0 while the crosshair goes through them, and
     * the angle outside their body otherwise. The distance from the crosshair ray to the hitbox is convex along the
     * ray, so a short ternary search finds the nearest point exactly; a miss can then be swung just beside them at any
     * range.
     */
    private double offAngle(LivingEntity le) {
        AABB box = le.getBoundingBox().inflate(le.getPickRadius());
        Vec3 eye = mc.player.getEyePosition();
        Vec3 view = mc.player.getViewVector(1f);
        double ex = eye.x, ey = eye.y, ez = eye.z, vx = view.x, vy = view.y, vz = view.z;
        double reach = Math.max(mc.player.entityInteractionRange(), distance.high()) + 2;
        double lo = 0, hi = reach;
        for (int i = 0; i < 40; i++) { // plain numbers: this runs for everyone in range, every tick
            double a = lo + (hi - lo) / 3, b = hi - (hi - lo) / 3;
            if (boxDistSq(box, ex + vx * a, ey + vy * a, ez + vz * a) <= boxDistSq(box, ex + vx * b, ey + vy * b, ez + vz * b)) hi = b;
            else lo = a;
        }
        double t = Math.max(1e-6, (lo + hi) / 2);
        double gap = Math.sqrt(boxDistSq(box, ex + vx * t, ey + vy * t, ez + vz * t));
        return gap < 1e-4 ? 0 : Math.toDegrees(Math.atan2(gap, t));
    }

    private static double boxDistSq(AABB b, double x, double y, double z) {
        double dx = Math.max(Math.max(b.minX - x, x - b.maxX), 0);
        double dy = Math.max(Math.max(b.minY - y, y - b.maxY), 0);
        double dz = Math.max(Math.max(b.minZ - z, z - b.maxZ), 0);
        return dx * dx + dy * dy + dz * dz;
    }

    private static float charge() {
        return LegacyMode.charge(mc.player); // full on the legacy side, where the server has no attack cooldown
    }

    /**
     * Whether a normal hit is held for the target's own 1.8 hurt window; a stronger crit goes out. A window that has not
     * reached you yet counts too: a second click before the answer lands does nothing. Also arms the click for the
     * window's first legal tick, so the window and not the reaction time sets it.
     */
    private boolean legacyWindowHeld(LivingEntity aim) {
        if (!LegacyMode.active()) return false;
        int ping = LegacyCombat.pingTicks(Ping.lowMs());
        LegacyHitMemory.Last own = LegacyHitMemory.ownWindow(aim);
        boolean held = own != null
                ? LegacyCombat.holdsNormalHit(true, aim.hurtTime, ping, critNow(), true, own.crit())
                // fire or someone else: a full hit can land. But the answer to your own hit may still be on its way,
                // and a click now would land inside the window it opened
                : !critNow() && LegacyHitMemory.windowOnTheWay(aim);
        if (!held) return false;
        why = "they're hurt";
        dueAt = 0;
        return true;
    }

    /**
     * Whether a click that could land is being held for a crit still to come: a hit or an early swing in the air, with the
     * game still able to count one. It waits for the falling part of the jump and, in {@code fire}, for the charge.
     */
    private boolean holdingCrit() {
        if (AutoPCrit.waiting()) return true; // Auto P Crit has this fall's click: don't spend the charge on the way up
        return waitForCrit.get() && shot != Shot.MISS && !mc.player.onGround() && !comboed()
                && critWaitTicks < critWaitLimit() && critPossible() && !critNow() && stillInReachAtFall();
    }

    /**
     * Whether the target will still be in reach when the crit comes: the ticks left until you're falling, with them
     * moving as they are relative to you. Holding a hit for a crit while they back out of reach loses the hit
     * altogether, which is worse than a hit without the crit.
     */
    private boolean stillInReachAtFall() {
        LivingEntity t = target;
        if (t == null) return true;
        double vy = mc.player.getDeltaMovement().y;
        int ticks = vy > 0 ? (int) Math.ceil(vy / 0.08) + 1 : 1; // gravity 0.08 a tick: until the rise is used up
        double rx = (t.getX() - t.xo) - (mc.player.getX() - mc.player.xo);
        double rz = (t.getZ() - t.zo) - (mc.player.getZ() - mc.player.zo);
        AABB later = t.getBoundingBox().move(rx * ticks, 0, rz * ticks);
        double reach = Math.min(distance.high(), mc.player.entityInteractionRange());
        return later.distanceToSqr(mc.player.getEyePosition()) <= reach * reach;
    }

    /** Whether a player is hitting you right now (hurt within the last half second), with Hit back first on. */
    private boolean comboed() {
        if (!hitBackFirst.get() || mc.player.hurtTime <= 0) return false;
        var src = mc.player.getLastDamageSource();
        return src != null && src.getEntity() instanceof Player p && p != mc.player;
    }

    /** Why someone under the crosshair isn't a target, for the module list. */
    private String skipWhy(LivingEntity le) {
        if (!(le instanceof Player p)) return mobs.get() && le instanceof Enemy ? "out of range" : "not a player";
        double dist = reachTo(le);
        if (dist < distance.low() || dist > distance.high()) return String.format(Locale.ROOT, "%.1fm out of range", dist);
        if (Targets.named(friends.get(), p)) return "friend";
        if (ignoreCreative.get() && p.isCreative()) return "creative";
        if (ignoreBots.get() && mc.getConnection() != null && mc.getConnection().getPlayerInfo(p.getUUID()) == null) return "not in tab (bot?)";
        if (ignoreTeam.get() && mc.player.isAlliedTo(p)) return "teammate";
        if (ignoreInvisible.get() && le.isInvisibleTo(mc.player)) return "invisible";
        return "crosshair busy";
    }

    /** Whether a held click is also waiting for the weapon to charge, so it lands as a crit rather than a weak hit. */
    private boolean waitingForCharge() {
        return waitForCrit.get() && shot != Shot.MISS && !mc.player.onGround() && critPossible() && !comboed()
                && charge() <= CHARGED && !holdingCrit();
    }

    /**
     * The game's own critical-hit rule, exactly as {@code Player.attack} checks it before the 1.5x damage
     * (MC Player.java canCriticalAttack). A 1.8 server's rule has no sprint condition (1.8's
     * EntityPlayer.attackTargetEntityWithCurrentItem: falling, not on a ladder, not in water, not blind, not riding), so
     * on the legacy side a sprint-jump crits too and the hold waits for it. With
     * {@code falling} false it drops the fall itself, which leaves whether a crit is still possible this airtime.
     */
    private boolean crit(boolean falling) {
        Player p = mc.player;
        return (!falling || p.fallDistance > 0) && !p.onClimbable() && !p.isInWater()
                && !p.isMobilityRestricted() && !p.isPassenger() && (!p.isSprinting() || LegacyMode.active());
    }

    private boolean critNow() {
        return !mc.player.onGround() && crit(true);
    }

    /**
     * Whether this airtime can still give a crit, so a click is never held for one that cannot happen. Creative flight
     * is the one state the game clears the fall in, so a crit cannot happen there; an elytra descent can still crit.
     */
    private boolean critPossible() {
        return crit(false) && !mc.player.getAbilities().flying;
    }
}
