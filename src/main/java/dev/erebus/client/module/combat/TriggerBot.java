package dev.erebus.client.module.combat;

import dev.erebus.client.module.combat.teams.TeamMath;
import dev.erebus.client.module.combat.teams.Teams;
import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.setting.TextSetting;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.HashSet;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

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
 *
 * <p>The shot rolls, holds and timing live in {@link TriggerShots}, which Silent Aura's Trigger mode clicks with too,
 * with the same settings; this module adds its own target pick (whoever the crosshair is on) and range.
 */
public final class TriggerBot extends Module {
    private static TriggerBot instance;

    private final RangeSetting distance;
    private final TriggerShots.Knobs knobs = new TriggerShots.Knobs(() -> true);
    private final BoolSetting weaponsOnly;
    private final BoolSetting mobs;
    private final TextSetting friends;
    private final BoolSetting ignoreTeam;
    private final BoolSetting ignoreInvisible;
    private final BoolSetting ignoreBots;
    private final BoolSetting ignoreCreative;

    /** Whose clicks are rolled, and how: the shot engine Silent Aura's Trigger mode shares. */
    private final TriggerShots shots;
    /** Ids of the opponents inside the distance range on the last tick it looked, so a real entry can be told from a
     * switch or from the aim simply leaving them and coming back. */
    private final Set<Integer> inRange = new HashSet<>();
    private final Set<Integer> nowInRange = new HashSet<>();
    /** Whether the range has been observed once since the module was turned on: the first scan is a baseline, not an
     * entry, so turning the module on with someone already inside doesn't click them at once. */
    private boolean primed;
    /** The player tick the target was picked on, so another module can tell a live target from a stale one. */
    private int targetTick;
    /** What the game's crosshair hits this tick, from its own raycast: the attack step's authority. */
    private HitResult look;
    /** Degrees from the crosshair to the picked target's body this tick (0 while it goes through them). */
    private double aimOff;
    private String why;

    public TriggerBot() {
        super("Trigger Bot", "Attacks automatically while your crosshair is on an opponent in range. Clicks come after a "
                + "reaction time, with optional miss and early-swing chances.",
                Category.COMBAT);
        group("Trigger");
        distance = add(new RangeSetting("Distance", "Range where Trigger Bot clicks, measured from your eyes to the target's "
                + "hitbox. Someone entering the range under your crosshair is clicked at once.",
                0, 3, 0, 12, 0.1).unit(" blocks").legacy("min_distance", "max_distance"));
        add(knobs.missChance);
        add(knobs.earlyChance);
        add(knobs.missCone);
        add(knobs.waitForCrit);
        add(knobs.critWait);
        add(knobs.hitBackFirst);
        group("Timing");
        add(knobs.reaction.legacy("min_reaction", "max_reaction"));
        add(knobs.missWait);
        add(knobs.clickGap);
        group("Weapon");
        weaponsOnly = add(new BoolSetting("Weapon only", "Only click while holding a sword, axe, spear, mace or trident.", true));
        group("Targets");
        mobs = add(new BoolSetting("Target mobs", "Also target hostile mobs.", false));
        friends = add(new TextSetting("Friends", "Player names to never click for, separated by commas.", "", 256).personal());
        ignoreTeam = add(new BoolSetting("Ignore teammates", "Skip teammates, as recognized under Teams on "
                + "the Client page: a shared leather dye, a matching trimmed set or a scoreboard team. Name colors are "
                + "ignored because servers often color names by rank.", true));
        ignoreInvisible = add(new BoolSetting("Ignore invisible", "Skip invisible players.", false));
        ignoreBots = add(new BoolSetting("Ignore bots", "Skip players not shown in the tab list, such as NPCs and bots.", true));
        ignoreCreative = add(new BoolSetting("Ignore creative", "Skip players in creative mode.", true));
        shots = new TriggerShots(knobs, distance::high);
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
        LivingEntity t = bot == null ? null : bot.shots.target();
        return bot != null && bot.isEnabled() && t != null && t.isAlive() && t.level() == mc.level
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
        shots.forget();
        inRange.clear();
        nowInRange.clear();
        primed = false;
        targetTick = 0;
        look = null;
        aimOff = 0;
        why = null;
    }

    @Override
    public String suffix() {
        if (mc.player == null) return null;
        LivingEntity t = shots.target();
        if (t != null) {
            String s = String.format(Locale.ROOT, "%s %.1fm", t.getName().getString(), reachTo(t));
            return LegacyMode.mark(shots.holdingCrit() || shots.waitingForCharge() ? s + " · crit" : s);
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
        long now = System.nanoTime();
        if (shots.cooling()) {
            // cooling down: keep the target and the click already rolled for it, and keep it live, so Auto Clicker
            // doesn't take the gap as the target gone and spend the charge this is waiting for
            LivingEntity t = shots.target();
            if (t != null && t.isAlive()) targetTick = mc.player.tickCount;
            return;
        }
        if (!ready()) {
            shots.drop();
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
            shots.lose();
            return;
        }
        // walking into the range under the crosshair: no reaction wait; someone new: a fresh reaction and shot
        shots.engage(aim, entered && aimedAt(aim), now);
        targetTick = mc.player.tickCount;
        // the hold only grows while it is on them, or while the crosshair goes through someone just past reach
        shots.countHold(aimedAt(aim) || aimOff <= 0);
        if (!shots.due(now)) return;
        if (shots.fire(aim, look, aimOff)) {
            click();
            return;
        }
        shots.notFired(now);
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

    private void click() {
        if (!InputSim.click(mc.options.keyAttack)) {
            why = "bind attack";
            return;
        }
        // a swing at nothing while left click is held is waited out in ready()
        shots.clicked(System.nanoTime());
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
        double cone = knobs.missCone.get();
        double reach = Math.max(mc.player.entityInteractionRange(), distance.high()) + 2;
        ranked.clear();
        for (LivingEntity le : inRange) {
            double off = TriggerShots.offAngle(le, reach);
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
     * Whether a player is on your side for Trigger Bot's target rules (Friends, teammates): also used by Auto P-Crit,
     * so a friend under the crosshair is never p-critted either.
     */
    public static boolean spared(Player p) {
        TriggerBot bot = instance;
        if (mc.player == null) return false;
        if (Teams.mate(p)) return true;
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
            if (bot.ignoreTeam.get() && Teams.mate(p)) return true;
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
        LivingEntity t = bot == null ? null : bot.shots.target();
        return bot != null && bot.isEnabled() && t != null && t.isAlive() ? t : null;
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

    /** Why someone under the crosshair isn't a target, for the module list. */
    private String skipWhy(LivingEntity le) {
        if (!(le instanceof Player p)) return mobs.get() && le instanceof Enemy ? "out of range" : "not a player";
        double dist = reachTo(le);
        if (dist < distance.low() || dist > distance.high()) return String.format(Locale.ROOT, "%.1fm out of range", dist);
        if (Targets.named(friends.get(), p)) return "friend";
        if (ignoreCreative.get() && p.isCreative()) return "creative";
        if (ignoreBots.get() && mc.getConnection() != null && mc.getConnection().getPlayerInfo(p.getUUID()) == null) return "not in tab (bot?)";
        if (ignoreTeam.get()) {
            TeamMath.Reason team = Teams.reason(p);
            if (team != TeamMath.Reason.NONE) return "teammate (" + team.text + ")";
        }
        if (ignoreInvisible.get() && le.isInvisibleTo(mc.player)) return "invisible";
        return "crosshair busy";
    }
}
