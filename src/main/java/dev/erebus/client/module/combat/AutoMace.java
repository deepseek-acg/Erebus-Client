package dev.erebus.client.module.combat;

import com.mojang.blaze3d.platform.InputConstants;

import dev.erebus.client.Erebus;
import dev.erebus.client.debug.Debuggable;
import dev.erebus.client.debug.Trace;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.mixin.FireworkRocketAccess;
import dev.erebus.client.mixin.KeyMappingAccess;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.cpvptweaks.CPvPTweaks;
import dev.erebus.client.module.combat.crystal.WeaponMath;
import dev.erebus.client.module.movement.BlockClutch;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.util.ExplosionDamage;
import dev.erebus.client.util.Life;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Smashes with a mace for you: while you are falling with someone in reach, it turns your view onto them, predicts
 * where they will be when the hit lands, and clicks attack for the smash, picking the mace out of your hotbar first.
 * The click is a real attack press, so the game sends its own hit; the turn is simulated mouse movement, through
 * your sensitivity and a speed limit, never a written rotation.
 *
 * <p>Any part of the opponent's hitbox is enough: the game's crosshair pick is what sends the attack, so the turn only
 * has to bring any of it under the crosshair, and the click goes out then. The gate is that pick exactly as the game
 * is about to make it this tick ({@code LocalPlayer.raycastHitResult} from the end of last tick, with the item in hand),
 * not the pick of the last rendered frame: falling two blocks a tick, the two are a block or more apart. The turn
 * aims where the next tick's pick will look from (your eye after this tick's move) at where their box will be by then.
 *
 * <p><b>When it turns.</b> Only when a smash is coming: you are on the way down, a mace is ready, and your fall, worked
 * out tick by tick down to where your feet land, brings them into reach with more than the smash's fall banked. It
 * starts just early enough for a turn of that size at the turn's pace, and then follows them while the hit is still
 * coming. A fast fall can start it from past Aim range. Never while rising (a jump, a wind charge, a Wind Burst
 * bounce), and never for a hop that can't smash.
 * Without the turn, a crosshair already on them still gets the click.
 *
 * <p><b>Carried passes.</b> Moving sideways fast in the air (a Lunge, a wind charge's push), the time in reach is two or
 * three ticks, and a Lunge goes out looking level with them well below the crosshair. Then anyone the fall and the
 * momentum will carry you into reach of counts as a target even outside the aim cone, the turn starts as soon as the pass
 * is projected, and it skips the smooth start.
 *
 * <p><b>Crossovers.</b> A fall that carries you over someone leaves them behind you, half a turn away. So the turn is
 * sized for where they will be from where you hit, not for where they are now, and goes there directly instead of
 * following them under your feet and round ({@link MaceAim}). Someone you were facing stays a target while you pass
 * over them, though that takes them out of the aim cone. The keys you hold push you on in the air, so they are part of
 * the projection.
 *
 * <p><b>Who.</b> Whoever your crosshair is on comes first. Otherwise it is who you have been looking at over the last
 * second ({@link LookIntent}), helped by distance and by whether your fall can actually reach them, and it only leaves
 * the current target for someone clearly better. Someone close under your eyes counts even past the aim cone, where a
 * forward look leaves them outside it: the fall dropping you onto them is what the mace is for.
 *
 * <p><b>The hands.</b> The mace is picked by its number key in the same input step as the attack click. The game
 * handles hotbar keys before the attack, and sends the slot before the attack packet; the server sets the slot at
 * once but only re-reads the held item's attack damage and resets its attack charge in the player's next tick. So the
 * smash goes out with the charge, the critical hit and the base damage of the item you were holding, and the fall
 * bonus, enchantments and Wind Burst of the mace. A charged sword makes a critical smash, where a mace taken out
 * mid-fall would still be recharging; a spear in hand also picks the target at its own longer reach, and the mace hit
 * that follows is inside the server's reach allowance. With {@link SpearSwap} on, a spear in the hotbar does the same
 * for one tick's pick: scrolled to before the pick, the mace's key and the click after it in the same input step. That
 * is only for a fall that would otherwise miss: when the plain reach has them a tick or two later, the smash waits for
 * it (more fall, and no hit from past the mace's own reach for a strict server to refuse).
 * Swapping back straight after the hit lets that item recharge for the next fall. With Swap on the hit off, the mace comes out early in the fall instead, for servers that patch
 * this.
 *
 * <p>The fall is what the game checks for a smash ({@code MaceItem.canSmashAttack}: more than 1.5 blocks and not
 * gliding), so the module waits for it and adds a configurable minimum on top. A smash hit resets your fall, and the
 * next one needs a new fall; a click that missed does not reset it, so it doesn't keep swinging while you drop. One
 * retry is allowed when the server never answered the swing (no health drop and no hurt flash), so a miss at speed
 * costs that swing and not the whole fall.
 *
 * <p>A critical hit needs a charged item and no sprint on the server's side. With Drop sprint on, the forward key is
 * let go for the one tick before a hit lines up, so the game's own sprint check ends the sprint and tells the server
 * before the attack goes out; the key comes back on the tick of the hit. When Crystal Aura is ready to follow and the
 * mace has no Wind Burst, it does the opposite and sprints into the hit: the extra knockback keeps them in the air
 * until their hurt time is over, which is when the first crystal can hurt them. The crit is kept when only it takes all
 * their health ({@link SmashPlan}).
 *
 * <p>The game's own miss cooldown only stops the click. The target pick and the turn keep running through it, so the
 * next click goes out as soon as the game takes one, instead of the module looking idle for the ten ticks after a miss.
 *
 * <p>With a Wind Burst mace the smash throws you back up, which is the new drop the next smash needs. With Swap on the
 * hit, the slot goes back after every hit so your item recharges during the bounce; with it off, the mace stays in
 * hand across those bounces and the slot only comes back once you stand on the ground for a moment.
 *
 * <p><b>Elytra.</b> Gliding blocks the smash, so an elytra mace is a dive, the elytra off at the right moment, and the
 * hit before the ground. You fly the dive: while the wings are on, the module never moves the camera. It works out
 * from your own fall (and from the ticks still spent gliding while the server answers) how soon the fall could bring
 * the target into reach, and takes the elytra off (one inventory click, a chestplate from your hotbar) when that is
 * just past your ping, so the server has you falling by the time the click goes out. It never clicks while the game
 * still thinks you are gliding. Once the wings are off it turns onto them in the tick or two the server takes to end
 * the glide (at rocket speed those ticks are most of the time there is), then hits like any other smash. A firework
 * still burning under you is part of the projection: it keeps pushing along your look until the server ends the glide.
 * A glide goes where you look, so the wings stay on for as long as turning down onto them later still gets there, and
 * only come off ahead of time when it wouldn't ({@link Glide}). {@code Re-equip} puts the elytra back after the hit,
 * and {@code Re-glide} presses jump so you are gliding again, unless the fall is about to carry you back onto them for
 * another smash. With CPvP Tweaks on, a smash that landed without Wind Burst leaves the chestplate on: the crystals
 * come next. A miss still gets the elytra back.
 */
public final class AutoMace extends Module implements Debuggable {
    /** What the smash is doing at a time: RELEASE waits for the game to agree the glide has ended. */
    private enum Stage { IDLE, SWAPPED, HIT, BACK, RELEASE }

    /** Ticks the turn takes to reach full speed, and the fraction of it the first tick uses. */
    private static final int RAMP_TICKS = 4;
    private static final double START_SPEED = 0.4;
    /** With the wings off but still gliding, a hit this many ticks away at most is aimed for already. */
    private static final int GLIDE_AIM = 2;
    /**
     * The turn at the end of a dive. Straight over them at rocket speed they are in reach for a tick or two, and the
     * view to them swings as far in one: the ordinary turn leaves a third of the way for the next tick, which is the
     * edge of their head missed by a few degrees.
     */
    private static final MouseSim.Profile DIVE_TURN = new MouseSim.Profile(1800, 600, 55, 0.04f, 0, 0, 1e9f)
            .promptly();

    private final NumberSetting minFall;
    private final NumberSetting range;
    private final NumberSetting minCharge;
    private final BoolSetting dropSprint;
    private final BoolSetting autoSwitch;
    private final BoolSetting swapOnHit;
    private final BoolSetting swapBack;
    private final RangeSetting backDelay;
    private final BoolSetting mobs;
    // aim
    private final BoolSetting aim;
    private final NumberSetting aimRange;
    private final NumberSetting aimFov;
    private final RangeSetting turnSpeed;
    private final NumberSetting reaction;
    private final NumberSetting prediction;
    private final BoolSetting flickRelease;
    private final BoolSetting quickAim;
    // elytra
    private final BoolSetting elytra;
    private final BoolSetting autoUnequip;
    private final NumberSetting elytraRange;
    private final NumberSetting releaseEarly;
    private final BoolSetting reEquip;
    private final BoolSetting reGlide;

    private Stage stage = Stage.IDLE;

    private static AutoMace instance;
    /** This module's attack click is queued this tick, for Hit Select's mixin (see {@link #takeAttackBypass}). */
    private static boolean attackQueued;

    // ---- the terminal's recording and counters ----
    private final Trace trace = new Trace();
    /** What the recording last saw, so it writes a line only when one of these changes. */
    private Stage tracedStage = Stage.IDLE;
    private LivingEntity tracedTarget;
    private String tracedWhy;
    private boolean tracedTurning;
    private boolean tracedGliding;
    private int statSwings;
    private int statLanded;
    private int statWhiffs;
    private double statDamage;
    private int statDives;
    private int statGlides;
    private LivingEntity target;
    /** The slot the player had, when the module swapped to the mace; -1 when it was already holding one. */
    private int originalSlot = -1;
    private int maceSlot = -1;
    /** Ticks left before putting the old slot back. */
    private int wait;
    /** A smash was sent during this fall: one is enough, unless the server never answered it, when one retry is allowed. */
    private boolean smashedThisFall;
    /** The target of the last swing, while the server has not said it landed yet; null when there is nothing to wait for. */
    private LivingEntity swungAt;
    /** The last smash this module sent, on whom, its estimated damage and the tick, for {@link #hurtCooldown}. */
    private LivingEntity lastHitOn;
    private double lastHitDamage;
    private int lastHitTick;
    /** Notices a respawn: {@link #lastHitTick} is a tick of the old player. */
    private final Life life = new Life();
    /** Their health just before that swing: a drop is the server's own word that the hit landed. */
    private double swungHealth;
    /** Their hurt flash just before that swing, so a flash already running is not mistaken for this hit. */
    private int swungHurt;
    /** Ticks since that swing. */
    private int swingTicks;
    /** Swings sent this fall, so a run of misses can't become a stream of them. */
    private int swingTries;
    /** The mace is out on purpose between smashes (early swap or Wind Burst chain): the old slot is still owed back. */
    private boolean holding;
    /** This run is a Wind Burst chain (smash again on the next fall) rather than a single smash. */
    private boolean chain;
    /** Ticks the run has been over (standing on the ground) while holding: the mace goes back once it stays that way. */
    private int overTicks;
    /** Ticks spent in the current stage, for the ones that must not wait forever. */
    private int stageTicks;
    /** Ticks left for the server to end the glide after the chest swap. */
    private int releaseWait;
    /** Ticks left for the fall to become a smash once the glide has ended, so a bad release can't hold the hands. */
    private int smashWait;
    /** The hotbar slot the elytra was swapped into, while it is off; -1 when it is on. */
    private int elytraSlot = -1;
    /** A smash has landed since the wings came off. */
    private boolean smashLanded;
    /**
     * After the chestplate went on by a right-click the hand holds the elytra: the slot to pick on the next tick
     * instead (the mace, or with Swap on the hit the one held before), or -1.
     */
    private int pickAfterWear = -1;
    /** The elytra is to go back on by a right-click, at the start of a tick with no other slot change queued. */
    private boolean wearPending;
    /** The slot the elytra went back on from, and the one to pick again on the tick after, or -1. */
    private int woreFrom = -1, wearBackTo = -1;
    /** The server never answered a chest swap: don't take the wings off again on the same glide. */
    private boolean releaseRefused;
    /** Why it isn't smashing right now (shown in the module list) or null. */
    private String why;
    /** The forward key was let go this tick to end the sprint before a hit: it is given back on the next one. */
    private boolean forwardDropped;
    /** Whether forward was the player's own key when it was let go, rather than held by a macro or another module. */
    private boolean forwardPhysical;
    /** Forward and sprint are held for a smash that should throw them up. */
    private boolean sprintPressed;
    /** Sprint drops this fall: a hit that doesn't line up after two of them is left to the player's sprint. */
    private int sprintDrops;
    /** Ticks the current drop has kept forward let go of. */
    private int dropTicks;
    /** Forward was let go of last tick, and may be kept that way this tick. */
    private boolean holdingDrop;
    /** The most ticks one drop keeps forward let go of while the hit is still a tick away. */
    private static final int DROP_TICKS = 4;
    /** Ticks before a hit that its sprint starts: one is enough, the rest is for a fall that isn't as foreseen. */
    private static final int SPRINT_TICKS = 5;
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET};
    /** The game's pick for this tick, worked out once and reused while the view has not moved. */
    private HitResult pick;
    /** The pick with Spear Swap's spear, kept like {@link #pick} for the tick, the view and the spear slot. */
    private EntityHitResult spearPickHit;
    private int spearPickTick = -1;
    private float spearPickYaw;
    private float spearPickPitch;
    private int spearPickSlot = -1;
    private int pickTick = -1;
    private float pickYaw;
    private float pickPitch;

    // aim
    /** When the current target may be turned to: the reaction time after picking them. */
    private long aimFrom;
    /** The target the player flicked away from: not turned to again until the next fall. */
    private LivingEntity gaveUp;
    /** Whether the MouseSim turn running now is this module's. */
    private boolean turning;
    /** The view last asked for, so a turn this module owns can be told from another module's. */
    private float lastYaw;
    private float lastPitch;
    private boolean haveAim;
    /** Ticks the current turn has been running, for the smooth start: a hand speeds up into a turn, it doesn't jerk. */
    private int aimTicks;
    /** The turn onto the current target has started this fall: it carries on while a smash on them is still coming. */
    private boolean committed;
    /** Where the player has been looking lately, per candidate, so the pick follows who they track. */
    private final LookIntent looks = new LookIntent();
    /** When each candidate was last inside the aim cone, and the view they were in it with (see {@link #passed}). */
    private final Map<Integer, Faced> faced = new HashMap<>();
    /** The hit this fall is projected to make on the target, worked out with {@link #aimNeeded}, or null. */
    private DiveMath.Hit ahead;

    private record Faced(int tick, MaceAim.View view) {
    }

    /** How long after leaving the aim cone someone still counts as flown past: a fall from any height you see. */
    private static final int PASSED_TICKS = 40;
    /** How far your own mouse may have moved the view since, in degrees, before it means you looked away. */
    private static final double PASSED_TURN = 45;
    /** The furthest a turn starts from in a fast fall, past Aim range: the setting's own top. */
    private static final double FAST_RANGE = 24;
    /** The ground under the feet, worked out once a tick: the gate, the scan, the dive and the re-glide all ask for it. */
    private double floorY;
    private int floorTick = -1;
    /**
     * The fall the server has for you, tick by tick. The server resets it on any upward move
     * ({@code ServerGamePacketListenerImpl.handleMovePlayer}); the client's own {@code fallDistance} is not reset by a
     * rise. After a Wind Burst bounce or a wind charge the client therefore reads up to a whole fall too high, and a
     * click on it is a plain hit: no fall bonus, no smash. This follows the server's rule from your own movement.
     */
    private double serverFall;
    private final ServerFall serverTrack = new ServerFall();

    // re-glide
    /** The wings went back on in the air: press jump so the player glides again. */
    private boolean glideWanted;
    /** Presses tried, and ticks waited, for this re-glide: neither may go on for long. */
    private int glideTries;
    private int glideTicks;
    /** Who the last smash was on: while the fall is carrying the player back onto them, the glide waits. */
    private LivingEntity glideAfter;
    /** Where the jump press is: 0 nothing, 1 let go of for a tick (a held key isn't a press), 2 pressed this tick. */
    private int jumpStage;
    /** Whether jump was down before the press, and whether that was the player's own key. */
    private boolean jumpWasDown;
    private boolean jumpPhysical;
    /** A re-glide press was let go for another module: the key goes back as the player holds it once free. */
    private boolean jumpOwed;
    /** Most ticks ahead a committed turn keeps tracking a smash that is still coming. */
    private static final int COMMITTED_TICKS = 20;
    /** Blocks of slack on the reach while projecting the fall: the turn should be under way a little before the hit. */
    private static final double CONTACT_SLACK = 0.5;
    /**
     * How many ticks ahead a smash at the spear's reach looks for the plain reach coming instead, and how far inside the
     * plain reach that has to be: the fall closes a spear's extra block and a half in a tick or two, a slow fall or a
     * pass from the side in a few more.
     */
    private static final int PLAIN_LATER_TICKS = 6;
    private static final double PLAIN_MARGIN = 0.1;
    /**
     * Extra ticks the turn starts early for a fall Auto Stun Slam has planned: its axe hit comes a tick before the
     * smash, and in a fast dive the tick before that is the only one in reach, so the crosshair has to be there sooner.
     */
    private static final int STUN_SLAM_LEAD = 2;
    /**
     * Sideways speed, in blocks a tick, from which the fall is being carried: a Lunge (0.46 a level), a wind charge's
     * push or a rocket's leftover speed, well past the 0.3 or so of a sprint jump.
     */
    private static final double CARRIED_SPEED = 0.45;
    /** How many ticks ahead a carried pass starts its turn: the whole pass through reach can be two or three ticks. */
    private static final int CARRIED_TICKS = 8;

    public AutoMace() {
        super("Auto Mace", "Smashes your target with a mace at the end of a fall. Handles the aim, the mace swap and "
                + "elytra dives for you.", Category.COMBAT);
        group("Smash");
        minFall = add(new NumberSetting("Min fall", "Minimum fall before a smash. Higher falls hit harder but are harder " +
                "to line up.", 1.6, 1.6, 20, 0.1).unit(" blocks"));
        range = add(new NumberSetting("Range", "The furthest you can smash from. Your weapon's reach still counts "
                + "unless Spear Swap is on.", 6, 1, 6, 0.1).unit(" blocks"));
        minCharge = add(new NumberSetting("Min charge", "How charged your attack has to be. 0 hits right away, and "
                + "above 90% also crits if you're not sprinting.", 0, 0, 100, 5).unit("%"));
        dropSprint = add(new BoolSetting("Drop sprint",
                "Let go of forward right before the hit, so the smash crits. When Crystal Aura can follow up, it "
                        + "sprints into the hit instead, for more knockback.", true));

        group("Aim");
        aim = add(new BoolSetting("Aim", "Turn to your target when a smash is about to land. Turning this off only "
                + "hits what's already under your crosshair.", true));
        aimRange = add(new NumberSetting("Aim range",
                "How far away it can start turning to a target.", 8, 2, 24, 0.5).unit(" blocks").visibleWhen(aim::get));
        aimFov = add(new NumberSetting("Aim FOV", "Only aim at targets within this angle of your crosshair. Targets "
                + "right below you always count.", 70, 20, 180, 5)
                .unit("°").visibleWhen(aim::get));
        turnSpeed = add(new RangeSetting("Turn speed", "How fast the camera turns, in degrees per second. It starts "
                + "fast and slows down as it lines up.", 30, 540, 5, 3000, 5).unit("°/s").logScale().legacyNumber()
                .visibleWhen(aim::get));
        reaction = add(new NumberSetting("Reaction", "Delay after picking a target before the turn starts. Fast aim " +
                "skips this while falling.", 160, 0, 600, 10)
                .unit(" ms").visibleWhen(aim::get));
        prediction = add(new NumberSetting("Prediction", "How many ticks to aim ahead of your target.", 1, 0, 4, 0.25)
                .unit(" ticks").visibleWhen(aim::get));
        flickRelease = add(new BoolSetting("Flick to release", "A quick mouse flick away from the target gives the camera " +
                "back for the rest of the fall.", true).visibleWhen(aim::get));
        quickAim = add(new BoolSetting("Fast aim", "Turn at full speed and skip the reaction delay when falling into a " +
                "smash.", true).visibleWhen(aim::get));

        group("Hands");
        autoSwitch = add(new BoolSetting("Auto switch",
                "Switch to a mace from your hotbar if you're not holding one.", true));
        swapOnHit = add(new BoolSetting("Swap on the hit", "Switch to the mace right as you hit, which keeps the "
                + "charge of the item you're holding. Turning this off takes it out early.", true)
                .visibleWhen(autoSwitch::get));
        swapBack = add(new BoolSetting("Swap back", "Go back to your previous slot after the smash.", true)
                .visibleWhen(autoSwitch::get));
        backDelay = add(new RangeSetting("Swap back after", "Ticks to wait after a hit before returning to your slot, " +
                "chosen from this range.", 2, 4, 1, 10, 1)
                .unit(" ticks").legacyExact().visibleWhen(() -> autoSwitch.get() && swapBack.get()));

        group("Elytra");
        elytra = add(new BoolSetting("Elytra mace", "Take off your elytra when you dive into range, then smash before "
                + "you land.", true));
        autoUnequip = add(new BoolSetting("Auto unequip", "Swap your elytra for a chestplate from your hotbar before "
                + "the hit.", true).visibleWhen(elytra::get));
        elytraRange = add(new NumberSetting("Elytra range", "Maximum distance to start a dive from. Longer than the melee " +
                "aim range.", 40, 8, 128, 2).unit(" blocks").visibleWhen(elytra::get));
        releaseEarly = add(new NumberSetting("Release early", "Ticks to remove the elytra earlier than ping suggests, for " +
                "servers with higher real lag.", 1, 0, 8, 1).unit(" ticks").visibleWhen(() -> elytra.get() && autoUnequip.get()));
        reEquip = add(new BoolSetting("Re-equip", "Put the elytra back on after the hit to catch a Wind Burst bounce. "
                + "With CPvP Tweaks on, a hit without Wind Burst leaves the chestplate on.", true)
                .visibleWhen(elytra::get));
        reGlide = add(new BoolSetting("Re-glide", "Press jump after re-equipping so you glide again. Lets go of a held " +
                "jump first.", true).visibleWhen(() -> elytra.get() && reEquip.get()));

        group("Targets");
        mobs = add(new BoolSetting("Target mobs", "Also target hostile mobs. Players are always targeted.", false));
        instance = this;
        advanced("Min charge", "Drop sprint", "Aim range", "Aim FOV", "Prediction", "Fast aim", "Swap back after",
                "Elytra range", "Release early");
    }

    /** Who Auto Mace is going for this fall, or null: Auto Stun Slam plans its slam on them before the crosshair is. */
    public static LivingEntity target() {
        AutoMace m = instance;
        return m == null || !m.isEnabled() ? null : m.target;
    }

    /**
     * Takes the flag that this tick's attack click is this module's own. Hit Select's mixin asks once, for the game's
     * attack step: a smash the module already chose must go out, or the whole fall is spent on a click the game never
     * sends. Only one click is tagged, so a later click in the same tick still gets Hit Select.
     */
    public static boolean takeAttackBypass() {
        boolean queued = attackQueued;
        attackQueued = false;
        return queued;
    }

    /**
     * Whether a smash of yours is on its way: this fall's projected hit has the turn committed, or the mace is out for
     * the click. Auto Shield keeps the shield down meanwhile, since the use key held for it would stop the hit.
     */
    public static boolean smashComing() {
        AutoMace m = instance;
        if (m == null || !m.isEnabled() || mc.player == null || mc.player.onGround()) return false;
        if (m.committed || m.stage == Stage.SWAPPED || m.stage == Stage.HIT) return true;
        // The first tick a smash is really on: Auto Shield's own tick runs before this module's, so it can only learn it
        // from the state still on screen. Without this its shield can still be up when the click is read, and the game
        // throws that click away.
        Player p = mc.player;
        if (m.target == null || !m.allowed(m.target) || !m.canReach(m.target)) return false;
        // this tick or the next: the shield has to start coming down a tick before the click, or the game reads the
        // click while the item is still in use and throws it away
        double nextFall = MaceMath.serverFall(m.serverFall, p.getDeltaMovement().y, false, false);
        return MaceMath.smash(false, p.isFallFlying(), p.hasEffect(MobEffects.SLOW_FALLING), p.getAbilities().flying,
                Math.max(m.serverFall, nextFall));
    }

    /** Whether Auto Mace is on and may hit this one. */
    public static boolean goesFor(LivingEntity e) {
        return instance != null && instance.isEnabled() && instance.allowed(e);
    }

    /** How far ahead {@link #smashPossible} plays the fall: three seconds is past the ground from any height you see. */
    private static final int SMASH_HORIZON = 60;
    /** Degrees past the aim cone {@link #smashPossible} still counts someone in: you turn onto them as you come down. */
    private static final double SMASH_CONE_SLACK = 15;
    /** Who {@link #smashPossible} looks at: further than this, no fall of yours reaches them. */
    private static final double SMASH_LOOK = 48;

    /**
     * Whether this fall could still bring a smash down on someone, whether or not the camera is on them yet: Auto Mace
     * is on, a mace is in your hand or hotbar (a spear in hand while spear-macing counts), and the fall played forward
     * to the ground brings someone it may hit into reach with the smash's fall banked. Auto MLG leaves such a fall
     * alone: a smash resets your fall on the server, and the clutch's turn down would throw the dive away.
     */
    public static boolean smashPossible() {
        AutoMace m = instance;
        Player p = mc.player;
        if (m == null || !m.isEnabled() || p == null || mc.level == null || p.onGround()) return false;
        if (!MaceMath.possible(p.onGround(), p.isFallFlying(), p.hasEffect(MobEffects.SLOW_FALLING), p.getAbilities().flying)) {
            return false;
        }
        if (m.findMace() < 0) return false;
        if (smashComing()) return true;
        // the hit is often on the last tick in the air, with them in reach already: the forecast only looks at the ticks
        // to come, so this tick counts too when the fall is banked
        boolean banked = MaceMath.smash(false, p.isFallFlying(), p.hasEffect(MobEffects.SLOW_FALLING), p.getAbilities().flying,
                m.serverFall);
        if (m.target != null && m.allowed(m.target)
                && (banked && m.canReach(m.target) || m.contact(m.target, SMASH_HORIZON) != null)) {
            return true;
        }
        Iterable<? extends Entity> pool = m.mobs.get() ? mc.level.entitiesForRendering() : mc.level.players();
        for (Entity e : pool) {
            if (!(e instanceof LivingEntity le) || le == p || le == m.target || !le.isAlive()) continue;
            if (p.distanceTo(le) > SMASH_LOOK || !m.allowed(le) || !Targets.visible(le)) continue;
            // only someone it would go for: inside the aim cone (with room to come into it as you fall), or the crosshair's
            // pick with Aim off. Facing away from them, the fall is yours to save
            double cone = m.aim.get() ? m.aimFov.get() / 2 + SMASH_CONE_SLACK : SMASH_CONE_SLACK;
            if (m.angleTo(le) > cone) continue;
            if (banked && m.canReach(le) || m.contact(le, SMASH_HORIZON) != null) return true;
        }
        return false;
    }

    @Override
    public String modernOnly() {
        return "The mace is a 1.21 weapon. A 1.8 server has no smash attack.";
    }

    @Override
    public String warning() {
        if (mc.player == null) return null;
        if (mc.player.isSprinting() && !dropSprint.get()) {
            return "You are sprinting, so the smash will not crit. Stop sprinting before you fall or enable Drop sprint.";
        }
        return null;
    }

    @Override
    protected void onEnable() {
        reset();
        InputLock.release(this);
    }

    @Override
    protected void onDisable() {
        if (forwardDropped) giveForwardBack();
        if (sprintPressed) giveSprintBack();
        sprintPressed = false;
        if (jumpStage != 0) giveJumpBack();
        if (jumpOwed) {
            jumpOwed = false;
            if (mc.gui.screen() == null && !BlockClutch.holdsMovementKeys()) {
                mc.options.keyJump.setDown(InputSim.heldPhysically(mc.options.keyJump));
            }
        }
        if (mc.player != null) {
            reEquip(true); // no tick is left for a right-click and the slot after it
            if (originalSlot >= 0 && swapBack.get() && InputSim.selectedSlot() == maceSlot) {
                InputSim.returnSlot(originalSlot); // switching off mid-run still gives the slot back
            }
        }
        releaseAim();
        reset();
        InputLock.release(this);
    }

    private void reset() {
        stage = Stage.IDLE;
        stageTicks = 0;
        target = null;
        originalSlot = -1;
        maceSlot = -1;
        wait = 0;
        smashedThisFall = false;
        serverFall = 0;
        serverTrack.reset();
        attackQueued = false;
        holding = false;
        chain = false;
        overTicks = 0;
        releaseWait = 0;
        smashWait = 0;
        elytraSlot = -1;
        pickAfterWear = -1;
        wearPending = false;
        woreFrom = wearBackTo = -1;
        releaseRefused = false;
        why = null;
        gaveUp = null;
        aimFrom = 0;
        haveAim = false;
        aimTicks = 0;
        swungAt = null;
        lastHitOn = null; // or the entity, and the world it was in, stays in memory after you leave
        swingTicks = 0;
        swingTries = 0;
        sprintDrops = 0;
        pick = null;
        pickTick = -1;
        committed = false;
        looks.clear();
        faced.clear();
        floorTick = -1;
        glideWanted = false;
        glideAfter = null;
    }

    @Override
    public String suffix() {
        if (why != null) return why; // a reason (no mace, charge, out of reach) is the useful state
        if (target == null || !target.isAlive() || mc.player == null) return null;
        return String.format(Locale.ROOT, "%s · ~%.0f dmg", target.getName().getString(), damage());
    }

    @Override
    public void onPreTick() {
        attackQueued = false; // a click from last tick that the game never stepped is not this tick's
        // forward let go of last tick for a hit expected on this one: it comes back at the end of this pre-tick, before
        // the game reads the movement keys, unless the hit is still a tick away and the drop is held for one more
        boolean dropped = forwardDropped;
        forwardDropped = false;
        boolean ran = sprintPressed;
        sprintPressed = false;
        try {
            tickBody(dropped);
            reGlide(); // after the smash's own decisions, so it knows whether another smash is coming
            traceChanges();
        } finally {
            if (dropped && !forwardDropped) giveForwardBack();
            if (ran && !sprintPressed) giveSprintBack();
        }
    }

    private void tickBody(boolean dropped) {
        holdingDrop = dropped;
        ahead = null; // this tick's own, when the aim asks for it
        if (mc.player == null || mc.level == null) {
            releaseAim();
            reset();
            InputLock.release(this);
            return;
        }
        if (life.renewed(mc.player)) lastHitOn = null;
        updateServerFall();
        stageTicks++;
        wearElytra();
        if (rising() && spearInHand()) releaseAim(); // a Lunge goes where you look: the rise is the player's with a spear out
        // A smash resets the fall: the next one needs a new drop. A missed click doesn't reset it, so this stays set
        // until checkSwing() finds the server never answered it. After a Wind Burst the new drop starts with the burst
        // throwing you up, which shows as upward motion: the client only clamps its fall distance (1.21.9+) instead of
        // zeroing it, so that has to count as a new fall too.
        if (mc.player.onGround() || serverFall <= 0.5 || mc.player.getDeltaMovement().y > 0) {
            if (mc.player.getDeltaMovement().y > 0) serverFall = 0; // a rise spends the fall; the server resets it too
            smashedThisFall = false;
            gaveUp = null; // a new fall: a flick away in the last one doesn't carry over
            // and its own swings, so a miss last time can't be counted against this one. With the wings still off, the
            // answer decides whether they go back on, and you often land before it is here
            if (elytraSlot < 0) swungAt = null;
            swingTries = 0;
            sprintDrops = 0;
            committed = false; // a new fall earns its own turn
        }
        watchLooks();
        if (!mc.player.isFallFlying()) releaseRefused = false; // a glide that ended is a fresh chance
        if (mc.player.isFallFlying() && !wasGliding) glideNo++; // a new glide: Release early's jitter is rolled again
        wasGliding = mc.player.isFallFlying();
        checkSwing(); // the server's word on the last swing, before anything new goes out
        switch (stage) {
            case IDLE -> idle();
            case SWAPPED -> swapped();
            case HIT -> hit();
            case BACK -> back();
            case RELEASE -> releasing();
        }
    }

    /** Waits for a fall and someone in range, then takes the mace and swings. */
    private void idle() {
        // a glide is the player's: another module turning the camera doesn't stand this one down, the chest swap does not need it
        if (!(mc.player.isFallFlying() ? freeForDive() : available())) return;
        if (elytraSlot >= 0) reEquip(); // retried until it works, on the ground too
        if (holding) {
            if (!maceStillOut()) {
                resetHands(); // the player picked another slot after the smash: nothing to give back
                return;
            }
            Player p = mc.player;
            if (p.isFallFlying() || p.getAbilities().flying || p.hasEffect(MobEffects.SLOW_FALLING)) {
                endHold(); // no smash can come from here: hand the slot back
                return;
            }
            overTicks = p.onGround() ? overTicks + 1 : 0;
            if (overTicks > holdTicks()) {
                endHold(); // the run is over: put the old slot back
                return;
            }
        }
        if (smashedThisFall) {
            why = null;
            releaseAim();
            return;
        }
        if (mc.player.isFallFlying()) {
            releaseAim(); // you fly the dive: the module keeps off the camera until the wings are off
            if (!elytra.get()) {
                why = "gliding";
                return;
            }
            // a scan, not a turn: with Aim off the player still gets the wings timed, they just fly it themselves
            LivingEntity t = chooseVisible(elytraRange.get(), true);
            if (t == null) return; // nothing to take the wings off for; the dive is still yours
            setTarget(t);
            dive(t);
            return;
        }
        LivingEntity t = chooseTarget(aim.get() && mayAim() ? aimRange.get() : range.get());
        if (t == null) return;
        setTarget(t);
        // the camera is only taken when a smash is really coming: everywhere else a crosshair already on them still
        // gets the click, but nothing is turned
        boolean needed = aim.get() && mayAim() && aimNeeded(t);
        if (!swapOnHit.get() && earlySwapWanted(t)) {
            swapEarly(); // the mace comes out early in the fall; the turn starts on this tick, not the next
            if (needed) steer(t, prediction.get()); // the click waits for the swap, but the aim does not
            return;
        }
        boolean on = needed ? steer(t, prediction.get()) : holdOff(t);
        boolean ready = smashReady();
        if (!(ready && on && canReach(t))) {
            // not this tick: if it lines up on the next one, end the sprint now so that hit is a crit
            readySprint(t);
            if (ready && on) why = "out of reach"; // the aim can be on them before they are close enough to hit
            return;
        }
        if (AutoStunSlam.handles(t)) {
            why = "stun slam"; // their shield would eat the smash: Auto Stun Slam's axe goes first, then its mace
            return;
        }
        if (ShieldNuker.handles(t)) {
            why = "shield nuker"; // its bursts break the shield; the smash is this module's again once it is down
            return;
        }
        int mace = findMace();
        if (mace < 0) {
            why = autoSwitch.get() ? "no mace in hotbar" : "hold a mace";
            return;
        }
        boolean inHand = InputSim.selectedSlot() == mace;
        if (!inHand && !autoSwitch.get()) {
            why = "hold a mace";
            return;
        }
        if (spearFor(t, mace) >= 0 && plainLater(t)) {
            // only the spear's pick has them now, but the fall brings them into the plain reach in a tick or two: the
            // smash waits for it, with more fall behind it and nothing riding on the spear's extra reach
            readySprint(t);
            why = "closing in";
            return;
        }
        if (inHand || swapOnHit.get()) {
            swing(mace); // in hand already, or picked by its key in this same input step
            return;
        }
        maceSlot = mace;
        if (!InputLock.tryClaim(this)) {
            why = hands();
            return;
        }
        originalSlot = InputSim.selectedSlot();
        InputSim.selectSlot(maceSlot);
        why = null;
        stage(Stage.SWAPPED); // the hit goes out next tick, once the server has the mace in hand
    }

    /** The tick after the swap: checks the mace really is in hand, then swings at the same target. */
    private void swapped() {
        if (InputLock.lost(this)) {
            resetHands();
            return;
        }
        if (!available()) {
            finish(); // a screen, an item in use or another module's hands: don't spend the click
            return;
        }
        if (InputSim.selectedSlot() != maceSlot || !isMace(mc.player.getMainHandItem())) {
            finish(); // the swap didn't happen (or the mace is gone)
            return;
        }
        if (!smashReady()) {
            finish(); // landed first: nothing to smash
            return;
        }
        if (target == null || !allowed(target) || !canReach(target)) {
            finish(); // they are gone, out of sight, or out of reach by the time the click lands
            return;
        }
        if (!steer(target, prediction.get())) { // keep turning onto them, with the same lead as every other click
            if (!aim.get()) {
                finish(); // the crosshair isn't on them and the module isn't the one aiming
                return;
            }
            if (stageTicks <= 12) return;
            finish();
            return;
        }
        if (((dev.erebus.client.mixin.MinecraftAccess) mc).erebus$missTime() > 0) {
            // the game drops an attack click during its miss cooldown: keep the mace out and the turn running, wait
            why = "attack cooldown";
            return;
        }
        if (charge() * 100 < minCharge.get()) {
            why = String.format(Locale.ROOT, "charge %.0f%%", charge() * 100);
            // keep the mace out while the fall lasts: swapping back and forth would cost the hit
            return;
        }
        if (!attackBound()) {
            why = "attack key unbound";
            finish();
            return;
        }
        if (!clickClear() || hurtCooldown(target)) return;
        int spear = spearFor(target, maceSlot);
        if (spear >= 0 && plainLater(target)) {
            why = "closing in"; // the plain reach is a tick or two away: the mace is out, the click waits for it
            return;
        }
        if (spear >= 0) {
            // the spear for this tick's pick, the mace back by its key before the click (see SpearSwap)
            InputSim.scrollTo(spear);
            InputSim.selectSlot(maceSlot);
            SpearSwap.noteSwap();
        }
        InputSim.click(mc.options.keyAttack);
        smashedThisFall = true;
        swingSent(target);
        chain = chaining();
        holding = chain;
        why = null;
        stage(Stage.HIT);
        wait = swapBackTicks();
    }

    /**
     * Clicks attack for the smash, then holds the hands until the old slot goes back. With the mace elsewhere in the
     * hotbar its number key is pressed first, in this same input step: the game handles hotbar keys before the attack
     * and sends the slot ahead of the attack packet, so the hit lands with the mace while the server still reads the
     * attack charge and damage of the item that was in hand. The charge gate is that item's bar for the same reason.
     */
    private void swing(int mace) {
        int spear = spearFor(target, mace); // only when the item in hand can't pick them and a spear can
        boolean picking = InputSim.selectedSlot() != mace || spear >= 0;
        if (charge() * 100 < minCharge.get()) {
            why = String.format(Locale.ROOT, "charge %.0f%%", charge() * 100);
            return; // wait out the bar instead of spending an uncharged hit
        }
        if (!attackBound()) {
            why = "attack key unbound"; // checked before the slot key, so a click that can't go out doesn't leave the mace in hand
            return;
        }
        if (!free()) return; // the click gate: the game's miss cooldown, a screen, or another module's hands
        if (!clickClear() || target != null && hurtCooldown(target)) return;
        if (!InputLock.tryClaim(this)) {
            why = hands();
            return;
        }
        if (picking) {
            // an early swap already noted the slot to give back; a mace already in hand has none to give back
            if (originalSlot < 0 && InputSim.selectedSlot() != mace) originalSlot = InputSim.selectedSlot();
            if (spear >= 0) {
                // Spear Swap: the spear is in hand for this tick's pick (the wheel's way, before it), the mace's key
                // and the click come after it in the same input step, so the mace hits whoever the spear's pick found
                InputSim.scrollTo(spear);
                SpearSwap.noteSwap();
            }
            InputSim.selectSlot(mace);
        }
        maceSlot = mace;
        InputSim.click(mc.options.keyAttack);
        smashedThisFall = true;
        swingSent(target);
        chain = chaining();
        holding = chain; // with the mace held between falls, a Wind Burst hit is followed by the next fall on it
        why = null;
        stage(Stage.HIT);
        wait = originalSlot >= 0 ? swapBackTicks() : 1;
    }

    /**
     * Whether {@code t} is in the part of the hurt cooldown where this smash would do nothing
     * ({@link MaceMath#landsThroughCooldown}). Our own last hit counts for a second at most: the hurt animation lasts
     * half that, and a later one is someone else's.
     */
    private boolean hurtCooldown(LivingEntity t) {
        double last = t == lastHitOn && mc.player.tickCount - lastHitTick <= 20 ? lastHitDamage : 0;
        if (MaceMath.landsThroughCooldown(t.hurtTime, damage(), last)) return false;
        why = "hurt cooldown";
        return true;
    }

    /**
     * Whether one more attack click this tick would be the game's own: no click is already queued (a queued one is
     * stepped first, and an air click sets the miss cooldown that eats the next). Without this the module records a
     * swing the game never makes and spends the fall's one hit on it.
     */
    private boolean clickClear() {
        if (((KeyMappingAccess) mc.options.keyAttack).erebus$clickCount() > 0 || InputSim.simulatedAttacks() > 0) {
            why = "click queued";
            return false;
        }
        return true;
    }

    /** Whether the attack key has a binding, so a click queued on it will really go out. */
    private static boolean attackBound() {
        var key = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.getBoundKeyOf(mc.options.keyAttack);
        return key != null && !key.equals(com.mojang.blaze3d.platform.InputConstants.UNKNOWN);
    }

    /**
     * Whether this hit is followed by another on the same mace: Wind Burst throws you up into the next fall. Only when
     * the mace stays out between falls (Swap on the hit off): swapped in on the hit, the slot goes back after every
     * smash instead, so the item you hold recharges during the bounce and the next smash has its charge again.
     */
    private boolean chaining() {
        if (swapOnHit.get() || originalSlot < 0 || maceSlot < 0) return false;
        return enchantmentLevel(Enchantments.WIND_BURST, mc.player.getInventory().getItem(maceSlot)) > 0;
    }

    /** Notes a swing the server has not answered yet, and counts it against this fall's allowance. */
    private void swingSent(LivingEntity t) {
        releaseAim(); // the click ends this turn: the camera goes back before a bounce can carry it on
        statSwings++;
        if (trace.on()) trace.add(String.format(Locale.ROOT, "swing at %s: fell %.1f, %.1f away, ~%.0f damage", t.getName().getString(),
                mc.player.fallDistance, mc.player.distanceTo(t), damage()));
        attackQueued = true;
        swungAt = t;
        lastHitOn = t;
        lastHitDamage = damage();
        lastHitTick = mc.player.tickCount;
        swungHealth = t.getHealth();
        swungHurt = t.hurtTime;
        swingTicks = 0;
        swingTries++;
    }

    /**
     * Reads the server's answer to the last swing. A drop in their health is that answer; with none after the grace
     * (their ping plus a few ticks) the swing was a whiff, and it stops counting as this fall's one so that one more
     * try can go out while the fall lasts. Two swings is the limit: a stream of them while you drop is exactly what
     * the one-per-fall rule is there to stop.
     */
    private void checkSwing() {
        if (swungAt == null) return;
        swingTicks++;
        boolean gone = !swungAt.isAlive() || swungAt.isRemoved(); // nothing left to hit: the swing is settled
        boolean answered = MaceTiming.answered(gone, swungHealth, swungAt.getHealth(), swungHurt, swungAt.hurtTime,
                swingTicks);
        int grace = MaceTiming.grace(rawPingTicks());
        if (MaceTiming.mayRetry(answered, swingTries, swingTicks, grace)) {
            statWhiffs++;
            trace.add("no answer to the swing after " + swingTicks + " ticks: one more try this fall");
            smashedThisFall = false; // no health drop and no hurt flash: one more go, while the fall lasts
            swungAt = null;
        } else if (answered || swingTicks > grace) {
            if (answered) {
                smashLanded = true;
                serverFall = 0; // the smash reset the server's fall: a continued drop starts a new one
                statLanded++;
                double lost = Math.max(0, swungHealth - swungAt.getHealth());
                statDamage += lost;
                trace.add(String.format(Locale.ROOT, "hit landed after %d ticks: %.1f health lost", swingTicks, lost));
            } else {
                statWhiffs++;
                trace.add("no answer to the swing after " + swingTicks + " ticks");
            }
            swungAt = null;
        }
    }

    /** Whether crystals follow the smash that just went out: no Wind Burst, and Crystal Aura is ready for them. */
    private boolean handsToCrystals() {
        if (maceSlot < 0 || !CrystalAura.followsHits()) return false;
        return enchantmentLevel(Enchantments.WIND_BURST, mc.player.getInventory().getItem(maceSlot)) <= 0;
    }

    /** The ticks this run waits before the old slot goes back: a new draw every hit, so it isn't the same tick each time. */
    private int swapBackTicks() {
        // the crystals after a smash race the time the opponent is in the air: their block has to be down before the
        // throw carries the opponent in front of it, so the hands are free on the very next tick
        if (handsToCrystals()) return 1;
        return Jitter.ticks(MaceTiming.swapBack(backDelay.lowInt(), backDelay.highInt(), ThreadLocalRandom.current().nextDouble()));
    }

    /** The tick after the hit: a chain stays on the mace for the fall the burst gives; anything else gives the slot back. */
    private void hit() {
        if (--wait > 0) return;
        if (holding && !mc.player.onGround() && maceStillOut()) {
            // the burst threw you back up: keep the mace and smash again on the way down
            stage(Stage.IDLE);
            target = null;
            why = null;
            haveAim = false;
            overTicks = 0;
            InputLock.release(this);
            return;
        }
        finish();
    }

    /** Whether the mace this module took out is still the one in hand. */
    private boolean maceStillOut() {
        return InputSim.selectedSlot() == maceSlot && isMace(mc.player.getMainHandItem());
    }

    /** How long the mace may stay out once the run is over: a chain waits a little longer, for another jump. */
    private int holdTicks() {
        return chain ? 12 : 5;
    }

    /** The run between smashes is over: give the slot back (when this module took one) and go idle. */
    private void endHold() {
        holding = false;
        chain = false;
        finish();
    }

    /**
     * Whether to take the mace out now, early in the fall, so it is in hand and charging when the fall is long enough
     * to smash instead of being picked on the tick before the click. The rise stays the player's: a spear's Lunge goes
     * where they look, so the swap waits for the first falling tick.
     */
    private boolean earlySwapWanted(LivingEntity t) {
        if (!autoSwitch.get() || holding || t == null) return false;
        Player p = mc.player;
        if (p.getDeltaMovement().y > 0 || p.fallDistance < 0.15) return false; // still rising: the player's aim
        if (!MaceMath.possible(p.onGround(), p.isFallFlying(), p.hasEffect(MobEffects.SLOW_FALLING), p.getAbilities().flying)) {
            return false;
        }
        int slot = findMace();
        if (slot < 0) {
            why = "no mace in hotbar";
            return false;
        }
        if (slot == InputSim.selectedSlot()) return false; // already in hand: nothing to swap
        return contact(t, COMMITTED_TICKS) != null; // a drop that never reaches them doesn't need the mace out
    }

    /** Takes the mace out early; the hit is left for the tick the fall is long enough. */
    private void swapEarly() {
        int slot = findMace();
        if (slot < 0) {
            why = "no mace in hotbar";
            return;
        }
        if (!InputLock.tryClaim(this)) {
            why = hands();
            return;
        }
        originalSlot = InputSim.selectedSlot();
        maceSlot = slot;
        chain = false;
        holding = true;
        overTicks = 0;
        InputSim.selectSlot(slot);
        InputLock.release(this);
        why = null;
    }

    // =====================================================================================================
    // Elytra mace: the dive, the moment the wings come off, and the hit after it
    // =====================================================================================================

    /**
     * The glide towards someone from here on ({@link Glide}), for when the wings have to come off. The eye is where it
     * will be once the glide is over: standing height above the feet, not the glide's 0.4, since every tick that can
     * be the hit comes after the glide and the hit looks from there.
     */
    private Glide glideAt(LivingEntity t) {
        double eyeHeight = mc.player.getDimensions(Pose.STANDING).eyeHeight();
        return new Glide(mc.player.position().add(0, eyeHeight, 0), mc.player.getDeltaMovement(), serverFall,
                mc.player.getLookAngle(), rocketBurning(), aim.get(), eyeHeight,
                MaceAim.lead(t.getBoundingBox(), velocity(t), prediction.get()), velocity(t), targetFloor(t), reach(),
                Math.max(MaceMath.MIN_FALL + 0.01, minFall.get()), ground() + eyeHeight, resets(eyeHeight));
    }

    /** Glides seen so far, and whether the last tick was one: the key Release early's jitter is held by. */
    private int glideNo;
    private boolean wasGliding;
    private final Jitter.Held releaseRoll = new Jitter.Held();

    /** Ticks a glide still lasts after the wing swap goes out: the server's answer, plus Release early's margin. */
    private int glideTicks() {
        // Release early with the sub-tick jitter, held for the whole glide so the plan doesn't flicker tick to tick
        return pingTicks() + 1 + releaseRoll.ticks(releaseEarly.intValue(), glideNo);
    }

    /**
     * The top of the first block under the player, where the feet will land: a long way down when there is nothing
     * below. The fall ends when the feet meet it, not the eye, so a projection of the eye has to stop an eye height
     * above it: down to the block itself, an ordinary jump beside someone looks like a smash. Worked out once a tick.
     */
    /** {@link #targetFloor}'s answer for this tick, so the several projections in a tick search once. */
    private LivingEntity floorFor;
    private int floorForTick = -1;
    private double targetFloorY;

    /** One tick of the fall the server has ({@link ServerFall}). */
    private void updateServerFall() {
        serverFall = serverTrack.update(mc.player, serverFall, keyPush());
    }

    /**
     * Where your feet land: your whole box dropped onto whatever it meets (a line from the middle of your feet missed
     * the edge of a ledge or a wall top your side lands on), or the top of lava on the way, which halves the fall every
     * tick you are in it. Water is no floor here but a reset ({@link ServerFall#resets}).
     */
    private double ground() {
        if (floorTick == mc.player.tickCount) return floorY;
        double reachDown = 96;
        AABB box = mc.player.getBoundingBox();
        Vec3 drop = Entity.collideBoundingBox(mc.player, new Vec3(0, -reachDown, 0), box, mc.level, List.of());
        floorY = box.minY + drop.y;
        Vec3 feet = mc.player.position().add(0, 0.01, 0);
        BlockHitResult fluid = mc.level.clip(new ClipContext(feet, feet.add(0, -reachDown, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, mc.player));
        if (fluid.getType() == HitResult.Type.BLOCK && mc.level.getFluidState(fluid.getBlockPos()).is(FluidTags.LAVA)) {
            floorY = Math.max(floorY, fluid.getLocation().y);
        }
        floorTick = mc.player.tickCount;
        return floorY;
    }

    /**
     * What resets the fall along a projected path ({@link ServerFall#resets}), for {@link DiveMath#solve}: asked at
     * every tick of it, from the feet {@code eyeHeight} under the projected eye.
     */
    private static DiveMath.Resets resets(double eyeHeight) {
        return (eye, next) -> ServerFall.resets(mc.player, eye.subtract(0, eyeHeight, 0), next);
    }

    /**
     * Whether a firework rocket is pushing the player along their view. The game fixes a used rocket to the glider and
     * moves it with them, so the one that is fixed to this player (or fixed and not yet resolved, right beside them)
     * is theirs. It only pushes while gliding.
     */
    private boolean rocketBurning() {
        Player p = mc.player;
        if (!p.isFallFlying()) return false;
        for (FireworkRocketEntity r : mc.level.getEntitiesOfClass(FireworkRocketEntity.class, p.getBoundingBox().inflate(3))) {
            FireworkRocketAccess rocket = (FireworkRocketAccess) r;
            if (!rocket.erebus$attached()) continue;
            LivingEntity on = rocket.erebus$attachedTo();
            if (on == null || on == p) return true;
        }
        return false;
    }

    /** While gliding: takes the elytra off once the fall after it lands the hit in time. Never turns the camera. */
    private void dive(LivingEntity t) {
        if (!autoUnequip.get()) {
            why = "gliding"; // the wings are yours to end
            return;
        }
        if (releaseRefused) {
            why = "glide won't end"; // swapping again every tick would just burn the fall
            return;
        }
        // the wing swap takes a round trip to reach the server, and until then you go on gliding
        int budget = glideTicks();
        Glide glide = glideAt(t);
        DiveMath.Hit hit = glide.hit(budget);
        if (hit == null) {
            why = "no way in";
            return;
        }
        int mace = isMace(mc.player.getMainHandItem()) ? InputSim.selectedSlot()
                : autoSwitch.get() ? findMace() : -1;
        if (mace < 0) {
            why = autoSwitch.get() ? "no mace in hotbar" : "hold a mace";
            return;
        }
        if (!glide.release(budget)) {
            why = String.format(Locale.ROOT, "dive %dt", hit.ticks());
            return;
        }
        int slot = ChestSwap.slotFor(mc.player, mace, reEquip.get());
        if (slot < 0) {
            why = "no chestplate";
            return;
        }
        if (!InputLock.tryClaim(this)) {
            why = hands();
            return;
        }
        if (ChestSwap.wornByUse(mc.player.getInventory().getItem(slot)) && ChestSwap.useClear(mc.player)
                && !InputSim.clickOrSlotQueued()) {
            // the right-click players take the wings off with. Grim flags the inventory click below as MultiActionsC
            // while you sprint, sneak or hold a movement key, as you nearly always do in a dive, and drops it: the
            // wings stayed on, you glided on past and the hit missed
            int before = InputSim.selectedSlot();
            if (before != mace) originalSlot = before;
            if (!ChestSwap.wear(slot)) {
                why = "inventory busy";
                if (InputSim.selectedSlot() == slot) InputSim.selectSlot(before);
                originalSlot = -1;
                InputLock.release(this);
                return;
            }
            // the elytra is in hand now: the mace on the next tick, or with Swap on the hit what was held
            pickAfterWear = swapOnHit.get() && before != mace ? before : mace;
            maceSlot = mace;
        } else if (InputSim.selectedSlot() != mace && !swapOnHit.get()) {
            // in hand before the wings come off: the glide ends and the click can go out on the same answered tick.
            // Swapped in on the hit, it stays where it is: the item in hand keeps its charge for the smash
            originalSlot = InputSim.selectedSlot();
            maceSlot = mace;
            InputSim.selectSlot(mace);
        } else {
            maceSlot = mace;
        }
        if (pickAfterWear < 0 && !ChestSwap.swap(mc.player, slot)) {
            why = "inventory busy";
            // the swap never happened: hand back the slot the mace was picked from rather than leaving it out
            if (originalSlot >= 0 && InputSim.selectedSlot() == maceSlot) InputSim.selectSlot(originalSlot);
            originalSlot = -1;
            maceSlot = -1;
            InputLock.release(this);
            return;
        }
        maceSlot = mace;
        elytraSlot = slot;
        smashLanded = false;
        releaseWait = 20;
        smashWait = 15;
        why = "dropping in";
        statDives++;
        trace.add("wings off for a dive" + (target != null ? " at " + target.getName().getString() : ""));
        stage(Stage.RELEASE);
    }

    /**
     * Waits for the game to agree the glide is over (the server ends it, so the client's flag arrives a ping later),
     * then aims and hits. Never clicks while the flag still says gliding: that hit would be a plain one and would
     * waste the dive's fall.
     */
    private void releasing() {
        if (mc.player == null) {
            resetHands();
            return;
        }
        if (InputLock.lost(this) || Freecam.active() != null || mc.player.isSpectator() || mc.player.isDeadOrDying()) {
            resetHands(); // something took the hands or the world: don't spend the click blind
            return;
        }
        if (stageTicks > 60) {
            why = "missed";
            finish(); // a release that never turns into a hit must not hold the hands until the ground
            return;
        }
        if (pickAfterWear >= 0 && !InputSim.clickOrSlotQueued()) {
            // the tick after the right-click: the wings are off, and the mace comes out while the glide ends
            if (InputSim.selectedSlot() == elytraSlot) InputSim.selectSlot(pickAfterWear);
            pickAfterWear = -1;
        }
        boolean looking = mc.gui.screen() == null && mc.mouseHandler.isMouseGrabbed();
        if (mc.player.isFallFlying()) {
            // the wings are already off and the server ends the glide within a tick or two: the smash is committed, and
            // at rocket speed those ticks are most of the time there is to turn, so the turn starts now. It also bends
            // the last of the glide (and a burning rocket's push) towards them. The click still waits for the glide to end
            if (looking && target != null && aim.get() && !mc.player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) {
                steerDive(target);
            }
            if (mc.player.onGround()) {
                why = "landed";
                finish();
            } else if (--releaseWait <= 0) {
                releaseRefused = true;
                why = "glide won't end";
                finish();
            }
            return;
        }
        if (mc.player.onGround() || mc.player.isInWater() || mc.player.isInLava()) {
            why = "landed";
            finish();
            return;
        }
        if (!looking || mc.player.isUsingItem()) {
            return; // the fall is still on; the click waits for the hands
        }
        if (mc.player.hasEffect(MobEffects.SLOW_FALLING) || mc.player.getAbilities().flying) {
            why = mc.player.hasEffect(MobEffects.SLOW_FALLING) ? "slow falling" : "flying";
            finish(); // no fall can build from here: don't keep the elytra off for nothing
            return;
        }
        if (!smashReady()) {
            if (--smashWait <= 0) {
                why = "no fall";
                finish();
                return;
            }
            if (target != null) {
                steerDive(target);
                readySprint(target);
            }
            return; // released a little early: the fall still has to build
        }
        if (target == null || !allowed(target)) {
            why = "target gone";
            finish();
            return;
        }
        boolean on = steerDive(target);
        readySprint(target);
        if (!on) return;
        if (!canReach(target)) {
            why = String.format(Locale.ROOT, "closing %.1f", reachTo(target));
            return; // the fall is still carrying us in: the release was timed a few ticks early on purpose
        }
        int slot = isMace(mc.player.getMainHandItem()) ? InputSim.selectedSlot()
                : autoSwitch.get() ? findMace() : -1;
        if (slot < 0) {
            why = autoSwitch.get() ? "no mace in hotbar" : "hold a mace";
            finish();
            return;
        }
        if (InputSim.selectedSlot() != slot && !swapOnHit.get()) {
            originalSlot = InputSim.selectedSlot();
            maceSlot = slot;
            InputSim.selectSlot(slot);
            stage(Stage.SWAPPED); // the hit goes out next tick, with the mace in hand
            return;
        }
        if (!attackBound()) {
            why = "attack key unbound";
            finish();
            return;
        }
        swing(slot); // a bar still charging waits here, for the ticks the fall still gives
    }

    /**
     * The turn for the end of a dive. A rocket dive passes the target in two or three ticks, most of it straight
     * over them, so the view they need swings fast; turning to where they are now always lags behind. This turns to
     * the view of the projected hit instead: from where the eye will be on the first tick they are in reach to where
     * their box will be then, while they are still ahead rather than underneath. It takes the glide to be over by the
     * next tick: the server's answer can come any tick now, and every later chance is further past them, so the
     * earliest one is the one to be ready for. With no hit projected, or the hit on the next tick, it is the ordinary
     * turn for the next tick's pick. Both look from the standing eye: the glide's eye is 1.2 blocks lower, and the
     * only pick that can send the smash is the first one after the glide.
     *
     * <p>As long as that hit is more than {@link #GLIDE_AIM} ticks off, the last of the glide is still to be flown,
     * and it goes where the view goes: straight at them. Turned to a hit nearly above them instead, the view swings
     * round to any side, and a rocket's last pushes carry you off to it.
     */
    private boolean steerDive(LivingEntity t) {
        double eyeHeight = mc.player.getDimensions(Pose.STANDING).eyeHeight();
        AABB box = MaceAim.lead(t.getBoundingBox(), velocity(t), prediction.get());
        DiveMath.Hit hit = DiveMath.solve(mc.player.position().add(0, eyeHeight, 0), mc.player.getDeltaMovement(),
                mc.player.fallDistance, box, velocity(t), reach(),
                Math.max(MaceMath.MIN_FALL + 0.01, minFall.get()), ground() + eyeHeight, 20, 0, null, targetFloor(t),
                Vec3.ZERO, resets(eyeHeight));
        if (mc.player.isFallFlying() && (hit == null || hit.ticks() > GLIDE_AIM)) {
            return steer(t, 0, nextEye(), nextBox(t), true, DIVE_TURN);
        }
        if (hit == null || hit.ticks() <= 1) {
            Vec3 next = mc.player.position().add(mc.player.getDeltaMovement()).add(0, eyeHeight, 0);
            return steer(t, prediction.get(), next, nextBox(t), true, DIVE_TURN);
        }
        return steer(t, prediction.get(), hit.eye(), hit.box(), true, DIVE_TURN);
    }

    /** Whether a smash that lands leaves the chestplate on: CPvP Tweaks is on, and no Wind Burst throws you up. */
    private boolean keepsChestplate(ItemStack chest) {
        CPvPTweaks tweaks = Erebus.modules().get(CPvPTweaks.class);
        int slot = maceSlot >= 0 ? maceSlot : findMace();
        int burst = slot < 0 ? 0 : enchantmentLevel(Enchantments.WIND_BURST, mc.player.getInventory().getItem(slot));
        return SmashPlan.keepsChestplate(tweaks != null && tweaks.isEnabled(), ChestSwap.chestplate(chest), burst);
    }

    /** Puts the elytra back on when this module took it off and the player is airborne without it. */
    private void reEquip() {
        reEquip(false);
    }

    /**
     * {@link #reEquip()}; {@code leaving} when the module is being switched off and has no later tick, so the
     * inventory click goes at once instead of the right-click.
     */
    private void reEquip(boolean leaving) {
        if (elytraSlot < 0 || mc.player == null) return;
        if (!reEquip.get()) {
            elytraSlot = -1; // the setting was turned off mid-run: leave their chest alone
            return;
        }
        ItemStack chest = mc.player.getItemBySlot(EquipmentSlot.CHEST);
        if (!leaving && keepsChestplate(chest)) {
            if (swungAt != null) return; // the smash isn't answered yet: a miss still wants the wings
            if (smashLanded) {
                elytraSlot = -1; // the crystals come next, and the chestplate is armor for them
                return;
            }
        }
        if (InputLock.heldByOther(this)) return;
        if (chest.is(Items.ELYTRA)) {
            elytraSlot = -1; // already on
            return;
        }
        if (!mc.player.getInventory().getItem(elytraSlot).is(Items.ELYTRA)) {
            elytraSlot = -1; // it moved: the player's inventory is theirs again
            return;
        }
        if (!leaving) {
            // by a right-click, as the chestplate went on. It waits for the start of a tick (wearElytra): the swap back
            // that often follows this in the same tick would press a second number key before the use key is read
            wearPending = true;
            return;
        }
        if (ChestSwap.swap(mc.player, elytraSlot)) worn();
    }

    /**
     * Puts the elytra back on by a right-click from its hotbar slot, at the start of a tick with no other slot change
     * queued, and picks the slot held before again on the tick after. Something under the crosshair that takes
     * right-clicks (a door, a villager) leaves only the inventory click.
     */
    private void wearElytra() {
        if (wearBackTo >= 0) {
            if (InputSim.selectedSlot() == woreFrom && !InputSim.clickOrSlotQueued()) InputSim.selectSlot(wearBackTo);
            woreFrom = wearBackTo = -1;
            return;
        }
        if (!wearPending) return;
        if (elytraSlot < 0 || !reEquip.get() || mc.player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)
                || !mc.player.getInventory().getItem(elytraSlot).is(Items.ELYTRA)) {
            wearPending = false; // on already, turned off, or moved: the player's inventory is theirs again
            elytraSlot = -1;
            return;
        }
        // dead, the click would go to the world you are leaving: Grim took one as a block placed against air
        if (InputLock.heldByOther(this) || mc.gui.screen() != null || mc.player.isDeadOrDying()
                || InputSim.clickOrSlotQueued()) {
            return;
        }
        wearPending = false; // asked for again by reEquip until it is on
        if (!ChestSwap.useClear(mc.player)) {
            if (ChestSwap.swap(mc.player, elytraSlot)) worn();
            return;
        }
        int before = InputSim.selectedSlot();
        int from = elytraSlot;
        if (!ChestSwap.wear(from)) return;
        if (before != from) {
            woreFrom = from;
            wearBackTo = before;
        }
        worn();
    }

    /** The elytra is back on. */
    private void worn() {
        elytraSlot = -1;
        if (!mc.player.onGround() || mc.player.getDeltaMovement().y > 0.5) {
            // back on in the air (or being thrown into it: a Wind Burst smash from just over the ground launches you
            // before the ground flag clears): the glide itself needs a fresh jump press, which reGlide() gives
            glideWanted = true;
            glideTries = 0;
            glideTicks = 0;
            glideAfter = target != null ? target : swungAt;
        }
    }

    /**
     * Presses jump so the player glides again after the wings went back on in the air. The game starts a glide only
     * on a fresh press of jump while airborne ({@code LocalPlayer.aiStep}: jump down this tick and not the last), so
     * a held key is let go of for one tick first, then pressed for one tick, then given back as the player holds it.
     * It waits while the fall is carrying them back onto the last target (a Wind Burst bounce into a second smash) and
     * while anything else is going on, and gives up after three presses or two seconds, or once they land.
     */
    private void reGlide() {
        if (BlockClutch.holdsMovementKeys() || InputLock.heldByOther(this)) {
            // Block Clutch has the fall or another module has the hands: no jump to glide into it; a half-done press
            // is let go and remembered, not pressed again
            glideWanted = false;
            if (jumpStage != 0) {
                jumpStage = 0;
                jumpOwed = true;
                if (mc.gui.screen() == null) mc.options.keyJump.setDown(false);
            }
            return;
        }
        if (jumpOwed) {
            // give the key back once the player is down, or at once if they let it go: a fresh press in the air with
            // wings on would start a glide into the catch
            boolean physical = InputSim.heldPhysically(mc.options.keyJump);
            if (mc.gui.screen() == null && mc.player != null && (mc.player.onGround() || !physical)) {
                jumpOwed = false;
                mc.options.keyJump.setDown(physical);
            }
        }
        if (jumpStage == 2) {
            giveJumpBack(); // pressed last tick: the game has read it
            if (mc.player != null && mc.player.isFallFlying()) glideWanted = false;
            return;
        }
        Player p = mc.player;
        if (p == null || mc.level == null) {
            if (jumpStage != 0) giveJumpBack();
            glideWanted = false;
            return;
        }
        if (jumpStage == 1) {
            if (mc.gui.screen() != null) {
                giveJumpBack(); // a screen opened in between: the press would go nowhere
                return;
            }
            mc.options.keyJump.setDown(true); // let go of last tick, so this is a fresh press
            jumpStage = 2;
            return;
        }
        if (!glideWanted) return;
        boolean landed = p.onGround() && p.getDeltaMovement().y <= 0.5; // a launch leaves the ground flag set for a tick
        if (!reGlide.get() || !elytra.get() || landed || p.isFallFlying() || ++glideTicks > 40 || glideTries >= 3) {
            glideWanted = false; // gliding already, landed, or it isn't going to happen
            return;
        }
        if (p.onGround()) return; // still leaving the ground: the glide needs the air
        if (stage != Stage.IDLE || mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed()) return; // the hands are busy
        if (p.isInWater() || p.isInLava() || p.onClimbable() || p.isPassenger() || p.getAbilities().flying
                || p.hasEffect(MobEffects.LEVITATION)) {
            return; // the game wouldn't start a glide here
        }
        if (!LivingEntity.canGlideUsing(p.getItemBySlot(EquipmentSlot.CHEST), EquipmentSlot.CHEST)) return; // not on yet
        if (p.getY() - ground() < 1) return; // about to land: a glide here is just a stumble
        if (glideAfter != null && allowed(glideAfter) && contact(glideAfter, 30) != null) {
            why = "bouncing"; // the fall is bringing them back into reach: that is a second smash, not a glide
            return;
        }
        glideTries++;
        statGlides++;
        trace.add("jump pressed to glide again (try " + glideTries + ")");
        jumpWasDown = mc.options.keyJump.isDown();
        jumpPhysical = InputSim.heldPhysically(mc.options.keyJump);
        if (jumpWasDown) {
            mc.options.keyJump.setDown(false); // held since before: not a press. Let go now, press on the next tick
            jumpStage = 1;
        } else {
            mc.options.keyJump.setDown(true);
            jumpStage = 2;
        }
    }

    /** Gives jump back after a re-glide press: the player's own key, or the held state another input gave it. */
    private void giveJumpBack() {
        jumpStage = 0;
        if (mc.gui.screen() != null) return; // a screen let go of every key: the game picks them up again when it closes
        mc.options.keyJump.setDown(jumpWasDown && !jumpPhysical || InputSim.heldPhysically(mc.options.keyJump));
    }

    /** The server's answer to the wing swap, in ticks: the chest click and its answer, plus the click's own tick. */
    private int pingTicks() {
        return Math.min(10, rawPingTicks());
    }

    /** The tab list's ping in whole ticks, uncapped: the answer to a smash can be much later than a wing swap allows for. */
    private int rawPingTicks() {
        if (mc.getConnection() == null || mc.player == null) return 2;
        var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? 2 : Math.max(0, Math.round(info.getLatency() / 50f));
    }

    // =====================================================================================================
    // Aim: picking someone, leading them, and turning there like a hand rather than a turret
    // =====================================================================================================

    /** Whether the camera may be taken at all: not on the ground, not in creative flight, not in a vehicle. */
    private boolean mayAim() {
        return !mc.player.onGround() && !mc.player.getAbilities().flying && !mc.player.isPassenger();
    }

    /**
     * Whether the camera is needed for a smash on them now. Being airborne isn't enough: a jump, a rise on a wind
     * charge or a short hop never becomes a smash, and turning the view then is just in the way. So it needs a fall
     * that is on its way down, a mace to hit with, and the fall projected ({@link DiveMath}) to bring them into reach
     * with more than the smash's fall banked, soon enough that the turn needs to start now: within the ticks a turn
     * of this size takes at the turn's pace, plus any reaction time still to run. Once started, the turn keeps going
     * while the projected hit stays within {@link #COMMITTED_TICKS}; a new fall, a new target or landing ends that.
     */
    private boolean aimNeeded(LivingEntity t) {
        Player p = mc.player;
        ahead = null;
        if (rising()) {
            committed = false;
            return blocked("rising"); // the rise is yours: a jump, a wind charge or a Wind Burst bounce
        }
        if (p.isInWater() || p.isInLava() || p.onClimbable() || p.isPassenger() || p.hasEffect(MobEffects.LEVITATION)
                || !MaceMath.possible(p.onGround(), p.isFallFlying(), p.hasEffect(MobEffects.SLOW_FALLING), p.getAbilities().flying)) {
            committed = false;
            return false; // no fall to smash with
        }
        if (!(autoSwitch.get() ? findMace() >= 0 : isMace(p.getMainHandItem()))) {
            return blocked(autoSwitch.get() ? "no mace in hotbar" : "hold a mace");
        }
        if (bankedNow(t)) {
            committed = true; // the smash is on right now, on the same rules the click uses
            return true;
        }
        ahead = contact(t, COMMITTED_TICKS);
        int window = MaceTiming.aimWindow(ahead == null ? angleTo(t) : travelTo(t, ahead), turnPace(), reactionTicks());
        // carried across them, the angle grows every tick and the time in reach is a couple of ticks: start turning as
        // soon as the pass is projected, not at the last moment a still target would allow
        if (carried()) window = Math.max(window, CARRIED_TICKS);
        // a stun slam needs the crosshair on them a tick before the smash would (the axe goes first): start sooner
        if (AutoStunSlam.handles(t)) window += STUN_SLAM_LEAD;
        if (ahead == null || !committed && ahead.ticks() > window) {
            String reason = committed ? "lost them" : "no smash coming";
            committed = false;
            return blocked(reason);
        }
        committed = true;
        return true;
    }

    /** How far the mouse has to go for the crosshair to be on them when this hit is due, in degrees. */
    private double travelTo(LivingEntity target, DiveMath.Hit hit) {
        Vec3 point = MaceAim.point(hit.box(), MaceAim.heightFor(hit.box(), hit.eye()), null);
        MaceAim.View view = MaceAim.facing(hit.box(), hit.eye(), point, mc.player.getYRot(), reach(), drift(target));
        return MaceAim.travel(mc.player.getYRot(), mc.player.getXRot(), view);
    }

    /** How you move past them each tick. */
    private static Vec3 drift(LivingEntity t) {
        return mc.player.getDeltaMovement().subtract(velocity(t));
    }

    /** No turn for them: the camera goes back, and a click still goes out if the crosshair is already on them. */
    private boolean holdOff(LivingEntity t) {
        releaseAim();
        return aimedAt(t);
    }

    /**
     * When this fall would bring them into reach with a smash's fall banked, within {@code maxTicks}, or null: the
     * player's own fall from here (gravity, drag and the movement keys you hold), their movement carried on (none
     * upward while they stand on the
     * ground: a jump comes back down; in the air their own fall, down to the ground under them), down to where the feet
     * land, with a little slack on the reach.
     */
    private DiveMath.Hit contact(LivingEntity t, int maxTicks) {
        Vec3 tv = velocity(t);
        if (t.onGround()) tv = new Vec3(tv.x, 0, tv.z);
        return DiveMath.solve(mc.player.getEyePosition(1f), mc.player.getDeltaMovement(), serverFall,
                t.getBoundingBox(), tv, reach() + CONTACT_SLACK, Math.max(MaceMath.MIN_FALL + 0.01, minFall.get()),
                ground() + mc.player.getEyeHeight(), maxTicks, 0, null, targetFloor(t), keyPush(),
                resets(mc.player.getEyeHeight()));
    }

    /** What your movement keys add to your speed each tick of the fall. */
    public static Vec3 keyPush() {
        var o = mc.options;
        return DiveMath.airPush((o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0),
                (o.keyLeft.isDown() ? 1 : 0) - (o.keyRight.isDown() ? 1 : 0), mc.player.getYRot(),
                mc.player.isSprinting());
    }

    /**
     * The top of the ground under an opponent who is in the air on their own (knocked up, jumping, falling), for
     * {@link DiveMath} to bring them down onto; NaN when they stand, fly, glide, swim, climb or ride, where their
     * movement carried on is the better guess. Searched to 64 blocks under them, with their own box.
     */
    private double targetFloor(LivingEntity t) {
        if (t.onGround() || t.isFallFlying() || t.isInLiquid() || t.onClimbable() || t.isPassenger()
                || t.isNoGravity() || t instanceof Player p && p.getAbilities().flying) {
            return Double.NaN;
        }
        if (floorFor == t && floorForTick == mc.player.tickCount) return targetFloorY;
        AABB box = t.getBoundingBox();
        Vec3 drop = Entity.collideBoundingBox(t, new Vec3(0, -64, 0), box, mc.level, java.util.List.of());
        floorFor = t;
        floorForTick = mc.player.tickCount;
        targetFloorY = box.minY + drop.y;
        return targetFloorY;
    }

    /**
     * Degrees a tick the turn really covers: half its top speed, for the smooth start and the ease into the last
     * degrees. Used to start a turn early enough, so it is cautious rather than exact.
     */
    private double turnPace() {
        return profile().maxSpeed() / 20.0 * 0.5;
    }

    /** Ticks of reaction time still to run before the turn may start: none with Fast aim, which skips it in the air. */
    private int reactionTicks() {
        if (quickAim.get() && !mc.player.onGround()) return 0;
        return (int) Math.ceil(Math.max(0, aimFrom - System.currentTimeMillis()) / 50.0);
    }

    /** Notes how far each possible target is from the crosshair this tick, for {@link LookIntent}. */
    private void watchLooks() {
        if (!aim.get() && !elytra.get()) return;
        int tick = mc.player.tickCount;
        double scan = Math.max(Math.max(aimRange.get(), FAST_RANGE), elytra.get() ? elytraRange.get() : 0);
        Iterable<? extends Entity> pool = mobs.get() ? mc.level.entitiesForRendering() : mc.level.players();
        for (Entity e : pool) {
            if (!(e instanceof LivingEntity le) || le == mc.player || !allowed(le)) continue;
            if (mc.player.distanceTo(le) > scan) continue;
            double angle = angleTo(le);
            looks.see(le.getId(), angle, tick);
            if (angle <= aimFov.get() / 2) {
                faced.put(le.getId(), new Faced(tick, new MaceAim.View(mc.player.getYRot(), mc.player.getXRot())));
            }
        }
        looks.forget(tick);
        faced.values().removeIf(f -> tick - f.tick() > PASSED_TICKS || f.tick() > tick);
    }

    /** Whether the player is on the way up: a jump, a Lunge, or the Wind Burst bounce after a smash. */
    private boolean rising() {
        return mc.player.getDeltaMovement().y > 0;
    }

    /**
     * Whether they are close under your eyes: within three blocks across, with their box below yours. The aim cone is
     * measured from the look, so a target below it is always past the cone's edge, and it is the case a falling mace
     * is for. The caller still asks whether the fall projects a smash on them.
     */
    private static boolean below(LivingEntity le) {
        return MaceAim.below(le.getBoundingBox(), mc.player.getEyePosition(), mc.player.getYRot());
    }

    /**
     * Whether this fall is already long enough for a smash and they are already in reach. The forecast used to pick
     * someone looks at the ticks to come, so without this a target right under you, banked and in reach on this very
     * tick, would count as no smash coming and be skipped.
     */
    private boolean bankedNow(LivingEntity le) {
        Player p = mc.player;
        return serverFall >= minFall.get()
                && MaceMath.smash(p.onGround(), p.isFallFlying(), p.hasEffect(MobEffects.SLOW_FALLING), p.getAbilities().flying, serverFall)
                && canReach(le);
    }

    /**
     * Whether this fall is being carried sideways fast (a Lunge, a wind charge's push): then the target can be well
     * outside the aim cone and the pass through reach lasts two or three ticks. Never while gliding: that is a dive.
     */
    private boolean carried() {
        Vec3 v = mc.player.getDeltaMovement();
        return !mc.player.onGround() && !mc.player.isFallFlying() && Math.hypot(v.x, v.z) >= CARRIED_SPEED;
    }

    /** Whether a spear is in hand: its Lunge follows the aim, so the module leaves the camera alone while rising. */
    private static boolean spearInHand() {
        return WeaponMath.spear(mc.player.getMainHandItem());
    }

    /** The opponent to smash: the one under the crosshair, else the one picked while they stay fair game, else the
     *  one the player has been looking at. */
    private LivingEntity chooseTarget(double scan) {
        if (!aim.get() || !mayAim()) return crosshairTarget();
        return chooseVisible(scan, false);
    }

    /**
     * Who to go for, by where the player is looking, with no turn of the camera. Whoever the game's own pick is on
     * comes first: that is who the player is aiming at, and the pick proves the part of them under the crosshair is
     * in sight even when the head, middle and feet the scan samples are not. The exception is the sweep of this
     * module's own turn, which passes over others on its way. Otherwise each allowed opponent with any part of their
     * hitbox inside the aim cone and within {@code scan} is scored by {@link LookIntent}: the angle now, the angle over
     * the last second, distance, and (outside a glide) whether this fall can actually smash them. The current target
     * may drift a little past the cone, and is only left for someone clearly better, so the aim doesn't flick between
     * two people standing close together.
     */
    private LivingEntity chooseVisible(double scan, boolean diving) {
        LivingEntity under = crosshairEntity();
        if (under != null && under != mc.player && pickable(under, scan, under) && (target == null || under == target || !turning)) {
            return under;
        }
        boolean carried = !diving && carried();
        boolean held = target != null && pickable(target, scan, under)
                && (angleTo(target) <= aimFov.get() / 2 + 10
                || (committed || passed(target)) && contact(target, COMMITTED_TICKS) != null
                || carried && contact(target, COMMITTED_TICKS) != null
                || below(target) && (contact(target, COMMITTED_TICKS) != null || bankedNow(target)));
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        double heldScore = Double.MAX_VALUE;
        Iterable<? extends Entity> pool = mobs.get() ? mc.level.entitiesForRendering() : mc.level.players();
        for (Entity e : pool) {
            if (!(e instanceof LivingEntity le) || le == mc.player) continue;
            boolean current = held && le == target;
            double angle = angleTo(le);
            // a glide's own timing is DiveMath's in dive(): the plain fall projected here says nothing about it
            boolean reachable = !diving && (contact(le, COMMITTED_TICKS) != null || bankedNow(le));
            if (!current) {
                // any part of the hitbox inside the cone keeps them in the scan. So does a pass your speed is carrying
                // you through: a Lunge goes out looking level, with them well below the crosshair, and the fall plus the
                // momentum bringing them into reach is the clearest sign of who the smash is for. So does someone
                // close under your eyes: the cone is measured from a forward look, where a target below is past its
                // edge, yet the fall dropping you onto them is exactly what a mace is for. And so does someone you were
                // looking at and have flown over: they are behind you now because you crossed to their other side
                if (angle > aimFov.get() / 2 && !(reachable && (carried || below(le) || passed(le)))) continue;
                if (!pickable(le, scan, under)) continue; // the kinds of target, the range, the filters and the line of sight
            }
            double score = LookIntent.score(angle, looks.recent(le.getId(), angle), mc.player.distanceTo(le), reachable);
            if (current) heldScore = score;
            if (score < bestScore) {
                bestScore = score;
                best = le;
            }
        }
        if (held && (best == null || best == target || !LookIntent.worthSwitching(bestScore, heldScore))) return target;
        if (best == null) {
            why = "nobody in range";
            target = null;
            releaseAim();
        }
        return best;
    }

    /** The opponent under the crosshair, or null with the reason in {@link #why} (the module without aiming). */
    private LivingEntity crosshairTarget() {
        LivingEntity le = crosshairEntity();
        if (le == null || le == mc.player) {
            why = "nobody in the crosshair";
            target = null;
            releaseAim();
            return null;
        }
        if (!allowed(le)) {
            why = "not a target";
            target = null;
            releaseAim();
            return null;
        }
        if (reachTo(le) > reach()) {
            why = "out of reach";
            target = null;
            releaseAim();
            return null;
        }
        why = null;
        return le;
    }

    /** Whether this one may be aimed at and hit at all: alive, a player or a wanted mob, not a friend. Their line of
     *  sight is checked where it matters, or proven by the game's own pick under the crosshair. */
    private boolean allowed(LivingEntity le) {
        if (!le.isAlive() || le.isDeadOrDying() || le.isRemoved() || le.isSpectator()) return false;
        if (le instanceof Player p) {
            // friends, teammates and creative players are never smashed, like every other combat module
            if (p.isCreative() || TriggerBot.spared(p)) return false;
        } else if (!(mobs.get() && le instanceof Enemy)) {
            return false;
        }
        return !TriggerBot.filtered(le);
    }

    /**
     * Whether a smash on them is so close that a turn has to start now, however far below they still are: from high up
     * the fall covers the last eight blocks in four or five ticks, less than turning round takes.
     */
    private boolean turnDue(LivingEntity le) {
        if (!aim.get() || !mayAim() || rising() || mc.player.isFallFlying() || mc.player.distanceTo(le) > FAST_RANGE) {
            return false;
        }
        DiveMath.Hit hit = contact(le, MaceTiming.MAX_WINDOW);
        return hit != null && hit.ticks() <= MaceTiming.aimWindow(travelTo(le, hit), turnPace(), 0);
    }

    /**
     * Whether you were looking at them a moment ago and have flown past them since: they were inside the aim cone, and
     * your own view has hardly moved from where it was then. Someone you turned away from yourself doesn't count.
     */
    private boolean passed(LivingEntity le) {
        Faced f = faced.get(le.getId());
        return f != null && mc.player.tickCount - f.tick() <= PASSED_TICKS
                && (turning || MaceAim.travel(mc.player.getYRot(), mc.player.getXRot(), f.view()) <= PASSED_TURN);
    }

    /** Whether they may be picked from here: a target, within {@code scan}, in sight or under the crosshair. */
    private boolean pickable(LivingEntity le, double scan, LivingEntity under) {
        return allowed(le) && (mc.player.distanceTo(le) <= scan || turnDue(le)) && (le == under || Targets.visible(le));
    }

    /** The game's own crosshair pick on a living target, or null. */
    private LivingEntity crosshairEntity() {
        if (gamePick() instanceof EntityHitResult e && e.getEntity() instanceof LivingEntity le) return le;
        // past the reach of the item in hand, Spear Swap's pick with a spear from the hotbar counts as the crosshair
        return spearPick() instanceof EntityHitResult e && e.getEntity() instanceof LivingEntity le ? le : null;
    }

    /**
     * What this tick's pick would find with Spear Swap's spear in hand (With Auto Mace), or null when there is no spear
     * to use or the item in hand already picks at least as far. Kept for the tick while the view has not moved.
     */
    private EntityHitResult spearPick() {
        int slot = SpearSwap.maceSpear();
        if (slot < 0) return null;
        Player p = mc.player;
        if (spearPickTick != p.tickCount || spearPickYaw != p.getYRot() || spearPickPitch != p.getXRot() || spearPickSlot != slot) {
            spearPickHit = SpearSwap.pickWith(p.getInventory().getItem(slot));
            spearPickTick = p.tickCount;
            spearPickYaw = p.getYRot();
            spearPickPitch = p.getXRot();
            spearPickSlot = slot;
        }
        return spearPickHit;
    }

    /**
     * Whether this fall brings them into the plain reach (the player's own, with no spear) within a few ticks. A smash
     * at the spear's reach is then held back for it: the hit gets the extra fall, and it doesn't depend on the server
     * taking a hit from past the mace's own reach. Vanilla allows three blocks over, but a server that measures the
     * reach against the item the hit is made with refuses those hits, and taken on the first tick the spear found them,
     * they were spent where a plain hit was a tick away. The spear's reach is kept for a pass that would otherwise miss.
     */
    private boolean plainLater(LivingEntity t) {
        Vec3 tv = velocity(t);
        if (t.onGround()) tv = new Vec3(tv.x, 0, tv.z);
        return DiveMath.solve(mc.player.getEyePosition(1f), mc.player.getDeltaMovement(), serverFall,
                t.getBoundingBox(), tv, mc.player.entityInteractionRange() - PLAIN_MARGIN,
                Math.max(MaceMath.MIN_FALL + 0.01, minFall.get()), ground() + mc.player.getEyeHeight(), PLAIN_LATER_TICKS,
                0, null, targetFloor(t), Vec3.ZERO, resets(mc.player.getEyeHeight())) != null;
    }

    /**
     * The spear slot to swap through for a hit on {@code t} this tick, or -1: only when the game's own pick with the
     * item in hand isn't on them and the spear's pick is.
     */
    private int spearFor(LivingEntity t, int mace) {
        if (t == null || gamePick() instanceof EntityHitResult e && e.getEntity() == t) return -1;
        int slot = SpearSwap.maceSpear();
        // the mace has to come back by its key: scrolled to, it would be in hand before the pick
        if (slot < 0 || !InputSim.slotKeyBound(mace)) return -1;
        return spearPick() instanceof EntityHitResult e && e.getEntity() == t ? slot : -1;
    }

    /**
     * The pick the game's attack will use this tick. {@code Minecraft.tick} picks with {@code raycastHitResult(1.0F)}
     * right after this pre-tick and before it handles the attack key, from the end of last tick's movement and with
     * the item in hand (a spear picks at its own reach), so the same call made now gives the same answer. The pick of
     * the last rendered frame ({@code mc.hitResult}) looked from somewhere between the last two ticks: falling fast,
     * that eye is a block or more from this one. Kept for the tick while the view has not moved.
     */
    private HitResult gamePick() {
        Player p = mc.player;
        if (pick == null || pickTick != p.tickCount || pickYaw != p.getYRot() || pickPitch != p.getXRot()) {
            pick = mc.player.raycastHitResult(1f, mc.getCameraEntity() != null ? mc.getCameraEntity() : p);
            pickTick = p.tickCount;
            pickYaw = p.getYRot();
            pickPitch = p.getXRot();
        }
        return pick;
    }

    /** Degrees from the crosshair to the nearest part of their hitbox: 0 when any part of it is under the crosshair. */
    private static double angleTo(LivingEntity le) {
        return MaceAim.angleTo(le.getBoundingBox(), mc.player.getEyePosition(), mc.player.getViewVector(1f));
    }

    /** Notes who is being aimed at, and starts their reaction time when it is someone new. */
    private void setTarget(LivingEntity t) {
        if (t != target) {
            target = t;
            haveAim = false;
            aimTicks = 0; // a new pick gets its own smooth start
            committed = false; // and has to earn its own turn
            gaveUp = null;
            aimFrom = 0; // and its own reaction time
        }
        if (aimFrom == 0) {
            double ms = reaction.get() * (0.8 + 0.4 * ThreadLocalRandom.current().nextDouble());
            aimFrom = System.currentTimeMillis() + Math.round(Jitter.ms(ms));
        }
    }

    /**
     * Turns onto the target and says whether the game's own crosshair pick is on them, so the click that follows is an
     * attack on them rather than a swing at air. Any part of their hitbox under the crosshair counts. The turn is a
     * simulated mouse movement (never a written rotation) with a speed limit, a smooth start and an ease into the last
     * degrees. The caller decides whether a turn is needed at all ({@link #aimNeeded}); a spear in hand keeps the rise
     * for its Lunge, and a flick of the player's own mouse away from them gives the camera back for the rest of the fall.
     */
    private boolean steer(LivingEntity t, double lead) {
        // carried across them, there is no time for the smooth start: the pass is over in a few ticks. Nor for a stun
        // slam, whose axe needs the crosshair on them a tick before the smash would
        boolean urgent = carried() || AutoStunSlam.handles(t) || ShieldNuker.handles(t);
        if (ahead != null && ahead.ticks() > 1) {
            // flying over them, maybe to their other side: looking at them means a half turn once you are past.
            // Turn to where they will be when the hit is due instead, so the half turn is done by then
            urgent |= travelTo(t, ahead) / turnPace() > ahead.ticks() - 1;
            if (MaceAim.crosses(mc.player.getEyePosition(1f), t.getBoundingBox(), ahead.eye(), ahead.box())) {
                return steer(t, 0, ahead.eye(), ahead.box(), urgent, profile());
            }
        }
        return steer(t, lead, nextEye(), nextBox(t), urgent, profile());
    }

    /**
     * Like {@link #steer(LivingEntity, double)}, lining the view up from {@code eye} to {@code box} instead of from the
     * next tick's eye to their next box. {@code urgent} skips the smooth start: the dive's last ticks are all there is.
     */
    private boolean steer(LivingEntity t, double lead, Vec3 eye, AABB box, boolean urgent, MouseSim.Profile turn) {
        if (!aim.get() || !mayAim() || (rising() && spearInHand())) {
            // landed, flew away, or still rising with a spear (its Lunge follows the aim): the camera goes back at once,
            // not on a stale timeout. If the crosshair is already on any part of them, the click goes out; nothing is turned here.
            releaseAim();
            return aimedAt(t);
        }
        if (t == gaveUp) {
            why = "you took over";
            return false;
        }
        if (box.contains(eye)) {
            // already inside their box: the pick is on them from here (a ray that starts inside hits), and a point on
            // the box at the same height would be the eye itself, a zero-length view
            releaseAim();
            return aimedAt(t);
        }
        if (turning && MouseSim.active() && !MouseSim.turningTo(lastYaw, lastPitch)) turning = false; // someone else's turn
        if (!turning && MouseSim.active()) {
            // another module is already turning: click only when its turn has put them under the crosshair, never fight it
            if (aimedAt(t)) return true;
            why = "camera busy";
            return false;
        }
        boolean inAir = !mc.player.onGround();
        if (!(quickAim.get() && inAir) && System.currentTimeMillis() < aimFrom) return aimedAt(t); // the reaction: no turn yet
        if (flickRelease.get() && turning && MouseSim.active() && MouseSim.userMovedAway(30, 250)) {
            gaveUp = t;
            releaseAim();
            why = "you took over";
            return false;
        }
        // This tick's pick is already settled: the camera only moves in the frames after it. What the turn can still
        // change is the next tick's pick, which looks from the eye after this tick's move to their box after theirs, so
        // that is where it aims. The server is no constraint here: it accepts an attack up to three blocks past the
        // reach, against its own box, so a ping's lead would only aim the crosshair off the box the game picks. The
        // point is inside both the box they are in and the box they will be in, at the nearest part of it to the eye:
        // from above that is the head, where a torso aim can be past the pick reach. Prediction keeps it closer to the
        // next box, and MaceAim keeps it off both boxes' edges.
        Vec3 point = MaceAim.aimPoint(t.getBoundingBox(), box, eye, velocity(t), lead, reach());
        MaceAim.View view = MaceAim.facing(box, eye, point, mc.player.getYRot(), reach(), drift(t));
        double off = MaceAim.travel(mc.player.getYRot(), mc.player.getXRot(), view);
        if (!haveAim) aimTicks = 0;
        // the last fraction of a degree is left alone, so the turn can settle. Measured from the camera alone, a turn
        // passing near this tick's aim on its way to last tick's kept going to the old one, from a higher eye: a dive's
        // last tick is then a degree or two off a head seen from almost straight above
        boolean moved = haveAim && MaceAim.travel(lastYaw, lastPitch, view) > 0.75;
        if (!haveAim || off > 0.75 || moved) {
            lastYaw = view.yaw();
            lastPitch = view.pitch();
            haveAim = true;
        }
        // the camera is held only while the turn is still getting there; once it is on them the player's own mouse is
        // added again and this keeps correcting, which is what tracking looks like, rather than a frozen view
        boolean arriving = off > 0.75;
        MouseSim.aim(lastYaw, lastPitch, turn, arriving, arriving && !urgent ? turnSpeedShare(aimTicks) : 1);
        aimTicks++;
        turning = true;
        // the game's own pick is the gate: with the crosshair on them the click is an attack on them, whatever the
        // turn is still doing; off them it would send no attack at all
        boolean on = aimedAt(t);
        Vec3 now = mc.player.getEyePosition(1f);
        why = on ? null : MaceAim.hits(t.getBoundingBox(), now, now.add(mc.player.getViewVector(1f).scale(64))) ? "blocked" : null;
        return on;
    }

    /** Where the eye will be at the next tick's pick: this tick's move is the velocity the player has now. */
    private Vec3 nextEye() {
        return mc.player.getEyePosition(1f).add(mc.player.getDeltaMovement());
    }

    /** Their box at the next tick's pick, moved on as far as the client moved it last tick. */
    private AABB nextBox(LivingEntity t) {
        double floor = targetFloor(t);
        if (Double.isNaN(floor)) return t.getBoundingBox().move(velocity(t));
        AABB next = t.getBoundingBox().move(DiveMath.targetStep(velocity(t))); // in the air: their next tick falls
        return next.minY < floor ? next.move(0, floor - next.minY, 0) : next;
    }

    /**
     * How fast to turn this tick, as a share of the profile's speed: a fraction of the full speed at the start,
     * rising smoothly over the first four ticks. A hand speeds up into a turn; starting at the speed limit in one frame
     * is what reads as mechanical. After that the profile's own easing takes the turn into the target and stops it.
     */
    private static double turnSpeedShare(int ticks) {
        double x = Math.min(1, ticks / (double) RAMP_TICKS);
        return START_SPEED + (1 - START_SPEED) * (x * x * (3 - 2 * x));
    }

    /**
     * The turn profile. In the air with Fast aim on it turns quickly enough to finish inside a fall, whatever the
     * hand-like setting says; on the ground (or with it off) it is the configured hand-like turn.
     */
    private MouseSim.Profile profile() {
        float high = turnSpeed.highFloat(), low = turnSpeed.lowFloat();
        if (quickAim.get() && !mc.player.onGround()) {
            return new MouseSim.Profile(Math.max(high, 900f), Math.max(low, 300f), 22f, 0.08f, 0f, 0f, 1e9f);
        }
        // one steady ease and a slight bow every time: the shape of a hand, not noise laid over a snap
        return new MouseSim.Profile(high, low, 14f, 0.15f, 0f, 1.5f, 1e9f);
    }

    /**
     * Whether they are within the Range setting from where this tick's pick looks. The game's pick (the gate in
     * {@link #aimedAt}) already holds the hit to the reach of the item in hand; this only adds the player's own limit.
     * The server is not the constraint: it checks the attack against its own box with three blocks to spare
     * ({@code ServerGamePacketListenerImpl.handleInteract}), so a ping's projection of where both of you will be
     * would only refuse hits that land. Falling two blocks a tick, that projection put the eye below them.
     */
    private boolean canReach(LivingEntity t) {
        return reachTo(t) <= reach();
    }

    /** Before a hit: a sprint for the lift when crystals follow ({@link SmashPlan}), otherwise none, for a crit. */
    private void readySprint(LivingEntity t) {
        // where the fall meets them: it still grows until then, and with it what the smash does
        boolean here = smashReady() && canReach(t);
        DiveMath.Hit meets = here || mc.player.isFallFlying() ? null : contact(t, SPRINT_TICKS);
        double fall = meets != null ? meets.fall() : here ? Math.max(0, serverFall) : 0;
        if (fall > 0 && smashForLift(t, fall)) sprintBefore();
        else if (dropSprint.get() && !mc.player.isFallFlying() && stage == Stage.IDLE) dropSprintBefore(t, holdingDrop);
    }

    /** Whether this smash should throw them up for the crystals after it instead of critting. */
    private boolean smashForLift(LivingEntity t, double fall) {
        if (!CrystalAura.followsHits()) return false;
        int found = maceSlot >= 0 ? maceSlot : findMace();
        int slot = isMace(mc.player.getMainHandItem()) ? InputSim.selectedSlot() : found;
        ItemStack mace = slot >= 0 ? mc.player.getInventory().getItem(slot) : ItemStack.EMPTY;
        if (!isMace(mace) || enchantmentLevel(Enchantments.WIND_BURST, mace) > 0) return false;
        int protection = 0;
        for (EquipmentSlot s : ARMOR) protection += enchantmentLevel(Enchantments.PROTECTION, t.getItemBySlot(s));
        ExplosionDamage.Reduction r = ExplosionDamage.reduction(t);
        // a server that hides enchantments: the blast's own guess, as far as plain Protection could explain it
        if (protection == 0) protection = Math.min(16, r.protection());
        int density = density(mace);
        return SmashPlan.keepsSprint(true, MaceMath.hit(fall, density, false), MaceMath.hit(fall, density, true),
                r.armor(), r.toughness(), protection, enchantmentLevel(Enchantments.BREACH, mace),
                t.getHealth() + t.getAbsorptionAmount());
    }

    /**
     * Sprints for the last ticks before the hit, so it throws them up. The sprint has to be on a tick ahead of the
     * attack for the server to know, and it ends without forward, so both keys are held until the hit is out. A glide
     * can't sprint and you fall out of it standing, which is why holding the sprint key yourself isn't always enough.
     */
    private void sprintBefore() {
        Player p = mc.player;
        if (smashedThisFall || p.isFallFlying()) return;
        if (BlockClutch.holdsMovementKeys() || InputLock.heldByOther(this)) return;
        if (mc.gui.screen() != null || mc.options.keyDown.isDown()) return; // walking back is the player's choice
        if (p.getDeltaMovement().y >= 0) return;
        mc.options.keyUp.setDown(true);
        mc.options.keySprint.setDown(true);
        sprintPressed = true;
    }

    /** Gives forward and sprint back after {@link #sprintBefore}. */
    private void giveSprintBack() {
        if (mc.gui.screen() != null || BlockClutch.holdsMovementKeys()) return;
        InputSim.handBack(mc.options.keyUp);
        InputSim.handBack(mc.options.keySprint);
    }

    /**
     * Ends the sprint before a hit lines up, so the server has it off when the attack arrives and the smash is a
     * critical hit ({@code Player.canCriticalAttack} wants no sprint). The game's own rule ends it: with no forward in
     * the tick's movement input, {@code LocalPlayer.aiStep} stops the sprint, and that tick's position update tells
     * the server, ahead of the next tick's attack. Only when the hit looks a tick away: the fall will be long enough,
     * the item will be charged past the crit line, they will be in reach, and the crosshair is close enough for the
     * turn to cover the rest. Forward stays let go while that still holds (a held sprint key would start the sprint
     * again the moment it came back), at most {@link #DROP_TICKS} ticks, and comes back on the tick of the hit, after
     * the attack has gone out; a fall loses a tick or two of forward input in the air.
     */
    private void dropSprintBefore(LivingEntity t, boolean holding) {
        Player p = mc.player;
        if (smashedThisFall || BlockClutch.holdsMovementKeys() || InputLock.heldByOther(this)) return;
        if (holding) {
            if (++dropTicks > DROP_TICKS) return; // the hit isn't coming: forward goes back
        } else {
            if (!p.isSprinting() || sprintDrops >= 2) return;
            if (!mc.options.keyUp.isDown()) return; // no forward to let go of: the sprint ends by itself without it
        }
        if (p.getDeltaMovement().y >= 0) return; // still rising: the rise is yours
        if (!MaceMath.possible(p.onGround(), p.isFallFlying(), p.hasEffect(MobEffects.SLOW_FALLING), p.getAbilities().flying)) return;
        double fallNext = MaceMath.serverFall(serverFall, p.getDeltaMovement().y, false, false);
        if (fallNext <= Math.max(MaceMath.MIN_FALL, minFall.get())) return;
        if (p.getAttackStrengthScale(1.5f) <= 0.9f) return; // a tick from now: no crit to gain from an uncharged item
        Vec3 eye = nextEye();
        AABB box = nextBox(t);
        if (Math.sqrt(box.distanceToSqr(eye)) > reach()) return;
        double turn = aim.get() && turning ? profile().minSpeed() / 20.0 : 0.25; // degrees the turn surely covers in a tick
        if (MaceAim.angleTo(box, eye, p.getViewVector(1f)) > turn) return;
        if (!holding) {
            forwardPhysical = InputSim.heldPhysically(mc.options.keyUp);
            dropTicks = 1;
            sprintDrops++;
        }
        mc.options.keyUp.setDown(false);
        forwardDropped = true;
    }

    /** Gives the forward key back after a sprint drop: the player's own key, or the held state another input gave it. */
    private void giveForwardBack() {
        forwardDropped = false;
        if (mc.gui.screen() != null) return; // a screen let go of every key: the game picks them up again when it closes
        if (BlockClutch.holdsMovementKeys()) return; // Block Clutch gives the movement keys back itself
        mc.options.keyUp.setDown(!forwardPhysical || InputSim.heldPhysically(mc.options.keyUp));
    }

    /** Gives the camera back if this module is the one holding it. */
    private void releaseAim() {
        if (turning && MouseSim.active() && MouseSim.turningTo(lastYaw, lastPitch)) MouseSim.stop();
        turning = false;
        haveAim = false;
        aimTicks = 0;
    }

    /** How fast the target is moving across the world, per tick. */
    private static Vec3 velocity(LivingEntity t) {
        return new Vec3(t.getX() - t.xo, t.getY() - t.yo, t.getZ() - t.zo);
    }

    // =====================================================================================================
    // The smash's own gates
    // =====================================================================================================

    /** Puts the old slot back (when this module made the swap) and frees the hands. */
    private void finish() {
        reEquip(); // the wings come back before the hands are let go, so a burst bounce can be caught
        boolean back = swapBack.get() && originalSlot >= 0;
        if (back && mc.gui.screen() != null) {
            // the slot key can't go in with a screen open: keep the old slot and finish once it closes
            why = "swapping back";
            stage(Stage.BACK);
            InputLock.release(this);
            return;
        }
        if (back && InputSim.selectedSlot() == maceSlot) InputSim.selectSlot(originalSlot);
        resetHands();
    }

    /** After a screen closed during the swap-back: return the slot the player had. */
    private void back() {
        if (mc.player == null) {
            resetHands();
            return;
        }
        if (mc.gui.screen() != null) return; // still open: the slot key can't go in, so wait
        if (InputSim.selectedSlot() != maceSlot) {
            resetHands(); // the player picked another slot: leave it alone
            return;
        }
        if (!InputLock.tryClaim(this)) return; // another module has the hands: wait for them
        InputSim.selectSlot(originalSlot);
        resetHands();
    }

    private void resetHands() {
        reEquip(); // the wings are always settled before the hands are let go, whatever ended the run
        stage(Stage.IDLE);
        target = null;
        originalSlot = -1;
        maceSlot = -1;
        wait = 0;
        holding = false;
        chain = false;
        overTicks = 0;
        why = null;
        haveAim = false;
        releaseAim();
        InputLock.release(this);
    }

    /**
     * Whether the hands are free while gliding. The dive is the player's, so another module turning the camera is no
     * reason to leave the wings on: a glide needs the hands for the chest swap and nothing else.
     */
    private boolean freeForDive() {
        if (mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed()) return blocked("menu open");
        if (mc.player.isSpectator() || mc.player.isDeadOrDying() || mc.player.isHandsBusy()) return blocked(null);
        if (Freecam.active() != null) return blocked("freecam");
        if (mc.player.isUsingItem()) return blocked("using an item");
        // The wings come off for good: don't start a dive in a cooldown the click can't use.
        if (((dev.erebus.client.mixin.MinecraftAccess) mc).erebus$missTime() > 0) return blocked("attack cooldown");
        if (InputLock.heldByOther(this)) return blocked(hands());
        return true;
    }

    /** Whether the hands, the screen and the view are free to click right now. */
    private boolean free() {
        return free(true);
    }

    /**
     * Whether they are free to swap and turn. With {@code click} off, the game's attack-miss cooldown is left out: a
     * missed click says nothing about the next fall, and the target pick and the turn still have to run while it cools
     * down, or the fall is over before the module looks again. The cooldown only stops the click itself.
     */
    private boolean free(boolean click) {
        if (mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed()) return blocked("menu open");
        if (mc.player.isSpectator() || mc.player.isDeadOrDying() || mc.player.isHandsBusy()) return blocked(null);
        if (Freecam.active() != null) return blocked("freecam");
        if (mc.player.isUsingItem()) return blocked("using an item");
        if (click && ((dev.erebus.client.mixin.MinecraftAccess) mc).erebus$missTime() > 0) {
            return blocked("attack cooldown");
        }
        if (MouseSim.active() && !(turning && MouseSim.turningTo(lastYaw, lastPitch))
                && !(Crosshair.current() instanceof EntityHitResult e && e.getEntity() instanceof LivingEntity le && allowed(le))) {
            return blocked("camera busy"); // another module's turn: click only if it already put a target under the crosshair
        }
        if (InputLock.heldByOther(this)) return blocked(hands());
        return true;
    }

    /** {@link #free(boolean)} for the aim and the target pick: the click's own cooldown is not part of it. */
    private boolean available() {
        return free(false);
    }

    /**
     * Whether the game would count a smash this tick: airborne, falling more than 1.5 blocks, not gliding, not under
     * Slow Falling, not flying, and past the configured minimum fall.
     */
    private boolean smashReady() {
        Player p = mc.player;
        boolean gliding = p.isFallFlying();
        boolean slow = p.hasEffect(MobEffects.SLOW_FALLING);
        boolean flying = p.getAbilities().flying;
        if (!MaceMath.smash(p.onGround(), gliding, slow, flying, serverFall)) {
            if (p.onGround()) return blocked("on ground");
            if (gliding) return blocked("gliding");
            if (slow) return blocked("slow falling");
            if (flying) return blocked("flying");
            return blocked(String.format(Locale.ROOT, "fall %.1f/%.1f", serverFall, minFall.get()));
        }
        if (serverFall < minFall.get()) {
            return blocked(String.format(Locale.ROOT, "fall %.1f/%.1f", serverFall, minFall.get()));
        }
        return true;
    }

    /** Whether the game's own crosshair pick, the one its attack uses this tick, is on them (see {@link #gamePick}). */
    private boolean aimedAt(LivingEntity le) {
        if (gamePick() instanceof EntityHitResult e && e.getEntity() == le) return true;
        return spearPick() instanceof EntityHitResult e && e.getEntity() == le; // Spear Swap's pick, with a spear from the hotbar
    }

    /** The farthest a smash goes out from: the Range setting, within the reach the item in hand picks at. */
    private double reach() {
        return Math.min(range.get(), pickReach());
    }

    /**
     * The reach of this tick's pick: a spear's attack range (its own reach, its hitbox margin and your movement along
     * the look, {@code AttackRange.getClosesetHit}) when one is in hand or Spear Swap can scroll to one for the pick,
     * otherwise the player's entity reach. A mace swapped in on the hit has no attack range of its own, so {@code
     * Minecraft.startAttack} sends the attack on whatever the spear picked, and the server allows a hit within the
     * mace's reach plus three blocks (6), which that is inside.
     */
    private double pickReach() {
        double reach = mc.player.entityInteractionRange();
        AttackRange r = mc.player.getActiveItem().get(DataComponents.ATTACK_RANGE);
        if (r != null) reach = Math.max(reach, SpearSwap.reach(r));
        int spear = SpearSwap.maceSpear(); // Spear Swap: the pick can be made with a spear from the hotbar
        AttackRange s = spear < 0 ? null : mc.player.getInventory().getItem(spear).get(DataComponents.ATTACK_RANGE);
        return s == null ? reach : Math.max(reach, SpearSwap.reach(s));
    }

    private static double reachTo(LivingEntity le) {
        return Math.sqrt(le.getBoundingBox().distanceToSqr(mc.player.getEyePosition()));
    }

    private int findMace() {
        if (isMace(mc.player.getMainHandItem())) return InputSim.selectedSlot();
        for (int i = 0; i < 9; i++) {
            if (isMace(mc.player.getInventory().getItem(i))) return i;
        }
        return -1;
    }

    private static boolean isMace(ItemStack s) {
        return !s.isEmpty() && s.is(Items.MACE);
    }

    private static double charge() {
        return mc.player.getAttackStrengthScale(0.5f);
    }

    /**
     * The smash's damage if it went out now. The base and the bar are the item in hand: a mace already there, or the
     * item a mace swapped in on the hit leaves the server reading. The fall bonus and its Density are the mace's,
     * whichever slot it is in. A crit when the bar and the fall allow one. Enchantments like Smite are left out.
     */
    private double damage() {
        Player p = mc.player;
        int slot = isMace(p.getMainHandItem()) ? InputSim.selectedSlot() : maceSlot >= 0 ? maceSlot : findMace();
        ItemStack mace = slot >= 0 ? p.getInventory().getItem(slot) : ItemStack.EMPTY;
        // the client is never sent the attack damage attribute, so it is worked out from the item's own modifiers
        boolean held = swapOnHit.get() || isMace(p.getMainHandItem());
        double base = WeaponMath.attackDamage(held ? p.getMainHandItem() : mace, (net.minecraft.client.player.LocalPlayer) p);
        double bar = held ? charge() : 0; // a mace that comes out early is in hand, recharging, by the hit
        boolean crit = bar > 0.9 && critPossible();
        return MaceMath.hit(Math.max(0, serverFall), density(mace), crit, bar, base);
    }

    /** Whether a hit now could be critical, but for the bar: {@code Player.canCriticalAttack} on the player's side. */
    private boolean critPossible() {
        Player p = mc.player;
        return serverFall > 0 && !p.onGround() && !p.onClimbable() && !p.isInWater() && !p.isMobilityRestricted()
                && !p.isPassenger() && !p.isSprinting();
    }

    static int density(ItemStack stack) {
        return enchantmentLevel(Enchantments.DENSITY, stack);
    }

    /** The level of one enchantment on a stack, 0 when the registry has no such enchantment. */
    private static int enchantmentLevel(ResourceKey<Enchantment> key, ItemStack stack) {
        if (stack.isEmpty() || mc.level == null) return 0;
        try {
            Holder<Enchantment> h = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
            return EnchantmentHelper.getItemEnchantmentLevel(h, stack);
        } catch (Exception e) { // a datapack without it
            return 0;
        }
    }

    private String hands() {
        String holder = InputLock.holderName();
        return holder == null ? "hands busy" : holder + " has the hands";
    }

    private boolean blocked(String reason) {
        why = reason;
        return false;
    }

    /** Writes a line for each of stage, target, the waiting reason, the turn and the glide that changed this tick. */
    private void traceChanges() {
        if (!trace.on() || mc.player == null) return;
        if (stage != tracedStage) trace.add("stage " + tracedStage.name().toLowerCase(Locale.ROOT) + " → " + stage.name().toLowerCase(Locale.ROOT));
        if (target != tracedTarget) trace.add(target == null ? "no target" : String.format(Locale.ROOT, "target %s, %.1f away",
                target.getName().getString(), mc.player.distanceTo(target)));
        if (!java.util.Objects.equals(why, tracedWhy) && why != null) trace.add("waiting: " + why);
        if (turning != tracedTurning) trace.add(turning ? String.format(Locale.ROOT, "turn starts (fell %.1f)", mc.player.fallDistance) : "turn ends");
        boolean gliding = mc.player.isFallFlying();
        if (gliding != tracedGliding) trace.add(gliding ? "gliding" : "glide over");
        tracedStage = stage;
        tracedTarget = target;
        tracedWhy = why;
        tracedTurning = turning;
        tracedGliding = gliding;
    }

    @Override
    public Trace trace() {
        return trace;
    }

    @Override
    public String traceWhat() {
        return "target picks, every turn and swing, whether the server answered it, dives, glides and why it is waiting";
    }

    @Override
    public void debugState(Rows out) {
        out.row("State", (isEnabled() ? "on" : "off") + " · " + stage.name().toLowerCase(Locale.ROOT) + (why != null ? " · " + why : ""));
        if (mc.player == null) return;
        out.row("You", String.format(Locale.ROOT, "fell %.1f (server %.1f) · moving %.2f down a tick · %s",
                mc.player.fallDistance, serverFall, -mc.player.getDeltaMovement().y,
                mc.player.onGround() ? "on the ground" : mc.player.isFallFlying() ? "gliding" : "in the air"));
        if (target == null) {
            out.row("Target", "none");
        } else {
            out.row("Target", String.format(Locale.ROOT, "%s · %.1f away · %.1f hp", target.getName().getString(),
                    mc.player.distanceTo(target), target.getHealth() + target.getAbsorptionAmount()));
            DiveMath.Hit c = contact(target, 30);
            out.row("Coming hit", c == null ? "none within 30 ticks of this fall" : String.format(Locale.ROOT,
                    "in %d ticks, after %.1f fallen", c.ticks(), c.fall()));
            out.row("Camera", turning ? "turning onto them" : committed ? "committed, not turning" : "yours");
        }
        out.row("Smash ready", smashReady() ? "yes" : "no" + (smashedThisFall ? " (already hit this fall)" : ""));
        if (glideWanted) out.row("Re-glide", "wanted · " + glideTries + " presses so far");
    }

    @Override
    public void debugStats(Rows out) {
        out.row("Swings", statSwings + " · " + statLanded + " answered · " + statWhiffs + " not answered");
        if (statLanded > 0) out.row("Damage", String.format(Locale.ROOT, "%.1f health on average per answered swing", statDamage / statLanded));
        out.row("Dives", statDives + " (wings taken off for a smash) · " + statGlides + " jump presses to glide again");
    }

    @Override
    public void resetStats() {
        statSwings = statLanded = statWhiffs = statDives = statGlides = 0;
        statDamage = 0;
    }

    /** Moves to a stage and starts its clock, so none of them waits forever. */
    private void stage(Stage next) {
        stage = next;
        stageTicks = 0;
    }
}
