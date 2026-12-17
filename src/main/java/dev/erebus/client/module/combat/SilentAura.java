package dev.erebus.client.module.combat;

import dev.erebus.client.module.combat.teams.Teams;
import dev.erebus.client.Erebus;
import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.HeldView;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.mixin.MinecraftAccess;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.WorldRender;
import dev.erebus.client.module.combat.clicker.ClickerMath;
import dev.erebus.client.module.combat.silentaura.SilentAuraItems;
import dev.erebus.client.module.combat.silentaura.SilentAuraMath;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.render.Visuals;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ColorSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.setting.TextSetting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Aims and clicks for you while your own view stays where you look: a 360 degree aim assist, a triggerbot and an
 * autoclicker in one, behind a held view.
 *
 * <p>The turn is real simulated mouse movement ({@link MouseSim}) and the camera is held with {@link HeldView}: the
 * server receives the same rotation packets any mouse turn would send, while your screen keeps the view you had. The
 * click is the game's own attack key ({@link InputSim}), so its crosshair pick, reach, cooldown, crit and packets are
 * all the vanilla ones. Nothing here writes a rotation or sends a packet.
 *
 * <p>Targets are picked inside a cone around the view you actually see (the held view when it is engaged), filtered by
 * the Target settings and the item list. The cone is a full circle by default, so an opponent behind you is turned to
 * as readily as one in front, and the search reaches Extra swing distance past your reach so that turn is done by the
 * time they step into it. A moving target is led by its movement relative to yours (Prediction), the lead kept on the
 * hitbox they have now, since that is what the attack raycast checks. The aura keeps a target while it stays valid,
 * with a small score bonus so two close candidates do not make it flicker. Aim speed is a smooth MouseSim profile; the
 * aim point drifts a little inside the hitbox so the turn is not mechanical, but never leaves it. A click waits until
 * the turn has settled and the game's own crosshair raycast is on the target.
 *
 * <p>Click mode Auto is the triggerbot on the modern side and the autoclicker on the legacy side, where there is no
 * cooldown to wait for. CPS mode clicks on a jittered rhythm from the Attacks per second range and integrates with
 * Block Hit: its chance is rolled before the click. Trigger mode waits for the attack bar and Extra delay, Mouse over
 * delay, Select first hit, Air crits and Shield check, and can roll a deliberate miss or an early hit. A valid mace
 * smash bypasses the cooldown and Extra delay. In both modes, when the target is under the crosshair and a click is
 * due, Hit Flick gets the first chance to take the click; while it flicks, the held view is kept so the flick stays
 * silent.
 *
 * <p>Hands are claimed only for the tick a click is queued, then released at the end of the tick: defensive modules
 * that run earlier (Shield Breaker, Auto Shield, Auto Mace) keep their priority, and the click modules that run later
 * see the lock and do not send a second swing. While only aiming, another module's lock or camera turn makes the aura
 * pause and give the view back.
 */
public final class SilentAura extends Module {
    private static SilentAura instance;

    /** How long Select first hit remembers a hit on you, in ticks (5 s). */
    private static final int FIRST_HIT_WINDOW = 100;
    /** A CPS pause longer than this starts the rhythm fresh instead of making up a backlog. */
    private static final long CPS_PAUSE = 250_000_000L;
    /** The aim is kept while the crosshair is on the target and the new point is this close: a strafe does not make
     * the turn restart every tick, so it can settle and click. */
    private static final double AIM_KEEP_DEGREES = 2.5;

    private final BoolSetting players;
    private final BoolSetting mobs;
    private final BoolSetting animals;
    private final BoolSetting ignoreInvisible;
    private final BoolSetting ignoreNaked;
    private final BoolSetting ignoreWalls;
    private final TextSetting friends;
    private final BoolSetting ignoreTeam;
    private final BoolSetting ignoreCreative;
    private final BoolSetting ignoreBots;

    private final NumberSetting aimSpeed;
    private final NumberSetting maxAngle;
    private final ModeSetting targetMode;
    private final ModeSetting targetArea;
    private final NumberSetting extraSwingDistance;
    private final NumberSetting prediction;

    private final ModeSetting clickMode;
    private final RangeSetting attacksPerSecond;

    private final NumberSetting extraDelay;
    private final NumberSetting mouseOverDelay;
    private final BoolSetting selectFirstHit;
    private final BoolSetting ignoreActivationClick;
    private final BoolSetting airCrits;
    private final BoolSetting shieldCheck;
    private final NumberSetting targetMissChance;
    private final NumberSetting earlyHitChance;

    private final BoolSetting breakBlocks;
    private final RangeSetting breakBlocksDelay;
    private final BoolSetting breakBlocksWhitelist;
    private final TextSetting breakBlocksItems;

    private final BoolSetting requireMouseDown;
    private final BoolSetting disableOnDeath;

    private final BoolSetting showTarget;
    private final ColorSetting targetColor;
    private final ColorSetting attackColor;

    private final BoolSetting limitItems;
    private final TextSetting allowedItems;

    private LivingEntity target;
    private String why;
    private int ticks;

    /** Whether this module owns the MouseSim turn, and the view it last asked for. */
    private boolean turning;
    private float lastYaw;
    private float lastPitch;
    private MouseSim.Profile profile;
    private int profileLevel = -1;

    /** A slow drift of the aim point inside the hitbox. */
    private double driftX;
    private double driftY;

    /** CPS rhythm. */
    private long nextClick;
    private long lastClick;

    /** Trigger timing. */
    private long readySince;
    private boolean earlyRolled;
    private boolean earlyPassed;
    private boolean missRolled;
    private boolean missPassed;
    private long hoveredSince;
    private long hoverDue;

    /** The last opponent that hit you, for Select first hit. */
    private int lastHitterId = -1;
    private int lastHitterTick = -1000;

    /** The last entity this aura hit, for the Attack color. */
    private LivingEntity lastAttacked;
    private int lastAttackTick = -1000;

    /** The player's own attack press, so an activation click can be told from a hold. */
    private boolean attackWasDown;
    private boolean activationPending;
    private int activationTick = -1;

    /** Break Blocks: when the current break was first seen, and its rolled delay. */
    private long breakStartedAt;
    private long breakDelayNanos;

    public SilentAura() {
        super("Silent Aura", "A 360 degree aim assist, triggerbot and autoclicker that never moves your view: it turns "
                + "to opponents on any side, clicks when the crosshair is on them, and leaves your screen where you "
                + "look. Optional Block Hit and Hit Flick integration.", Category.COMBAT);

        group("Targets");
        players = add(new BoolSetting("Players", "Target other players.", true));
        mobs = add(new BoolSetting("Mobs", "Target hostile mobs.", true));
        animals = add(new BoolSetting("Animals", "Target passive animals.", false));
        ignoreInvisible = add(new BoolSetting("Ignore invisible", "Skip invisible targets.", true));
        ignoreNaked = add(new BoolSetting("Ignore naked", "Skip players wearing no armor.", false));
        ignoreWalls = add(new BoolSetting("Ignore behind walls", "Only target opponents you can see.", true));
        friends = add(new TextSetting("Friends", "Player names to never target, separated by commas.", "", 256).personal());
        ignoreTeam = add(new BoolSetting("Ignore teammates", "Skip teammates, as recognized under "
                + "Teams on the Client page: a shared leather dye, a matching trimmed set or a scoreboard team.",
                true));
        ignoreCreative = add(new BoolSetting("Ignore creative", "Skip players in creative mode.", true));
        ignoreBots = add(new BoolSetting("Ignore bots", "Skip players not shown in the tab list, such as NPCs and bots.", true));

        group("Aim");
        aimSpeed = add(new NumberSetting("Aim speed", "How fast the silent turn follows a target, from 1 (slow) to 10 "
                + "(quick).", 7, 1, 10, 1));
        maxAngle = add(new NumberSetting("Max angle", "Full cone around your real crosshair view in which targets are "
                + "considered. A target must be within half of it from the view. 360 covers every direction, behind "
                + "you included.", 360, 1, 360, 1).unit("°"));
        targetMode = add(new ModeSetting("Target mode", "How to choose between several valid targets.",
                "Distance", "Distance", "Yaw", "Armor", "Threat", "Health"));
        targetArea = add(new ModeSetting("Target area", "Where on the target's hitbox to aim.",
                "Center", "Center", "Closest"));
        extraSwingDistance = add(new NumberSetting("Extra swing distance", "Start tracking a target this far beyond "
                + "your real attack reach, so a turn toward someone behind you is done by the time they are in reach. "
                + "Clicks still only go out when the crosshair raycast is on them in reach.",
                2.0, 0, 3, 0.1).unit(" blocks"));
        prediction = add(new NumberSetting("Prediction", "Lead a moving target by this many ticks of its movement "
                + "relative to yours, so the aim stays on a strafing opponent instead of trailing behind.",
                1.0, 0, 4, 0.5).unit(" ticks"));

        group("Clicking");
        clickMode = add(new ModeSetting("Click mode", "When to click while the crosshair is on the target. Trigger "
                + "(a triggerbot) waits for the attack cooldown and the Trigger settings; CPS (an autoclicker) clicks "
                + "on a rhythm from Attacks per second. Auto uses Trigger on the modern side and CPS on the legacy "
                + "(1.8) side, where there is no cooldown to wait for.", "Auto", "Auto", "Trigger", "CPS"));
        attacksPerSecond = add(new RangeSetting("Attacks per second", "CPS clicking's speed range: CPS mode, and Auto "
                + "on the legacy side.", 8, 12, 1, 20, 0.5).unit(" APS").visibleWhen(() -> !clickMode.is("Trigger")));

        // Created before the Trigger group so Ignore activation click can point at it; added under Activation below.
        requireMouseDown = new BoolSetting("Require mouse down", "Only work while you physically hold attack.", false);

        group("Trigger");
        extraDelay = add(new NumberSetting("Extra delay", "Wait after the attack bar is full. Negative values click "
                + "before it is full.", 0, -200, 500, 10).unit(" ms").visibleWhen(() -> !clickMode.is("CPS")));
        mouseOverDelay = add(new NumberSetting("Mouse over delay", "How long the crosshair must stay on the target "
                + "before Trigger clicks.", 0, 0, 1000, 10).unit(" ms").visibleWhen(() -> !clickMode.is("CPS")));
        selectFirstHit = add(new BoolSetting("Select first hit", "Wait until the target has hit you before attacking "
                + "them.", false).visibleWhen(() -> !clickMode.is("CPS")));
        ignoreActivationClick = add(new BoolSetting("Ignore activation click", "Hold back the first manual click that "
                + "activates the aura, unless the target is already under the crosshair and the attack is ready.",
                false).visibleWhen(() -> !clickMode.is("CPS") && requireMouseDown.get()));
        airCrits = add(new BoolSetting("Air crits", "While airborne, only click when the hit would be a critical hit.",
                false).visibleWhen(() -> !clickMode.is("CPS")));
        shieldCheck = add(new BoolSetting("Shield check", "Do not attack players who are actively shielding, unless "
                + "Shield Breaker or a stun slam can take the shield down first.", false)
                .visibleWhen(() -> !clickMode.is("CPS")));
        targetMissChance = add(new NumberSetting("Target miss chance", "Chance to swing at air while the cooldown is "
                + "ready but the target is not under the crosshair.", 0, 0, 100, 1).unit("%")
                .visibleWhen(() -> !clickMode.is("CPS")));
        earlyHitChance = add(new NumberSetting("Early hit chance", "Chance to click before the attack bar is full.",
                0, 0, 100, 1).unit("%").visibleWhen(() -> !clickMode.is("CPS")));

        group("Blocks");
        breakBlocks = add(new BoolSetting("Break blocks", "Pause the aura while you break a block, so the silent turn "
                + "does not pull your crosshair off it.", false));
        breakBlocksDelay = add(new RangeSetting("Break blocks delay", "Random delay before the aura pauses after a "
                + "block break starts.", 0, 100, 0, 2000, 10).unit(" ms").visibleWhen(breakBlocks::get));
        breakBlocksWhitelist = add(new BoolSetting("Break blocks whitelist", "Only pause for blocks when the held item "
                + "matches the whitelist.", false).visibleWhen(breakBlocks::get));
        breakBlocksItems = add(new TextSetting("Whitelist items", "Items that count for Break blocks whitelist, separated "
                + "by commas.", "pickaxes, shovels", 256)
                .visibleWhen(() -> breakBlocks.get() && breakBlocksWhitelist.get()));

        group("Activation");
        add(requireMouseDown);
        disableOnDeath = add(new BoolSetting("Disable on death", "Turn the module off when you die.", false));

        group("Render");
        showTarget = add(new BoolSetting("Show target", "Draw brackets around the current target and the last entity "
                + "you hit.", false));
        targetColor = add(new ColorSetting("Target color", "Brackets around the current target.", 0xFFFFC870)
                .visibleWhen(showTarget::get));
        attackColor = add(new ColorSetting("Attack color", "Brackets around the last entity you hit.", 0xFFFF3B30)
                .visibleWhen(showTarget::get));

        group("Items");
        limitItems = add(new BoolSetting("Limit to items", "Only aim and click while holding an allowed item.", false));
        allowedItems = add(new TextSetting("Allowed items", "Items the aura may work with, separated by commas. Words "
                + "like swords, axes or blocks, or exact item ids.", "swords", 256).visibleWhen(limitItems::get));

        instance = this;
    }

    // =====================================================================================================
    // Hooks the shared mixins call
    // =====================================================================================================

    /**
     * Called at the head of the game's attack step. Under Require mouse down and Ignore activation click, the first
     * physical press is held back unless a valid target is already under the crosshair and the attack is ready.
     */
    public static boolean suppressesManualAttack(HitResult hit) {
        SilentAura m = instance;
        if (m == null || !m.isEnabled() || m.cps() || !m.requireMouseDown.get()
                || !m.ignoreActivationClick.get()) return false;
        if (!m.activationPending) return false;
        m.activationPending = false;
        return !m.manualActivationAllowed(hit);
    }

    /** Called after an attack packet has gone out, for the Attack color. */
    public static void attacked(Player player, Entity target) {
        SilentAura m = instance;
        if (m == null || !m.isEnabled() || player != mc.player || !(target instanceof LivingEntity le)) return;
        m.lastAttacked = le;
        m.lastAttackTick = m.ticks;
    }

    // =====================================================================================================
    // Lifecycle
    // =====================================================================================================

    @Override
    protected void onEnable() {
        resetState();
        ticks = 0;
        lastAttacked = null;
        lastAttackTick = -1000;
        lastHitterId = -1;
        lastHitterTick = -1000;
        // The config can turn this on during start-up, before the game has its options.
        attackWasDown = mc.options != null && InputSim.heldPhysically(mc.options.keyAttack);
    }

    @Override
    protected void onDisable() {
        releaseAim();
        InputLock.release(this);
        resetState();
        lastAttacked = null;
        lastAttackTick = -1000;
        lastHitterId = -1;
        lastHitterTick = -1000;
    }

    private void resetState() {
        target = null;
        why = null;
        turning = false;
        lastYaw = lastPitch = 0;
        nextClick = 0;
        lastClick = 0;
        readySince = 0;
        earlyRolled = false;
        earlyPassed = false;
        missRolled = false;
        missPassed = false;
        hoveredSince = 0;
        hoverDue = 0;
        breakStartedAt = 0;
        breakDelayNanos = 0;
        activationPending = false;
        activationTick = -1;
        driftX = driftY = 0;
    }

    @Override
    public String suffix() {
        if (mc.player == null) return null;
        LivingEntity t = target;
        if (t != null && t.isAlive()) {
            return String.format(Locale.ROOT, "%s %.1fm", t.getName().getString(), reachTo(t));
        }
        return why;
    }

    // =====================================================================================================
    // Each tick
    // =====================================================================================================

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            releaseAim();
            resetState();
            lastAttacked = null;
            return;
        }
        ticks++;
        if (disableOnDeath.get() && mc.player.isDeadOrDying()) {
            setEnabled(false);
            return;
        }
        trackHitter();
        updateActivation();

        // Hit Flick owns the turn and the click for a moment. Keep the held view renewed so its flick stays silent.
        if (HitFlick.busy()) {
            if (HeldView.owner() == this) HeldView.hold(this, profile());
            why = "hit flick";
            return;
        }

        if (requireMouseDown.get() && !InputSim.heldPhysically(mc.options.keyAttack)) {
            pause("hold attack");
            return;
        }
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed()) {
            pause("menu open");
            return;
        }
        if (Freecam.active() != null) {
            pause("freecam");
            return;
        }
        if (mc.player.isSpectator() || mc.player.isDeadOrDying()) {
            pause(null);
            return;
        }
        if (mc.player.isUsingItem() || mc.player.isHandsBusy()) {
            pause("hands busy");
            return;
        }
        if (AutoMace.smashComing()) {
            yieldTo("auto mace");
            return;
        }
        if (InputLock.heldByOther(this) && !BlockHit.holdsHands()) {
            yieldTo(InputLock.holderName() + " has the hands");
            return;
        }
        // A held view of ours that is syncing back is not another module's turn: a target found again can take the
        // view back before the sync finishes.
        if (MouseSim.active() && !turning && !(HeldView.owner() == this && HeldView.syncing())) {
            if (HeldView.owner() == this) yieldTo("camera busy");
            else pause("camera busy");
            return;
        }
        if (turning && !MouseSim.active()) turning = false;
        if (turning && !MouseSim.aimingAt(lastYaw, lastPitch)) {
            turning = false;
            if (HeldView.owner() == this) yieldTo("camera busy");
            else pause("camera busy");
            return;
        }
        if (breakBlocks.get() && breakingBlock()) {
            pause("breaking block");
            return;
        }
        if (limitItems.get() && !SilentAuraItems.matches(mc.player.getMainHandItem(), allowedItems.get())) {
            pause("item not allowed");
            return;
        }

        LivingEntity t = pickTarget();
        if (t == null) {
            pause(why);
            return;
        }
        if (t != target) {
            target = t;
            hoveredSince = 0;
            hoverDue = 0;
            readySince = 0;
            earlyRolled = false;
            earlyPassed = false;
            missRolled = false;
            missPassed = false;
        }
        target = t;
        why = null;

        if (HeldView.engaged() && HeldView.owner() != this) {
            pause("view held");
            return;
        }
        HeldView.hold(this, profile());
        if (HeldView.owner() != this) {
            pause("view unavailable");
            return;
        }

        HitResult look = look();
        aimAt(t, aimPoint(t), look);
        long now = System.nanoTime();
        boolean hovered = look instanceof EntityHitResult e && e.getEntity() == t;
        if (hovered) {
            if (hoveredSince == 0) {
                hoveredSince = now;
                hoverDue = now + (long) (Jitter.ms(mouseOverDelay.get()) * 1_000_000L);
            }
        } else {
            hoveredSince = 0;
            hoverDue = 0;
        }

        if (!MouseSim.settled()) {
            why = "aiming";
            return;
        }
        if (activationTick == ticks) {
            // the manual activation click is this tick's click; do not send a second one
            why = "activation click";
            return;
        }
        if (BlockHit.holdsHands()) {
            // Block Hit's shield is up after a hit: keep aiming at the target so the shield still faces them,
            // but send no click until it comes down
            why = "block hit";
            return;
        }

        if (cps()) {
            if (!hovered) {
                why = "off target";
                return;
            }
            if (!cpsDue(now)) {
                why = null;
                return;
            }
            if (!canClick(t, false)) return;
            if (HitFlick.tryStartFromAura(t, () -> aimPoint(t))) {
                why = "hit flick";
                return;
            }
            BlockHit.beforeAttackClick();
            click(now);
        } else {
            if (!hovered) {
                if (targetMiss(t, now)) {
                    click(now);
                    return;
                }
                why = "off target";
                return;
            }
            if (!triggerReady(t, now)) return;
            if (!canClick(t, true)) return;
            if (HitFlick.tryStartFromAura(t, () -> aimPoint(t))) {
                why = "hit flick";
                return;
            }
            click(now);
        }
    }

    @Override
    public void onTick() {
        if (InputLock.holder() == this) InputLock.release(this);
        activationPending = false;
        activationTick = -1;
    }

    // =====================================================================================================
    // Target choice
    // =====================================================================================================

    private LivingEntity pickTarget() {
        why = null;
        double range = mc.player.entityInteractionRange() + extraSwingDistance.get();
        double cone = maxAngle.get();
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        AABB around = mc.player.getBoundingBox().inflate(range + 2);
        for (LivingEntity le : mc.level.getEntitiesOfClass(LivingEntity.class, around, e -> e != mc.player)) {
            if (!valid(le, range, cone)) continue;
            double score = SilentAuraMath.stickyScore(score(le), le == target, stickyMargin());
            if (score < bestScore) {
                bestScore = score;
                best = le;
            }
        }
        if (best == null) why = "nobody in range";
        return best;
    }

    private boolean valid(LivingEntity le, double range, double cone) {
        if (le == null || le == mc.player || le.level() != mc.level) return false;
        if (!le.isAlive() || le.isDeadOrDying() || le.isRemoved() || le.isSpectator()) return false;
        if (le instanceof Player p) {
            if (!players.get()) return false;
            if (Targets.named(friends.get(), p)) return false;
            if (ignoreTeam.get() && Teams.mate(p)) return false;
            if (ignoreCreative.get() && p.isCreative()) return false;
            if (ignoreBots.get() && mc.getConnection() != null && mc.getConnection().getPlayerInfo(p.getUUID()) == null) return false;
        } else if (le instanceof Enemy) {
            if (!mobs.get()) return false;
        } else if (le instanceof Animal) {
            if (!animals.get()) return false;
        } else {
            return false;
        }
        if (reachTo(le) > range) return false;
        if (ignoreInvisible.get() && le.isInvisibleTo(mc.player)) return false;
        if (ignoreNaked.get() && le instanceof Player && Targets.naked(le)) return false;
        if (ignoreWalls.get() && !Targets.visible(le)) return false;
        return SilentAuraMath.inCone(angleFromView(le), cone);
    }

    private double score(LivingEntity le) {
        return SilentAuraMath.score(targetMode.get(), reachTo(le), angleFromView(le), le.getArmorValue(),
                threat(le), le.getHealth() + le.getAbsorptionAmount());
    }

    private double stickyMargin() {
        return switch (targetMode.get()) {
            case "Yaw" -> 5;
            case "Armor", "Threat", "Health" -> 2;
            default -> 0.75;
        };
    }

    private double threat(LivingEntity le) {
        double weapon = 0;
        if (le instanceof Player p) {
            ItemStack held = p.getMainHandItem();
            if (held.is(Items.MACE)) weapon = 8;
            else if (held.is(ItemTags.SPEARS)) weapon = 6;
            else if (held.is(ItemTags.AXES)) weapon = 5;
            else if (held.is(ItemTags.SWORDS)) weapon = 4;
            else if (held.is(Items.TRIDENT)) weapon = 4;
            else if (Targets.weapon(held)) weapon = 3;
        }
        boolean shield = le.isUsingItem() && le.getUseItem().has(DataComponents.BLOCKS_ATTACKS);
        return SilentAuraMath.threatScore(le.getArmorValue(), le.getHealth() + le.getAbsorptionAmount(), weapon, shield);
    }

    /** From your eyes to the nearest point of their hitbox: how the game measures attack reach. */
    private double reachTo(LivingEntity le) {
        return Math.sqrt(le.getBoundingBox().distanceToSqr(mc.player.getEyePosition(1f)));
    }

    /** The view you actually see: the held view while a module keeps the camera, otherwise your player's view. */
    private float viewYaw() {
        return HeldView.engaged() ? HeldView.yaw() : mc.player.getYRot();
    }

    private float viewPitch() {
        return HeldView.engaged() ? HeldView.pitch() : mc.player.getXRot();
    }

    private double angleFromView(LivingEntity le) {
        Vec3 eye = mc.player.getEyePosition(1f);
        Vec3 to = le.getBoundingBox().getCenter().subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        float pitch = (float) Math.toDegrees(-Math.atan2(to.y, Math.hypot(to.x, to.z)));
        return SilentAuraMath.angleBetween(viewYaw(), viewPitch(), yaw, pitch);
    }

    // =====================================================================================================
    // Aim
    // =====================================================================================================

    private MouseSim.Profile profile() {
        int level = aimSpeed.intValue();
        if (profile == null || profileLevel != level) {
            float max = SilentAuraMath.aimSpeed(level);
            profile = new MouseSim.Profile(max, Math.max(18f, max * 0.08f), 18f, 0.06f, 0f, 0f, 1e9f);
            profileLevel = level;
        }
        return profile;
    }

    private void aimAt(LivingEntity t, Vec3 point, HitResult look) {
        float[] rot = rotationTo(point);
        double error = SilentAuraMath.angleBetween(mc.player.getYRot(), mc.player.getXRot(), rot[0], rot[1]);
        boolean onTarget = look instanceof EntityHitResult e && e.getEntity() == t;
        // A target that strafes a little stays under the same settled view; retargeting every tick would leave the
        // turn moving forever and no click would ever be ready.
        if (turning && onTarget && error <= AIM_KEEP_DEGREES) {
            MouseSim.aim(lastYaw, lastPitch, profile(), true);
            return;
        }
        lastYaw = rot[0];
        lastPitch = rot[1];
        MouseSim.aim(lastYaw, lastPitch, profile(), true);
        turning = true;
    }

    private float[] rotationTo(Vec3 point) {
        Vec3 eye = mc.player.getEyePosition(1f);
        Vec3 to = point.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        float pitch = (float) Math.toDegrees(-Math.atan2(to.y, Math.hypot(to.x, to.z)));
        return new float[]{yaw, Mth.clamp(pitch, -90f, 90f)};
    }

    /** Where in the hitbox to aim, with the slow drift kept inside it. */
    private Vec3 aimPoint(LivingEntity t) {
        AABB box = t.getBoundingBox();
        Vec3 eye = mc.player.getEyePosition(1f);
        double halfWidth = (box.maxX - box.minX) / 2;
        double height = box.maxY - box.minY;
        AABB inner = box.deflate(halfWidth * 0.15, height * 0.08, halfWidth * 0.15);
        Vec3 point;
        if (targetArea.is("Closest")) {
            point = new Vec3(Mth.clamp(eye.x, box.minX, box.maxX), Mth.clamp(eye.y, box.minY, box.maxY),
                    Mth.clamp(eye.z, box.minZ, box.maxZ));
        } else {
            point = box.getCenter();
        }
        point = clamp(point, inner);
        // a slow random drift across the hitbox, never outside the inner box
        driftX = Mth.clamp(driftX * 0.82 + ThreadLocalRandom.current().nextGaussian() * 0.18, -1, 1);
        driftY = Mth.clamp(driftY * 0.82 + ThreadLocalRandom.current().nextGaussian() * 0.18, -1, 1);
        Vec3 look = mc.player.getViewVector(1f);
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        point = point.add(right.scale(driftX * halfWidth * 0.18)).add(0, driftY * height * 0.10, 0);
        point = clamp(point, inner);
        double ticks = prediction.get();
        if (ticks > 0) {
            // lead by their movement relative to yours (strafing with them cancels out), but keep the point on the
            // hitbox they have now: the attack raycast checks where they are, not where they are going
            Vec3 rel = new Vec3((t.getX() - t.xo) - (mc.player.getX() - mc.player.xo),
                    ((t.getY() - t.yo) - (mc.player.getY() - mc.player.yo)) * 0.5,
                    (t.getZ() - t.zo) - (mc.player.getZ() - mc.player.zo));
            point = clamp(point.add(rel.scale(ticks)), box.deflate(halfWidth * 0.05, height * 0.03, halfWidth * 0.05));
        }
        return point;
    }

    private static Vec3 clamp(Vec3 p, AABB box) {
        return new Vec3(Mth.clamp(p.x, box.minX, box.maxX), Mth.clamp(p.y, box.minY, box.maxY),
                Mth.clamp(p.z, box.minZ, box.maxZ));
    }

    /** What the game's own attack step will see this tick. */
    private HitResult look() {
        Entity camera = mc.getCameraEntity();
        return camera == null ? null : mc.player.raycastHitResult(1f, camera);
    }

    // =====================================================================================================
    // Clicking
    // =====================================================================================================

    /**
     * Whether clicks follow the CPS rhythm (autoclicker) rather than the attack cooldown (triggerbot). Auto picks CPS
     * on the legacy side only, where the cooldown does not exist and a held swing rhythm is how hits land.
     */
    private boolean cps() {
        return clickMode.is("CPS") || clickMode.is("Auto") && LegacyMode.active();
    }

    private boolean cpsDue(long now) {
        if (nextClick == 0) return true;
        if (now - nextClick > CPS_PAUSE) nextClick = now;
        long floor = ClickerMath.earliest(lastClick, now, attacksPerSecond.high());
        return now >= Math.max(nextClick, floor);
    }

    private long cpsGapNanos() {
        long base = SilentAuraMath.cpsGapNanos(attacksPerSecond.low(), attacksPerSecond.high(),
                ThreadLocalRandom.current().nextDouble());
        long jittered = Jitter.nanos(base);
        long floor = (long) (1_000_000_000.0 / Math.max(1, attacksPerSecond.high()));
        return Math.max(floor, jittered);
    }

    private boolean triggerReady(LivingEntity t, long now) {
        if (hoverDue == 0 || now < hoverDue) {
            why = "mouse over";
            return false;
        }
        if (selectFirstBlocked(t)) {
            why = "first hit";
            return false;
        }
        if (airCritBlocked()) {
            why = "air crit";
            return false;
        }
        if (shieldBlocked(t)) {
            why = "shield";
            return false;
        }
        if (cooldownReady(now)) {
            why = null;
            return true;
        }
        if (earlyHit()) {
            why = null;
            return true;
        }
        why = "cooldown";
        return false;
    }

    /** The Trigger cooldown, Extra delay and mace bypass, without the hover and target checks. */
    private boolean cooldownReady(long now) {
        if (maceSmash()) return true;
        float charge = LegacyMode.charge(mc.player);
        float delayTicks = Math.max(1f, mc.player.getCurrentItemAttackStrengthDelay());
        double extra = extraDelay.get();
        if (extra >= 0) {
            if (charge < SilentAuraMath.READY_CHARGE) {
                readySince = 0;
                return false;
            }
            if (readySince == 0) readySince = now;
            return now - readySince >= extra * 1_000_000L;
        }
        return SilentAuraMath.extraDelayReady(charge, delayTicks, extra, 0, now);
    }

    /** Early hit chance: one roll per cooldown window, at a charge that still does sensible damage. */
    private boolean earlyHit() {
        if (earlyHitChance.get() <= 0) return false;
        float charge = LegacyMode.charge(mc.player);
        if (!SilentAuraMath.earlyCharge(charge)) return false;
        if (!earlyRolled) {
            earlyRolled = true;
            earlyPassed = ThreadLocalRandom.current().nextDouble() * 100 < earlyHitChance.get();
        }
        return earlyPassed;
    }

    /** A deliberate miss while the cooldown is ready but the target is not under the crosshair. */
    private boolean targetMiss(LivingEntity t, long now) {
        if (targetMissChance.get() <= 0 || maceSmash()) return false;
        if (((MinecraftAccess) mc).erebus$missTime() > 0) return false;
        if (!cooldownReady(now)) return false;
        if (airCritBlocked() || selectFirstBlocked(t) || shieldBlocked(t)) return false;
        HitResult hit = look();
        if (hit == null || hit.getType() != HitResult.Type.MISS) return false;
        if (!missRolled) {
            missRolled = true;
            missPassed = ThreadLocalRandom.current().nextDouble() * 100 < targetMissChance.get();
        }
        return missPassed;
    }

    private boolean canClick(LivingEntity t, boolean trigger) {
        if (mc.player.isUsingItem() || mc.player.isHandsBusy()) {
            why = "hands busy";
            return false;
        }
        if (((MinecraftAccess) mc).erebus$missTime() > 0) {
            why = "miss cooldown";
            return false;
        }
        if (!HitSelect.allows(t, false)) {
            why = "hit select";
            return false;
        }
        if (ShieldBreaker.busyWith(t)) {
            why = "shield breaker";
            return false;
        }
        if (AutoStunSlam.handles(t)) {
            why = "stun slam";
            return false;
        }
        if (trigger) {
            if (shieldBlocked(t)) {
                why = "shield";
                return false;
            }
            if (airCritBlocked()) {
                why = "air crit";
                return false;
            }
            if (selectFirstBlocked(t)) {
                why = "first hit";
                return false;
            }
        }
        return true;
    }

    private void click(long now) {
        if (!InputLock.tryClaim(this)) {
            why = InputLock.holderName() + " has the hands";
            return;
        }
        if (!InputSim.click(mc.options.keyAttack)) {
            why = "bind attack";
            InputLock.release(this);
            return;
        }
        lastClick = now;
        nextClick = now + cpsGapNanos();
        readySince = 0;
        earlyRolled = false;
        earlyPassed = false;
        missRolled = false;
        missPassed = false;
        why = null;
    }

    // =====================================================================================================
    // Trigger checks
    // =====================================================================================================

    private boolean selectFirstBlocked(LivingEntity t) {
        if (!selectFirstHit.get()) return false;
        return !SilentAuraMath.selectFirstReady(t.getId(), lastHitterId, ticks - lastHitterTick, FIRST_HIT_WINDOW);
    }

    private boolean airCritBlocked() {
        return airCrits.get() && !SilentAuraMath.airCritAllowed(true, mc.player.onGround(), critNow());
    }

    private boolean critNow() {
        Player p = mc.player;
        return SilentAuraMath.crit(p.onGround(), p.fallDistance > 0, p.onClimbable(), p.isInWater(),
                p.isSprinting(), LegacyMode.active(), p.isPassenger(), p.hasEffect(MobEffects.BLINDNESS),
                p.getAbilities().flying);
    }

    private boolean shieldBlocked(LivingEntity t) {
        if (!shieldCheck.get() || !(t instanceof Player p)) return false;
        if (!p.isUsingItem() || !p.getUseItem().has(DataComponents.BLOCKS_ATTACKS)) return false;
        return !shieldBypass(t);
    }

    /** Shield Breaker with an axe, a stun slam, or an Auto Mace smash with an axe can take the shield down first. */
    private boolean shieldBypass(LivingEntity t) {
        var modules = Erebus.modules();
        ShieldBreaker breaker = modules == null ? null : modules.get(ShieldBreaker.class);
        if (breaker != null && breaker.isEnabled() && hasAxeInHotbar()) return true;
        if (AutoStunSlam.handles(t)) return true;
        return AutoMace.smashComing() && hasAxeInHotbar();
    }

    private boolean hasAxeInHotbar() {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getItem(i).is(ItemTags.AXES)) return true;
        }
        return false;
    }

    private boolean maceSmash() {
        Player p = mc.player;
        return SilentAuraMath.maceBypass(p.getMainHandItem().is(Items.MACE),
                MaceMath.smash(p.onGround(), p.isFallFlying(), p.hasEffect(MobEffects.SLOW_FALLING),
                        p.getAbilities().flying, p.fallDistance));
    }

    private void trackHitter() {
        if (mc.player.hurtTime <= 0) return;
        DamageSource src = mc.player.getLastDamageSource();
        if (src != null && src.getEntity() instanceof LivingEntity le && le != mc.player) {
            lastHitterId = le.getId();
            lastHitterTick = ticks;
        }
    }

    // =====================================================================================================
    // Activation click
    // =====================================================================================================

    private void updateActivation() {
        boolean down = InputSim.heldPhysically(mc.options.keyAttack);
        boolean pressed = down && !attackWasDown;
        attackWasDown = down;
        if (pressed && !cps() && requireMouseDown.get() && ignoreActivationClick.get()) {
            activationPending = true;
            activationTick = ticks;
        }
        if (!down) activationPending = false;
    }

    private boolean manualActivationAllowed(HitResult hit) {
        // a click on a block is mining, not an attack click: let it start the break
        if (hit instanceof BlockHitResult) return true;
        if (!(hit instanceof EntityHitResult e) || !(e.getEntity() instanceof LivingEntity le)) return false;
        if (!valid(le, mc.player.entityInteractionRange(), maxAngle.get())) return false;
        if (mc.player.isUsingItem() || mc.player.isHandsBusy()) return false;
        if (((MinecraftAccess) mc).erebus$missTime() > 0) return false;
        return LegacyMode.charge(mc.player) >= SilentAuraMath.FULL_HIT;
    }

    // =====================================================================================================
    // Break blocks
    // =====================================================================================================

    private boolean breakingBlock() {
        boolean breaking = mc.gameMode != null && mc.gameMode.isDestroying();
        if (!breaking) {
            HitResult look = look();
            breaking = InputSim.heldPhysically(mc.options.keyAttack)
                    && look instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK;
        }
        if (!breaking) {
            breakStartedAt = 0;
            return false;
        }
        if (breakBlocksWhitelist.get()
                && !SilentAuraItems.matches(mc.player.getMainHandItem(), breakBlocksItems.get())) {
            breakStartedAt = 0;
            return false;
        }
        long now = System.nanoTime();
        if (breakStartedAt == 0) {
            double lo = breakBlocksDelay.low(), hi = breakBlocksDelay.high();
            double ms = lo + ThreadLocalRandom.current().nextDouble() * (hi - lo);
            breakDelayNanos = (long) (Jitter.ms(ms) * 1_000_000L);
            breakStartedAt = now;
        }
        return now - breakStartedAt >= breakDelayNanos;
    }

    // =====================================================================================================
    // Pausing and drawing
    // =====================================================================================================

    private void pause(String reason) {
        why = reason;
        releaseAim();
        target = null;
        hoveredSince = 0;
        hoverDue = 0;
    }

    /** Gives the camera back: stops only this module's turn, then lets the held view sync back. */
    private void releaseAim() {
        if (turning && MouseSim.active() && MouseSim.aimingAt(lastYaw, lastPitch)) MouseSim.stop();
        turning = false;
        if (HeldView.owner() == this) HeldView.release(this);
    }

    /**
     * Yields to another module without giving up the held view or turning the player back toward your own view. The
     * player's aim stays where it was (on the target for Shield Breaker, or free for Auto Mace's own turn), the view
     * stays held, and this module sends no turn or click until the other module is done. The view is still renewed
     * every tick so HeldView does not let go on its own.
     */
    private void yieldTo(String reason) {
        if (turning && MouseSim.active() && MouseSim.aimingAt(lastYaw, lastPitch)) MouseSim.stop();
        turning = false;
        why = reason;
        hoveredSince = 0;
        hoverDue = 0;
        if (HeldView.owner() == this) HeldView.hold(this, profile());
    }

    @Override
    public void onRenderWorld(WorldRender ctx) {
        if (!showTarget.get() || mc.player == null) return;
        LivingEntity t = target;
        if (t != null && t.isAlive() && !t.isRemoved()) {
            Visuals.brackets(lerpedBox(t, ctx.partialTick()).inflate(0.08), targetColor.get(), 2f);
        }
        LivingEntity a = lastAttacked;
        if (a != null && a.isAlive() && !a.isRemoved() && ticks - lastAttackTick <= 10) {
            Visuals.brackets(lerpedBox(a, ctx.partialTick()).inflate(0.12), attackColor.get(), 2f);
        }
    }

    private static AABB lerpedBox(Entity e, float partialTick) {
        Vec3 d = e.getPosition(partialTick).subtract(e.position());
        return e.getBoundingBox().move(d.x, d.y, d.z);
    }
}
