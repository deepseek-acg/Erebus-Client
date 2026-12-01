package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.TextSetting;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Clicks attack for you while your crosshair is on an opponent inside a distance window, the way a player would: the
 * attack key is pressed and the game's own attack step does the rest, with the view and the crosshair it already has.
 * Nothing is aimed for you, so it never takes the camera.
 *
 * <p>Every click is rolled as one of three shots. A <b>hit</b> waits until your weapon is charged, so the click lands at
 * full damage. An <b>early</b> shot goes out before the charge is full (a weak hit), or at them past your reach (no hit
 * at all). A <b>miss</b> is a swing sent while your crosshair is beside them, inside the Miss cone of their body, or on
 * them but past your reach, so it goes past them. A miss needs the game's own crosshair to be off them: if your aim
 * stays on them for the Miss wait, that click is given up rather than landing as a hit, so a rolled miss is never
 * turned into a hit. A miss or an early swing at air only goes out when the crosshair has nothing else under it (no
 * block to start mining, no other entity to hit), checked with the game's own raycast. The two chances are rolled in
 * that order, and whatever is left is a hit. The reaction to aiming at someone, and every click after, is a fresh
 * random time.
 */
public final class TriggerBot extends Module {
    private static TriggerBot instance;

    /** What the next click is meant to be; rolled before it is due, so every click has the same chances. */
    private enum Shot { HIT, EARLY, MISS }

    /** Ticks the game ignores attack clicks after a swing at nothing: its own 10, plus one for the tick it lands on. */
    private static final int MISS_PENALTY = 11;
    /** Attack charge at which a click is a full hit. */
    private static final float CHARGED = 0.95f;

    private final NumberSetting minDistance;
    private final NumberSetting maxDistance;
    private final NumberSetting missChance;
    private final NumberSetting earlyChance;
    private final NumberSetting missCone;
    private final NumberSetting reactionMin;
    private final NumberSetting reactionMax;
    private final NumberSetting missWait;
    private final NumberSetting clickGap;
    private final BoolSetting weaponsOnly;
    private final BoolSetting pauseUsing;
    private final BoolSetting mobs;
    private final TextSetting friends;
    private final BoolSetting ignoreTeam;
    private final BoolSetting ignoreInvisible;
    private final BoolSetting ignoreBots;
    private final BoolSetting ignoreCreative;

    private LivingEntity target;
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
    private String why;

    public TriggerBot() {
        super("Trigger Bot", "Clicks attack for you while your crosshair is on an opponent within a distance window, after a random "
                + "reaction time, with adjustable chances of a miss or an early swing. A miss is a real swing past them, so while "
                + "your crosshair stays on them a rolled miss is a skipped click instead. Real attack clicks only: it never aims for you. "
                + "Auto Clicker stands down while Trigger Bot has a target (with its Pause for Trigger Bot on).",
                Category.COMBAT);
        group("Trigger");
        minDistance = add(new NumberSetting("Min distance", "Don't click for anyone closer than this. 0 = no minimum.",
                0, 0, 12, 0.5).unit(" blocks"));
        maxDistance = add(new NumberSetting("Max distance", "Only click for opponents within this many blocks of you. Your real reach is about 3, "
                + "so above that the swings go out too early to land.", 3, 0.5, 12, 0.5).unit(" blocks"));
        missChance = add(new NumberSetting("Miss chance", "Chance that a click is a miss: a swing sent while your crosshair is beside them "
                + "(inside the Miss cone) or on them but past your reach, so it goes past. A miss needs your crosshair off them; if it "
                + "stays on them for Miss wait, that click is given up instead of landing as a hit.", 10, 0, 100, 5).unit("%"));
        earlyChance = add(new NumberSetting("Early chance", "Chance that a click is early: it goes out the moment your crosshair is on them, before "
                + "your weapon is charged (a weak hit), or beyond your reach (no hit at all).", 10, 0, 100, 5).unit("%"));
        missCone = add(new NumberSetting("Miss cone", "How far off their body your crosshair may be for a miss click: degrees outside the "
                + "hitbox.", 8, 2, 40, 1).unit("°"));
        group("Timing");
        reactionMin = add(new NumberSetting("Min reaction", "Shortest time between aiming at someone and the click.", 40, 0, 500, 5)
                .unit(" ms"));
        reactionMax = add(new NumberSetting("Max reaction", "Longest reaction time; a new one is picked for every click.", 120, 0, 500, 5)
                .unit(" ms"));
        missWait = add(new NumberSetting("Miss wait", "How long a miss waits for your aim to move off them before the click is given up. "
                + "It is never turned into a hit: keeping the crosshair on them just means that click doesn't go out.", 250, 0, 500, 25)
                .unit(" ms"));
        clickGap = add(new NumberSetting("Click gap", "Ticks after a click before the next one can go out. The game's own pause after a "
                + "swing at nothing is always waited out, one tick longer than the pause itself.", 2, 0, 20, 1).unit(" ticks"));
        group("Weapon");
        weaponsOnly = add(new BoolSetting("Weapon only", "Only click with a sword, axe, spear, mace or trident in hand.", true));
        pauseUsing = add(new BoolSetting("Pause while eating", "No clicks while you're eating, drinking, blocking or otherwise using an item.",
                true));
        group("Targets");
        mobs = add(new BoolSetting("Target mobs", "Hostile mobs count too (players always do).", false));
        friends = add(new TextSetting("Friends", "Names never clicked for, separated by commas.", "", 256));
        ignoreTeam = add(new BoolSetting("Ignore teammates", "Skip players on your scoreboard team, or with the same name colour as you.", true));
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
        targetTick = 0;
        shot = Shot.HIT;
        look = null;
        aimOff = 0;
        dueAt = 0;
        rerollAt = 0;
        gapTicks = 0;
        why = null;
    }

    @Override
    public String suffix() {
        if (mc.player == null) return null;
        LivingEntity t = target;
        if (t != null) return String.format(Locale.ROOT, "%s %.1fm", t.getName().getString(), mc.player.distanceTo(t));
        return why;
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
        if (gapTicks > 0) gapTicks--;
        if (!ready()) {
            target = null;
            return;
        }
        // what the game's own attack step will see when the click lands: its own crosshair raycast, this tick
        Entity camera = mc.getCameraEntity();
        look = camera == null ? null : mc.player.raycastHitResult(1f, camera);
        LivingEntity aim = pick();
        if (aim == null) {
            target = null;
            return;
        }
        if (aim != target) { // someone new under the crosshair: a fresh reaction time and a fresh shot
            target = aim;
            roll(now);
        }
        targetTick = mc.player.tickCount;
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
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed()) return false;
        if (mc.player.isSpectator() || mc.player.isDeadOrDying() || mc.player.isHandsBusy()) return false;
        if (Freecam.active() != null) return false; // attack clicks are blocked while the camera is out
        if (MouseSim.active()) return false; // another module is turning the view: the click would go at a view it is still moving
        if (InputLock.heldByOther(this)) return false; // another module has the hands
        if (gapTicks > 0) return false;
        if (pauseUsing.get() && mc.player.isUsingItem()) return false;
        if (weaponsOnly.get() && !Targets.weapon(mc.player.getMainHandItem())) {
            why = "no weapon";
            return false;
        }
        return true;
    }

    /** Whether this rolled shot can go out on this tick. */
    private boolean fire(LivingEntity aim) {
        boolean onAim = aimedAt(aim);
        return switch (shot) {
            // a full hit: the game's own crosshair is on them (so the click reaches them) and the weapon is charged
            case HIT -> onAim && charge() >= CHARGED;
            // early: on them before the charge is full, or swung at them past your reach with nothing behind them to mine
            case EARLY -> onAim || (freeSwing() && aimOff <= 0);
            // a miss: a swing beside their body, with nothing else under the crosshair for it to land on
            case MISS -> freeSwing() && aimOff <= missCone.get();
        };
    }

    private void click() {
        boolean air = freeSwing(); // the game ignores attacks for its own while after this one
        if (!InputSim.click(mc.options.keyAttack)) {
            why = "bind attack";
            return;
        }
        gapTicks = Math.max(clickGap.intValue(), air ? MISS_PENALTY : 0);
        roll(System.nanoTime());
    }

    /** Rolls the next click's kind and its reaction time. */
    private void roll(long now) {
        double miss = Math.max(0, missChance.get()), early = Math.max(0, earlyChance.get());
        double x = ThreadLocalRandom.current().nextDouble() * 100;
        shot = x < miss ? Shot.MISS : x < miss + early ? Shot.EARLY : Shot.HIT;
        double lo = Math.min(reactionMin.get(), reactionMax.get()), hi = Math.max(reactionMin.get(), reactionMax.get());
        double ms = lo + ThreadLocalRandom.current().nextDouble() * (hi - lo);
        dueAt = now + (long) (ms * 1_000_000L);
        rerollAt = dueAt + (long) (Math.max(0, missWait.get()) * 1_000_000L);
        why = null;
    }

    /**
     * The opponent the click is for, or null. Whoever the game's crosshair is on comes first: that is exactly who the
     * attack step would hit. With nothing under the crosshair, an opponent near it can still be missed at or swung at
     * past your reach.
     */
    private LivingEntity pick() {
        double lo = Math.min(minDistance.get(), maxDistance.get()), hi = Math.max(minDistance.get(), maxDistance.get());
        HitResult hit = look;
        if (hit == null) {
            why = "no view";
            return null;
        }
        if (hit instanceof EntityHitResult e) {
            if (e.getEntity() instanceof LivingEntity le && le != mc.player && valid(le, lo, hi)) {
                aimOff = offAngle(le);
                why = null;
                return le;
            }
            why = "crosshair busy"; // on something that isn't a target (a crystal, a friend, an item frame...)
            return null;
        }
        if (hit.getType() != HitResult.Type.MISS) {
            why = "blocked"; // a block under the crosshair: any click here would start mining
            return null;
        }
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE, bestOff = 0;
        double cone = missCone.get();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity le) || le == mc.player) continue;
            if (!valid(le, lo, hi)) continue;
            double off = offAngle(le);
            if (off > cone) continue; // not near enough to the crosshair to miss at
            if (!Targets.visible(le)) continue;
            double score = off * 100 + mc.player.distanceTo(le);
            if (score < bestScore) {
                bestScore = score;
                bestOff = off;
                best = le;
            }
        }
        aimOff = bestOff;
        why = best == null ? "nobody in the crosshair" : null;
        return best;
    }

    private boolean valid(LivingEntity le, double lo, double hi) {
        if (!le.isAlive() || le.isDeadOrDying() || le.isRemoved() || le.isSpectator()) return false;
        if (!(le instanceof Player) && !(mobs.get() && le instanceof Enemy)) return false;
        double dist = mc.player.distanceTo(le);
        if (dist < lo || dist > hi) return false;
        if (le instanceof Player p) {
            if (Targets.named(friends.get(), p)) return false;
            if (ignoreCreative.get() && p.isCreative()) return false;
            if (ignoreBots.get() && mc.getConnection() != null && mc.getConnection().getPlayerInfo(p.getUUID()) == null) return false;
            if (ignoreTeam.get() && (mc.player.isAlliedTo(p) || (p.getTeamColor() == mc.player.getTeamColor() && p.getTeamColor() != 0xFFFFFF))) {
                return false;
            }
        }
        return !(ignoreInvisible.get() && le.isInvisibleTo(mc.player));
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
        double reach = Math.max(mc.player.entityInteractionRange(), Math.max(minDistance.get(), maxDistance.get())) + 2;
        double lo = 0, hi = reach;
        for (int i = 0; i < 40; i++) {
            double a = lo + (hi - lo) / 3, b = hi - (hi - lo) / 3;
            if (box.distanceToSqr(eye.add(view.scale(a))) <= box.distanceToSqr(eye.add(view.scale(b)))) hi = b;
            else lo = a;
        }
        double t = Math.max(1e-6, (lo + hi) / 2);
        double gap = Math.sqrt(box.distanceToSqr(eye.add(view.scale(t))));
        return gap < 1e-4 ? 0 : Math.toDegrees(Math.atan2(gap, t));
    }

    private static float charge() {
        return mc.player.getAttackStrengthScale(0.5f);
    }
}
