package dev.erebus.client.module.combat;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.debug.Debuggable;
import dev.erebus.client.input.HandGlide;
import dev.erebus.client.input.HeldView;
import dev.erebus.client.debug.Trace;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.input.PlayerKeys;
import dev.erebus.client.input.TickPhase;
import dev.erebus.client.mixin.KeyMappingAccess;
import dev.erebus.client.mixin.MinecraftAccess;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.WorldRender;
import dev.erebus.client.module.combat.crystal.AimSettle;
import dev.erebus.client.module.combat.crystal.BreachMemory;
import dev.erebus.client.module.combat.crystal.BreakHand;
import dev.erebus.client.module.combat.crystal.BreakTiming;
import dev.erebus.client.module.combat.crystal.CrystalEngine;
import dev.erebus.client.module.combat.crystal.GhostTracker;
import dev.erebus.client.module.combat.crystal.Kind;
import dev.erebus.client.module.combat.crystal.KnockbackPrior;
import dev.erebus.client.module.combat.crystal.LatePlacing;
import dev.erebus.client.module.combat.crystal.HitBlock;
import dev.erebus.client.module.combat.crystal.ManualCrystals;
import dev.erebus.client.module.combat.crystal.ManualRules;
import dev.erebus.client.module.combat.crystal.MouseYield;
import dev.erebus.client.module.combat.crystal.PearlBack;
import dev.erebus.client.module.combat.crystal.PlaceRules;
import dev.erebus.client.module.combat.crystal.Rating;
import dev.erebus.client.module.combat.crystal.Reject;
import dev.erebus.client.module.combat.crystal.Rules;
import dev.erebus.client.module.combat.crystal.Scoring;
import dev.erebus.client.module.combat.crystal.SearchContext;
import dev.erebus.client.module.combat.crystal.SearchResult;
import dev.erebus.client.module.combat.crystal.Smash;
import dev.erebus.client.module.combat.crystal.Spot;
import dev.erebus.client.module.combat.crystal.SpotSearch;
import dev.erebus.client.module.combat.crystal.StandDownRules;
import dev.erebus.client.module.combat.crystal.TargetTrack;
import dev.erebus.client.module.combat.crystal.TurnModel;
import dev.erebus.client.module.combat.crystal.ViewSolver;
import dev.erebus.client.module.combat.crystal.WeaponMath;
import dev.erebus.client.module.combat.crystal.WorkingView;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ColorSetting;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.setting.TextSetting;
import dev.erebus.client.util.BlockChanges;
import dev.erebus.client.util.CrystalEvents;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntPredicate;

/**
 * Places end crystals next to opponents and breaks them, on simulated input only: hotbar number keys, synthetic mouse
 * movement through the game's own mouse handler, and the use and attack keys, each clicked only while the game's own
 * crosshair is on the block or crystal the click is for.
 *
 * <p>It works one spot at a time, from any view that can make the next click. A solved view aims a hair above the
 * base's top face: while the base is still air the ray lands on the block underneath (the click that places the
 * obsidian), once the block is there it lands on the block (the click that places the crystal), and with a crystal
 * standing there the crystal's box takes the ray first (the click that breaks it). The camera is not locked to that
 * point: any view whose crosshair lands the next click works (any working point on the face to place obsidian on,
 * any face of a replaceable base cell, another solid face that opens into the base cell, any face of the base for a
 * crystal, or anywhere on a crystal to break it). Any working view clicks at once, including when the player aims it
 * there or a turn is still on its way. A view the player aims at is adopted; a turn only stops on a view that also
 * makes the spot's follow-up click ({@link WorkingView#keepsCycle}), so repeated crystals do not turn between the
 * crystal box and the base every time; a click from a one-click view leaves the turn running to the solved cycle view
 * while the crystal answer is in flight.
 *
 * <p>The thinking lives in the engine ({@code combat.crystal}): where the server will have the opponent when each
 * click arrives, what a crystal would do to them and to us, which spot is worth it, and when a break should wait for
 * the opponent's hurt time to run out. This class is the hands: the spot's cycle (block, crystal, break), the one
 * click gate every click goes through, the camera, the hotbar, the input lock, and "Crystal optimizer", which takes a
 * crystal we have just hit out of our own world so the next one can be placed without waiting for the server.
 * With **Keep view** on, your screen stays on your own view while your player is turned for a spot
 * ({@link HeldView}), and your player turns back onto it when the spot is let go of.
 *
 * <p>Manual mode has nothing to do with any of that. While the player holds right-click with a sword, a manual session
 * ({@link #manualTick}) works on whatever their own crosshair is on ({@link ManualCrystals}): no opponent, no spot, no
 * damage limits, and the camera is never touched. Manual override makes only manual mode run.
 */
public final class CrystalAura extends Module implements Debuggable {
    private static final Logger LOG = LoggerFactory.getLogger("Erebus");
    /** One log line per event with -Derebus.crystalDebug=true, for checking the model against a live server. */
    private static final boolean DEBUG = Boolean.getBoolean("erebus.crystalDebug");
    /** The Speed presets, slowest to fastest; Custom is a state, not one of them. */
    private static final List<SpeedPreset> SPEED_PRESETS = List.of(
            new SpeedPreset("Gentle", 1, 2, 1, true, 150, 1200),
            new SpeedPreset("Normal", 0, 1, 0, true, 200, 1800),
            new SpeedPreset("Fast", 0, 0, 0, true, 300, 2600),
            new SpeedPreset("Max", 0, 0, 0, false, 400, 3000));
    /** Sideways bow of Crystal Aura's turns, as a share of the turn; the hand layer varies it from turn to turn. */
    private static final float TURN_CURVE = 0.30f;

    /** A Speed preset: break reaction low/high, settle ticks, hold for hurt time, turn speed low/high. */
    private record SpeedPreset(String name, int breakLow, int breakHigh, int settle, boolean holdHurt, int turnLow, int turnHigh) {
    }

    // activation
    private final ModeSetting activation;
    private final KeybindSetting holdKey;
    private final NumberSetting hitWindow;
    private final BoolSetting requireWeapon;
    private final BoolSetting waitForHit;
    private final BoolSetting pauseOnUse;
    private final BoolSetting yieldToMouse;
    private final NumberSetting yieldAmount;
    // manual
    private final BoolSetting manualMode;
    private final BoolSetting manualOverride;
    // targeting
    private final NumberSetting targetRange;
    private final ModeSetting priority;
    private final BoolSetting ignoreNaked;
    private final TextSetting ignoreNames;
    private final BoolSetting targetMobs;
    private final BoolSetting targetCreative;
    // damage
    private final NumberSetting minDamage;
    private final NumberSetting holeMinDamage;
    private final NumberSetting maxSelfDamage;
    private final BoolSetting antiSuicide;
    private final NumberSetting safetyMargin;
    private final BoolSetting lethalOverride;
    private final BoolSetting protectFriends;
    private final NumberSetting maxFriendDamage;
    private final BoolSetting protectLoot;
    private final NumberSetting lootTime;
    // spot
    private final NumberSetting switchGain;
    private final NumberSetting maxTurn;
    private final ModeSetting obsidianMode;
    private final NumberSetting obsidianLimit;
    // breaking
    private final ModeSetting breakMode;
    private final BoolSetting antiWeakness;
    private final NumberSetting breakAttempts;
    private final BoolSetting removeOnHit;
    // timing
    private final ModeSetting speed;
    /** Keys that step Speed while playing, so it can be changed without opening the dashboard. */
    private final KeybindSetting speedUpKey;
    private final KeybindSetting speedDownKey;
    private boolean speedUpHeld;
    private boolean speedDownHeld;
    /** Set while Speed writes its preset, so the settings it changes don't flip it to Custom. */
    private boolean applyingSpeed;
    /** The spot being worked came from the no-other-spot obsidian fallback, so its block may still be placed. */
    private boolean fallbackSpot;
    /** Set during the fallback search pass: obsidian is offered even in After a hit. */
    private boolean fallbackPass;
    private final RangeSetting breakReaction;
    private final NumberSetting settleTicks;
    private final BoolSetting waitOutHurt;
    private final BoolSetting lineUpTicks;
    // camera
    private final RangeSetting turnSpeed;
    private final ModeSetting aimPoint;
    private final NumberSetting pull;
    private final BoolSetting keepView;
    private final BoolSetting lookBack;
    // items
    private final BoolSetting preferOffhand;
    private final BoolSetting swapBack;
    /** After it stops, go to the pearl slot instead of the player's, so the pearl is ready again. */
    private final BoolSetting pearlBack;
    /** How far the opponent must have moved since the hit before the pearl is worth going back to. */
    private final NumberSetting pearlBackRange;
    /** The opponent the pearl-back measure follows: from where a hit-up lands them, not where it found them. */
    private LivingEntity backWho;
    private final PearlBack back = new PearlBack();
    // render
    private final BoolSetting showTarget;
    private final ColorSetting baseColor;
    private final ColorSetting obsidianColor;

    /** Fixed behaviour that used to be settings. */
    private static final double EDGE_MARGIN = 0.15;
    private static final double SPOT_LIFT = 0.08;
    private static final int RECHECK_EVERY = 5;
    /**
     * How long a base is left out of the search after the opponent stood in its way, or after it became too dangerous
     * for you. Both pass within a few steps, and it is usually the best base there is: a second or two without it meant
     * a block further away, or a new one, while it stood free right beside them.
     */
    private static final int BODY_PARK = 5, SELF_PARK = 8;
    private static final int RESTORE_AFTER = 10;
    /** Ticks after which a new engagement records the opponent again, instead of keeping the last hit's spot. */
    private static final int BACK_REFRESH = 60;
    private static final int STAND_DOWN_TICKS = 60;
    /** Ticks a spot is held while another module has the hands before it is given up (a holder that never lets go). */
    private static final int HANDS_PAUSE_TICKS = 60;
    /** Yield to mouse: a flick is what the hand did over this many milliseconds. */
    private static final long FLICK_MS = 150;
    private static final int HURT_HOLD_MAX = 12;
    private static final int OBSIDIAN_WINDOW = 200;

    private enum Mode { IDLE, ENGAGED, FINISH }

    /** The one Crystal Aura, for other modules that chain into it (Auto Hit Crystal). */
    private static CrystalAura instance;
    /** Who a chained hit crystal is for, and until which tick it runs as "After a hit" whatever Activation says. */
    private LivingEntity chainTarget;
    private int chainUntil = -1;
    /** The chained hit's crystal waits out their hurt time even with that setting off. */
    private boolean chainWaits;
    /** Switched on only for a chained hit crystal: it turns itself off again when that is over, and isn't saved as on. */
    private boolean borrowed;

    /** Where the one spot being worked is in its block → crystal → break loop. */
    private enum Cycle { NEED_BLOCK, BLOCK_SENT, EMPTY, PLACE_SENT, ARMED, BREAK_SENT }

    private final CrystalEngine engine = new CrystalEngine();
    /** The terminal's recording of this module's decisions (off until asked for), and its counters. */
    private final Trace trace = new Trace();
    private int statBlasts;
    private int statWasted;
    private double statPredSum;
    private double statActualSum;
    private int statAttacks;
    private int statUses;
    /** Ticks between the break clicks of two blasts in a row that both hurt the opponent, and how often each came. */
    private final java.util.TreeMap<Integer, Integer> statGaps = new java.util.TreeMap<>();
    private int statLastHurtingBlast = -1;
    private final java.util.Map<String, Integer> statDrops = new java.util.HashMap<>();
    private final ViewSolver views;
    private int ticks;
    private Mode mode = Mode.IDLE;
    private Cycle cycle = Cycle.EMPTY;
    private Spot spot;

    // ---- the spot's cycle ----
    private int t0;
    private int blockFails;
    private int placeFails;
    private int breakTries;
    private int lostClicks;
    private int seenAt;
    private int react;
    private boolean confident;
    /** The obsidian went down on the client's own prediction: the server's word on it is still to come. */
    private boolean awaitingBlock;
    private int blockT0;
    private int lastClickTick;
    private int lastPlaceTick = -1000;
    private int blockedTicks;
    /** The turn (ticks to the spot's click) when the current blocked streak began: the longest the spot is held. */
    private int blockedTurn;
    private int holdTicks;
    private int holdLeft;
    private EndCrystal armed;
    private int finishUntil;
    private boolean replan;
    // the spot's view
    private Crosshair.Aim view;
    private Vec3 viewEye;
    private boolean viewDirty;
    private int offTargetSince = -1;
    /** The crosshair's raycast for this tick, shared by the working-view, settle and click checks. */
    private int crosshairTick = -1;
    private HitResult crosshairHit;
    /** Moving-eye re-solves that failed in a row; the last good view is kept meanwhile. */
    private int resolveFails;
    private int turnBudget;
    private boolean resolvedOnce;
    private int actedTick = -1;

    // ---- the last weapon hit ----
    private LivingEntity hitTarget;
    private int hitTick = -10_000;
    private boolean hitSmash; // that hit was a mace smash
    private boolean pendingSmash;
    private double serverFall; // the fall the server has for you, which decides whether a mace hit is a smash
    private final ServerFall fallTrack = new ServerFall();
    private boolean hitBreakSent;
    private boolean freeBlockUsed;
    // captured at the attack's HEAD, committed at its TAIL once the packet has really gone out
    private KnockbackPrior.Hit pendingHit;
    private float pendingSwordF;
    private LivingEntity pendingHitTarget;
    private int pendingHitTick = -1;

    // ---- our own crystal attack ----
    private int pendingAttackId = -1;
    private int pendingAttackTick = -1;
    private float pendingAttackF;
    private int sentTick = -1;
    private boolean removedLocally;
    private boolean breakAnswered;
    /** The tick the next crystal's place click went out together with the break ({@link #placeWithBreak}), or -1. */
    private int samePlaceTick = -1;

    // ---- our last obsidian click, until the server's word on it. Kept apart from the spot so a block confirmed
    // after the spot was let go of is still counted (the hit's one free block, Obsidian limit) ----
    private BlockPos obsPos;
    private int obsT0;
    /** That obsidian was the hit's one free block, so it isn't counted against Obsidian limit. */
    private boolean obsFree;
    private boolean obsOpen;
    private BlockState verifiedState;
    private int verifiedAt;

    // ---- memory ----
    private final Map<BlockPos, Integer> parked = new HashMap<>();
    /** Crystals spent on breaking the opponent's cover. */
    private final BreachMemory breaches = new BreachMemory();
    private final Deque<Integer> obsidianTicks = new ArrayDeque<>();
    private final LinkedHashSet<Integer> ownIds = new LinkedHashSet<>();
    /** Crystals we put back ourselves: one seen again on its base is not the answer to a place click. */
    private final LinkedHashSet<Integer> restoredIds = new LinkedHashSet<>();
    private int removeOnHitSuspendedUntil = -1;

    // ---- input ----
    private int originalSlot = -1;
    private int ourSlot = -1;
    /** The simulated input's last slot pick, read once a tick: a slot change to it is a module's swap, not the player's. */
    private int seenPicks;
    private int modulePick = -1;
    private int modulePickTick = -1;
    private int lastSlotSeen = -1;
    /** Until this tick the aura leaves the camera and hotbar to the player, who drew a weapon to hit with (-1: not). */
    private int standDownUntil = -1;
    /** The tick the stand-down began: the game swaps the weapon in after it, so the hand is judged from the next tick. */
    private int standDownFrom = -1;
    private boolean lookPending;
    private float startYaw;
    private float startPitch;
    /** Ticks the camera has held the spot's view, for the settle before a click. */
    private final AimSettle aimSettle = new AimSettle();
    /** Settle time with the sub-tick jitter, rolled once per settle ({@link AimSettle#epoch}). */
    private final Jitter.Held settleRoll = new Jitter.Held();
    private int settleAtTick = -1;

    // ---- manual session (see manualTick) ----
    private boolean manualOn;
    /** The session is over but the player's slot isn't back yet: a screen is open, or another module has the hands. */
    private boolean manualSlotDue;
    /** The base our last crystal click went to while its crystal is still awaited, or null. */
    private BlockPos manualBase;
    private int manualPlaceTick = ManualCrystals.NEVER;
    /** The session's last click of any kind, and the last tick the crosshair was on a base or a crystal. */
    private int manualClickTick = ManualCrystals.NEVER;
    private int manualOnBaseTick = ManualCrystals.NEVER;
    /** The crystal being broken: from when its break reaction counts, how long that is, and our last hit on it. */
    private int manualCrystalId = -1;
    private int manualSeenAt;
    private int manualReact;
    private int manualHitTick = ManualCrystals.NEVER;

    // ---- idle ----
    private int idleTicks;
    private int cooldown;
    /** Yield to mouse: a flick away from the spot, remembered while its last crystal is finished. */
    private final MouseYield mouseYield = new MouseYield();
    private int pausedTicks;
    /** Ticks another module has held the hands for while a spot is engaged; the spot is kept, not thrown away. */
    private int handsPaused;
    private int searchWait;

    // ---- status ----
    private String dropWhy;
    private int dropTick = -1000;
    private String visualLabel;
    private Object seenLevel;
    private SearchContext ctx;
    private int ctxTick = -1;
    private String noTargetWhy;

    // ---- debug ----
    private int solves;
    private long engineNanos;
    private LivingEntity blastWho;
    private float blastPred;
    private float blastHpBefore;
    private float blastMaxDrop;
    private int blastTick = -1;

    public CrystalAura() {
        super("Crystal Aura", "Places and blows up end crystals near your opponents, timed for the moment they can "
                + "take damage again.", Category.COMBAT);
        group("Activation");
        activation = add(new ModeSetting("Activation", "After a hit: only runs on someone you just hit. Always: runs "
                + "whenever there's a good spot. Hold key: runs while you hold the key.",
                "After a hit", "After a hit", "Always", "Hold key"));
        holdKey = add(new KeybindSetting("Hold key", "Key to hold to activate Crystal Aura.", KeybindSetting.NONE)
                .hold().visibleWhen(() -> activation.is("Hold key")));
        hitWindow = add(new NumberSetting("Hit window", "Ticks after a weapon hit to keep working on that opponent.", 15, 3, 60, 1));
        requireWeapon = add(new BoolSetting("Require weapon", "Only run with a weapon, pickaxe, crystal, totem, or empty "
                + "hand.", true));
        waitForHit = add(new BoolSetting("Wait for your hit", "Pause when you switch to a weapon until you land a hit "
                + "with it. Only applies when an opponent is close and not above you.", true));
        pauseOnUse = add(new BoolSetting("Pause on use key", "Pause while you hold the use key. Does not apply to "
                + "Manual mode.", true));
        yieldToMouse = add(new BoolSetting("Yield to mouse", "A quick mouse flick away from the spot releases it and gives "
                + "the camera back.", true));
        yieldAmount = add(new NumberSetting("Yield above", "How far you must flick the mouse away, in degrees, to release "
                + "the spot.", 15, 3, 90, 1)
                .visibleWhen(yieldToMouse::get));

        group("Manual");
        manualMode = add(new BoolSetting("Manual mode", "Hold right click with a sword to spam crystals wherever you "
                + "look. Places obsidian first if there isn't any. It never targets anyone or moves your camera, and "
                + "there's no damage limit, so your own crystals can kill you.", false));
        manualOverride = add(new BoolSetting("Manual override", "Only use Manual mode and turn off everything else "
                + "Crystal Aura does.", false));

        group("Targeting");
        targetRange = add(new NumberSetting("Target range", "Maximum distance to target an opponent, in blocks.", 8, 2, 12, 0.5));
        priority = add(new ModeSetting("Priority", "Who to target first when there are several opponents. The one you "
                + "just hit always comes first.",
                "Closest", "Closest", "Lowest health", "Most damage"));
        ignoreNaked = add(new BoolSetting("Ignore naked", "Skip players wearing no armor.", false));
        ignoreNames = add(Friends.list(new TextSetting("Ignore names", "Players to never target, separated by commas.",
                "", 256).personal()));
        targetMobs = add(new BoolSetting("Target mobs", "Also target hostile mobs.", false));
        targetCreative = add(new BoolSetting("Target creative", "Also target players in creative mode. You can't hurt "
                + "them, so this is only useful for testing.", false));

        group("Damage");
        minDamage = add(new NumberSetting("Min damage", "Minimum damage in half hearts for a spot, counting armor and hurt "
                + "time.", 6, 0, 36, 0.5));
        holeMinDamage = add(new NumberSetting("Hole min damage", "Lower minimum damage in half hearts against a surrounded "
                + "opponent during your knock-up.", 2, 0, 36, 0.5));
        maxSelfDamage = add(new NumberSetting("Max self damage", "The most damage a crystal can deal to you, in half "
                + "hearts. Allows 2 more against opponents with Thorns. Doesn't apply to Manual mode.",
                10, 0, 36, 0.5));
        antiSuicide = add(new BoolSetting("Anti suicide", "Never place or break a crystal that could kill you or "
                + "knock you into the void. Doesn't apply to Manual mode.", true));
        safetyMargin = add(new NumberSetting("Safety margin", "Extra health to keep on top of the estimated damage, "
                + "in half hearts. 1 lower against opponents with Thorns.",
                2, 0, 10, 0.5).visibleWhen(antiSuicide::get));
        lethalOverride = add(new BoolSetting("Lethal override", "Use a spot that would kill or pop the opponent even below Min "
                + "damage.", true));
        protectFriends = add(new BoolSetting("Protect friends", "Never place or break a crystal that would hurt a "
                + "friend or teammate too much, even when it's aimed at someone else. Also applies to Manual mode.",
                false));
        maxFriendDamage = add(new NumberSetting("Max friend damage", "The most damage a crystal can deal to a friend, "
                + "in half hearts. One that could kill them is never used.", 4, 0, 36, 0.5)
                .visibleWhen(protectFriends::get));
        protectLoot = add(new BoolSetting("Protect loot", "After a player dies nearby, don't place or break crystals "
                + "within 12 blocks of their items until they are picked up. Also applies to Manual mode.", false));
        lootTime = add(new NumberSetting("Loot time", "How long to protect items nobody picks up.", 20, 5, 120, 5)
                .unit(" s").visibleWhen(protectLoot::get));

        group("Spot");
        switchGain = add(new NumberSetting("Switch if better by", "Minimum damage advantage needed to move to a new spot.",
                5, 0, 20, 0.5));
        maxTurn = add(new NumberSetting("Max turn", "Skip spots that require turning more than this many degrees.", 75, 15, 180, 5));
        obsidianMode = add(new ModeSetting("Place obsidian", "Never: only use blocks that are already there. After a "
                + "hit: place obsidian for the opponent you hit, or if there's no good spot close by. When "
                + "needed: also place it when that spot is clearly better.", "After a hit",
                "Never", "After a hit", "When needed"));
        obsidianLimit = add(new NumberSetting("Obsidian limit", "Maximum obsidian blocks placed per 10 seconds by automatic "
                + "placement.", 3, 1, 10, 1).visibleWhen(() -> !obsidianMode.is("Never")));

        group("Breaking");
        breakMode = add(new ModeSetting("Break", "Own: only break crystals it placed. Any: also break crystals already "
                + "near the opponent.", "Any", "Own", "Any"));
        antiWeakness = add(new BoolSetting("Anti weakness", "With Weakness, switch to an item that can still break crystals.", true));
        breakAttempts = add(new NumberSetting("Break attempts", "Maximum hits on one crystal before giving up.", 3, 1, 6, 1));
        removeOnHit = add(new BoolSetting("Crystal optimizer", "Hide a crystal as soon as you hit it, so you can "
                + "place the next one without waiting, like crystal optimizer mods. It comes back if the server didn't "
                + "break it.", true));

        group("Timing");
        speed = add(new ModeSetting("Speed", "Sets the timings below all at once. Gentle is the safest and Max is the "
                + "fastest.",
                "Normal", speedModes())).onChange(this::applySpeed);
        speedUpKey = add(new KeybindSetting("Speed up key", "Key to step Speed one preset faster. Unbound by default.", KeybindSetting.NONE));
        speedDownKey = add(new KeybindSetting("Speed down key", "Key to step Speed one preset slower. Unbound by default.", KeybindSetting.NONE));
        breakReaction = add(new RangeSetting("Break reaction", "How many ticks to wait before breaking a crystal "
                + "after it appears. For your own crystals this counts from your click.",
                0, 1, 0, 10, 1).unit(" ticks").legacy("break_delay", "break_delay")).onChange(v -> speedEdited());
        settleTicks = add(new NumberSetting("Settle time", "How many ticks to aim at the spot before clicking. 0 "
                + "clicks right away.", 0, 0, 5, 0))
                .onChange(v -> speedEdited());
        waitOutHurt = add(new BoolSetting("Wait out hurt time", "Wait until your opponent can take damage again if "
                + "breaking the crystal now would do much less.", true)).onChange(v -> speedEdited());
        lineUpTicks = add(new BoolSetting("Line up ticks", "Lines up your game's ticks with the server at very low "
                + "ping, so you don't lose crystals to bad timing. Undone if it doesn't help.", true));

        group("Camera");
        turnSpeed = add(new RangeSetting("Turn speed", "Camera turn speed in degrees per second, from low to high end.",
                200, 1800, 5, 3000, 5)
                .unit("°/s").logScale().legacy("min_speed", "max_speed")).onChange(v -> speedEdited());
        aimPoint = add(new ModeSetting("Aim point", "Where to aim on the block or crystal: nearest point, center, or random.", "Nearest", "Nearest", "Center", "Random"));
        pull = add(new NumberSetting("Pull", "How much of your own mouse movement is blocked while the aura works a "
                + "spot. At 100% you can't move the camera until it lets go. Doesn't change how fast it turns.",
                70, 0, 100, 1).unit("%")
                .formerDefault(1, 100));
        keepView = add(new BoolSetting("Keep view", "Keep your screen where you're looking while the aura turns your "
                + "player. You still walk the way you're looking.", false));
        lookBack = add(new BoolSetting("Look back", "Turn back to where you looked half a second after stopping. Moving the "
                + "mouse cancels it.", false)
                .visibleWhen(() -> !keepView.get()));

        group("Items");
        preferOffhand = add(new BoolSetting("Prefer offhand", "Place crystals from your offhand without switching away from your weapon.", true));
        swapBack = add(new BoolSetting("Swap back", "Return to your hotbar slot half a second after stopping.", true));
        pearlBack = add(new BoolSetting("Switch back to pearl", "Switch to your pearls when it's done if your "
                + "opponent got away.", false));
        pearlBackRange = add(new NumberSetting("Pearl back beyond", "Distance in blocks before switching back to your pearl slot. 0 "
                + "always switches.", 5, 0, 16, 0.5)
                .unit(" blocks").visibleWhen(pearlBack::get));

        group("Render");
        showTarget = add(new BoolSetting("Show target", "Outline the spot it is working on.", true));
        baseColor = add(new ColorSetting("Crystal color", 0xFFB46BFF).visibleWhen(showTarget::get));
        obsidianColor = add(new ColorSetting("Obsidian color", 0xFF6B8CFF).visibleWhen(showTarget::get));
        addVisuals("Shows the active spot with its reach and blast radius, placed obsidian, the target, and expected damage.");
        addTagSize();

        // a block view is solved only for the few best candidates of a search, and only on the game thread
        views = (base, click, face, standing, target, clickTick) -> {
            solves++;
            // First choice: a view clear of every body the opponent may hold around the click's arrival (their
            // predicted path plus the lag and key smear the server can still see), and for a click going out now or
            // next tick also of the body as it is drawn: that one trails the server's, and it is what the game's own
            // crosshair meets. Those predicted boxes are a preference, never a veto: when none is clear, ask again
            // judging the opponent where they really are now or where the single predicted body will be, so ping and
            // lag boxes cannot make a workable spot look dead.
            Entity mover = target.entity();
            boolean later = clickTick > ticks + 1;
            AABB drawn = later ? null : mover.getBoundingBox();
            List<AABB> blockers = engine.targetBoxes(target, clickTick);
            Crosshair.Aim a = solveFor(base, click, face, standing, mover, drawn, blockers);
            if (a == null) {
                Entity near = later ? mover : null;
                AABB at = later ? engine.predict(target, clickTick).box() : null;
                a = solveFor(base, click, face, standing, near, at, null);
            }
            return a;
        };
        instance = this;
        if (DEBUG) SpotSearch.trace = line -> {
            if (hitTarget != null && ticks - hitTick <= 15) LOG.info("[CA] t=" + ticks + " cand " + line);
        };
        // there is one Crystal Aura: the mixins report to it through these
        CrystalEvents.sink = new CrystalEvents.Sink() {
            @Override
            public void attackStart(Player p, Entity target) {
                onAttackStart(p, target);
            }

            @Override
            public void attackSent(Player p, Entity target) {
                onAttackSent(p, target);
            }

            @Override
            public void removed(IntList ids) {
                onRemoved(ids);
            }

            @Override
            public void time(long gameTime) {
                if (!isEnabled()) return;
                engine.clock.onTimePacket(gameTime, packetTick());
            }

            @Override
            public void heard() {
                if (isEnabled()) engine.clock.onHeard(packetTick());
            }

            @Override
            public void teleported() {
                if (!isEnabled()) return;
                engine.clock.onTeleport(packetTick());
                viewDirty = true; // the eye jumped: a view solved from the old one lands somewhere else
            }

            @Override
            public void thorns(Entity wearer) {
                if (!isEnabled()) return;
                engine.noteThorns(wearer, packetTick());
            }
        };
        BlockChanges.listenVerified(this::onVerified);
        advanced("Hit window", "Yield above", "Manual override", "Hole min damage", "Safety margin",
                "Switch if better by", "Max turn", "Obsidian limit", "Break attempts", "Line up ticks",
                "Aim point", "Pull", "Pearl back beyond");
    }

    /**
     * The tick a packet belongs to. Packets are applied before the next tick runs, so one handled now is first seen by
     * the next pre-tick: counting it there keeps every answer measured the same way as the ones read in the tick.
     */
    private int packetTick() {
        return ticks + 1;
    }

    // =====================================================================================================
    // Lifecycle
    // =====================================================================================================

    @Override
    public String modernOnly() {
        return "A 1.8 server has no end crystals.";
    }

    @Override
    protected void onEnable() {
        Targets.singleplayerHint(this, targetMobs.get());
        reset();
        // this world is the one the fresh state belongs to: a level left over from the last time it ran would make the
        // first tick read a world change and reset again, throwing away a chained hit registered in between (Auto Hit
        // Crystal switches it on and hits in the same tick, often after a pearl into another dimension)
        seenLevel = mc.level;
    }

    // =====================================================================================================
    // Chained hit crystal (another module's hit hands over to the aura)
    // =====================================================================================================

    /**
     * Makes the weapon hit about to go out (this tick) start a hit crystal on {@code target}, exactly as "After a hit"
     * would: the hit's knock-up, its one free obsidian block (even with Place obsidian on Never), the breaks timed for
     * their hurt time, all with this module's own settings. Works whatever Activation is set to, and when the aura is
     * off: it is then switched on for the hit window only and turns itself off again (and is never saved as on).
     * Call it before the attack click, in the same tick.
     *
     * @return null when the aura will take the hit, otherwise why it can't (shown to the player)
     */
    public static String chain(LivingEntity target) {
        return chain(target, false, false);
    }

    /** {@link #chain} for a hit that follows a smash: its crystal waits until they can be hurt, set to or not. */
    static String chainAfterSmash(LivingEntity target) {
        return chain(target, false, true);
    }

    private static String chain(LivingEntity target, boolean smash, boolean waits) {
        CrystalAura ca = instance;
        if (ca == null) return "Crystal Aura isn't loaded";
        if (mc.player == null || target == null) return "no opponent";
        // refuse before enabling or borrowing the aura: with Manual override on, nothing may arm a chained hit
        if (!ManualRules.chainAllowed(ca.manualOverride.get())) return "manual override is on (only manual mode works)";
        if (!ca.haveCrystals()) return "no end crystals in your hotbar or offhand";
        if (!ca.isEnabled()) {
            ca.setEnabled(true, false);
            if (!ca.isEnabled()) return "Crystal Aura is locked off"; // the legacy side keeps it off
            ca.borrowed = true;
        }
        ca.chainTarget = target;
        ca.chainUntil = ca.ticks + 1 + Smash.window(ca.hitWindow.intValue(), smash);
        ca.chainWaits = waits;
        // the hit is the player's (made through the chaining module): nothing that waits for a calmer moment waits now
        ca.standDownUntil = -1;
        ca.cooldown = 0;
        ca.mouseYield.clear();
        ca.searchWait = 0;
        return null;
    }

    /** {@link #chain} for a smash about to go out after a fall of {@code fall}, which it wasn't on to count itself. */
    static void chainSmash(LivingEntity target, double fall) {
        if (chain(target, true, true) == null) instance.serverFall = fall;
    }

    /** Whether {@link #chain} has what it needs. */
    static boolean canChain() {
        CrystalAura ca = instance;
        return ca != null && mc.player != null && ManualRules.chainAllowed(ca.manualOverride.get())
                && ca.haveCrystals();
    }

    /** Whether crystals would follow a hit of yours on someone right now: Auto Mace smashes for the lift then. */
    static boolean followsHits() {
        CrystalAura ca = instance;
        if (ca == null || !ca.isEnabled() || mc.player == null || ca.manualOverride.get()) return false;
        return ca.haveCrystals() && (!ca.act("Hold key") || ca.holdKeyDown());
    }

    /** Whether a chained hit crystal is running (or waiting for its hit). */
    public static boolean chaining() {
        CrystalAura ca = instance;
        return ca != null && ca.isEnabled() && ca.chainLive();
    }

    /** Whether it has a spot to crystal an opponent from right now. */
    public static boolean hasSpot() {
        CrystalAura ca = instance;
        return ca != null && ca.isEnabled() && ca.mode != Mode.IDLE && ca.spot != null;
    }

    /** Whether Crystal Aura currently holds the shared hands lock (for a chained hit crystal or its own spot). */
    public static boolean holdsHands() {
        CrystalAura ca = instance;
        return ca != null && InputLock.holder() == ca;
    }

    /** A smash does so much damage that no crystal counts before their hurt time is over, so then it always waits. */
    private boolean waitsOutHurt() {
        return waitOutHurt.get() || chainWaits && chainLive() || hitSmash && hitWindowOpen();
    }

    private boolean chainLive() {
        return chainTarget != null && ticks <= chainUntil;
    }

    /** Whether the player asks for a manual session: right-click physically held with a sword in their own hand. */
    private boolean manualHeld() {
        if (mc.player == null || mc.options == null) return false;
        // held for real: a hold another module makes on the key is not the player's right-click
        return ManualRules.manualHeld(manualMode.get(), manualOverride.get(),
                InputSim.heldPhysically(mc.options.keyUse), handItem().is(ItemTags.SWORDS));
    }

    /**
     * Activation as it applies right now: a chained hit crystal runs as "After a hit"; Manual override ignores normal
     * and chained activation. See {@link ManualRules#act}.
     */
    private boolean act(String mode) {
        // a borrowed aura (switched on for Auto Hit Crystal's hit) runs as "After a hit" for the whole borrow, not just
        // the chain window: otherwise a player whose Activation is Always keeps it controlling the fight afterwards
        return ManualRules.act(mode, manualOverride.get(), activation.get(), chainLive(), borrowed);
    }

    @Override
    protected boolean lent() {
        return borrowed; // Auto Hit Crystal's hit: on for the hit window only, not the player's own on
    }

    /** Forget the fight: on enable, and when the world changes under it. */
    private void reset() {
        engine.reset();
        engine.ghosts.clear();
        restoredIds.clear();
        obsOpen = false;
        mode = Mode.IDLE;
        spot = null;
        info = null;
        dropWhy = null;
        ownIds.clear();
        parked.clear();
        breaches.clear();
        obsidianTicks.clear();
        cooldown = 0;
        mouseYield.clear();
        searchWait = 0;
        idleTicks = 0;
        pausedTicks = 0;
        handsPaused = 0;
        originalSlot = -1;
        ourSlot = -1;
        seenPicks = InputSim.pickCount();
        modulePick = -1;
        modulePickTick = -1;
        lastSlotSeen = InputSim.selectedSlot();
        standDownUntil = -1;
        standDownFrom = -1;
        lookPending = false;
        aimSettle.reset();
        crosshairTick = -1;
        crosshairHit = null;
        hitTarget = null;
        hitTick = -10_000;
        hitSmash = false;
        hitBreakSent = false;
        freeBlockUsed = false;
        pendingHit = null;
        pendingAttackId = -1;
        sentTick = -1;
        verifiedState = null;
        awaitingBlock = false;
        moveOn = false;
        hurtDue = -1;
        breachUntil = -1;
        removeOnHitSuspendedUntil = -1;
        ctx = null;
        ctxTick = -1;
        blastTick = -1;
        backWho = null;
        back.clear();
        forgetManual();
    }

    @Override
    protected void onDisable() {
        // crystals we took out of our world that the server never confirmed go back: if it did break them, its
        // remove packet will take them out again
        if (mc.level != null) {
            for (GhostTracker.Pending p : engine.ghosts.all()) {
                if (mc.level.getEntity(p.id()) == null) restore(p);
            }
        }
        engine.ghosts.clear();
        // the mouse goes back to the player even if another module took the hands over before this tick, but a turn
        // the holder is already making is theirs: an engaged spot can now be waiting out another module's hands
        if (MouseSim.active() && !MouseSim.returning() && (ownTurn() || !InputLock.heldByOther(this))) MouseSim.stop();
        MouseSim.stopGlide();
        releaseView(); // your player turns back onto your view
        if (mc.player != null && !InputLock.heldByOther(this)) {
            // a manual session gives the player's slot back whatever Swap back says
            int back = !manualOn && !manualSlotDue ? restoreTarget() : ownSwapHeld() ? originalSlot : -1;
            if (back >= 0) InputSim.returnSlot(back);
        }
        InputLock.release(this);
        forgetManual();
        mode = Mode.IDLE;
        spot = null;
        originalSlot = -1;
        info = null;
        borrowed = false;
        chainTarget = null;
        chainUntil = -1;
    }

    // =====================================================================================================
    // Events (all on the game thread)
    // =====================================================================================================

    /**
     * The attack's HEAD: the server's view of the hit is captured before the game's attack clears the sprint
     * ({@code player.attack}) and resets the charge (right after it). Only a hit on a target with a weapon counts; the hit is committed at the TAIL, once the packet is out.
     */
    private void onAttackStart(Player p, Entity target) {
        if (!isEnabled() || p != mc.player || mc.player == null) return;
        pendingHit = null;
        if (!(target instanceof LivingEntity le) || target instanceof EndCrystal) return;
        // any hit with a weapon is the one the stand-down was waiting for, even on someone it wouldn't target
        if (standDownUntil >= 0 && weapon(handItem())) standDownUntil = -1;
        if (!validTarget(le)) return;
        // a hit made with the aura's own hotbar swap in hand is still the player's hit: its obsidian isn't a weapon
        if (requireWeapon.get() && !holdingWeapon(handItem()) && !ownSwapHeld()) return;
        boolean sprintCharged = mc.player.isSprinting() && mc.player.getAttackStrengthScale(0.5f) > 0.9f;
        pendingHit = new KnockbackPrior.Hit(mc.player.getX(), mc.player.getZ(), ((dev.erebus.client.mixin.LocalPlayerAccess) mc.player).erebus$yRotLast(), sprintCharged,
                WeaponMath.knockbackLevel(mc.player.getMainHandItem(), mc.player));
        ItemStack main = mc.player.getMainHandItem();
        pendingSmash = main.getItem() instanceof MaceItem
                && MaceMath.smash(mc.player.onGround(), mc.player.isFallFlying(),
                mc.player.hasEffect(MobEffects.SLOW_FALLING), mc.player.getAbilities().flying, serverFall);
        if (!Smash.chains(pendingSmash, WeaponMath.windBurst(main, mc.player))) {
            dbg("hit", "target", le.getName().getString(), "ignored", "wind burst");
            pendingHit = null;
            return;
        }
        pendingSwordF = WeaponMath.hitF(mc.player, WeaponMath.crit(mc.player), pendingSmash ? serverFall : 0);
        pendingHitTarget = le;
        pendingHitTick = ticks;
    }

    /** The attack's TAIL: the attack packet really was sent. */
    private void onAttackSent(Player p, Entity target) {
        if (!isEnabled() || p != mc.player || mc.player == null) return;
        // our own break: only the crystal we queued, in the tick we queued it (the player's own clicks land here too)
        if (target instanceof EndCrystal c && c.getId() == pendingAttackId && pendingAttackTick == ticks) {
            sentTick = ticks;
            if (spot != null) {
                // reported now, not when queued, so a click the game swallowed can't fake a hurt window
                spot.target().ourBlast(ticks, pendingAttackF, engine.latency);
                if (spot.target().entity() == hitTarget && hitLive()) hitBreakSent = true;
                LivingEntity who = spot.target().entity();
                blastWho = who;
                rememberOpponent(who); // the blast just went off: where it puts them down is the pearl's measure
                blastPred = spot.dealt();
                blastHpBefore = who.getHealth() + who.getAbsorptionAmount();
                blastMaxDrop = 0;
                blastTick = ticks;
            }
            placeWithBreak(c);
            return;
        }
        if (pendingHit == null || target != pendingHitTarget || pendingHitTick != ticks) return;
        LivingEntity le = pendingHitTarget;
        TargetTrack.Landed landed = engine.track(le).ourHit(ticks, pendingHit, pendingSwordF, pendingSmash,
                engine.latency);
        // A hit that left them as they were starts nothing: their shield took it whole, or it fell in their hurt time
        // (a weak tap right after a blast, with the charge the break used up). No knockback reaches them either way, so
        // there is no lift for a crystal to catch, only a crystal (and often obsidian) spent at someone standing there.
        // An axe on a shield still counts: it puts the shield down, and the blast then lands.
        if (landed == TargetTrack.Landed.HURT_TIME
                || landed == TargetTrack.Landed.BLOCKED && !Shields.disables(handItem())) {
            dbg("hit", "target", le.getName().getString(), "f", pendingSwordF, "ignored", landed);
            pendingHit = null;
            return;
        }
        // another hit on the same lift is the same knock-up: it keeps the one free block it already had
        boolean sameLift = le == hitTarget && ticks - hitTick <= hitTicks() && !le.onGround();
        if (!sameLift) freeBlockUsed = false;
        if (mode != Mode.IDLE && spot != null && spot.target().entity() != le) replan = true; // another one: their spot
        hitTarget = le;
        hitTick = ticks;
        hitSmash = pendingSmash;
        hitBreakSent = false;
        rememberOpponent(le); // where the knock-up puts them down is what the pearl back is measured from
        standDownUntil = -1; // your weapon hit: the crystal after it is the aura's again
        dbg("hit", "target", le.getName().getString(), "sprint", pendingHit.sprintCharged(), "kb", pendingHit.knockbackLevel(),
                "f", pendingSwordF);
        pendingHit = null;
        // nothing that was waiting for a calmer moment waits now: the whole chance is the knock-up's airtime
        cooldown = 0;
        mouseYield.clear();
        searchWait = 0;
    }

    private void onRemoved(IntList ids) {
        if (!isEnabled() || mc.level == null) return;
        int now = packetTick();
        for (int i = 0; i < ids.size(); i++) {
            int id = ids.getInt(i);
            int d = engine.ghosts.serverRemoved(id, now);
            if (d >= 0) {
                engine.latency.sample(d);
                restoredIds.remove(id);
                dbg("answer", "kind", "break", "ticks", d);
            } else if (cycle == Cycle.BREAK_SENT && armed != null && id == armed.getId() && !removedLocally && !breakAnswered) {
                // Crystal optimizer off: the server's own removal is the answer to the break
                breakAnswered = true;
                engine.latency.sample(now - t0);
                dbg("answer", "kind", "break", "ticks", now - t0);
            }
        }
    }

    /** Every server block update, before the client's prediction decides whether to show it. */
    private void onVerified(BlockPos pos, BlockState after) {
        if (!isEnabled() || !obsOpen || !pos.equals(obsPos)) return;
        if (packetTick() <= obsT0) return; // from before our click
        verifiedState = after;
        verifiedAt = packetTick();
    }

    // =====================================================================================================
    // The tick
    // =====================================================================================================

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            forgetManual();
            MouseSim.stopGlide();
            if (mode != Mode.IDLE) MouseSim.stop(); // a turn left running would keep holding the camera on the next world
            releaseView();
            mode = Mode.IDLE;
            spot = null;
            InputLock.release(this);
            if (borrowed) setEnabled(false, false);
            return;
        }
        if (mc.level != seenLevel) { // another dimension or server: nothing from the old one applies (or is looked back to)
            if (seenLevel != null) {
                if (mode != Mode.IDLE && !InputLock.heldByOther(this)) MouseSim.stop();
                releaseView();
                InputLock.release(this);
                reset(); // the old world's entities are gone with it: nothing to put back
            }
            seenLevel = mc.level;
        }
        pollSpeedKeys();
        long start = DEBUG ? System.nanoTime() : 0;
        engine.beginTick(++ticks);
        serverFall = fallTrack.update(mc.player, serverFall, AutoMace.keyPush());
        observeSettle();
        if (DEBUG && hitTarget != null && ticks - hitTick <= 15 && engine.existingTrack(hitTarget) != null) {
            Vec3 f = engine.existingTrack(hitTarget).serverFeet();
            dbg("pos", "server", String.format(Locale.ROOT, "%.2f,%.2f,%.2f", f.x, f.y, f.z), "ground", hitTarget.onGround());
        }
        engine.latency.tpsFactor(20.0 / Math.max(1.0, engine.clock.tps()));
        watchWeaponDraw();
        ctx = null;
        ghostUpkeep();
        obsidianUpkeep();
        blastLog();
        watchLanding();
        if (ourSlot >= 0 && InputSim.selectedSlot() != ourSlot && !slotLent()) {
            // the player picked another slot: the hand is theirs again, and what they had before the aura took it no
            // longer matters (Swap back would only undo their pick, Require weapon would judge the wrong item). With a
            // spot still in progress the next click takes the hand again, so their pick is what it has to give back.
            ourSlot = -1;
            originalSlot = mode == Mode.IDLE || manualOn || manualSlotDue ? -1 : InputSim.selectedSlot();
        }
        boolean anchors = AutoSafeAnchor.spammingAnchors();
        if (anchors && yieldToSafeAnchor()) return;
        if (!anchors && manualTick()) return;
        if (mode != Mode.IDLE && !InputLock.tryClaim(this)) {
            // another module has the hands for a moment (Auto Totem's swap, Anti D-Tap's totem, Auto Pot's heal):
            // keep the spot and its clocks instead of throwing the engagement away with a cooldown. A hit's second
            // crystal is due within a few ticks, and a fresh search after the wait is usually too late for it. Only
            // a holder that never lets go costs the spot. The aura's own turn is stopped, but a turn the holder has
            // retargeted is theirs: any turn after the first tick is, even one that ends next to our view.
            if (handsPaused == 0) {
                if (ownTurn()) MouseSim.stop();
                MouseSim.stopGlide();
            }
            releaseView(); // the screen is the holder's while it has the hands
            info = "waiting: " + InputLock.holderName();
            handsPaused++;
            freezeClocks();
            // a crystal of ours being seen through can't be broken while the hands are elsewhere: its budget waits too,
            // so it isn't walked away from the tick the holder lets go
            if (mode == Mode.FINISH) finishUntil++;
            if (handsPaused > HANDS_PAUSE_TICKS) {
                handsPaused = 0;
                dropLock();
                return;
            }
            updateLabel();
            return;
        }
        handsPaused = 0;
        // Keep view: the screen stays on the player's own view while the aura works the spot
        if (mode != Mode.IDLE) holdView();
        if (mode == Mode.IDLE) {
            idle();
            // a spot found this tick is worked in this same tick: on a hit the turn is the whole race
        }
        if (mode != Mode.IDLE) {
            engaged();
            if (mode == Mode.IDLE && cooldown == 0) {
                // the spot has just ended: look for the next one now, while the hand is still moving, instead of
                // standing at the old one for a tick. A click that went out this tick only holds the next one back.
                idle();
                if (mode != Mode.IDLE) engaged();
            }
        }
        holdHand();
        // switched on for a chained hit crystal: off again once it is over and nothing is in progress
        if (borrowed && !chainLive() && mode == Mode.IDLE) {
            setEnabled(false, false);
            return;
        }
        updateLabel();
        if (DEBUG) {
            engineNanos += System.nanoTime() - start;
            if (ticks % 20 == 0) {
                dbg("engine", "us", engineNanos / 20_000, "rays", engine.exposureCache().raysThisTick(), "solves", solves);
                dbg("latency", "answer", String.format(Locale.ROOT, "%.2f", engine.latency.answer()), "timeout",
                        engine.latency.timeout(), "tps", String.format(Locale.ROOT, "%.1f", engine.clock.tps()));
                engineNanos = 0;
                solves = 0;
            }
        }
    }

    /**
     * The optimizer: the attack went out this tick, so the crystal leaves our world now, at the end of the tick, and
     * the next tick's place click lands on an empty base. The server handles our packets in order (break, then place),
     * so if the break took, that crystal is out of the column by the time the place is handled (the place still has
     * its own checks: reach, air above, nobody else in the column). Client world only; nothing is sent.
     */
    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) return;
        if (sentTick == ticks && pendingAttackId >= 0 && removeOnHitActive() && !mc.player.isSpectator()
                && !engine.clock.settling(ticks, engine.latency)) {
            Entity e = mc.level.getEntity(pendingAttackId);
            if (e instanceof EndCrystal c && (manualOn || c == armed) && !c.isRemoved()) removeLocally(c);
        }
        // the player has moved for this tick: aim for the next tick's pick from where they are now
        aimAfterMove();
    }

    private void removeLocally(EndCrystal c) {
        BlockPos base = c.blockPosition().below();
        engine.ghosts.removed(c.getId(), c.getUUID(), c.position(), base, ticks);
        // the reason the game's own remove packet uses
        mc.level.removeEntity(c.getId(), Entity.RemovalReason.DISCARDED);
        removedLocally = true;
    }

    /**
     * The next crystal's place click, in the break's own tick. The game handles this tick's attack clicks before its
     * use clicks, both against the crosshair it picked at the start of the tick: that pick lands on the crystal, so a
     * place clicked in the same tick went to the crystal we had just broken, and the place had to wait a tick. That
     * tick was the cycle's limit: a crystal every other tick at best (10 a second), and the break's answer on top of
     * that with any ping. So, with the optimizer, the crystal leaves our world the moment the attack has gone out, the
     * crosshair is picked again (what the next frame would show anyway), and if it now lands on the base and the crystal
     * fits there, use is clicked: the game handles it in this same key step. The server gets the break and then the
     * place, in that order, and handles them in one go. Nothing is sent but the two clicks. Settle time 0 only: two
     * clicks in one tick are what a gentler setting is meant to avoid.
     *
     * <p>A manual session has no spot and no Settle time: its crystal goes on whatever base the crosshair is on once
     * the broken one is out of the way.
     */
    private void placeWithBreak(EndCrystal c) {
        samePlaceTick = -1;
        if (c.isRemoved()) return;
        if (InputLock.lost(this)) return; // another module took the hands since our tick: no click of ours on top
        if (!manualOn && (spot == null || mode != Mode.ENGAGED || cycle != Cycle.BREAK_SENT || armed != c
                || settleTicks.intValue() > 0 || !c.blockPosition().below().equals(spot.base()))) return;
        if (!removeOnHitActive() || mc.player.isSpectator() || engine.clock.settling(ticks, engine.latency)) return;
        if (crystalSlot() != -1 || pending(mc.options.keyUse) || mc.gameMode.isDestroying()) return; // a swap would come a tick late
        removeLocally(c);
        if (!manualOn && (moveOn || placeWait() > 0)) return; // the next one goes somewhere better, or later
        ((dev.erebus.client.mixin.MinecraftAccess) mc).erebus$pick(1f);
        if (manualOn) {
            if (manualLook(mc.hitResult).crystalFits() && mc.hitResult instanceof BlockHitResult b
                    // another base may have come under the crosshair
                    && !placeUnanswered(b.getBlockPos())
                    && manualSpares(CrystalEngine.center(b.getBlockPos()), null)) {
                placeManual(b.getBlockPos(), true);
            }
            return;
        }
        BlockPos base = spot.base();
        if (!Crosshair.hits(mc.hitResult, base, null) || !PlaceRules.isBase(mc.level.getBlockState(base))
                || !engine.crystalFitsNow(base, spot.target(), ticks)) return;
        if (!InputSim.click(mc.options.keyUse)) return;
        samePlaceTick = ticks;
        placeClicked();
        statUses++;
        dbg("click", "use", "cycle", "with break");
    }

    /** A crystal's place click goes out in this tick, whichever way it was made. */
    private void placeClicked() {
        lastPlaceTick = ticks;
        TickPhase.clicked(answersTellTime());
    }

    /** The crystal of our last place click is there: how long that took may call for a shift of the client's tick. */
    private void lineUp(EndCrystal c, int took) {
        double shift = TickPhase.answered(c.getId(), took, answersTellTime());
        if (shift > 0) dbg("shift", "ms", String.format(Locale.ROOT, "%.1f", shift), "fps", mc.getFps());
    }

    /** Line up ticks is on, and an answer now depends on the two clocks rather than on a teleport or a lag spike. */
    private boolean answersTellTime() {
        return lineUpTicks.get() && !engine.clock.settling(ticks, engine.latency) && !serverStalled();
    }

    private boolean removeOnHitActive() {
        return removeOnHit.get() && ticks >= removeOnHitSuspendedUntil;
    }

    // =====================================================================================================
    // Ghosts: crystals we took out that the server may still have
    // =====================================================================================================

    private void ghostUpkeep() {
        // back on its own (a re-pair or a late add packet): the server still has it, and the cycle sees it again
        for (GhostTracker.Pending p : engine.ghosts.all()) {
            if (!p.restoredOnce() && mc.level.getEntity(p.id()) != null) engine.ghosts.resolved(p.id());
        }
        // in a lag spike the remove packets are only late: nothing is put back, or counted against Crystal optimizer,
        // until the server is heard from again (its late packets are handled before the tick that follows)
        if (serverStalled()) return;
        // no remove packet in time: the server kept it. A ghost on the spot whose place is still on its way is left
        // alone: the new crystal is the answer that is coming, and restoring the old one would make the spot break it
        // again (at ping the place can take longer than the smoothed timeout).
        BlockPos workingBase = manualOn ? manualBase : spot == null ? null : spot.base();
        boolean placeInFlight = manualOn ? manualBase != null : mode != Mode.IDLE && cycle == Cycle.PLACE_SENT;
        for (GhostTracker.Pending p : engine.ghosts.expired(ticks, engine.latency.timeout() + 2)) {
            if (mc.level.getEntity(p.id()) != null) continue; // standing again: the cycle breaks it again
            if (GhostTracker.waitsForPlace(p, workingBase, placeInFlight)) continue;
            switch (GhostTracker.expiry(p, crystalOn(p.base()) != null)) {
                case ANSWERED -> { // a crystal stands there: the break landed. Not restored, not parked, no strike
                    engine.ghosts.spawnedOn(p.base());
                    dbg("ghost", "answered", p.id(), "base", p.base().toShortString());
                }
                case RESTORE -> {
                    if (!restore(p)) abandon(p);
                }
                case ABANDON -> abandon(p); // the second time on one crystal: leave it hidden, and keep away from there
            }
        }
        if (removeOnHitActive() && engine.ghosts.strikes(ticks, 200) >= 3) {
            removeOnHitSuspendedUntil = ticks + 600;
            dbg("ghost", "suspend");
            chat("Crystals kept coming back after breaking. Crystal optimizer is paused for 30 seconds.");
        }
    }

    /**
     * Nothing from the server for longer than its usual time packets leave between them: it (or the connection) has
     * stalled, and every answer is late. Shorter stalls can't be told apart from a quiet server this way.
     */
    private boolean serverStalled() {
        return engine.clock.overdue(ticks);
    }

    /**
     * Puts a crystal we removed back into our world, with the server's own id, so the server's later remove packet (if
     * the break did take) removes it again. Only on its base, and only where no other crystal now stands.
     */
    private boolean restore(GhostTracker.Pending p) {
        if (!PlaceRules.isBase(mc.level.getBlockState(p.base())) || crystalOn(p.base()) != null) return false;
        EndCrystal e = new EndCrystal(EntityTypes.END_CRYSTAL, mc.level);
        // snapTo sets the old position too, as the game's own spawn does, so it isn't drawn sliding in from the origin
        // before its first tick (a restore on disable runs outside a tick)
        e.snapTo(p.pos().x, p.pos().y, p.pos().z);
        e.setId(p.id());
        e.setUUID(p.uuid());
        e.setShowBottom(false);
        mc.level.addEntity(e);
        engine.ghosts.markRestored(p.id());
        restoredIds.add(p.id());
        Iterator<Integer> it = restoredIds.iterator();
        while (restoredIds.size() > 64 && it.hasNext()) {
            it.next();
            it.remove();
        }
        dbg("ghost", "restore", "id", p.id(), "base", p.base().toShortString());
        return true;
    }

    /**
     * A place click on this base got no answer: if the crystal we took out of there is still unconfirmed, it is most
     * likely what the server refused the place for, so it is put back to be broken again. The crystal, or null when
     * there is none to put back.
     */
    private EndCrystal restoreRefused(BlockPos base) {
        GhostTracker.Pending g = engine.ghosts.pendingAt(base);
        if (g == null || g.restoredOnce() || serverStalled() || mc.level.getEntity(g.id()) != null) return null;
        if (!restore(g)) return null;
        return mc.level.getEntity(g.id()) instanceof EndCrystal c ? c : null;
    }

    private void abandon(GhostTracker.Pending p) {
        engine.ghosts.abandon(p.id(), ticks);
        parked.put(p.base(), ticks + 100);
        dbg("ghost", "abandon", "id", p.id(), "base", p.base().toShortString());
        if (spot != null && spot.base().equals(p.base()) && mode != Mode.IDLE) release("server refused", 100);
    }

    // =====================================================================================================
    // Manual session: crystals where the player's own crosshair is
    // =====================================================================================================

    /**
     * Manual mode's part of the tick. While the player holds right-click with a sword, their own crosshair says what is
     * clicked ({@link ManualCrystals}), and nothing of the spot engine runs: no opponent, no search, no rating, no
     * damage or obsidian limit, no settling. The camera is only ever read here. It is never turned, held or slowed, and
     * nothing looks back when the session ends.
     *
     * @return true when the tick is the session's (or its slot just went back), so the aura stays out of it
     */
    private boolean manualTick() {
        // claimed on every tick of the session, not only at its start: a module that took the hands leaves them free,
        // not ours, when it is done, and clicking without them would let a third one click in the same tick
        if (manualOn && (!InputLock.tryClaim(this) || slotStillLent())) {
            // another module has the hands for a moment (Auto Totem's swap): whether the session goes on is judged
            // when they are free again, as the hand says nothing about the player's sword until then
            holdBackUse();
            if (InputLock.heldByOther(this)) info = "waiting: " + InputLock.holderName();
            return true;
        }
        boolean held = !borrowed && manualHeld(); // switched on only for another module's hit: not the player's own on
        boolean runs = ManualCrystals.runs(manualOn, held, mc.player.isUsingItem(), mc.gui.screen() != null,
                haveCrystals() || lastCrystalDue(), !manualOn && held && manualMayStart());
        if (!runs) {
            if (manualOn) endManual();
            return giveSlotBack();
        }
        if (!manualOn) startManual();
        if (!ownSwapHeld()) { // the player's own slot is in hand: the one to give back, also after they changed swords
            originalSlot = InputSim.selectedSlot();
            ourSlot = -1;
        }
        holdBackUse();
        watchPlaced();
        String why = pauseReason(false, true);
        // Keep view: your player is still turning back onto your view from the spot the aura just left. A click now
        // would go where your player faces, not where your crosshair is.
        if (why == null && HeldView.engaged()) why = "turning back to your view";
        info = why;
        if (why == null) manualAct();
        return true;
    }

    /** Whether a session could start on what the crosshair is on, with the hands free (or the aura's own). */
    private boolean manualMayStart() {
        if (!haveCrystals() || InputLock.heldByOther(this) || pauseReason(false, true) != null) return false;
        // with Keep view the crosshair the player sees is the held view's, not their body's
        HitResult hit = HeldView.engaged() ? Crosshair.predict(HeldView.yaw(), HeldView.pitch()) : currentHit();
        return ManualCrystals.starts(hit.getType() == HitResult.Type.BLOCK, manualLook(hit), true,
                findSlot(Items.OBSIDIAN) >= 0);
    }

    /** The aura first lets go of everything: its spot, its turn or look back, a held view, and Pull's share. */
    private void startManual() {
        if (mode != Mode.IDLE) release(null, 0);
        MouseSim.stopReturn(this);
        MouseSim.stopGlide(); // from here on it is the player's own aim alone
        releaseView();
        lookPending = false;
        standDownUntil = -1;
        InputLock.tryClaim(this); // free: asked in manualMayStart, or just let go of
        manualSlotDue = false;
        manualBase = null;
        manualCrystalId = -1;
        manualOn = true;
        dbg("manual", "start");
    }

    private void endManual() {
        manualOn = false;
        manualBase = null;
        manualSlotDue = true;
        info = null;
        InputLock.release(this);
        dbg("manual", "end");
    }

    /**
     * The player's own slot comes back the moment a session is over, whatever Swap back says. A hotbar key is only read
     * with no screen open, so behind a menu, or while another module has the hands, it waits for that to end.
     *
     * @return true when the slot's key was pressed: the aura must not read the old slot as the player's this tick
     */
    private boolean giveSlotBack() {
        if (!manualSlotDue || mc.gui.screen() != null || InputLock.heldByOther(this) || slotStillLent()) return false;
        manualSlotDue = false;
        int back = originalSlot;
        // not over a slot the player picked, or is picking this very tick
        boolean press = ownSwapHeld() && back != InputSim.selectedSlot() && !hotbarPending();
        originalSlot = -1;
        ourSlot = -1;
        if (press) InputSim.selectSlot(back);
        return press;
    }

    /**
     * Whether the slot in hand differs from the aura's own because of another module (Anti D-Tap's totem, say), and
     * not because the player picked one: the player's slot is still the one remembered here.
     */
    private boolean slotLent() {
        // a manual session goes by what is in hand once the hands are free: it would wait for its own slot forever
        // where the other module left a different one
        if (manualOn || manualSlotDue) return InputLock.heldByOther(this) || hotbarPending();
        return InputSim.slotLent(this, ourSlot);
    }

    /** Asked after a slot the player picked was forgotten: the session's own slot isn't back in hand yet. */
    private boolean slotStillLent() {
        return ourSlot >= 0 && InputSim.selectedSlot() != ourSlot;
    }

    /** Drops a session without touching the hands: the world is gone, or the module is off. */
    private void forgetManual() {
        manualOn = false;
        manualSlotDue = false;
        manualBase = null;
    }

    /**
     * Holds back the game's own use of the held right-click during a session: with the session's obsidian or crystal in
     * hand the game would place it on its own every few ticks, and with a shield or food in the offhand it would start
     * that. The press that began the hold has queued a click too, which is dropped.
     *
     * <p>The key itself is left as it is: what stops the repeat is the game's own delay between uses, kept from running
     * out. So there is nothing to give back however the session ends, the key can't be left down behind a menu, and
     * with Use Item on Toggle, where setting the key flips it, nothing is flipped.
     */
    private void holdBackUse() {
        boolean others = InputLock.heldByOther(this);
        boolean ourItem = ownSwapHeld() && !hotbarPending();
        if (!ManualCrystals.suppressUse(manualOn, mc.player.isUsingItem(), others, ourItem)) return;
        MinecraftAccess game = (MinecraftAccess) mc;
        // the game counts it down once before it looks at it this tick
        if (game.erebus$rightClickDelay() < 2) game.erebus$setRightClickDelay(2);
        // a click queued while another module has the hands is that module's
        if (!others) ((KeyMappingAccess) mc.options.keyUse).erebus$setClickCount(0);
    }

    /** The last crystal went out and is still to be broken: the session sees it through before it ends. */
    private boolean lastCrystalDue() {
        return manualOn && manualPlaceTick == manualClickTick
                && ticks - manualPlaceTick <= engine.latency.timeout() + breakReaction.highInt() + 1;
    }

    /** What the crosshair is on, as the session's rules see it. */
    private ManualCrystals.Look manualLook(HitResult hit) {
        if (hit instanceof EntityHitResult e && e.getEntity() instanceof EndCrystal c && c.isAlive()) {
            return new ManualCrystals.Look(true, false, false, false, false);
        }
        if (!(hit instanceof BlockHitResult b) || b.getType() != HitResult.Type.BLOCK) {
            return ManualCrystals.Look.NOTHING;
        }
        BlockPos pos = b.getBlockPos();
        BlockState state = mc.level.getBlockState(pos);
        boolean base = PlaceRules.isBase(state);
        boolean usable = AnchorSequence.isClickable(state);
        return new ManualCrystals.Look(false, base,
                base && PlaceRules.loadedAndInside(mc.level, pos) && engine.crystalFitsNow(pos, null, ticks),
                !base && !usable && obsidianFits(b), usable);
    }

    /** Where a click on this block with the obsidian in {@code slot} would put it. */
    private static BlockPlaceContext obsidianCell(BlockHitResult hit, int slot) {
        return new BlockPlaceContext(mc.player, InteractionHand.MAIN_HAND, mc.player.getInventory().getItem(slot), hit);
    }

    /** Whether obsidian from the hotbar goes into the cell a click on this block fills, by the game's own rules. */
    private boolean obsidianFits(BlockHitResult hit) {
        int slot = findSlot(Items.OBSIDIAN);
        if (slot < 0) return false;
        BlockPlaceContext at = obsidianCell(hit, slot);
        BlockPos cell = at.getClickedPos();
        return at.canPlace() && PlaceRules.loadedAndInside(mc.level, cell)
                && engine.obsidianFitsNow(cell, null, ticks, false);
    }

    /** One tick of the session: at most one click, on what the crosshair is on. */
    private void manualAct() {
        HitResult hit = currentHit(); // the same raycast as this tick's pick, which runs right after us
        ManualCrystals.Look look = manualLook(hit);
        if (look.crystal() || look.base()) manualOnBaseTick = ticks;
        int obsidian = findSlot(Items.OBSIDIAN);
        boolean rested = ManualCrystals.obsidianRested(ticks, manualClickTick, manualOnBaseTick);
        switch (ManualCrystals.decide(look, haveCrystals(), obsidian >= 0, rested)) {
            case BREAK -> {
                EndCrystal c = (EndCrystal) ((EntityHitResult) hit).getEntity();
                if (manualSpares(c.position(), null)) breakManual(c);
            }
            case CRYSTAL -> {
                BlockPos base = ((BlockHitResult) hit).getBlockPos();
                if (!placeUnanswered(base) && manualSpares(CrystalEngine.center(base), null)) placeManual(base, false);
            }
            case OBSIDIAN -> {
                BlockPos cell = obsidianCell((BlockHitResult) hit, obsidian).getClickedPos();
                if (!manualSpares(CrystalEngine.center(cell), cell)) return;
                if (sendClick(mc.options.keyUse, obsidian)) manualClickTick = ticks;
            }
            case NONE -> {
            }
        }
    }

    /**
     * Whether a manual crystal at {@code center} leaves friends and loot alone (Protect friends, Protect loot). These
     * two are the only limits a session has: they are about someone else, not about you or a target.
     */
    private boolean manualSpares(Vec3 center, BlockPos extraSolid) {
        Reject others = othersCheck(center, extraSolid, rules());
        if (others != Reject.NONE) info = others.text;
        return others == Reject.NONE;
    }

    /** What Protect friends and Protect loot say to a crystal at {@code center} going off by our next click. */
    private Reject othersCheck(Vec3 center, BlockPos extraSolid, Rules rules) {
        return engine.othersCheck(center, Math.max(1, Math.ceil(engine.latency.up())), extraSolid, rules);
    }

    /**
     * Breaks the crystal under the crosshair once its break reaction is over. The next crystal goes down in the same
     * tick when it can ({@link #placeWithBreak}).
     */
    private void breakManual(EndCrystal c) {
        if (c.getId() != manualCrystalId) watchCrystal(c, ticks);
        if (ticks < manualSeenAt + manualReact) return;
        // our hit went out and the server hasn't answered it: another would only be wasted
        if (sentTick == manualHitTick && ticks - manualHitTick <= engine.latency.timeout()) return;
        int slot = breakSlot(removeOnHitActive());
        if (slot == NOTHING_BREAKS) {
            info = WEAKNESS_WHY;
            return;
        }
        if (!sendClick(mc.options.keyAttack, slot)) return;
        noteAttack(c);
        manualHitTick = ticks;
        manualClickTick = ticks;
    }

    /**
     * The one way a session's crystal goes out, on its own or in the tick of a break ({@code withBreak}, once the slot
     * and the hand are known to be right).
     */
    private void placeManual(BlockPos base, boolean withBreak) {
        if (withBreak) {
            if (!InputSim.click(mc.options.keyUse)) return;
            statUses++;
            dbg("click", "use", "cycle", "manual, with break");
        } else if (!sendClick(mc.options.keyUse, crystalSlot())) {
            return;
        }
        manualBase = base.immutable();
        manualPlaceTick = ticks;
        manualClickTick = ticks;
        placeClicked();
    }

    /** Whether another crystal click on this base would only repeat one the server hasn't settled yet. */
    private boolean placeUnanswered(BlockPos base) {
        if (base.equals(manualBase)) return true;
        // the crystal we took out of there never got its answer: the ghost check puts it back or gives it up first
        GhostTracker.Pending g = engine.ghosts.pendingAt(base);
        return g != null && ticks - g.removedTick() > engine.latency.timeout();
    }

    /** Waits for the crystal of our last place click: its break reaction counts from that click. */
    private void watchPlaced() {
        if (manualBase == null) return;
        EndCrystal c = crystalOn(manualBase);
        if (c != null && !restoredIds.contains(c.getId())) {
            own(c);
            engine.latency.sample(ticks - manualPlaceTick);
            engine.ghosts.spawnedOn(manualBase); // it was in the column: the one before it is gone on the server
            dbg("answer", "kind", "place", "ticks", ticks - manualPlaceTick);
            lineUp(c, ticks - manualPlaceTick);
            watchCrystal(c, manualPlaceTick);
            manualBase = null;
        } else if (ticks - manualPlaceTick > engine.latency.timeout()) {
            EndCrystal back = restoreRefused(manualBase);
            if (back != null) own(back);
            manualBase = null;
        }
    }

    /** This is the crystal to break next, with its break reaction counted from {@code seenAt}. */
    private void watchCrystal(EndCrystal c, int seenAt) {
        manualCrystalId = c.getId();
        manualSeenAt = seenAt;
        manualReact = rollReaction();
        manualHitTick = ManualCrystals.NEVER;
    }

    // =====================================================================================================
    // Idle: restore the slot and view once the fight pauses, then look for a spot
    // =====================================================================================================

    private void idle() {
        idleTicks++;
        if (standingDown()) {
            info = "waiting for your hit";
            return;
        }
        if (!InputLock.heldByOther(this)) {
            // while another module's item is still in hand, the swap back waits for it to go
            boolean waits = slotLent() && InputSim.selectedSlot() != originalSlot;
            if (originalSlot >= 0 && idleTicks >= RESTORE_AFTER && !manualSlotDue && !waits) {
                boolean queued = false;
                int back = restoreTarget();
                if (back >= 0 && InputLock.tryClaim(this)) {
                    // only a real press holds the search back a tick: the slot already in hand sends nothing
                    queued = InputSim.selectedSlot() != back;
                    InputSim.returnSlot(back);
                    InputLock.release(this);
                }
                originalSlot = -1;
                // no stale own-slot may outlive the player slot it is measured against: when the restored slot is the
                // sword's own slot, selected == ourSlot would otherwise make the next engage skip recording the slot
                ourSlot = -1;
                // the key is only handled later this tick: an engage now would read the old slot as the player's and
                // click with the one being restored
                if (queued) return;
            }
            if (lookPending && idleTicks >= RESTORE_AFTER) {
                lookPending = false;
                if (!keepView.get() && lookBack.get()) {
                    MouseSim.Profile back = new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), 30f,
                            TURN_CURVE, 0, 0, 1e9f);
                    MouseSim.returnTo(startYaw, startPitch, back, 0, this);
                }
            }
        }
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        if (mouseYield.rests(ticks)) return;
        if (InputLock.heldByOther(this)) {
            info = "waiting: " + InputLock.holderName() + " has the controls";
            return;
        }
        String why = pauseReason(true);
        if (why != null) {
            info = why;
            return;
        }
        if (dropWhy != null && ticks - dropTick < 20) info = "left the spot: " + dropWhy;
        if (removeOnHit.get() && ticks < removeOnHitSuspendedUntil) info = "remove on hit paused";
        if (--searchWait > 0) return;
        // every tick: a spot can open the tick after a search found none, and on a hit the search is the whole race.
        // The search itself is bounded (eight exact ratings, six view solves, a ray budget), so this doesn't run away.
        searchWait = 1;
        if (!haveCrystals()) { // also when the offhand has some but no slot lets the use fall through to it
            info = "no crystals";
            return;
        }
        SearchContext c = context();
        if (c.targets().isEmpty()) {
            info = noTargetWhy;
            return;
        }
        long start = DEBUG ? System.nanoTime() : 0;
        SearchResult r = engine.search(c);
        Spot found = r.best();
        boolean viaFallback = false;
        if ((found == null || awkward(found)) && obsidianMode.is("After a hit") && findSlot(Items.OBSIDIAN) >= 0
                && underObsidianLimit()) {
            // no existing obsidian or bedrock gives a good spot: look again, this time offering a new block
            fallbackPass = true;
            try {
                SearchResult again = engine.search(c);
                if (again.best() != null) {
                    r = again;
                    found = again.best();
                    viaFallback = found.kind() == Kind.OBSIDIAN;
                }
            } finally {
                fallbackPass = false;
            }
        }
        if (DEBUG) engineNanos += System.nanoTime() - start;
        if (found == null) {
            boolean onHit = hitLive() && c.targets().get(0).entity() == hitTarget;
            String text = r.why() == null || r.why() == Reject.NONE ? "" : ": " + r.why().text;
            if (dropWhy != null && ticks - dropTick < 20) info = "left the spot: " + dropWhy;
            else info = (onHit ? "no spot on the hit" : "no good spot") + text;
            if (onHit) dbg("nospot", "why", r.why(), "exact", r.exactRated());
            if (removeOnHit.get() && ticks < removeOnHitSuspendedUntil && !onHit) info = "remove on hit paused";
            return;
        }
        if (found.view() == null) found = found.withView(views.solve(found.base(), found.clickBlock(), found.clickFace(),
                found.kind() == Kind.STANDING ? found.standing() : null, found.target(), found.clickTick()));
        if (found.view() == null) {
            info = "no good spot: " + Reject.NO_VIEW.text;
            return;
        }
        // the one yield rule, the same as the one that lets go of an engaged spot
        if (yieldToMouse.get() && !hitLive() && !MouseSim.returning() && flickedAway(found.view())) {
            info = "yielding to your mouse";
            return;
        }
        if (engageSpot(found)) fallbackSpot = viaFallback; // after engage: its block may go down even though After a hit wouldn't offer one
    }

    /** An existing base worth weighing against a new block (After a hit): far to turn to, or barely worth a crystal. */
    private boolean awkward(Spot s) {
        double turn = s.view() == null ? 0 : Math.hypot(Mth.wrapDegrees(s.view().yaw() - mc.player.getYRot()),
                s.view().pitch() - mc.player.getXRot());
        return turn > AWKWARD_TURN || s.breach() || s.dealt() < AWKWARD_DAMAGE * minDamage.get() && !s.lethal();
    }

    private static final double AWKWARD_TURN = 45, AWKWARD_DAMAGE = 1.5;

    /**
     * Starts work on a chosen spot: claims the hands lock, remembers the player's slot and view, and engages. False
     * when another module holds the hands.
     */
    private boolean engageSpot(Spot found) {
        if (!InputLock.tryClaim(this)) return false;
        info = null;
        // the aura's own slot is never remembered as the player's: Swap back would "restore" to it
        if (originalSlot < 0 && !ownSwapHeld()) originalSlot = InputSim.selectedSlot();
        if (!lookPending && !MouseSim.returning()) {
            startYaw = mc.player.getYRot();
            startPitch = mc.player.getXRot();
        }
        lookPending = true;
        engage(found);
        return true;
    }

    /** Takes a spot: the cycle starts where the spot's kind says. */
    private void engage(Spot s) {
        // a new opponent (or a fight picked up again after a while): measure the pearl back from here unless a hit
        // this past second already recorded where they stand (or come down)
        LivingEntity who = s.target().entity();
        if (backWho != who || !back.recent(ticks, BACK_REFRESH)) rememberOpponent(who);
        mode = Mode.ENGAGED;
        holdView(); // from your view as it is now
        pausedTicks = 0;
        handsPaused = 0;
        lastClickTick = ticks;
        lastSearch = ticks; // a spot just chosen isn't second-guessed until the next recheck
        spotSince = ticks;
        clickedForSpot = false;
        lookedAgain = false;
        replan = false;
        moveOn = false;
        mouseYield.newSpot();
        setSpot(s);
        dbg("spot", "base", s.base().toShortString(), "kind", s.kind(), "dealt", s.dealt(), "taken", s.taken(),
                "score", String.format(Locale.ROOT, "%.2f", s.score()), "target",
                who.getName().getString());
    }

    private void setSpot(Spot s) {
        spot = s;
        view = s.view();
        aimSettle.reset();
        viewEye = mc.player.getEyePosition();
        viewDirty = false;
        offTargetSince = -1;
        resolvedOnce = false;
        resolveFails = 0;
        blockFails = placeFails = breakTries = lostClicks = 0;
        blockedTicks = 0;
        blockedTurn = 0;
        holdTicks = 0;
        holdLeft = 0;
        awaitingBlock = false;
        armed = null;
        EndCrystal standing = crystalOn(s.base());
        if (standing != null) {
            arm(standing);
        } else if (s.kind() == Kind.OBSIDIAN && !PlaceRules.isBase(mc.level.getBlockState(s.base()))) {
            cycle = Cycle.NEED_BLOCK;
        } else {
            toEmpty();
        }
    }

    private void arm(EndCrystal c) {
        arm(c, ticks);
    }

    /**
     * Arms a standing crystal, with its break reaction counted from {@code seenAt}: a crystal that already stood is
     * seen now, while one our own place click made is counted from that click so the reaction runs while the crystal
     * is on its way to us instead of adding to the server's answer.
     */
    private void arm(EndCrystal c, int seenAt) {
        armed = c;
        cycle = Cycle.ARMED;
        this.seenAt = seenAt;
        react = rollReaction();
        holdTicks = 0;
        breakTries = 0;
        lostClicks = 0;
        spot = withKind(spot, Kind.STANDING, c);
    }

    /** A break reaction for one crystal, in ticks. */
    private int rollReaction() {
        int span = Math.max(0, breakReaction.highInt() - breakReaction.lowInt());
        return Jitter.ticks(breakReaction.lowInt() + ThreadLocalRandom.current().nextInt(span + 1));
    }

    private void toEmpty() {
        cycle = Cycle.EMPTY;
        armed = null;
        blockedTicks = 0;
        // the block just went down: its view may have been the block click's alone, so solve the crystal's now
        if (spot.kind() == Kind.OBSIDIAN) viewDirty = true;
        if (spot.kind() != Kind.BASE) spot = withKind(spot, Kind.BASE, null);
    }

    /** The same spot as another kind: the block is down, or a crystal stands on it, or it's gone again. */
    private static Spot withKind(Spot s, Kind k, EndCrystal standing) {
        if (s.kind() == k && s.standing() == standing) return s;
        BlockPos click = k == Kind.OBSIDIAN ? s.clickBlock() : s.base();
        return new Spot(s.base(), k, s.target(), k == Kind.STANDING ? standing : null, click, k == Kind.OBSIDIAN ? s.clickFace() : null,
                s.view(), s.dealt(), s.taken(), s.lethal(), s.pops(), s.kills(), s.breakClickTick(),
                s.clickTick(), s.score(), s.breach());
    }

    // =====================================================================================================
    // Engaged: the spot's cycle
    // =====================================================================================================

    private void engaged() {
        boolean finishing = mode == Mode.FINISH;
        slack = 0; // no wait known of yet this tick
        // the activation window is over: a crystal of ours that's already in progress is seen through, then it lets go
        if (!finishing && activationOver()) {
            enterFinish();
            if (mode == Mode.IDLE) return;
            finishing = true;
        }
        if (finishing && ticks > finishUntil) {
            release(null, 0);
            return;
        }
        if (!finishing && targetGone(spot.target().entity())) {
            release("opponent gone", 0);
            return;
        }
        // not while a hit's crystals are still going out: following the opponent up is the player's aim, not a flick
        // away from the spot, and the follow-up crystal is due within a few ticks
        if (!finishing && yieldToMouse.get() && !MouseSim.returning() && !hitWindowOpen() && flickedAway(view != null ? view : Crosshair.viewTo(topOf(spot.base())))) {
            // the player's own movement never stops a turn (and Pull may hold it back altogether), so the camera is
            // given to them here and now (see aim and holdHand). A crystal of ours in flight or standing armed is
            // still broken if their crosshair is on it, and then the spot is let go of. Only that one: with a crystal
            // every tick there is never a tick between two, and waiting for one would keep the spot for good.
            mouseYield.flick(ticks);
            MouseSim.stop();
            info = "yielding to your mouse";
            enterFinish();
            if (mode == Mode.IDLE) return;
            finishing = true;
        }
        String why = pauseReason(false);
        boolean paused = why != null;
        if (paused) {
            info = why;
            // don't pin the mouse while nothing can be clicked
            if (++pausedTicks == 1 && !MouseSim.returning()) MouseSim.letGo();
            if (pausedTicks > 40) {
                release(null, 0);
                return;
            }
            freezeClocks(); // eating, using an item...: not the spot's fault, so don't count it
        } else {
            pausedTicks = 0;
            // any view the next click can be made from is enough: adopt it and stop turning toward the one solved point
            holdWorkingView();
        }
        // the current spot is rated again every tick by the same rule that chose it. Not while our place click is
        // in flight: the crystal is already placed on the server, and rating it again would count a second place and
        // its ping answer, see a weaker future blast and let the spot go before the crystal even appears.
        if (!finishing && cycle != Cycle.BREAK_SENT) {
            syncKind();
            if (cycle != Cycle.PLACE_SENT) {
                Rating r = engine.rate(spot, context());
                if (r.ok()) {
                    Spot fresh = r.spot();
                    spot = new Spot(spot.base(), spot.kind(), spot.target(), spot.standing(), spot.clickBlock(), spot.clickFace(), view,
                            fresh.dealt(), fresh.taken(), fresh.lethal(), fresh.pops(), fresh.kills(), fresh.breakClickTick(), fresh.clickTick(),
                            fresh.score(), fresh.breach());
                } else if (r.reject() == Reject.BLOCKED && blockedTicks > 0 && hitLive()) {
                    // waiting for the opponent to leave the cell or column, and their flight no longer clears it in time
                    // (a W-tap, a strafe back): let go now and look again, rather than wait out the whole hit window
                    release(Reject.BLOCKED.text, 10);
                    return;
                } else if (r.reject() != Reject.BLOCKED && r.reject() != Reject.NONE) { // a full column is the cycle's to wait out (EMPTY) or drop (NEED_BLOCK)
                    Reject j = r.reject();
                    boolean hurts = j == Reject.SELF_DAMAGE || j == Reject.COULD_KILL_YOU || j == Reject.VOID
                            || j == Reject.FRIEND || j == Reject.LOOT;
                    // your own steps move the damage to you over the limit and back all the time, and the search
                    // checks it on every look anyway: a short rest is enough to not pick it again on the next tick
                    boolean yours = j == Reject.SELF_DAMAGE || j == Reject.COULD_KILL_YOU;
                    release(j.text, yours ? SELF_PARK : hurts ? 40 : 0);
                    return;
                }
            }
        }
        // the server's first look at the knock-up: the spot was picked from the hit's prior, which a strafe, a W-tap or
        // knockback resistance throws off. Once, before anything has been clicked for it, a clearly better spot may
        // still be taken (the same Switch if better by rule).
        boolean firstLook = !finishing && hitLive() && !clickedForSpot && !lookedAgain
                && spot.target().liftSeenAt() != TargetTrack.NEVER && spot.target().liftSeenAt() > spotSince;
        // now and then: a much better spot, but only between crystals and never in the hit's knock-up. Not while
        // paused: a switch under an eat/use would keep resetting the pause release, and the first look must stay
        // available for when the player can actually click again.
        if (!finishing && !paused && (cycle == Cycle.NEED_BLOCK || cycle == Cycle.EMPTY) && !awaitingBlock
                && (replan || firstLook
                || (!hitLive() && ticks - lastSearch >= (placeWait() > 0 ? 2 : RECHECK_EVERY)))) {
            if (firstLook) lookedAgain = true;
            if (trySwitch()) return;
        }
        // with the next crystal's click going out with the break, the cycle never comes back to an empty base: without
        // a look around here the spot was kept for as long as it still did Min damage, seconds after the opponent had
        // walked over to a better one. The crystal in progress is broken first (see afterBreak).
        if (!finishing && !paused && !moveOn && !hitLive() && ticks - lastSearch >= RECHECK_EVERY
                && (cycle == Cycle.PLACE_SENT || cycle == Cycle.ARMED || cycle == Cycle.BREAK_SENT)) {
            moveOn = betterElsewhere();
        }
        if (!finishing && !paused && offTargetSince < 0 && !awaitingBlock
                && cycle != Cycle.BLOCK_SENT && cycle != Cycle.PLACE_SENT && cycle != Cycle.BREAK_SENT) {
            // no click has gone out for a long while: the spot can't be worked, so drop it instead of turning at it
            // forever. While the camera is still turning to it that clock doesn't run: a wide turn can take longer
            // than the hit window at a low turn speed, and dropping the spot mid-turn is exactly the unresponsive case.
            int budget = hitLive() ? hitTicks() : Math.max(40, 6 * engine.latency.timeout());
            if (ticks - lastClickTick > budget) {
                release("nothing to click", 20);
                return;
            }
        }
        // not in BREAK_SENT: the crystal the view was solved on may already be out of our world (the optimizer), and
        // the state it moves to re-solves next tick if it still needs to
        if (!paused && cycle != Cycle.BREAK_SENT
                && (viewDirty || (viewEye != null && viewEye.distanceTo(mc.player.getEyePosition()) > 0.25 && !viewLands()))) {
            Crosshair.Aim fresh = solveView();
            if (fresh != null) {
                takeView(fresh);
                resolveFails = 0;
            } else if (++resolveFails >= 5) {
                // five ticks in a row with no view from where we now stand: give up, but never on a crystal of ours
                noView();
                if (mode == Mode.IDLE) return;
            }
            // otherwise the last view is kept (strafing moves the eye every tick, and the next solve usually works)
        }
        step(paused, mode == Mode.FINISH);
    }

    /** The game's own crosshair raycast for this tick, cached so every check of the same view agrees. */
    private HitResult currentHit() {
        if (crosshairTick != ticks) {
            crosshairHit = Crosshair.current();
            crosshairTick = ticks;
        }
        return crosshairHit;
    }

    /** The click the spot's cycle needs next, as the pure working-view rule names it. */
    private WorkingView.Action nextAction() {
        return switch (cycle) {
            case NEED_BLOCK -> WorkingView.Action.BLOCK;
            case EMPTY -> WorkingView.Action.CRYSTAL;
            case ARMED -> WorkingView.Action.BREAK;
            default -> WorkingView.Action.NONE;
        };
    }

    /**
     * Whether a crosshair hit can make the cycle's next click. The camera check, the click gate and the stored-view
     * check all use this one rule: any point on the face to place obsidian on, any face of a replaceable base cell, or
     * another solid face opening into the base cell; any face of a valid base for a crystal; or anywhere on the armed
     * crystal to break it. The solved view is only a fallback for when this is false.
     */
    private boolean canActWith(HitResult hit) {
        if (spot == null || mc.level == null) return false;
        WorkingView.Action action = nextAction();
        if (action == WorkingView.Action.BLOCK
                && PlaceRules.obsidianPlan(mc.level, spot.base()) == PlaceRules.BlockPlan.NONE) return false;
        boolean chosenFace = Crosshair.hits(hit, spot.clickBlock(), spot.clickFace());
        boolean baseFace = Crosshair.hits(hit, spot.base(), null);
        boolean neighbour = false;
        if (action == WorkingView.Action.BLOCK && hit instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && WorkingView.opensIntoBase(b.getBlockPos(), b.getDirection(), spot.base())) {
            neighbour = PlaceRules.clickableSolid(mc.level.getBlockState(b.getBlockPos()));
        }
        boolean alive = armed != null && !armed.isRemoved() && mc.level.getEntity(armed.getId()) == armed;
        boolean crystal = alive && Crosshair.hits(hit, armed);
        return WorkingView.matches(action, PlaceRules.isBase(mc.level.getBlockState(spot.base())), alive,
                chosenFace, baseFace, neighbour, crystal);
    }

    /** Whether the crosshair, as it is now, can make the next click of the spot's cycle. */
    private boolean cameraCanAct() {
        return spot != null && mc.level != null && canActWith(currentHit());
    }

    /**
     * Whether the crosshair can make the next click and the one after it on the same spot (see
     * {@link WorkingView#keepsCycle}). Only such a view may stop a turn or become the spot's stored view: stopping on a
     * view that works for just one of the two made crystal spam turn between the crystal's box and the base on every
     * crystal. Obsidian placement is a single click, so any working view does there. This never delays a click:
     * {@link #gate} clicks from any working view, and a turn keeps running to the solved cycle view when the click came
     * from a one-click view.
     */
    private boolean cameraKeepsCycle() {
        if (spot == null || mc.level == null) return false;
        WorkingView.Action action = nextAction();
        HitResult hit = currentHit();
        if (action == WorkingView.Action.BLOCK) return canActWith(hit);
        boolean baseTop = hit instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && b.getBlockPos().equals(spot.base()) && b.getDirection() == Direction.UP;
        boolean crystalHit = action == WorkingView.Action.BREAK && canActWith(hit);
        boolean blocksBase = action == WorkingView.Action.BREAK && crystalHit
                && Crosshair.blocksHit(mc.player.getYRot(), mc.player.getXRot(), spot.base(), null);
        return WorkingView.keepsCycle(action, baseTop, crystalHit, blocksBase);
    }

    /**
     * {@link #cameraKeepsCycle} while a click of ours is in flight, when there is no next click to ask about yet:
     * whether the camera already hits the base and meets the crystal due on it, with nobody standing in between.
     */
    private boolean cameraAwaitsCrystal() {
        if (nextAction() != WorkingView.Action.NONE) return false;
        HitResult hit = currentHit();
        boolean clear = Crosshair.hits(hit, spot.base(), null)
                || hit instanceof EntityHitResult e && e.getEntity() == crystalOn(spot.base());
        return clear && Crosshair.baseViewLands(spot.base(), mc.player.getYRot(), mc.player.getXRot());
    }

    /**
     * Keeps the view the crosshair is already working from instead of holding one solved point on the block. The
     * stored view becomes this working view, so the rating's turn estimate and the next fallback aim start from here,
     * and a turn still on its way stops once the crosshair can make the spot's next click and the one after it
     * ({@link #cameraKeepsCycle}; obsidian placement, a single click, takes any working view). The settle count keeps
     * running because the rotation still makes the click.
     */
    private void holdWorkingView() {
        if (nextAction() == WorkingView.Action.BLOCK && MouseSim.active() && ownTurn() && canActWith(currentHit())) {
            // the block goes down as the crosshair passes over; the turn is on its way to where the crystal goes, and
            // stopping it here only made a second turn out of the same movement
            offTargetSince = -1;
            return;
        }
        if (cameraKeepsCycle()) keepCamera();
    }

    /** Makes the camera as it is now the spot's stored view, and stops a turn on its way to another one. */
    private void keepCamera() {
        if (view != null && spot != null) {
            float yaw = mc.player.getYRot(), pitch = mc.player.getXRot();
            if (!AimSettle.sameView(view.yaw(), view.pitch(), yaw, pitch)) {
                Crosshair.Aim now = new Crosshair.Aim(yaw, pitch, view.point());
                view = now;
                spot = spot.withView(now);
                viewEye = mc.player.getEyePosition();
            }
        }
        offTargetSince = -1;
        resolvedOnce = false;
        viewDirty = false;
        resolveFails = 0;
        if (spot != null && !MouseSim.returning() && !mouseYield.pending()) MouseSim.glide(room());
    }

    /** How far each side of the crosshair is looked at for the hand's room, degrees. */
    private static final double[] ROOM_STEPS = {1.5, 3, 5, 7};

    /**
     * The views around the crosshair that make the spot's next click as well as this one does, for the hand to move
     * about in. Looked up from the eye as it is now, and never wider than the last step to a side: the hand should
     * stay about where it is, not roam over the block.
     */
    private HandGlide.Room room() {
        Vec3 eye = mc.player.getEyePosition();
        float yaw = mc.player.getYRot(), pitch = mc.player.getXRot();
        BlockPos on = nextAction() == WorkingView.Action.BLOCK ? spot.clickBlock() : spot.base();
        if (roomEye == null || !on.equals(roomOf) || ticks - driftTick > 1) {
            driftYaw = driftPitch = 0;
        }
        if (roomEye != null && on.equals(roomOf) && ticks - roomTick <= 1 && !eye.equals(roomEye)) {
            // how the player's last step moved the block across the view, for the hand to go along with
            driftTick = ticks;
            Crosshair.Aim now = Crosshair.viewTo(topOf(on)), before = Crosshair.viewTo(roomEye, topOf(on));
            driftYaw = Math.clamp(Mth.wrapDegrees(now.yaw() - before.yaw()) * 20.0, -ROOM_DRIFT, ROOM_DRIFT);
            driftPitch = Math.clamp((now.pitch() - before.pitch()) * 20.0, -ROOM_DRIFT, ROOM_DRIFT);
        }
        roomEye = eye;
        roomTick = ticks;
        roomOf = on;
        return new HandGlide.Room(yaw - reach(yaw, pitch, -1, 0), yaw + reach(yaw, pitch, 1, 0),
                pitch - reach(yaw, pitch, 0, -1), pitch + reach(yaw, pitch, 0, 1), driftYaw, driftPitch);
    }

    /** The fastest the block may seem to move for the hand to go along with it, degrees a second. */
    private static final double ROOM_DRIFT = 120;
    private Vec3 roomEye;
    private BlockPos roomOf;
    private int roomTick;
    private int driftTick;
    private double driftYaw;
    private double driftPitch;

    /** How far the view can go to one side and still make the click, a little short of the last view that did. */
    private double reach(float yaw, float pitch, int sideYaw, int sidePitch) {
        double free = 0;
        for (double d : ROOM_STEPS) {
            float tilted = Math.clamp((float) (pitch + sidePitch * d), -90f, 90f);
            if (!staysWorking((float) (yaw + sideYaw * d), tilted)) break;
            free = d;
        }
        return free * 0.8;
    }

    /** Whether another view makes the spot's next click and the one after it, as {@link #cameraKeepsCycle} asks. */
    private boolean staysWorking(float yaw, float pitch) {
        HitResult hit = Crosshair.predict(yaw, pitch);
        if (nextAction() == WorkingView.Action.BLOCK) return canActWith(hit);
        if (hit instanceof EntityHitResult e) {
            if (e.getEntity() != armed && e.getEntity() != crystalOn(spot.base())) return false;
        } else if (!Crosshair.hits(hit, spot.base(), Direction.UP)) {
            return false;
        }
        return Crosshair.baseViewLands(spot.base(), yaw, pitch);
    }

    /**
     * Whether the spot's stored view still lands the next click from where the eye is now. A strafe moves the ray's
     * start, and re-solving on every quarter block picks another point on the face (Nearest), turning the camera with
     * it; a view that still works is kept, so the yaw a D-strafe is measured from stays put. False without a view.
     */
    private boolean viewLands() {
        if (view == null || spot == null || mc.level == null) return false;
        HitResult hit = Crosshair.predict(view.yaw(), view.pitch());
        // the stored view is checked against the same rules as the crosshair and the click gate
        if (!canActWith(hit)) return false;
        WorkingView.Action action = nextAction();
        if (action == WorkingView.Action.CRYSTAL) {
            return hit instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                    && b.getBlockPos().equals(spot.base()) && b.getDirection() == Direction.UP;
        }
        if (action == WorkingView.Action.BREAK) {
            return Crosshair.blocksHit(view.yaw(), view.pitch(), spot.base(), null);
        }
        if (action == WorkingView.Action.NONE) {
            // a click is in flight: the next click is the break of the crystal that stands on the base or is on its
            // way there, so the stored view must still hit the base and meet a crystal's box from the moved eye
            return Crosshair.baseViewLands(spot.base(), view.yaw(), view.pitch());
        }
        return true;
    }

    private int lastSearch;
    /** A better spot was seen from the middle of a chain: no crystal goes on this one with the break. */
    private boolean moveOn;
    /** Until when our last break is expected to have hurt them, and from when they can then be hurt in full again. */
    private int hurtDue = -1, hurtFree;
    /** The crystal after one for their cover goes down at once, until this tick. */
    private int breachUntil = -1;
    /** When the spot was taken, whether a click has gone out for it, and whether its one first-look recheck was made. */
    private int spotSince;
    private boolean clickedForSpot;
    private boolean lookedAgain;

    /** A better spot, worth moving to. Also the new opponent's spot after a hit on someone else. */
    private boolean trySwitch() {
        lastSearch = ticks;
        boolean wasReplan = replan;
        replan = false;
        if (spot == null) return false;
        long start = DEBUG ? System.nanoTime() : 0;
        SearchResult r = engine.search(context());
        if (DEBUG) engineNanos += System.nanoTime() - start;
        Spot best = r.best();
        if (wasReplan && act("After a hit") && hitTarget != null && spot.target().entity() != hitTarget) {
            // the new opponent is the only one that counts now
            if (best == null || best.target().entity() != hitTarget) {
                release(null, 0);
                return true;
            }
        } else {
            if (best == null || (best.base().equals(spot.base()) && best.target() == spot.target())) return false;
            if (!better(best) && !wasReplan) return false;
        }
        if (best.view() == null) best = best.withView(views.solve(best.base(), best.clickBlock(), best.clickFace(),
                best.kind() == Kind.STANDING ? best.standing() : null, best.target(), best.clickTick()));
        if (best.view() == null) return false;
        engage(best);
        return true;
    }

    /** Whether {@code other} beats the spot in use by enough to leave it, or kills when it doesn't. */
    private boolean better(Spot other) {
        // the crystal standing on ours is broken either way: only the ones after it are the choice
        double ours = spot.score() - (spot.kind() == Kind.STANDING ? Scoring.STANDING_BONUS : 0);
        double gain = Scoring.switchGain(switchGain.get(), spot.dealt());
        // nothing is lost by moving while the next crystal has to wait anyway
        if (cycle == Cycle.EMPTY && placeWait() > 0) gain = Math.min(gain, WAITING_GAIN);
        return other.score() >= ours + gain
                || (other.kills() && !spot.kills());
    }

    private static final double WAITING_GAIN = 1;

    /**
     * Ticks the next crystal is held back for because the opponent is on the move and still in their hurt time
     * ({@link LatePlacing}). Not with Wait out hurt time off, where every crystal goes at once, and not in the knock-up
     * of your hit, whose crystals are a race of their own.
     */
    private int placeWait() {
        if (spot == null || !waitsOutHurt() || hitWindowOpen() || ticks < breachUntil) return 0;
        TargetTrack t = spot.target();
        if (!LatePlacing.moving(t.serverVelocity().length())) return 0;
        // our own blast starts their hurt time before the server's word on it is back
        int free = Math.max(t.hurtWindow().freeClickTick(), ticks <= hurtDue ? hurtFree : Integer.MIN_VALUE);
        return LatePlacing.wait(ticks, free, (int) Math.ceil(engine.latency.answer()), breakReaction.highInt());
    }

    /** One search from the middle of a chain: whether another base is worth moving to after this crystal. */
    private boolean betterElsewhere() {
        lastSearch = ticks;
        Spot best = engine.search(context()).best();
        return best != null && !(best.base().equals(spot.base()) && best.target() == spot.target()) && better(best);
    }

    /** The spot's kind follows what is really on it, so the rating looks at the right thing. */
    private void syncKind() {
        if (cycle == Cycle.ARMED && armed != null) spot = withKind(spot, Kind.STANDING, armed);
        else if (cycle == Cycle.NEED_BLOCK) spot = withKind(spot, Kind.OBSIDIAN, null);
        else if (spot.kind() != Kind.BASE && cycle != Cycle.BLOCK_SENT) spot = withKind(spot, Kind.BASE, null);
        // A block still in flight keeps the obsidian kind until toEmpty: that kind is what tells toEmpty the block went
        // down, so the crystal's view is solved again instead of keeping a view that was only for placing the block.
    }

    /** The server's word on our last obsidian click, counted even when the spot was let go of in between. */
    private void obsidianUpkeep() {
        if (!obsOpen) return;
        BlockState st = verifiedState;
        verifiedState = null;
        if (st == null) {
            // some refusals come with no block update at all, only the prediction's rollback: stop waiting
            if (ticks - obsT0 > 2 * engine.latency.timeout()) {
                obsOpen = false;
                if (!awaitingBlock) obsFree = false; // no crystal proof can follow; the next block starts clean
            }
            return;
        }
        obsOpen = false;
        boolean onSpot = mode != Mode.IDLE && spot != null && spot.base().equals(obsPos);
        if (st.is(Blocks.OBSIDIAN)) {
            engine.latency.sample(verifiedAt - obsT0);
            dbg("answer", "kind", "block", "ticks", verifiedAt - obsT0);
            countBlock(); // a block is counted once the server has it: a refused click can't use up the hit's one block
            if (onSpot) {
                awaitingBlock = false;
                if (cycle == Cycle.BLOCK_SENT) toEmpty();
            }
            return;
        }
        obsFree = false; // the server did not take this block, so it cannot be the hit's free block
        if (!onSpot) return;
        boolean early = awaitingBlock && cycle != Cycle.BLOCK_SENT;
        awaitingBlock = false;
        boolean serverBase = PlaceRules.isBase(st);
        if (early) {
            // The server did not take our obsidian, but its block is a base: the base was already there (a late update,
            // bedrock, or a crystal standing on it). Use what the server has instead of dropping a working spot; the
            // refused block must not be counted.
            if (serverBase) {
                if (cycle == Cycle.NEED_BLOCK) toEmpty(); // there is a base now: go on to the crystal
                return;
            }
            release("server refused", lift() ? 10 : 40); // the server's block is not a base: a real refusal
            return;
        }
        if (cycle == Cycle.BLOCK_SENT) {
            if (serverBase) toEmpty(); // our block click was redundant; the server's base is usable
            else blockRefused();
        }
    }

    private boolean blockRefused() {
        if (++blockFails >= 2) {
            release("server refused", lift() ? 10 : 40);
            return true;
        }
        cycle = Cycle.NEED_BLOCK;
        return false;
    }

    /** Counts a block the server has: once, for the hit's one free block, or for the rolling limit. */
    private void countBlock() {
        if (obsFree) freeBlockUsed = true;
        else obsidianTicks.addLast(ticks);
        obsFree = false;
    }

    /**
     * A crystal standing on the spot's base is proof the server has the base, even when the block update we were waiting
     * for was lost or late. Count the block as used (a refused click must not use up the hit's one free block, but this
     * one clearly landed) and stop the wait, so a working spot is never let go of on the block timeout. The wait is
     * cleared even when the block update was already given up on, or the crystal would still be released by the timeout.
     */
    private void blockProven() {
        if (spot == null || obsPos == null || !obsPos.equals(spot.base())) return;
        boolean waiting = awaitingBlock;
        awaitingBlock = false;
        if (!obsOpen) {
            // the update was already given up on; the crystal proves the block landed, so count it conservatively
            if (waiting) countBlock();
            return;
        }
        obsOpen = false;
        verifiedState = null;
        countBlock();
    }

    /**
     * A blocked cell, column or crystal box: whether to keep aiming at the spot while the opponent's own body fills it,
     * or let it go. Only a click on one of the next few ticks that fits is worth holding for (see
     * {@link SpotSearch#clearHorizon}): a lift carrying them off, or their own walk out of it by the tick the spot's
     * click is due. A body standing there never fits, so the spot is let go of at once and another one worked instead,
     * where a click will land. False when the spot was let go of.
     */
    private boolean holdBlocked(TargetTrack track, IntPredicate fitsAt) {
        // the turn left when the streak began, captured once: a rating that succeeds meanwhile (a walking target the
        // camera is still short of) moves the spot's click tick out with it, and would stretch the hold to the cap
        if (blockedTicks == 0) blockedTurn = Math.max(0, spot.clickTick() - ticks);
        int horizon = SpotSearch.clearHorizon(track.clearing(ticks), blockedTurn, engine.lagTicks(track));
        boolean clears = SpotSearch.clearsWithin(horizon, fitsAt);
        dbg("blocked", "n", blockedTicks + 1, "clears", clears, "horizon", horizon);
        if (!clears || ++blockedTicks > horizon) {
            release(Reject.BLOCKED.text, BODY_PARK);
            return false;
        }
        freezeClocks(); // a click is waiting on the body to clear; the horizon, not the no-click budget, ends it
        return true;
    }

    /** One tick of the cycle: at most one click. */
    private void step(boolean paused, boolean finishing) {
        int timeout = engine.latency.timeout();
        TargetTrack track = spot.target();
        switch (cycle) {
            case NEED_BLOCK -> {
                if (finishing) {
                    release(null, 0);
                    return;
                }
                if (PlaceRules.isBase(mc.level.getBlockState(spot.base()))) { // someone (or a late update) put it there
                    toEmpty();
                    return;
                }
                // the fallback's block may go down: it was chosen because nothing else works
                if (!obsidianAllowed(track) && !(fallbackSpot && underObsidianLimit())) {
                    release(null, 0);
                    return;
                }
                int slot = findSlot(Items.OBSIDIAN);
                if (slot < 0) {
                    release("no obsidian", 0);
                    return;
                }
                if (PlaceRules.obsidianPlan(mc.level, spot.base()) == PlaceRules.BlockPlan.NONE) {
                    release(Reject.BLOCKED.text, 20);
                    return;
                }
                if (!engine.obsidianFitsNow(spot.base(), track, ticks, false)) {
                    // the opponent's own body still in the cell (usually the spot under them): hold it only while a
                    // lift or their own walk carries it out, already turned to it; anything else in it, or a body that
                    // stays, is let go of at once
                    if (!holdBlocked(track, k -> engine.obsidianFitsNow(spot.base(), track, ticks + k, false))) return;
                    if (!paused) preAim();
                    return;
                }
                blockedTicks = 0;
                if (gate(mc.options.keyUse, slot == InputSim.selectedSlot() ? -1 : slot, paused)) {
                    blockT0 = ticks;
                    obsPos = spot.base();
                    obsT0 = ticks;
                    boolean inFlight = obsOpen && obsFree; // a still-unanswered block, before this one opens
                    obsOpen = true;
                    verifiedState = null;
                    obsFree = HitBlock.free(hitWindowOpen(), track.entity() == hitTarget, freeBlockUsed, inFlight);
                    confident = engine.obsidianFitsNow(spot.base(), track, ticks, true);
                    cycle = Cycle.BLOCK_SENT;
                    viewDirty = true; // on to the crystal's view at the end of this very tick (aimAfterMove)
                    t0 = ticks;
                }
            }
            case BLOCK_SENT -> {
                // the client shows the block the tick it's clicked; with room to spare around it the crystal goes
                // on it at once and the server's word on the block is awaited in the background
                if (!finishing && confident && ticks >= t0 + 1 && PlaceRules.isBase(mc.level.getBlockState(spot.base()))) {
                    awaitingBlock = true;
                    toEmpty();
                    step(paused, false);
                    return;
                }
                if (ticks - t0 > timeout) {
                    if (finishing) release(null, 0);
                    else blockRefused();
                }
            }
            case EMPTY -> {
                int early = placeWait();
                EndCrystal c = crystalOn(spot.base());
                // a crystal here is the server's word that the base exists: check it before the block timeout
                if (c != null) blockProven();
                if (awaitingBlock && ticks - blockT0 > timeout) { // no word on the block in time: as good as a refusal
                    awaitingBlock = false;
                    release("server refused", lift() ? 10 : 40);
                    return;
                }
                if (c != null) {
                    // one appearing soon after our own place click is ours, whatever the cycle thought of the click
                    if (ticks - lastPlaceTick <= 2 * timeout) own(c);
                    if (!breakMode.is("Any") && !ownIds.contains(c.getId())) {
                        release(Reject.BLOCKED.text, 20);
                        return;
                    }
                    arm(c);
                    step(paused, finishing);
                    return;
                }
                if (finishing) {
                    release(null, 0);
                    return;
                }
                if (!PlaceRules.isBase(mc.level.getBlockState(spot.base()))) {
                    release(Reject.NO_BASE.text, 0);
                    return;
                }
                if (early > 0) {
                    // not yet: they can't be hurt before it would have stood there for a while, and they are on the
                    // move. The search goes on meanwhile (see engaged), and the camera follows what it finds
                    slack = early;
                    freezeClocks();
                    if (!paused) preAim();
                    return;
                }
                if (!engine.crystalFitsNow(spot.base(), track, ticks)) {
                    // the click goes out the tick the crystal's space is clear (its box, not only the block column): a
                    // lift carries the opponent out in a few ticks, and their own walk only if it is going somewhere.
                    // A body standing on the base never clears it, so the spot is let go of at once and another
                    // obsidian worked instead.
                    if (!holdBlocked(track, k -> engine.crystalFitsNow(spot.base(), track, ticks + k))) return;
                    // turned to it while it waits, so the click goes out the tick the crystal's space is clear
                    if (!paused) preAim();
                    return;
                }
                blockedTicks = 0;
                int slot = crystalSlot();
                if (slot == -2) {
                    release("no crystals", 0);
                    return;
                }
                if (gate(mc.options.keyUse, slot, paused)) {
                    t0 = ticks;
                    placeClicked();
                    cycle = Cycle.PLACE_SENT;
                }
            }
            case PLACE_SENT -> {
                EndCrystal c = crystalOn(spot.base());
                if (c != null) blockProven(); // the crystal proves the base even if the block update never came back
                if (c != null && restoredIds.contains(c.getId())) {
                    // one we put back ourselves (its ghost expired while we waited): the place got no answer yet
                    arm(c);
                    step(paused, finishing);
                    return;
                }
                if (c != null) {
                    own(c);
                    engine.latency.sample(ticks - t0);
                    engine.ghosts.spawnedOn(spot.base()); // it was in the column: the one before it is gone on the server
                    dbg("answer", "kind", "place", "ticks", ticks - t0);
                    lineUp(c, ticks - t0);
                    placeFails = 0;
                    // our own place click started the reaction: it runs while the crystal is on its way to us
                    arm(c, t0);
                    step(paused, finishing);
                    return;
                }
                if (ticks - t0 > timeout) {
                    // the crystal we took out is still there on the server: that's why the place went nowhere
                    EndCrystal back = restoreRefused(spot.base());
                    if (back != null) {
                        own(back);
                        arm(back);
                        return;
                    }
                    if (finishing) {
                        release(null, 0);
                        return;
                    }
                    if (++placeFails >= 2) release("server refused", lift() ? 10 : 40);
                    else toEmpty();
                }
            }
            case ARMED -> armed(paused, finishing);
            case BREAK_SENT -> {
                EndCrystal c = armed;
                boolean gone = c == null || c.isRemoved() || mc.level.getEntity(c.getId()) != c;
                if (sentTick != t0) { // the game never sent it (Hit Select, a screen, a swallowed click)
                    if (++lostClicks >= 3) {
                        release("click not taken", 20);
                        return;
                    }
                    cycle = Cycle.ARMED;
                    return;
                }
                if (removedLocally) {
                    if (samePlaceTick == t0) {
                        // the next crystal's click went out with the break: wait for it like any place click, also
                        // when letting go, or that crystal would be left standing
                        samePlaceTick = -1;
                        cycle = Cycle.PLACE_SENT;
                        step(paused, finishing);
                        return;
                    }
                    afterBreak(paused, finishing);
                    return;
                }
                if (gone) {
                    if (!breakAnswered) engine.latency.sample(ticks - t0);
                    afterBreak(paused, finishing);
                    return;
                }
                if (ticks - t0 > timeout) {
                    if (++breakTries >= breakAttempts.intValue()) {
                        release("can't break it", lift() ? 10 : 60);
                        return;
                    }
                    cycle = Cycle.ARMED;
                }
            }
        }
    }

    /**
     * The crystal is gone: the next one goes on the same base, from the same view, in this same tick (no click has
     * gone out yet this tick, and with Crystal optimizer that is the whole point: the break went out last tick).
     */
    private void afterBreak(boolean paused, boolean finishing) {
        if (finishing) {
            release(null, 0);
            return;
        }
        toEmpty();
        if (moveOn) {
            moveOn = false;
            if (trySwitch()) return;
        }
        step(paused, false);
    }

    private void armed(boolean paused, boolean finishing) {
        EndCrystal c = armed;
        if (c == null || c.isRemoved() || mc.level.getEntity(c.getId()) != c) {
            if (finishing) release(null, 0);
            else toEmpty();
            return;
        }
        // the crosshair may already be on the crystal at any point of its box: keep that view instead of pulling to
        // the solved one, and stop a turn there
        if (!paused) holdWorkingView();
        if (ticks < seenAt + react) {
            freezeClocks(); // the break is pending; the no-click budget must not take the spot meanwhile
            return;
        }
        // they flicked away from it, and nothing turns back to it. Paused ticks don't count: no click could go out in
        // them, wherever the crosshair is
        if (!paused && mouseYield.givesUp(cameraCanAct())) {
            release(null, 0);
            return;
        }
        // A crystal being finished keeps the hurt-time hold too. The hit window usually closes while the second crystal
        // of a hit is armed, and breaking it then put its blast inside the first one's hurt time, where it did nothing:
        // the double pop was lost every time. An opponent who is gone has no hurt time worth waiting for, and after a
        // flick away the player wants the hands back now.
        pendingAttackF = 0;
        boolean freshBreak = false;
        if (!finishing || !targetGone(spot.target().entity())) {
            BreakTiming bt = engine.breakTiming(spot, context());
            pendingAttackF = bt.blast().f();
            freshBreak = bt.blast().fresh() && bt.blast().damage() >= 1;
            if (bt.clickTick() > ticks && holdTicks < HURT_HOLD_MAX && !mouseYield.pending()) {
                // inside their hurt time this blast would add little: hold it until the window is over
                if (holdTicks == 0) dbg("hold", "ticks", bt.clickTick() - ticks);
                // the break is timed to the tick: be on the crystal when the hold ends, not start turning then. There
                // is time for it, so the hand takes that time instead of snapping over and standing there
                slack = bt.clickTick() - ticks;
                if (!paused && !cameraCanAct()) aim();
                if (mode == Mode.IDLE) return;
                holdTicks++;
                holdLeft = bt.clickTick() - ticks;
                freezeClocks();
                if (finishing) finishUntil++; // the hold is part of finishing it, not time running out on it
                return;
            }
        }
        holdLeft = 0;
        // checked again right before the break, at where we stand now: a crystal that became unsafe is never broken
        Rules rules = context().rules();
        Reject self = engine.selfCheck(engine.selfDamage(c.position()), rules,
                engine.targetThorns(spot.target(), ticks));
        if (self == Reject.NONE) self = othersCheck(c.position(), null, rules);
        if (self != Reject.NONE) {
            release(self.text, 40);
            return;
        }
        int slot = breakSlot(settleTicks.intValue() == 0 && removeOnHitActive());
        if (slot == NOTHING_BREAKS) {
            info = WEAKNESS_WHY;
            release(WEAKNESS_WHY, 100);
            return;
        }
        if (gate(mc.options.keyAttack, slot, paused)) {
            t0 = ticks;
            noteAttack(c);
            if (spot.breach()) breachUntil = ticks + LatePlacing.HURT_TICKS;
            else if (freshBreak) {
                hurtFree = ticks + LatePlacing.HURT_TICKS;
                hurtDue = ticks + (int) Math.ceil(engine.latency.answer()) + 2;
            }
            breakAnswered = false;
            cycle = Cycle.BREAK_SENT;
        }
    }

    /** Our attack on this crystal is queued for this tick: {@link #onAttackSent} knows it by this. */
    private void noteAttack(EndCrystal c) {
        pendingAttackId = c.getId();
        pendingAttackTick = ticks;
        sentTick = -1;
        removedLocally = false;
        if (manualOn || spot == null) return;
        if (spot.breach()) {
            breaches.note(spot.base(), ticks);
            dbg("breach", "base", spot.base().toShortString(), "then", spot.dealt());
        } else breaches.worked(spot.base());
    }

    /** {@link #breakSlot}: nothing in the hotbar breaks a crystal (Weakness). */
    private static final int NOTHING_BREAKS = -2;
    private static final String WEAKNESS_WHY = "weakness: nothing breaks crystals";

    /**
     * The hotbar slot to break a crystal with, -1 to keep the hand, or {@link #NOTHING_BREAKS}.
     *
     * @param sameTickPlace the next crystal is to be placed in the break's own tick
     */
    private int breakSlot(boolean sameTickPlace) {
        if (!WeaponMath.breaksCrystal(mc.player.getMainHandItem(), mc.player)) {
            int breaker = antiWeakness.get() ? breakerSlot() : -1;
            return breaker < 0 ? NOTHING_BREAKS : breaker;
        }
        // With crystals only in the hotbar, breaking with the sword would need a hotbar swap before the use
        // click, which cannot happen in the same tick: break with the crystal stack itself, so the next crystal
        // is placed from the same hand in the break's own tick.
        int crystals = findSlot(Items.END_CRYSTAL);
        return BreakHand.slot(true, mc.player.getMainHandItem().is(Items.END_CRYSTAL), crystalSlot() == -1, crystals,
                crystals >= 0 && WeaponMath.breaksCrystal(mc.player.getInventory().getItem(crystals), mc.player),
                sameTickPlace);
    }

    /** The cycle's clocks don't run while nothing may be clicked (a pause, a hurt-time hold). */
    private void freezeClocks() {
        lastClickTick++;
        if (offTargetSince >= 0) offTargetSince++;
    }

    // =====================================================================================================
    // The click gate: the one way a click goes out
    // =====================================================================================================

    /**
     * Clicks {@code key} if everything allows it this tick, selecting {@code slot} first (-1 keeps the hand). Turns the
     * camera to the spot's view when the crosshair can't make the cycle's next click yet. True when the click was
     * queued.
     */
    private boolean gate(KeyMapping key, int slot, boolean paused) {
        if (paused) return false;
        HitResult now = currentHit(); // the same raycast as this tick's pick, which runs right after us
        if (!canActWith(now)) {
            double off = view == null ? 0 : Math.hypot(Mth.wrapDegrees(view.yaw() - mc.player.getYRot()), view.pitch() - mc.player.getXRot());
            if ((DEBUG || trace.on()) && view != null) {
                dbg("aimwait", "off", String.format(Locale.ROOT, "%.1f", off), "over", MouseSim.overshooting(),
                        "on", now.getType());
            }
            if (view != null && off <= 1 && !MouseSim.overshooting()) {
                // on the view, yet something else takes the click (the opponent landing in front of it, another
                // crystal): another view of the spot from here, at once, instead of waiting out the turn budget. The
                // click is due now, whatever tick the spot planned it for: past their body as it is drawn now
                Crosshair.Aim fresh = solveView(ticks);
                if (fresh != null) takeView(fresh);
            }
            aim();
            return false;
        }
        // Any working view clicks at once: delaying a click for a turn that is still moving to a view that keeps the
        // cycle cost crystals whenever the camera crossed a one-click view on its way, and at ping the wait outlasted
        // the knock-up. A turn that keeps its pace is handled after the click: it only stops when this view keeps the
        // cycle, otherwise it carries on to the solved view while the crystal answer is in flight.
        holdWorkingView();
        if (!aimSettle.ready(settleRoll.ticks(settleTicks.intValue(), aimSettle.epoch()))) {
            // stay on this working view through the settle instead of pulling back to the solved point; releasing any
            // turn lets the player's own mouse adjust within the area
            freezeClocks(); // the click is pending on the settle, not missing
            return false;
        }
        // decide from the state the click is being made in, before it is queued: a cycle-keeping view stops the turn,
        // a one-click view (a crystal's side, a base's side face) leaves it running to the solved view
        boolean keepsCycle = cameraKeepsCycle();
        if (!sendClick(key, slot)) return false;
        clickedForSpot = true;
        if (keepsCycle && MouseSim.active() && !MouseSim.returning() && !ownTurn()) MouseSim.letGo();
        return true;
    }

    /**
     * Queues one click of {@code key}, with {@code slot} in hand (-1 keeps the hand), for a crosshair that is already
     * on what it is for. False when it can't go out this tick: a click of ours went out already, the player has one
     * queued, or the game wouldn't take it.
     */
    private boolean sendClick(KeyMapping key, int slot) {
        boolean attack = key == mc.options.keyAttack;
        if (actedTick == ticks) {
            dbg("assert", "what", "second click in one tick refused");
            return false;
        }
        // the player's own click is queued: ours waits a tick so two actions never share one
        if (userClickPending()) {
            dbg("skip", "why", "user click pending");
            return false;
        }
        if (attack) {
            if (((MinecraftAccess) mc).erebus$missTime() > 0) {
                freezeClocks(); // the break is waiting on the vanilla miss cooldown, not missing
                return false;
            }
            ItemStack hand = slot >= 0 ? mc.player.getInventory().getItem(slot) : mc.player.getMainHandItem();
            if (WeaponMath.spear(hand) || !WeaponMath.breaksCrystal(hand, mc.player)) return false;
        } else if (mc.gameMode.isDestroying()) {
            return false;
        }
        // the slot change goes out first: the game handles hotbar keys before attack and use in the same tick
        if (slot >= 0 && InputSim.selectedSlot() != slot) {
            InputSim.selectSlot(slot);
            ourSlot = slot;
        }
        if (!InputSim.click(key)) {
            info = "key unbound";
            return false;
        }
        actedTick = ticks;
        lastClickTick = ticks;
        if (attack) statAttacks++;
        else statUses++;
        dbg("click", attack ? "attack" : "use", "cycle", manualOn ? "manual" : cycle);
        return true;
    }

    /**
     * Whether the player has a press queued that the game handles in the same key step as ours: attack and use, and
     * the hotbar, swap-hands, drop and pick-block keys, which the game handles first and which would change what our
     * click uses.
     */
    private boolean userClickPending() {
        if (pending(mc.options.keyAttack) || pending(mc.options.keyUse) || pending(mc.options.keySwapOffhand)
                || pending(mc.options.keyDrop) || pending(mc.options.keyPickItem)) return true;
        return hotbarPending();
    }

    /** Whether a hotbar key press is still to be handled this tick. */
    private boolean hotbarPending() {
        for (KeyMapping k : mc.options.keyHotbarSlots) {
            if (pending(k)) return true;
        }
        return false;
    }

    private static boolean pending(KeyMapping k) {
        return ((KeyMappingAccess) k).erebus$clickCount() != 0;
    }

    /**
     * Turns to the spot's view while the click waits for the opponent to leave the cell or column. If the crosshair
     * already hits what the click needs it keeps that view (any working point on the block is fine); otherwise their
     * body can stand between the crosshair and the block meanwhile, so being there is judged by the camera, not by what
     * it hits, and the turn budget starts afresh for the gate.
     */
    private void preAim() {
        if (view == null) return;
        if (cameraCanAct()) {
            holdWorkingView();
            return;
        }
        double off = Math.hypot(Mth.wrapDegrees(view.yaw() - mc.player.getYRot()), view.pitch() - mc.player.getXRot());
        if (off > 1 || MouseSim.overshooting()) {
            aim();
        } else {
            offTargetSince = -1;
            resolvedOnce = false;
        }
    }

    /**
     * One look at the camera per client tick, whether or not this tick reaches the click gate. A break waiting on its
     * reaction, a body clearing out of the spot, a block answer or a settle hold is still a tick with the camera on a
     * view that works: any working crosshair counts even away from the solved point, and the solved view still counts
     * while something blocks the ray, so the settle count must not restart when the gate finally runs.
     */
    private void observeSettle() {
        if (settleAtTick == ticks || mode == Mode.IDLE) return;
        boolean atView = WorkingView.countsAsSettled(cameraCanAct(),
                view != null && offView() <= AimSettle.TOLERANCE, MouseSim.overshooting());
        aimSettle.tick(atView);
        settleAtTick = ticks;
    }

    /** Turns towards the spot's view; a view that won't land within its turn budget is solved once more, then dropped. */
    private void aim() {
        aim(true);
    }

    /**
     * {@link #aim()}, with {@code spendBudget} false for a turn asked for outside the tick's own gate (after the
     * player's movement): it only keeps the camera turning to the view, and the next tick's gate ends a turn that has
     * run out its budget. Nothing turns while a flick away is pending: the camera is the player's then, and what is
     * left of the spot is only clicked if their own crosshair is on it.
     */
    private void aim(boolean spendBudget) {
        if (view == null || mouseYield.pending()) return;
        double turn = offView();
        if (turn > 1 || MouseSim.overshooting()) aimSettle.reset();
        if (offTargetSince < 0) {
            offTargetSince = ticks;
            turnBudget = TurnModel.ticks(turn, 4, turnSpeed.high(), turnSpeed.low(), 30) + 6;
        } else if (spendBudget && ticks - offTargetSince > turnBudget) {
            Crosshair.Aim fresh = resolvedOnce ? null : solveView();
            resolvedOnce = true;
            if (fresh == null) {
                // finishing our crystal keeps turning to the last view it had; anything else has been let go of
                noView();
                if (mode == Mode.IDLE) return;
                fresh = view;
            }
            takeView(fresh); // a view solved after a long turn is a new settle, unless it is the same view
            offTargetSince = ticks;
            turn = Math.hypot(Mth.wrapDegrees(view.yaw() - mc.player.getYRot()), view.pitch() - mc.player.getXRot());
            turnBudget = TurnModel.ticks(turn, 4, turnSpeed.high(), turnSpeed.low(), 30) + 6;
        }
        // the player's own movement adds to the turn, as much of it as Pull lets through (holdHand)
        MouseSim.aim(view.yaw(), view.pitch(), profile(), false);
    }

    /**
     * Aims for the next tick from where the player has just moved to. The player's own movement runs at the end of the
     * tick (MC Minecraft.java:1820 handleKeybinds, then tickEntities), and the next tick picks the crosshair at its
     * start from that new eye position. A view solved at the pre-tick is turned to only in the frames after that tick's
     * pick, so it is always one movement behind: a knocked-about player (their own crystal's blast, or the opponent's)
     * was aimed at where they stood a tick earlier, the crosshair missed, and the crystal had to be re-aimed for every
     * blast, costing a tick each time. Re-solving and aiming here, after the movement, lets the frames before the next
     * tick turn to a view from the moved eye; the next tick's pick then lands on the crystal, its break goes out at
     * once, and the place follows in the same tick.
     */
    private void aimAfterMove() {
        if (mode == Mode.IDLE || spot == null || view == null || mc.player == null || mc.level == null || mc.gameMode == null) return;
        // another module has the hands and the camera with them (Auto Totem, Anchor Aura...): not ours to turn
        if (InputLock.heldByOther(this) || pauseReason(false) != null) return;
        boolean moved = viewEye == null || viewEye.distanceTo(mc.player.getEyePosition()) > 1e-4;
        if (!moved && !viewDirty) {
            // the stored view was solved from this eye already; a hand moving about in the area keeps doing so
            if (MouseSim.gliding() && (cameraKeepsCycle() || cameraAwaitsCrystal())) keepCamera();
            return;
        }
        // the player moved this tick: the raycast cached at the pre-tick was taken from the old eye
        crosshairTick = -1;
        if (cameraKeepsCycle() || cameraAwaitsCrystal()) {
            // the crosshair still makes the next click and the one after from here: keep it and stop turning
            keepCamera();
            return;
        }
        if (!viewDirty && viewLands()) {
            aimIfOff();
            return;
        }
        Crosshair.Aim fresh = solveView();
        if (fresh == null) {
            // no view from where the player landed right now: keep turning to the last one and let the next tick's
            // gate decide; a failed solve is retried there
            aimIfOff();
            return;
        }
        takeView(fresh);
        aimIfOff();
    }

    /** Turns to the stored view when the camera is off it; a view already under the crosshair needs no turn. */
    private void aimIfOff() {
        if (view != null && offView() > AimSettle.TOLERANCE) aim(false);
    }

    /**
     * A view for one spot candidate, trying the spot's top-face view first, then a new block's own face and another
     * solid face opening into its cell. {@code mover}/{@code moverAt}/{@code blockers} are the opponent's bodies to
     * keep the click line clear of, as {@link Crosshair#solveSpot} takes them.
     */
    private Crosshair.Aim solveFor(BlockPos base, BlockPos click, Direction face, EndCrystal standing, Entity mover,
                                   AABB moverAt, List<AABB> blockers) {
        boolean onBase = standing != null || PlaceRules.isBase(mc.level.getBlockState(base));
        Crosshair.Aim a = Crosshair.solveSpot(base, onBase ? base : click, click, face, standing, aimMode(), EDGE_MARGIN,
                SPOT_LIFT, mover, moverAt, blockers);
        if (a == null && !onBase && standing == null) {
            // a new block on the floor at your feet: the view down to its support passes under where the crystal will
            // sit, so no one view clicks both. The block gets its own view; the crystal's is solved once the block is
            // there (toEmpty marks the view for a re-solve). Without this, obsidian was never offered on flat ground.
            a = Crosshair.solve(click, face, aimMode(), EDGE_MARGIN, 0, null, mover, moverAt, blockers);
        }
        if (a == null && !onBase && standing == null) {
            // the chosen face has no view (a body or terrain takes the ray): another solid face opening into the
            // base cell places the block there too, the same rule the working-view gate accepts. Once the block is
            // down, toEmpty marks the crystal's view for a fresh solve.
            a = neighbourView(base, click, face, mover, moverAt, blockers);
        }
        return a;
    }

    /**
     * A view onto another clickable solid face that opens into the base cell, for placing obsidian when the chosen face
     * has none. Null when no such face gives a view.
     */
    private Crosshair.Aim neighbourView(BlockPos base, BlockPos chosenClick, Direction chosenFace, Entity mover,
                                        AABB moverAt, List<AABB> blockers) {
        for (Direction face : Direction.values()) {
            BlockPos clicked = base.relative(face.getOpposite());
            if (!WorkingView.opensIntoBase(clicked, face, base)) continue;
            if (clicked.equals(chosenClick) && face == chosenFace) continue;
            if (!PlaceRules.loadedAndInside(mc.level, clicked)) continue;
            if (!PlaceRules.clickableSolid(mc.level.getBlockState(clicked))) continue;
            Crosshair.Aim a = Crosshair.solve(clicked, face, aimMode(), EDGE_MARGIN, 0, null, mover, moverAt, blockers);
            if (a != null) return a;
        }
        return null;
    }

    /**
     * A view of the spot as it stands in our world right now. Once a block is down, whatever crystal stands on the base
     * is what the ray has to meet: its box covers the base's top face, so a view of the bare base can't be found while
     * one is there (ours appears in PLACE_SENT, before the cycle reaches ARMED). One that is gone from our world
     * (Crystal optimizer, or someone else broke it) leaves the empty base. Null when no view works; the caller decides.
     */
    private Crosshair.Aim solveView() {
        return solveView(Math.max(ticks, spot.clickTick()));
    }

    /** {@link #solveView()} for a click at {@code clickTick}. */
    private Crosshair.Aim solveView(int clickTick) {
        Spot s = spot;
        // the block shows in our world the tick it is clicked: from then on the crystal's view is the one to turn to,
        // without waiting for the server's word on the block
        boolean block = cycle == Cycle.NEED_BLOCK
                || cycle == Cycle.BLOCK_SENT && !PlaceRules.isBase(mc.level.getBlockState(s.base()));
        EndCrystal standing = null;
        if (!block) {
            standing = armed != null && !armed.isRemoved() && mc.level.getEntity(armed.getId()) == armed ? armed : crystalOn(s.base());
        }
        BlockPos click = block ? s.clickBlock() : s.base();
        net.minecraft.core.Direction face = block ? s.clickFace() : null;
        // the opponent where they'll be at this spot's next click (they may still stand on it now)
        Crosshair.Aim a = views.solve(s.base(), click, face, standing, s.target(), clickTick);
        if (a != null) {
            spot = s.withView(a);
            // only a success settles it: a failed solve is tried again next tick from wherever the eye is then
            viewDirty = false;
            viewEye = mc.player.getEyePosition();
        }
        return a;
    }

    /**
     * No view of the spot can be found. A crystal of ours standing there, or a place or break of ours still in flight,
     * is seen through first (FINISH breaks it, ignoring hurt time): walking away would leave a primed crystal by the
     * opponent, or by us. Otherwise the spot is let go of and parked.
     */
    private void noView() {
        aimSettle.reset(); // there is no new view; never carry the old one's settle into a finish or a release
        EndCrystal c = crystalOn(spot.base());
        boolean ours = cycle == Cycle.PLACE_SENT || cycle == Cycle.ARMED || cycle == Cycle.BREAK_SENT
                || (c != null && ownIds.contains(c.getId()));
        if (!ours) {
            release(Reject.NO_VIEW.text, 20);
            return;
        }
        if (mode == Mode.FINISH) { // already seeing it through: its own budget ends it
            offTargetSince = -1;
            return;
        }
        dbg("drop", "why", Reject.NO_VIEW.text + " (finishing our crystal first)");
        dropWhy = Reject.NO_VIEW.text;
        dropTick = ticks;
        parked.put(spot.base(), ticks + 20);
        mode = Mode.FINISH;
        finishUntil = ticks + engine.latency.timeout() + 5;
        resolveFails = 0;
        offTargetSince = -1;
        resolvedOnce = false;
    }

    /**
     * Takes a freshly solved view of the spot. The settle count starts over only when the camera is not already working
     * from its current view and the solved view really moved: the block going down re-solves the crystal's view from the
     * same eye, usually onto the same angles, and a camera that hasn't moved has nothing to settle again.
     */
    private void takeView(Crosshair.Aim fresh) {
        if (view == null || (!cameraCanAct()
                && !AimSettle.sameView(view.yaw(), view.pitch(), fresh.yaw(), fresh.pitch()))) aimSettle.reset();
        view = fresh;
    }

    /** Whether the turn now running is the one to the spot's view, also while it overshoots on its way there. */
    private boolean ownTurn() {
        return view != null && !MouseSim.returning() && MouseSim.turningTo(view.yaw(), view.pitch());
    }

    /** Degrees between the camera and the spot's solved view (a wide angle when there is none). */
    private double offView() {
        if (view == null) return Double.MAX_VALUE;
        return Math.hypot(Mth.wrapDegrees(view.yaw() - mc.player.getYRot()), view.pitch() - mc.player.getXRot());
    }

    /**
     * The aura's turn: one movement with the one before it. No planned overshoot: the speed it carries already takes it
     * a little past, and going to a point past a block that you strafe by cost several ticks before it came back.
     */
    private MouseSim.Profile profile() {
        float ease = TurnModel.unhurriedEase(30, slack);
        // a turn with time to spare may also slow down more at its end
        float low = ease < 30 ? Math.min(turnSpeed.lowFloat(), UNHURRIED_LOW) : turnSpeed.lowFloat();
        return new MouseSim.Profile(turnSpeed.highFloat(), low, ease, TURN_CURVE, 0, 0, 1e9f).flowing();
    }

    private static final float UNHURRIED_LOW = 40;
    /** Ticks until the click the camera is turning for can go out, or 0 when it is due as soon as it is there. */
    private int slack;

    /**
     * Keep view: hold the screen where it is while the aura works the spot. Called every tick of the engagement, so a
     * hurt-time wait or a pause keeps the same screen instead of starting a sync that the next aim would undo.
     */
    private void holdView() {
        if (keepView.get()) HeldView.hold(this, profile());
    }

    /**
     * Pull: holds back that share of the player's own mouse movement while the aura works a spot, renewed every tick.
     * Not while it is paused, when nothing can be clicked and the mouse is theirs, nor once they flicked away from the
     * spot, nor with Keep view, where their hand turns the screen and not the aim.
     */
    private void holdHand() {
        boolean holds = mode != Mode.IDLE && pausedTicks == 0 && !mouseYield.pending() && !keepView.get();
        if (holds) MouseSim.handShare(this, 1 - pull.get() / 100);
        else MouseSim.handShareOff(this);
    }

    /**
     * Gives the camera back, on every way out of a spot: all of the player's mouse movement counts again, and a held
     * view of ours ends (your player turns back onto it at the catch-up's own pace).
     */
    private void releaseView() {
        MouseSim.handShareOff(this);
        if (HeldView.owner() == this) HeldView.release(this);
    }

    private Crosshair.AimPoint aimMode() {
        return switch (aimPoint.get()) {
            case "Center" -> Crosshair.AimPoint.CENTER;
            case "Random" -> Crosshair.AimPoint.RANDOM;
            default -> Crosshair.AimPoint.NEAREST;
        };
    }

    // =====================================================================================================
    // Leaving a spot
    // =====================================================================================================

    /**
     * The activation window closed, or the player flicked away from the spot (Yield to mouse): a crystal of ours still
     * in progress is finished first, never left standing on purpose. After a flick that happens without turning the
     * camera, so a crystal their crosshair has left is given up after a moment ({@link MouseYield#givesUp}).
     */
    private void enterFinish() {
        if (cycle == Cycle.ARMED || cycle == Cycle.PLACE_SENT || cycle == Cycle.BREAK_SENT) {
            mode = Mode.FINISH;
            finishUntil = ticks + engine.latency.timeout() + 5;
        } else {
            release(null, 0);
        }
    }

    /** Lets go of the spot. {@code why} is shown for a moment; {@code park} > 0 keeps the base out of the search that long. */
    private void release(String why, int park) {
        fallbackSpot = false;
        aimSettle.reset();
        if (spot != null && park > 0) parked.put(spot.base(), ticks + park);
        if (why != null) {
            dropWhy = why;
            dropTick = ticks;
            statDrops.merge(why, 1, Integer::sum);
            dbg("drop", "why", why);
        }
        if (!MouseSim.returning() && !InputLock.heldByOther(this)) MouseSim.letGo(); // the hand runs out by itself
        releaseView(); // your player turns back onto your view
        InputLock.release(this);
        mode = Mode.IDLE;
        spot = null;
        armed = null;
        view = null;
        awaitingBlock = false;
        idleTicks = 0;
        handsPaused = 0;
        if (parked.size() > 64) parked.values().removeIf(until -> ticks >= until);
    }

    /**
     * Safe Anchor's key is held: its anchors go where the player looks, and nothing may turn their camera or change
     * their slot, also in the gaps between two anchors when the hands are free. The spot is let go of as after a flick
     * of the mouse ({@link MouseYield}), with no look back: a crystal of ours still in progress is broken if their
     * crosshair is on it, as no anchor could go down through it, and left if it isn't.
     *
     * @return true when there is nothing left to finish, and the aura sits this tick out
     */
    private boolean yieldToSafeAnchor() {
        if (manualOn) endManual();
        MouseSim.stopReturn(this);
        lookPending = false; // the view is wherever the player has turned to by then
        if (mode != Mode.IDLE && !mouseYield.pending()) {
            mouseYield.flick(ticks);
            if (MouseSim.active() && !MouseSim.returning() && !InputLock.heldByOther(this)) MouseSim.stop();
            MouseSim.stopGlide();
            enterFinish();
        }
        info = "yielding to Safe Anchor";
        return mode == Mode.IDLE;
    }

    /** Another module took the input over: stop without touching the slot, and give the mouse back. */
    private void dropLock() {
        // a held camera would stay held with nobody driving it; one the new holder is already turning is theirs
        if (MouseSim.active() && !MouseSim.returning() && !InputLock.heldByOther(this)) MouseSim.stop();
        MouseSim.stopGlide();
        releaseView();
        mode = Mode.IDLE;
        spot = null;
        armed = null;
        view = null;
        awaitingBlock = false;
        // the slots stay remembered: the other module's item in hand is not the player's pick (see slotLent)
        lookPending = false;
        aimSettle.reset();
        idleTicks = 0;
        handsPaused = 0;
        cooldown = 10;
    }

    // =====================================================================================================
    // Activation, pauses, yield
    // =====================================================================================================

    /** Why nothing may be clicked right now, or null. {@code idle} also asks the activation. */
    private String pauseReason(boolean idle) {
        // held with nothing to place: say so, rather than blame the held key
        if (idle && mc.gui.screen() == null && manualHeld() && !haveCrystals()) return "no crystals";
        return pauseReason(idle, false);
    }

    /** {@link #pauseReason(boolean)}, or with {@code manual} for a manual session, which the held use key is for. */
    private String pauseReason(boolean idle, boolean manual) {
        if (mc.player.isDeadOrDying()) return "dead";
        if (mc.gui.screen() != null) return "menu open";
        if (mc.gui.overlay() != null) return "loading"; // the game skips its key step: a queued click would fire later
        if (mc.player.isUsingItem()) return "using an item";
        if (!manual && pauseOnUse.get() && mc.options.keyUse.isDown()) return "use key held";
        if (mc.gameMode.isDestroying()) return "mining";
        if (WeaponMath.spear(mc.player.getMainHandItem())) return "holding a spear";
        if (mc.getCameraEntity() != mc.player) return "camera detached";
        if (mc.player.isHandsBusy()) return "hands busy";
        // seeing its last crystal through for a held Safe Anchor, the hand holds that module's anchor or glowstone
        boolean anchorsHand = mode == Mode.FINISH && AutoSafeAnchor.spammingAnchors();
        if (requireWeapon.get() && !anchorsHand && !holdingWeapon(handItem()) && !ownSwapHeld()) {
            return "no weapon in hand";
        }
        if (engine.clock.silent(ticks)) return "server not responding";
        if (engine.clock.settling(ticks, engine.latency)) return "setback";
        if (idle) {
            if (manualOverride.get()) return "manual: hold right-click with a sword";
            if (act("After a hit") && !(hitTarget != null && ticks - hitTick <= hitTicks())) return "waiting for a hit";
            if (act("Hold key") && !holdKeyDown()) return "waiting for key";
        }
        // your dive comes first: a spot worked on the way down takes the camera and the hands the smash needs
        boolean diving = idle ? AutoMace.smashPossible() : AutoMace.smashComing();
        if (!manual && !hitWindowOpen() && diving) return "smash coming";
        return null;
    }

    private boolean activationOver() {
        if (manualOverride.get()) return true; // switched on while a spot is worked: only manual mode runs now
        if (act("After a hit")) return hitTarget == null || ticks - hitTick > hitTicks();
        if (act("Hold key")) return !holdKeyDown();
        return false;
    }

    private boolean holdKeyDown() {
        int key = holdKey.get();
        return key >= 0 && PlayerKeys.holding(key);
    }

    /** How long the last hit keeps the aura going. */
    private int hitTicks() {
        return Smash.window(hitWindow.intValue(), hitSmash);
    }

    /** The hit opponent is still inside the hit window, whatever the first crystal is doing. */
    private boolean hitWindowOpen() {
        return hitTarget != null && hitTarget.isAlive() && !hitTarget.isRemoved() && ticks - hitTick <= hitTicks();
    }

    /** The hit opponent's crystal hasn't gone out yet: until then the player's aim is following the knock-up. */
    private boolean hitLive() {
        return hitWindowOpen() && !hitBreakSent;
    }

    /** The hit opponent is in the air (or about to be): short parks, short waits. */
    private boolean lift() {
        return spot != null && spot.target().liftLive(ticks);
    }

    /**
     * Whether the player has flicked away from the spot's view {@code v}. Judged by where their hand was going: Pull
     * and the aura's own turn can keep the camera itself on the spot however far they flick.
     */
    private boolean flickedAway(Crosshair.Aim v) {
        if (v == null) return false;
        double amount = yieldAmount.get();
        if (HeldView.engaged()) {
            // your hand moves the held view, not your player: "away" is measured from what you see
            return MouseSim.userMovedAway(amount, FLICK_MS, v.yaw(), v.pitch(), HeldView.yaw(), HeldView.pitch())
                    && !worksFrom(HeldView.yaw(), HeldView.pitch());
        }
        if (!MouseSim.handLeaves(amount, FLICK_MS, v.yaw(), v.pitch())) return false;
        float[] hand = MouseSim.handView(FLICK_MS);
        return hand == null || !worksFrom(hand[0], hand[1]);
    }

    /**
     * Whether the engaged spot can still be worked from a view: turning within that area is not flicking away from the
     * spot, as the camera is not locked to one point on the block. With a click in flight, the view has to be on the
     * base and the crystal due on it.
     */
    private boolean worksFrom(float yaw, float pitch) {
        if (mode == Mode.IDLE || spot == null) return false;
        if (nextAction() == WorkingView.Action.NONE) return Crosshair.baseViewLands(spot.base(), yaw, pitch);
        return canActWith(Crosshair.predict(yaw, pitch));
    }

    private boolean targetGone(LivingEntity t) {
        return t == null || !t.isAlive() || t.isRemoved() || t.isDeadOrDying() || t.isSpectator() || mc.player.distanceTo(t) > targetRange.get();
    }

    /** The item the player would hit with: their own slot while the aura's swap is in hand, the hand otherwise. */
    private ItemStack handItem() {
        return ownSwapHeld() && originalSlot >= 0 ? mc.player.getInventory().getItem(originalSlot) : mc.player.getMainHandItem();
    }

    /**
     * Whether the hand is the aura's own hotbar swap, not the player's pick. Needs the recorded player slot too: a
     * leftover own-slot with no player slot (after a hold ended on the sword's own slot) must not hide the sword from
     * Manual mode or the weapon checks.
     */
    private boolean ownSwapHeld() {
        return ManualRules.ownSwap(ourSlot >= 0, originalSlot >= 0, InputSim.selectedSlot() == ourSlot);
    }

    private static boolean holdingWeapon(ItemStack s) {
        return s.isEmpty() || s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES) || s.is(ItemTags.PICKAXES) || s.is(Items.MACE)
                || s.is(ItemTags.SPEARS) || s.is(Items.TRIDENT) || s.is(Items.END_CRYSTAL) || s.is(Items.TOTEM_OF_UNDYING);
    }

    // =====================================================================================================
    // Standing down for the player's own hit
    // =====================================================================================================

    /**
     * The player is drawing a weapon to hit with: for a hit-crystal hit the aim and the hotbar are theirs until the
     * hit lands. The number key they press is still queued when the tick starts (the game handles it later in this same
     * tick), so the spot is let go of before this tick's turn and their swing goes exactly where they aimed it. A scroll
     * pick shows up as the selected slot changing, a tick later. Either way their hit starts the aura again.
     */
    private void watchWeaponDraw() {
        if (!waitForHit.get()) {
            standDownUntil = -1;
            return;
        }
        if (InputSim.pickCount() != seenPicks) {
            seenPicks = InputSim.pickCount();
            modulePick = InputSim.pickedSlot();
            modulePickTick = ticks;
        }
        // a pick a module (or this aura) made a moment ago is not the player drawing a weapon: Swap back alone would
        // otherwise stand the aura down every time the totem or an anchor gave the sword back
        boolean byModule = modulePickTick >= 0 && ticks - modulePickTick <= 2;
        int sel = InputSim.selectedSlot();
        boolean drawn = false;
        for (int i = 0; i < 9 && !drawn; i++) {
            if (!pending(mc.options.keyHotbarSlots[i])) continue;
            // that module's key, not handled yet (once the slot is the module's pick, a press can only be the player's)
            if (byModule && i == modulePick && sel != modulePick) continue;
            drawn = weapon(mc.player.getInventory().getItem(i));
        }
        if (!(byModule && sel == modulePick) && lastSlotSeen >= 0 && sel != lastSlotSeen
                && weapon(mc.player.getInventory().getItem(sel))) drawn = true;
        lastSlotSeen = sel;
        // not in a manual session: it has no opponent to stand down for, and never has the camera
        if (drawn && !(manualOn && manualHeld()) && !standingDown() && drawNeedsStandDown()) standDown();
    }

    /**
     * The opponent a weapon draw is for ({@link StandDownRules#drawFor}): the spot's opponent while working on one,
     * else the hit opponent while the hit window is open, else the nearest one the aura targets. Null for none.
     */
    private LivingEntity drawOpponent() {
        LivingEntity worked = spot != null && validTarget(spot.target().entity()) ? spot.target().entity() : null;
        LivingEntity hit = hitTarget != null && validTarget(hitTarget) ? hitTarget : null;
        return StandDownRules.drawFor(worked, hit, hitWindowOpen(), this::nearestTarget);
    }

    /** The nearest opponent the aura targets in range, or null. */
    private LivingEntity nearestTarget() {
        Targets.Found f = Targets.find(targetRange.get(), targetMobs.get(), targetCreative.get(), ignoreNaked.get(), ignoreNames.get());
        LivingEntity nearest = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity e : f.list()) {
            if (!validTarget(e) || e.isFallFlying() || e.isPassenger()) continue;
            double d = mc.player.distanceToSqr(e);
            if (d < best) {
                best = d;
                nearest = e;
            }
        }
        return nearest;
    }

    /** Whether the drawn weapon is for an opponent within 5 blocks and less than a block above (see StandDownRules). */
    private boolean drawNeedsStandDown() {
        if (mc.player == null) return false;
        LivingEntity o = drawOpponent();
        return o != null && StandDownRules.standDownFor(mc.player.distanceTo(o), o.getY() - mc.player.getY());
    }

    /** Stops at once and stays out of the way until the player's own weapon hit. */
    private void standDown() {
        release(null, 0); // the spot, the camera and the hands go back to the player
        lookPending = false; // the camera is theirs: no look back over the top of their aim
        ourSlot = -1;        // the player has the hand: nothing held for them, nothing to swap back
        originalSlot = -1;
        standDownFrom = ticks;
        standDownUntil = ticks + STAND_DOWN_TICKS;
        dbg("standdown", "slot", InputSim.selectedSlot());
    }

    /**
     * Whether the aura is holding off for the player's weapon hit. It ends with that hit, when they put the weapon away,
     * or after {@link #STAND_DOWN_TICKS} of holding it without hitting.
     */
    private boolean standingDown() {
        if (standDownUntil < 0) return false;
        if (ticks > standDownUntil) {
            standDownUntil = -1;
            return false;
        }
        // on the press's own tick the game hasn't swapped the weapon in yet: judge the hand from the next tick
        if (ticks > standDownFrom && !weapon(mc.player.getMainHandItem())) {
            standDownUntil = -1;
            return false;
        }
        // an opponent beyond 5 blocks or a block or more above is not a hit the weapon can make: resume at once
        if (ticks > standDownFrom && !drawNeedsStandDown()) {
            standDownUntil = -1;
            return false;
        }
        return true;
    }

    /** A weapon you hit with; a pickaxe is left out, since drawing one is mining. */
    private static boolean weapon(ItemStack s) {
        return s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES) || s.is(ItemTags.SPEARS) || s.is(Items.TRIDENT) || s.is(Items.MACE);
    }

    // =====================================================================================================
    // The search's inputs
    // =====================================================================================================

    /** The settings a spot, or a manual click, is held against. */
    private Rules rules() {
        return new Rules(minDamage.floatValue(), maxSelfDamage.floatValue(), antiSuicide.get(),
                safetyMargin.floatValue(),
                lethalOverride.get(), switchGain.floatValue(),
                Smash.maxTurn(maxTurn.get(), hitSmash && hitWindowOpen()), breakMode.is("Any"), waitsOutHurt(),
                breakReaction.lowInt(), turnSpeed.high(), turnSpeed.low(), targetCreative.get(),
                holeMinDamage.floatValue(), protectFriends.get() ? maxFriendDamage.floatValue() : -1,
                protectLoot.get() ? lootTime.intValue() * 20 : 0);
    }

    /** This tick's search context, built once. */
    private SearchContext context() {
        if (ctx != null && ctxTick == ticks) return ctx;
        Rules rules = rules();
        List<TargetTrack> tracks = new ArrayList<>();
        for (LivingEntity e : targets()) tracks.add(engine.track(e));
        ctx = new SearchContext(ticks, tracks, rules,
                pos -> {
                    Integer until = parked.get(pos);
                    return until != null && ticks < until;
                },
                c -> ownIds.contains(c.getId()),
                this::obsidianAllowed,
                haveCrystals(), findSlot(Items.OBSIDIAN) >= 0,
                mode != Mode.IDLE ? spot : null, views,
                pos -> breaches.allows(pos, ticks));
        ctxTick = ticks;
        return ctx;
    }

    /**
     * Who to go for, in order: in "After a hit" only the opponent hit; otherwise the hit opponent while the hit is
     * live, then the one being fought, then by Priority (Most damage rates up to three).
     */
    private List<LivingEntity> targets() {
        Targets.Found f = Targets.find(targetRange.get(), targetMobs.get(), targetCreative.get(), ignoreNaked.get(), ignoreNames.get());
        List<LivingEntity> found = new ArrayList<>();
        String skipped = null;
        for (LivingEntity e : f.list()) {
            if (e instanceof Player p && TriggerBot.spared(p)) continue; // a teammate
            // in flight or riding, where they'll be is anyone's guess
            if (e.isFallFlying()) {
                if (skipped == null) skipped = e.getName().getString() + " is flying";
                continue;
            }
            if (e.isPassenger()) {
                if (skipped == null) skipped = e.getName().getString() + " is riding";
                continue;
            }
            found.add(e);
        }
        noTargetWhy = f.whyNone() != null ? f.whyNone() : skipped;
        Comparator<LivingEntity> byDistance = Comparator.comparingDouble(p -> mc.player.distanceToSqr(p));
        if (priority.is("Lowest health")) {
            found.sort(Comparator.<LivingEntity>comparingDouble(p -> p.getHealth() + p.getAbsorptionAmount()).thenComparing(byDistance));
        } else {
            found.sort(byDistance);
        }
        boolean inWindow = hitTarget != null && ticks - hitTick <= hitTicks();
        if (act("After a hit")) {
            List<LivingEntity> only = new ArrayList<>();
            if (inWindow && found.contains(hitTarget)) only.add(hitTarget);
            else if (found.isEmpty() || inWindow) noTargetWhy = noTargetWhy != null ? noTargetWhy : "the opponent you hit is out of reach";
            return only;
        }
        LivingEntity current = mode != Mode.IDLE && spot != null ? spot.target().entity() : null;
        if (current != null && found.remove(current)) found.add(0, current);
        if (hitLive() && found.remove(hitTarget)) found.add(0, hitTarget);
        // Closest and Lowest health go for one opponent (the hit's comes on top); Most damage rates up to three
        int keep = priority.is("Most damage") ? 3 : (hitLive() && found.size() > 1 && found.get(0) == hitTarget ? 2 : 1);
        return found.size() > keep ? new ArrayList<>(found.subList(0, keep)) : found;
    }

    /** A hit opponent counts only when they're someone the aura would go for. */
    private boolean validTarget(LivingEntity le) {
        if (!le.isAlive() || le.isSpectator()) return false;
        if (!(le instanceof Player) && !(targetMobs.get() && le instanceof Enemy)) return false;
        if (le instanceof Player p) {
            if (p.isCreative() && !targetCreative.get()) return false;
            if (Targets.named(ignoreNames.get(), p) || TriggerBot.spared(p)) return false; // friends and teammates
        }
        return !(ignoreNaked.get() && Targets.naked(le));
    }

    /**
     * Never: none. After a hit: the hit opponent's one free block through the hit window. When needed: that block, or
     * up to Obsidian limit blocks per 10 seconds.
     */
    private boolean obsidianAllowed(TargetTrack t) {
        if (obsidianMode.is("Never") && !chainLive()) return false;
        // the free block lasts the whole hit window, not only until the first crystal: a second base for the
        // follow-up crystal is part of the same hit. One whose click is still on its way is not offered twice.
        if (HitBlock.free(hitWindowOpen(), t.entity() == hitTarget, freeBlockUsed, obsOpen && obsFree)) return true;
        if (chainLive() && obsidianMode.is("Never")) return false; // a chain's hit gets its one block, nothing more
        // After a hit also places a block when no existing base gives a usable spot (the fallback pass), within the limit
        if (obsidianMode.is("After a hit") && !fallbackPass) return false;
        return underObsidianLimit();
    }

    private boolean underObsidianLimit() {
        while (!obsidianTicks.isEmpty() && ticks - obsidianTicks.peekFirst() > OBSIDIAN_WINDOW) obsidianTicks.pollFirst();
        return obsidianTicks.size() < obsidianLimit.intValue();
    }

    // =====================================================================================================
    // Speed
    // =====================================================================================================

    /** The speed keys: one step per press; a menu holds them so closing it doesn't fire a step. */
    private void pollSpeedKeys() {
        boolean up = speedUpKey.get() >= 0 && PlayerKeys.keyDown(speedUpKey.get());
        boolean down = speedDownKey.get() >= 0 && PlayerKeys.keyDown(speedDownKey.get());
        if (mc.gui.screen() != null) { // remember the keys as they are, so a held key isn't a fresh press when it closes
            speedUpHeld = up;
            speedDownHeld = down;
            return;
        }
        if (up && down) { // both bound to one key: one step would cancel the other
            speedUpHeld = up;
            speedDownHeld = down;
            return;
        }
        if (up && !speedUpHeld) stepSpeed(1);
        if (down && !speedDownHeld) stepSpeed(-1);
        speedUpHeld = up;
        speedDownHeld = down;
    }

    /** The preset one step in {@code dir} from {@code current}, clamped at the ends; null for a Custom setup. */
    static String nextSpeed(String current, int dir) {
        int i = 0;
        while (i < SPEED_PRESETS.size() && !SPEED_PRESETS.get(i).name().equals(current)) i++;
        if (i == SPEED_PRESETS.size()) return null; // Custom: leave the hand-tuned values alone
        int next = Math.max(0, Math.min(SPEED_PRESETS.size() - 1, i + dir));
        return SPEED_PRESETS.get(next).name();
    }

    /** Applies the next preset; at an end or on Custom it says why, or the key would look dead. */
    private void stepSpeed(int dir) {
        String next = nextSpeed(speed.get(), dir);
        if (next == null) {
            Notifications.info(name, "Speed: Custom (pick a preset to step it)");
            return;
        }
        if (next.equals(speed.get())) {
            Notifications.info(name, "Speed: " + next + (dir > 0 ? " (already fastest)" : " (already slowest)"));
            return;
        }
        speed.set(next); // its onChange writes the four settings
        Notifications.info(name, "Speed: " + next);
    }

    /** The Speed setting's modes: the presets slowest to fastest, then Custom, which only a hand edit shows. */
    private static String[] speedModes() {
        String[] modes = new String[SPEED_PRESETS.size() + 1];
        for (int i = 0; i < SPEED_PRESETS.size(); i++) modes[i] = SPEED_PRESETS.get(i).name();
        modes[SPEED_PRESETS.size()] = "Custom";
        return modes;
    }

    /** Writes the chosen Speed into the settings it stands for (Custom leaves them as they are). */
    private void applySpeed(String v) {
        if (applyingSpeed || breakReaction == null || turnSpeed == null) return; // still being built
        SpeedPreset p = speedPreset(v);
        if (p == null) return;
        applyingSpeed = true;
        try {
            breakReaction.set(new RangeSetting.Range(p.breakLow(), p.breakHigh()));
            settleTicks.set((double) p.settle()); // NumberSetting takes a Double
            waitOutHurt.set(p.holdHurt());
            turnSpeed.set(new RangeSetting.Range(p.turnLow(), p.turnHigh()));
        } finally {
            applyingSpeed = false;
        }
    }

    /** One of the settings Speed covers changed: show the preset it now matches, or Custom. */
    private void speedEdited() {
        if (applyingSpeed || speed == null || breakReaction == null || settleTicks == null || waitOutHurt == null || turnSpeed == null) return;
        String match = "Custom";
        for (SpeedPreset p : SPEED_PRESETS) {
            if (breakReaction.low() == p.breakLow() && breakReaction.high() == p.breakHigh()
                    && settleTicks.get() == p.settle() && waitOutHurt.get() == p.holdHurt()
                    && turnSpeed.low() == p.turnLow() && turnSpeed.high() == p.turnHigh()) {
                match = p.name();
                break;
            }
        }
        if (match.equals(speed.get())) return;
        applyingSpeed = true;
        try {
            speed.set(match);
        } finally {
            applyingSpeed = false;
        }
    }

    /** The preset with this name, or null for Custom. */
    private static SpeedPreset speedPreset(String name) {
        for (SpeedPreset p : SPEED_PRESETS) if (p.name().equals(name)) return p;
        return null;
    }

    // =====================================================================================================
    // Items
    // =====================================================================================================

    /** The same answer the place click gets: offhand crystals with no slot to fall through from don't count. */
    private boolean haveCrystals() {
        return crystalSlot() != -2;
    }

    /**
     * The slot to place a crystal from: -1 keeps the current slot (crystals in the offhand and a main-hand item that
     * does nothing on a block, so the use falls through to the offhand), a hotbar slot otherwise, -2 when there are
     * none. Never a block in the main hand: the main hand goes first and would put the block where the crystal goes.
     */
    private int crystalSlot() {
        boolean offhand = mc.player.getOffhandItem().is(Items.END_CRYSTAL);
        if (offhand && preferOffhand.get()) {
            if (passive(mc.player.getMainHandItem())) return -1;
            for (int i = 0; i < 9; i++) {
                if (passive(mc.player.getInventory().getItem(i))) return i;
            }
        }
        if (mc.player.getMainHandItem().is(Items.END_CRYSTAL)) return -1;
        int slot = findSlot(Items.END_CRYSTAL);
        if (slot >= 0) return slot;
        if (offhand) {
            for (int i = 0; i < 9; i++) {
                if (passive(mc.player.getInventory().getItem(i))) return i;
            }
        }
        return -2;
    }

    /** Items whose right-click on obsidian does nothing, so the click falls through to the offhand crystal. */
    private static boolean passive(ItemStack s) {
        return s.isEmpty() || s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES) || s.is(ItemTags.PICKAXES) || s.is(ItemTags.SHOVELS)
                || s.is(ItemTags.HOES) || s.is(Items.MACE) || s.is(Items.TOTEM_OF_UNDYING);
    }

    private int findSlot(net.minecraft.world.item.Item item) {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getItem(i).is(item)) return i;
        }
        return -1;
    }

    /**
     * The slot a stop should go back to, or -1 to leave the player's pick alone. The aura's own slot when it pressed
     * one, otherwise the recorded player slot while it is still selected; then, with Switch back to pearl on, the
     * pearl once the opponent has got further than **Pearl back beyond** from where they landed after the hit (and the
     * player's own slot while they're still closer, still on the way down, or with no pearl in the hotbar); otherwise
     * the recorded slot when Swap back is on.
     */
    private int restoreTarget() {
        if (mc.player == null || originalSlot < 0) return -1;
        boolean untouched = ourSlot >= 0
                ? InputSim.selectedSlot() == ourSlot
                : InputSim.selectedSlot() == originalSlot;
        if (!untouched) return -1;
        if (pearlBack.get()) {
            // the pearl is the answer once they're out of reach; while they're still close, the slot the player had is
            int pearl = opponentMovedAway() ? findSlot(Items.ENDER_PEARL) : -1;
            return pearl >= 0 ? pearl : originalSlot;
        }
        return swapBack.get() ? originalSlot : -1;
    }

    /**
     * Remembers the hit on the opponent, so how far they've got since can be measured: from where they come down once
     * a knock-up is over (see {@link PearlBack}), or from where they stand for a hit that never lifts them.
     */
    private void rememberOpponent(LivingEntity le) {
        if (le == null) return;
        backWho = le;
        back.hit(le.position(), le.onGround(), ticks);
    }

    /** One tick of our hit's lift: where the opponent touches down again is where the pearl back is counted from. */
    private void watchLanding() {
        LivingEntity who = backWho;
        if (who == null) return;
        if (who.level() != mc.level) { // a new world: nothing from the old one applies
            backWho = null;
            back.clear();
            return;
        }
        // gone (killed, logged out): the measure stays as it is, and a gone opponent is no pearl (see opponentMovedAway)
        if (!who.isRemoved()) back.tick(who.position(), who.onGround(), ticks);
    }

    /**
     * Whether the pearl is the slot to go back to: the opponent has got further than **Pearl back beyond** from where
     * they landed after the hit, and are that far from you (see {@link PearlBack}, which counts nothing while the
     * knock-up is still in the air). With nothing recorded to measure, the pearl is used; with an opponent who is gone,
     * it isn't needed.
     */
    private boolean opponentMovedAway() {
        LivingEntity who = backWho;
        if (who == null || mc.player == null) return true;
        if (!who.isAlive() || who.isRemoved() || who.level() != mc.level) return false;
        return back.moved(who.position(), mc.player.position(), pearlBackRange.get(), ticks);
    }

    /** The first hotbar slot whose item still breaks a crystal, worked out from its damage and our effects. */
    private int breakerSlot() {
        for (int i = 0; i < 9; i++) {
            if (WeaponMath.breaksCrystal(mc.player.getInventory().getItem(i), mc.player)) return i;
        }
        return -1;
    }

    private void own(EndCrystal c) {
        ownIds.add(c.getId());
        Iterator<Integer> it = ownIds.iterator();
        while (ownIds.size() > 32 && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    // =====================================================================================================
    // World helpers
    // =====================================================================================================

    /** The crystal standing on this base (its own base, not a neighbour's whose box overlaps), or null. */
    private EndCrystal crystalOn(BlockPos base) {
        if (base == null) return null;
        AABB column = new AABB(base.getX(), base.getY() + 1, base.getZ(), base.getX() + 1, base.getY() + 3, base.getZ() + 1);
        for (EndCrystal e : mc.level.getEntitiesOfClass(EndCrystal.class, column, e -> e.isAlive() && !e.isRemoved())) {
            if (e.blockPosition().below().equals(base)) return e;
        }
        return null;
    }

    private static Vec3 topOf(BlockPos base) {
        return new Vec3(base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
    }

    // =====================================================================================================
    // Status, debug
    // =====================================================================================================

    private void updateLabel() {
        if (mode == Mode.IDLE || spot == null) return;
        StringBuilder b = new StringBuilder(String.format(Locale.ROOT, "%.1f to them · %.1f to you", spot.dealt(), spot.taken()));
        if (spot.kills()) b.append(" · kill");
        else if (spot.pops()) b.append(" · pop");
        if (cycle == Cycle.ARMED && holdLeft > 0) b.append(String.format(Locale.ROOT, " · in %dt", holdLeft));
        visualLabel = b.toString();
    }

    /**
     * One measured blast for the terminal's stats: what the break was expected to do against the health they lost. A
     * blast that took under half a heart landed in their hurt time (or missed them); the gaps are counted between the
     * break clicks of blasts that hurt, which is what a d-tap lives on: the next one landing on the tick the hurt time
     * lets it.
     */
    private void countBlast() {
        statBlasts++;
        statPredSum += blastPred;
        statActualSum += blastMaxDrop;
        if (blastMaxDrop < 0.5f) {
            statWasted++;
            return;
        }
        if (statLastHurtingBlast >= 0 && blastTick - statLastHurtingBlast <= 40) statGaps.merge(blastTick - statLastHurtingBlast, 1, Integer::sum);
        statLastHurtingBlast = blastTick;
    }

    @Override
    public Trace trace() {
        return trace;
    }

    @Override
    public String traceWhat() {
        return "spots picked and dropped (with why), every click, the server's answers, hurt-time holds, and each blast's "
                + "predicted against actual damage";
    }

    @Override
    public void debugState(Rows out) {
        out.row("State", (isEnabled() ? "on" : "off") + " · Activation " + activation.get() + " · Speed " + speed.get());
        String step = mode == Mode.IDLE ? "" : ", " + cycle.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        out.row("Doing", manualOn ? "manual session" : mode.name().toLowerCase(Locale.ROOT) + step);
        if (info() != null && !info().isEmpty()) out.row("Info", info());
        if (dropWhy != null) out.row("Last drop", dropWhy + " (" + (ticks - dropTick) + " ticks ago)");
        if (spot == null) {
            out.row("Spot", "none");
        } else {
            TargetTrack t = spot.target();
            LivingEntity e = t.entity();
            out.row("Target", e.getName().getString() + " · "
                    + String.format(Locale.ROOT, "%.1f", mc.player.distanceTo(e)) + " m · "
                    + String.format(Locale.ROOT, "%.1f", e.getHealth() + e.getAbsorptionAmount()) + " hp");
            out.row("Spot", spot.base().toShortString() + " · " + spot.kind().name().toLowerCase(Locale.ROOT) + " · "
                    + String.format(Locale.ROOT, "%.1f to them, %.1f to you", spot.dealt(), spot.taken())
                    + (spot.kills() ? " · kills" : spot.pops() ? " · pops" : ""));
            int free = t.hurtWindow().freeClickTick() - ticks;
            float lastHurt = t.hurtWindow().lastHurt();
            // lastHurt is the hit's damage before armor, what the server compares the next hit against
            out.row("Their hurt time", free <= 0 ? "over: a blast lands in full"
                    : "a blast lands in full in " + free + " ticks" + (Float.isNaN(lastHurt) ? ""
                    : String.format(Locale.ROOT, "; until then it only adds what it has over %.1f (the last hit, "
                    + "before armor)", lastHurt)));
            Vec3 v = t.serverVelocity();
            out.row("Their movement", String.format(Locale.ROOT,
                    "%.2f blocks a tick across the ground; crystal space margin %.2f",
                    Math.hypot(v.x, v.z), engine.bodyMargin(t)) + (t.clearing(ticks) ? " (knocked up)" : ""));
            out.row("View", view == null ? "none solved" : String.format(Locale.ROOT, "%.1f° off", offView()));
            if (holdLeft > 0) out.row("Break held", holdLeft + " ticks more, for their hurt time");
        }
        out.row("Server answer", String.format(Locale.ROOT, "%.1f ticks", engine.latency.answer()));
        String holder = InputLock.holderName();
        out.row("Hands", holder == null ? "free" : holder);
    }

    @Override
    public void debugStats(Rows out) {
        out.row("Clicks", statUses + " use (obsidian, crystals) · " + statAttacks + " attack (breaks)");
        if (statBlasts == 0) {
            out.row("Blasts", "none measured yet");
        } else {
            out.row("Blasts", statBlasts + " measured · " + statWasted + " did no damage (their hurt time)");
            out.row("Damage", String.format(Locale.ROOT, "%.1f expected, %.1f taken on average", statPredSum / statBlasts,
                    statActualSum / statBlasts));
        }
        if (!statGaps.isEmpty()) {
            StringBuilder b = new StringBuilder();
            int n = 0, sum = 0;
            for (var e : statGaps.entrySet()) {
                if (b.length() > 0) b.append(", ");
                b.append(e.getKey()).append("t ×").append(e.getValue());
                n += e.getValue();
                sum += e.getKey() * e.getValue();
            }
            out.row("Between hurting blasts", b + String.format(Locale.ROOT, " (average %.1f; 10 is the soonest a full hit lands again)", (double) sum / n));
        }
        if (!statDrops.isEmpty()) {
            List<java.util.Map.Entry<String, Integer>> drops = new ArrayList<>(statDrops.entrySet());
            drops.sort((a, b) -> b.getValue() - a.getValue());
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < Math.min(4, drops.size()); i++) {
                if (i > 0) b.append(" · ");
                b.append(drops.get(i).getKey()).append(" ×").append(drops.get(i).getValue());
            }
            out.row("Spots dropped", b.toString());
        }
    }

    @Override
    public void resetStats() {
        statBlasts = statWasted = statAttacks = statUses = 0;
        statPredSum = statActualSum = 0;
        statGaps.clear();
        statDrops.clear();
        statLastHurtingBlast = -1;
    }

    /** The debug line comparing a break's predicted damage with the health the opponent actually lost. */
    private void blastLog() {
        if (blastTick < 0 || blastWho == null) return;
        float hp = blastWho.getHealth() + blastWho.getAbsorptionAmount();
        blastMaxDrop = Math.max(blastMaxDrop, blastHpBefore - hp);
        if (ticks - blastTick > Math.ceil(engine.latency.answer()) + 2) {
            countBlast();
            dbg("blast", "pred", String.format(Locale.ROOT, "%.1f", blastPred), "actual", String.format(Locale.ROOT, "%.1f", blastMaxDrop));
            blastTick = -1;
        }
    }

    private void dbg(String event, Object... kv) {
        if (!DEBUG && !trace.on()) return;
        StringBuilder b = new StringBuilder(event);
        for (int i = 0; i + 1 < kv.length; i += 2) b.append(' ').append(kv[i]).append('=').append(kv[i + 1]);
        if (kv.length % 2 == 1) b.append(' ').append(kv[kv.length - 1]);
        if (DEBUG) LOG.info("[CA] t=" + ticks + " " + b);
        trace.add(b.toString());
    }

    // =====================================================================================================
    // Render
    // =====================================================================================================

    private boolean placingBlock() {
        Cycle c = cycle;
        return c == Cycle.NEED_BLOCK || c == Cycle.BLOCK_SENT;
    }

    @Override
    public void onRenderWorld(WorldRender ctx) {
        Spot s = spot;
        if (mode == Mode.IDLE || s == null) return;
        if (visuals()) drawVisuals(ctx, s);
        if (!showTarget.get()) return;
        int c = placingBlock() ? obsidianColor.get() : baseColor.get();
        Gizmos.cuboid(new AABB(s.base()), GizmoStyle.strokeAndFill(c, 2f, (0x30 << 24) | (c & 0xFFFFFF))).setAlwaysOnTop();
    }

    /** Where a crystal sits on the spot (its hitbox is 2 wide and 2 high, standing on the block). */
    private static Vec3 crystalBoxCenter(BlockPos base) {
        return new Vec3(base.getX() + 0.5, base.getY() + 2, base.getZ() + 0.5);
    }

    /** The cosmetic extras: the spot, the crystal on it, its blast radius, the obsidian it's placing and the opponent. */
    private void drawVisuals(WorldRender ctx, Spot s) {
        BlockPos base = s.base();
        if (placingBlock()) {
            dev.erebus.client.render.Visuals.glowBox(new AABB(base), 0xFF818CF8, 1.6f, 0x70);
            dev.erebus.client.render.Visuals.brackets(new AABB(base).inflate(0.06), 0xFFA5B4FC, 2.2f);
            dev.erebus.client.render.Visuals.arc(ctx.tracerStart(), Vec3.atCenterOf(base), 0.3, 0xCCA5B4FC, 1.5f);
            return;
        }
        int c = 0xFFC084FC;
        Vec3 cc = crystalBoxCenter(base);
        dev.erebus.client.render.Visuals.brackets(new AABB(base).inflate(0.06), c, 2.2f);
        dev.erebus.client.render.Visuals.brackets(new AABB(cc.x - 1, cc.y - 1, cc.z - 1, cc.x + 1, cc.y + 1, cc.z + 1), 0xAAE9D5FF, 1.6f);
        // a slow spin around the crystal, and its blast (power 6)
        double a = dev.erebus.client.render.Visuals.time() * 2.4;
        for (int i = 0; i < 3; i++) {
            double ang = a + i * Math.PI * 2 / 3;
            Gizmos.point(cc.add(Math.cos(ang) * 0.9, Math.sin(a * 1.7 + i) * 0.35, Math.sin(ang) * 0.9), c, 7f).setAlwaysOnTop();
        }
        dev.erebus.client.render.Visuals.ring(cc.add(0, -0.95, 0), 0.9, dev.erebus.client.render.Visuals.fade(c, 0.8f), 1.5f, 24);
        dev.erebus.client.render.Visuals.sphere(cc, 6, dev.erebus.client.render.Visuals.alpha(0xFFFF5A3C, 0x50), 1.1f);
        dev.erebus.client.render.Visuals.ripple(cc.add(0, -0.95, 0), 6, 0xFFFF5A3C, 1.6f, 1.2, 0);
        LivingEntity target = s.target().entity();
        if (target.isAlive()) {
            Vec3 lerp = target.getPosition(ctx.partialTick()).subtract(target.position());
            AABB tb = target.getBoundingBox().move(lerp.x, lerp.y, lerp.z);
            dev.erebus.client.render.Visuals.brackets(tb.inflate(0.12), 0xFFFF4D6D, 2.2f);
            dev.erebus.client.render.Visuals.arc(cc, tb.getCenter(), 0.8, 0xFFFF4D6D, 1.5f);
        }
    }

    @Override
    public void onRenderOverlay(dev.erebus.client.gui.Ui ui) {
        Spot s = spot;
        if (!visuals() || mode == Mode.IDLE || s == null || mc.gui.hud.isHidden()) return;
        if (placingBlock()) {
            dev.erebus.client.render.Visuals.label(ui, Vec3.atCenterOf(s.base()).add(0, 0.9, 0),
                    dev.erebus.client.render.font.Icon.PLUS, "Obsidian", "for a better spot", 0xFFA5B4FC);
            return;
        }
        String dmg = visualLabel != null ? visualLabel : "";
        LivingEntity target = s.target().entity();
        dev.erebus.client.render.Visuals.label(ui, crystalBoxCenter(s.base()).add(0, 1.1, 0), dev.erebus.client.render.font.Icon.TARGET,
                target.getName().getString(), dmg, 0xFFC084FC);
    }

    /** Crystal optimizer was saved as "Remove on hit" before it was renamed. */
    @Override
    public void migrateSettings(com.google.gson.JsonObject saved) {
        if (saved.has("remove_on_hit") && !saved.has("crystal_optimizer")) {
            saved.add("crystal_optimizer", saved.remove("remove_on_hit"));
        }
    }

    @Override
    public String suffix() {
        if (manualOn) return info == null ? "manual" : "manual: " + info;
        // while idle the status is the point: "no spot on the hit: too much self damage" is what tells a user why
        // nothing moved, and the name of the opponent it could not help would hide it
        Spot s = spot;
        if (mode == Mode.IDLE || s == null) return info;
        return s.target().entity().getName().getString();
    }
}
