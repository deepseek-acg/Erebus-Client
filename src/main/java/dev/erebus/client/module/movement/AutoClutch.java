package dev.erebus.client.module.movement;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.input.PlayerActs;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.AutoMace;
import dev.erebus.client.module.combat.AutoPearlCatch;
import dev.erebus.client.module.combat.AutoTotem;
import dev.erebus.client.module.combat.TriggerBot;
import dev.erebus.client.module.combat.crystal.WeaponMath;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HayBlock;
import net.minecraft.world.level.block.HoneyBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.SlimeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Saves you from fall damage with whatever is in your hotbar: a water bucket (picked back up after), a powder snow
 * bucket, a slime block, a wind charge, a hay bale or honey block, or, when none of those can work, an ender pearl
 * thrown down ahead of you. It acts only on a fall that would cost at least the damage you set, or any fall that would
 * kill you.
 *
 * <p>Every tick in the air it follows the fall to the ground ({@link ClutchMath#land}): the blocks under your hitbox,
 * your motion, gravity and air drag. The fall it expects is worked out the way the server will: the fall distance so far,
 * Feather Falling, Protection, Resistance, the safe fall distance and fall damage attributes, and the block you will land
 * on (water, powder snow and slime already save you; hay, honey and beds take some off).
 *
 * <p>Then it picks the first resource that can work, and when: a bucket or a block is put down by clicking the top of the
 * block you will land on, which has to be within your block reach (4.5 from the eye) while you are still above it. A
 * fall gets faster each tick, up to 3.9 blocks, and that window is only 2.9 blocks tall, so a long fall can skip right
 * past it. The forecast knows ahead which tick (if any) is in the window. Crouching lowers your eye and makes the window
 * taller, so for a bucket the module crouches on the way down. A block has to fit under you too, so it needs a tick with
 * a block of room.
 *
 * <p>A wind charge is thrown down instead of clicked: its blast caps the fall at the height it caught you
 * ({@link ClutchMath#wind}). It reaches 2.4 from where it bursts, 0.25 over the ground, so it has to burst while your
 * feet are at most about 2.65 up and still in the air; the throw tick and pitch pick which tick that is. From full
 * falling speed the ticks are 3.9 apart, and on about a third of heights the last one in the air is higher than that:
 * no throw works there. Past about 11 blocks it usually has that one tick, and misses when the server gets one of your
 * moves a tick early or late, so on a fall that would kill you the pearl comes first unless a throw catches you a tick
 * either side too. When no tick will do, a pearl thrown early enough lands before you do: it teleports you to the ground
 * a few blocks to the side (it is thrown a little off straight down, see {@link ClutchMath#pearlPitch}) for 5 damage
 * (2.5 hearts, less with Feather Falling), so it is spent only on a fall that would cost more.
 *
 * <p>All real input: the hotbar slot picked with its number key, the camera turned down by simulated mouse movement
 * (visible, as it must be), and a use click when the crosshair is on the block. Afterwards it picks the water back up,
 * goes back to your slot and turns the view back.
 *
 * <p>A dive is left to you, as long as the fall really gets there ({@link DiveHold}). Every tick it asks how much of the
 * steering left a smash on someone below would take. When the keys you hold bring you into reach and you are going for
 * them (a mace or a spear out, looking their way, steering at them, or Auto Mace on them), it keeps out entirely. When
 * they can still be reached but you aren't going for them, the catch waits until its turn only just fits
 * ({@link #spare}). When they can't be reached, or there is no mace in the hotbar to do it with, the fall is saved as
 * if nobody was there, whatever you look at or click on.
 *
 * <p>Two things change the fall the server counts without the client hearing of it, and both are followed here:
 * <ul>
 *   <li>A mace smash resets your fall distance on the server ({@code MaceItem.postHurtEnemy}). The server then sends your
 *       motion with an upward 0.01 ({@code MaceItem.hurtEnemy}), which is how the client recognises it. It also caps
 *       the next landing's fall at the height of the hit, unless Wind Burst's blast follows and ends that cap.</li>
 *   <li>A wind charge's blast caps the fall of the next landing at the height it hit you
 *       ({@code ServerPlayer.onExplosionHit}, {@code Player.causeFallDamage}). The explosion packet carries your push and
 *       the wind charge's sound.</li>
 * </ul>
 */
public final class AutoClutch extends Module {
    private enum Kind {
        WATER("water", 0, true),
        SNOW("powder snow", 1.0, true),
        SLIME("slime", 1.0, false),
        CUSHION("cushion block", 1.0, false),
        WIND("wind charge", 0, false),
        PEARL("pearl", 0, false);

        final String label;
        /** How far above the ground the feet must still be for the click: a block needs room to go in under you. */
        final double clearance;
        /** Whether crouching helps: it lowers the eye, but on slime it takes the bounce (and the save) away. */
        final boolean crouches;

        Kind(String label, double clearance, boolean crouches) {
            this.label = label;
            this.clearance = clearance;
            this.crouches = crouches;
        }
    }

    /**
     * What the fall needs now: the resource and slot, the tick to click on, and where (for a wind charge, where it bursts).
     * Yaw and pitch are the view a throw goes along (NaN for what is put down).
     */
    private record Plan(Kind kind, int slot, int clickIn, double tx, double ty, double tz, ClutchMath.Landing landing,
                        double damage, boolean lethal, float yaw, float pitch) {
    }

    private enum Phase { IDLE, ARMED, PLACED, PICKUP, THROWN }

    /** Ticks a plan has to be within before the camera starts to turn: about how long a fast turn takes, with room. */
    private static final int TURN_LEAD = 12;
    /** Ticks between a pearl's landing and yours that the plan keeps, for the order the server sees them in. */
    private static final int PEARL_MARGIN = 3;
    /**
     * Ticks before the landing a pearl is thrown from: close enough that the forecast is sure of the gap, far enough
     * that the pearl, about 1.5 blocks a tick faster than you, lands well first.
     */
    private static final int PEARL_LEAD = 40;
    /** How far off the planned pitch and yaw the view may be for the throw. */
    private static final float PEARL_SLACK = 1.5f;
    /**
     * How many ticks before the landing a wind charge may be thrown from. Each tick of flight can put it off its line a
     * little (the game scatters a throw by up to 1.7% of its speed), and the burst has to catch one particular tick, so
     * its flight is kept short; the ticks in this window are also the retries if the view isn't right yet.
     */
    private static final int WIND_LOOK = 8;
    /** How far inside a wind charge's reach the feet must be at the burst, on top of {@link #WIND_SPREAD} a tick of flight. */
    private static final double WIND_MARGIN = 0.15;
    /**
     * How far a wind charge can be off its line after a tick of flight: the game scatters a throw's direction by up to
     * 0.0172 on each axis (Projectile.shoot), 0.026 a tick at its speed, and the charge keeps that error all the way.
     */
    private static final double WIND_SPREAD = 0.03;
    /** How far away a dive is looked for. */
    private static final double DIVE_LOOK = 64;
    /** Ticks before the click from which attack clicks are kept from the game. */
    private static final int ATTACK_LEAD = 3;
    /** Degrees of turn that count as much as 0.1 blocks of room in a wind charge's reach. */
    private static final double WIND_TURN = 30;
    /** How long to wait at most on one plan. */
    private static final int TIMEOUT = 120;
    /** How far off the crosshair an opponent may be and still be who the player is looking at, in degrees. */
    private static final double LOOKING_AT = 45;
    /** Ticks past the ping a hit's answer is waited for before the fall is the clutch's again. */
    private static final int HIT_SLACK = 3;

    private static AutoClutch instance;
    /** What this tick's fall was left to (a smash, Block Clutch), for the module list; null for nothing. */
    private String heldOff;
    /** Ticks left to wait for the server's answer to a click on someone: a smash that landed has reset the fall. */
    private int hitWait;
    /** The attack clicks seen so far: the player's own, and those a module made for them. */
    private int seenAttacks;
    private int seenClicks;
    /** The player's tick count at the last attack click seen: -1 for none. */
    private int swungAt = -1;
    /** This catch waited for its last moment ({@link #spare}): its turn has to be a quick one. */
    private boolean rushed;
    /** How sharply a rushed turn closes on its aim: about three ticks to look down, not the usual nine. */
    private static final float RUSH_EASE = 24;
    /** Degrees off the aim a click or a throw still works from. */
    private static final double RUSH_TOL = 1.5;
    /** Ticks past the ping a smash's answer may take: a click goes out late in a tick, and packets come in bunches. */
    private static final int ANSWER_SLACK = 8;
    /** A wind charge's blast has a radius of 1.2, Wind Burst's 3.5. */
    private static final float CHARGE_RADIUS = 2;

    private final NumberSetting minDamage;
    private final BoolSetting lethal;
    private final NumberSetting pearlAt;
    private final BoolSetting water;
    private final BoolSetting snow;
    private final BoolSetting slime;
    private final BoolSetting cushions;
    private final BoolSetting wind;
    private final BoolSetting pearl;
    private final BoolSetting pickUp;
    private final BoolSetting crouch;
    private final BoolSetting maceDives;
    private final RangeSetting turnSpeed;
    private final BoolSetting lookBack;
    private final BoolSetting swapBack;

    private Phase phase = Phase.IDLE;
    private Plan plan;
    private int ticks;
    private int originalSlot = -1;
    private int ourSlot = -1;
    private boolean turned;
    private float startYaw, startPitch;
    private float aimYaw, aimPitch;
    private boolean sneaking;
    private int sneakTicks;
    private boolean useHeldBack;
    /** The attack key is held up: a click on a block starts breaking it, and the game drops the use click after it. */
    private boolean attackHeldBack;
    /** The movement keys are held up for a wind charge's throw. */
    private boolean steerHeldBack;
    /** Whether the pickup is holding the jump key to get the eye out of a source it is inside. */
    private boolean jumpHeldBack;
    private int clicks;
    private int clickedAt;
    private ItemStack clickedWith = ItemStack.EMPTY;
    private BlockPos placedAt;
    /** The client's fall distance when a mace smash reset the server's, so only what is fallen since counts. */
    private double fallOffset;
    /** Height a wind charge blast caps the next landing's fall at (NaN: none). */
    private double impactY = Double.NaN;
    /** Ticks left of the server's grace after a blast, during which standing on the ground keeps the cap. */
    private int impactGrace;
    private boolean wasDown = true;
    private double lastFall;
    private String why;

    public AutoClutch() {
        super("Auto MLG", "Saves you from fall damage with whatever is in your hotbar, like a water bucket, slime "
                + "block, hay bale, wind charge or ender pearl.", Category.MOVEMENT);
        instance = this;
        group("When");
        minDamage = add(new NumberSetting("Min damage", "Only save falls that would deal at least this many hearts.",
                2, 0.5, 20, 0.5).unit(" hearts"));
        lethal = add(new BoolSetting("Always save lethal falls", "Always save falls that would kill you, even below "
                + "Min damage or while another module is busy. Never interrupts Auto Totem.", true));
        maceDives = add(new BoolSetting("Leave mace dives", "Don't clutch while you're going for a mace smash your fall "
                + "can still reach. Falls that can't reach anyone are always saved.", true));

        group("Resources");
        water = add(new BoolSetting("Water bucket", "Place water where you land, except where water evaporates, like the "
                + "Nether.", true));
        snow = add(new BoolSetting("Powder snow", "Place powder snow where you land. Landing in it prevents all fall damage.", true));
        slime = add(new BoolSetting("Slime block", "Land on a slime block. Doesn't work while you sneak, since that "
                + "cancels the bounce.", true));
        cushions = add(new BoolSetting("Hay and honey", "Land on a hay bale or honey block to take 80% less fall "
                + "damage. Only used if nothing else can save you completely.", true));
        wind = add(new BoolSetting("Wind charge", "Throw a wind charge right before you land. Less reliable for falls "
                + "over about 11 blocks, so a pearl is preferred if the fall could kill you.", true));
        pearl = add(new BoolSetting("Ender pearl", "Throw an ender pearl when nothing else can save you in time.",
                true));
        pearlAt = add(new NumberSetting("Pearl at", "How many hearts a fall has to deal before using a pearl, since "
                + "the pearl costs 2.5 hearts itself. Falls that would kill you always count.", 5, 1, 20, 0.5)
                .unit(" hearts").visibleWhen(pearl::get));
        pickUp = add(new BoolSetting("Pick water back up", "Refill the bucket from the water or powder snow after landing.", true));
        crouch = add(new BoolSetting("Crouch for reach", "Sneak while falling with a bucket, which gives you a little "
                + "more time to place it.", true));

        group("Camera");
        turnSpeed = add(new RangeSetting("Turn speed", "How fast to look down, in degrees per second. It starts fast "
                + "and slows down as it lines up.", 150, 1800, 30, 3600, 10).unit("°/s").logScale());
        lookBack = add(new BoolSetting("Look back", "Return to your original view afterwards.", true));
        swapBack = add(new BoolSetting("Swap back", "Return to your original hotbar slot afterwards.", true));
        advanced("Leave mace dives", "Pearl at", "Crouch for reach");
    }

    @Override
    public String[] formerNames() {
        return new String[]{"Auto Clutch"};
    }

    @Override
    protected void onEnable() {
        reset();
        swungAt = -1;
        fallOffset = 0;
        impactY = Double.NaN;
        hitWait = 0;
        seenAttacks = PlayerActs.attacks();
        seenClicks = InputSim.attackCount();
    }

    @Override
    protected void onDisable() {
        if (phase != Phase.IDLE) finish(true);
        hitWait = 0;
        InputLock.release(this);
    }

    @Override
    public String suffix() {
        return why;
    }

    // =====================================================================================================
    // What the server counts that the client doesn't
    // =====================================================================================================

    /**
     * The server sent the player a new motion. A mace smash sets it to an upward 0.01 and resets the fall distance on
     * the server (MaceItem.hurtEnemy and postHurtEnemy), so from here only what is fallen since counts.
     */
    public static void motion(Vec3 movement) {
        AutoClutch m = instance;
        LocalPlayer p = mc.player;
        if (m == null || !m.isEnabled() || p == null) return;
        // The answer to a hit is a ping behind it, and by then Auto Mace or a quick hand has changed back to the sword:
        // read by the item in hand, a smash went unseen, and the clutch turned down for a fall that was gone already
        if (Math.abs(movement.y - 0.01) < 0.004 && p.fallDistance > 1.5 && m.swungLately(p) && hasMace(p)) {
            double hitY = m.heightAgo(m.pingTicks());
            if (Double.isNaN(hitY)) hitY = p.getY();
            // what was fallen since the hit still counts
            m.fallOffset = p.fallDistance - Math.max(0, hitY - p.getY());
            // the next landing's fall counts from the height of the hit at most, or a lower blast's before it
            // (MaceItem.calculateImpactPosition, Player.causeFallDamage)
            if (Double.isNaN(m.impactY) || m.impactY > hitY) m.impactY = hitY;
            m.impactGrace = 40;
            m.hitWait = 0;
        }
    }

    /** Whether an attack went out lately enough that a motion arriving now can be the server's answer to it. */
    private boolean swungLately(LocalPlayer p) {
        if (PlayerActs.attacks() != seenAttacks || InputSim.attackCount() != seenClicks) return true;
        int since = p.tickCount - swungAt;
        return swungAt >= 0 && since >= 0 && since <= pingTicks() + ANSWER_SLACK;
    }

    private static boolean hasMace(LocalPlayer p) {
        return p.getOffhandItem().is(Items.MACE) || slotOf(p, Items.MACE) >= 0;
    }

    /** The player's height this many ticks ago, NaN when it is not known. */
    private double heightAgo(int ticks) {
        return recentY[Math.floorMod(recentAt - 1 - Math.min(ticks, recentY.length - 1), recentY.length)];
    }

    /**
     * An explosion pushed the player. A wind charge's sets the height the next landing's fall is capped at
     * (ServerPlayer.onExplosionHit, Player.causeFallDamage): the server's position at the blast, which is the client's
     * from about a ping ago. A blast pushes you up, so the lowest point over that time is where it hit.
     */
    public static void exploded(ClientboundExplodePacket packet, boolean pushed) {
        AutoClutch m = instance;
        if (m == null || !m.isEnabled() || mc.player == null || !pushed) return;
        // Wind Burst's blast sounds like a wind charge's but is bigger, and is nobody's (ExplodeEffect): it bounces you
        // up and ends the cap the smash just set, so the fall from up there counts in full
        boolean gust = packet.explosionSound().map(h -> h.value() == SoundEvents.WIND_CHARGE_BURST.value()).orElse(false);
        boolean charge = gust && packet.radius() < CHARGE_RADIUS;
        if (!charge) {
            m.impactY = Double.NaN;
            m.impactGrace = 0;
            return;
        }
        double y = mc.player.getY();
        int back = Math.min(m.recentY.length, m.pingTicks() + 2);
        for (int i = 1; i <= back; i++) {
            double h = m.recentY[Math.floorMod(m.recentAt - i, m.recentY.length)];
            if (!Double.isNaN(h)) y = Math.min(y, h);
        }
        // each blast sets the cap afresh where it hit (ServerPlayer.onExplosionHit)
        m.impactY = y;
        m.impactGrace = 40;
    }

    /**
     * The server moved the player. When a pearl of theirs landed (ThrownEnderpearl.onHit), the server reset their fall
     * distance and ended any wind charge's cap ({@code resetFallDistance}, {@code resetCurrentImpulseContext}); the
     * client's position packet says neither. Kept, a cap from a wind charge jump before a pearl catch read the fall
     * after the teleport as harmless, and nothing was thrown for it.
     *
     * <p>The position packet goes out in the pearl's own onHit, before the pearl is removed, so the pearl is still in
     * the client's world here. Any other teleport (a command, a correction) keeps both.
     */
    public static void teleported() {
        AutoClutch m = instance;
        LocalPlayer p = mc.player;
        if (m == null || !m.isEnabled() || p == null || mc.level == null) return;
        boolean pearl = !mc.level.getEntitiesOfClass(ThrownEnderpearl.class, p.getBoundingBox().inflate(PEARL_LANDED_NEAR),
                e -> e.getOwner() == p && !e.isRemoved()).isEmpty();
        if (!pearl) return;
        m.fallOffset = p.fallDistance;
        m.impactY = Double.NaN;
        m.impactGrace = 0;
    }

    /**
     * How far from where you land a pearl of yours can be drawn: the client moves it a little behind the server, and
     * fast.
     */
    private static final double PEARL_LANDED_NEAR = 6;

    /** The player's height over the last ticks, for {@link #exploded}. */
    private final double[] recentY = new double[12];
    {
        java.util.Arrays.fill(recentY, Double.NaN);
    }
    private int recentAt;

    // =====================================================================================================
    // Each tick
    // =====================================================================================================

    @Override
    public void onPreTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null) {
            if (phase != Phase.IDLE) finish(false);
            return;
        }
        recentY[recentAt] = p.getY();
        recentAt = (recentAt + 1) % recentY.length;
        if (p.fallDistance < fallOffset) fallOffset = 0; // the client reset it too (landed, water...)
        boolean down = p.onGround() || p.isInWater() || p.isInLava() || p.onClimbable() || p.isPassenger();
        trackClicks(p, down);
        // How the server ends a blast's cap (Player.causeFallDamage, tryResetCurrentImpulseContext and the 40-tick grace
        // of setIgnoreFallDamageFromCurrentImpulse, the reset on the ground in ServerGamePacketListenerImpl.handleMovePlayer):
        // a landing at or above the blast, or one that hurts anyway, ends it; on the ground it lasts out the grace.
        if (impactGrace > 0) impactGrace--;
        if (!Double.isNaN(impactY) && down) {
            boolean landing = !wasDown && lastFall > 0;
            double capped = impactY - p.getY();
            boolean hurts = capped > p.getAttributeValue(Attributes.SAFE_FALL_DISTANCE);
            if (impactGrace == 0 || landing && (capped <= 0 || hurts)) impactY = Double.NaN;
        }
        wasDown = down;
        lastFall = p.fallDistance;

        if (phase != Phase.IDLE && InputLock.lost(this)) { // another module took the hands: it handles slot and view now
            finish(false);
            return;
        }
        if (phase != Phase.IDLE && ++ticks > TIMEOUT) {
            why = "gave up";
            finish(true);
            return;
        }
        switch (phase) {
            case IDLE, ARMED -> decide(p, down);
            case PLACED -> placed(p, down);
            case PICKUP -> pickup(p);
            case THROWN -> {
                keepAim();
                if (down || ticks > 40) finish(true);
            }
        }
    }

    private void decide(LocalPlayer p, boolean down) {
        heldOff = null;
        Plan next = down || !eligible(p) ? null : plan(p);
        if (next == null) {
            if (phase == Phase.ARMED) finish(true);
            else why = heldOff;
            return;
        }
        if (phase == Phase.IDLE) {
            // not yet: the camera stays yours until the turn has to start
            rushed = false;
            int wait = next.kind() == Kind.PEARL ? next.landing().tick() - PEARL_LEAD : next.clickIn() - TURN_LEAD;
            Dive dive = maceDives.get() ? dive(p, next.landing()) : Dive.NONE;
            if (dive == Dive.ON) {
                why = heldOff = "mace dive";
                return;
            }
            if (wait <= 0 && dive == Dive.POSSIBLE) {
                wait = spare(p, next);
                rushed = true;
                if (wait > 0) heldOff = "dive";
            }
            if (wait > 0) {
                why = heldOff != null ? heldOff : next.kind().label + " in " + wait;
                return;
            }
            boolean taken = InputLock.heldByOther(this);
            if (!claim(next)) return;
            arm(p, taken);
        }
        plan = next;
        why = String.format(Locale.ROOT, "%s, %.1f♥", next.kind().label, next.damage() / 2);
        act(p);
    }

    /**
     * Takes the hands for the clutch: when they are free, or when the fall would kill from anyone but Auto Totem, a
     * pearl catch or Anti Void.
     */
    private boolean claim(Plan next) {
        if (InputLock.tryClaim(this)) return true;
        Object holder = InputLock.holder();
        // a pearl catch or Anti Void is using the hands for a throw that can save the fall: let it finish first
        if (next.lethal() && lethal.get() && !(holder instanceof AutoTotem) && !(holder instanceof AutoPearlCatch)
                && !(holder instanceof AntiVoid)) {
            InputLock.take(this);
            return true;
        }
        why = "hands busy";
        return false;
    }

    /** Starts on a plan. {@code taken} says whether the hands came from another module, with its item in them. */
    private void arm(LocalPlayer p, boolean taken) {
        phase = Phase.ARMED;
        ticks = 0;
        clicks = 0;
        originalSlot = InputSim.slotToGiveBack(taken);
        ourSlot = -1;
        startYaw = p.getYRot();
        startPitch = p.getXRot();
        turned = false;
    }

    /** One tick of a plan: the slot, the crouch, the camera, and the click when the crosshair is on the spot. */
    private void act(LocalPlayer p) {
        Plan pl = plan;
        if (p.isUsingItem() || mc.options.keyUse.isDown()) {
            // a held use key eats clicks (Minecraft.handleKeybinds drops them while an item is in use): let go of it
            if (mc.options.keyUse.isDown()) {
                mc.options.keyUse.setDown(false);
                useHeldBack = true;
            }
            if (p.isUsingItem()) return;
        }
        if (pl.clickIn() <= ATTACK_LEAD) {
            // an attack click on a block starts breaking it, and the game drops the use click that comes after it
            // (Minecraft.startUseItem): spamming attack on the way down lost the save
            if (mc.options.keyAttack.isDown()) {
                InputSim.setKey(mc.options.keyAttack, false);
                attackHeldBack = true;
            }
            while (mc.options.keyAttack.consumeClick()) {
                // dropped
            }
        }
        if (InputSim.selectedSlot() != pl.slot()) {
            InputSim.selectSlot(pl.slot());
            ourSlot = pl.slot();
        }
        boolean wantSneak = pl.kind().crouches && crouch.get();
        if (wantSneak && !sneaking) {
            InputSim.sneak(true);
            sneaking = true;
            sneakTicks = 0;
        } else if (!wantSneak && sneaking) {
            InputSim.sneak(InputSim.sneakHeldPhysically());
            sneaking = false;
        }
        if (sneaking) sneakTicks++;

        // a throw turns the camera, and with a movement key held that turns the way you drift, and with it the throw that
        // would catch you: the camera chased it round in circles and nothing was thrown. The drift dies away instead
        if (pl.kind() == Kind.WIND) {
            for (var key : steering()) {
                if (key.isDown()) {
                    InputSim.setKey(key, false);
                    steerHeldBack = true;
                }
            }
        }

        aimAt(p, pl);
        keepAim();
        if (mc.gui.screen() != null) return;
        // the number key and the click are both handled in this tick's input step, the key first, so the click
        // already uses the item the key picks (Minecraft.handleKeybinds)
        ItemStack held = p.getInventory().getItem(pl.slot());
        if (pl.kind() == Kind.PEARL) {
            if (Math.abs(p.getXRot() - pl.pitch()) > PEARL_SLACK
                    || Math.abs(Mth.wrapDegrees(p.getYRot() - pl.yaw())) > PEARL_SLACK
                    || p.getCooldowns().isOnCooldown(held)) {
                return;
            }
            // the throw goes along the view as it is now: check that view still lands the pearl in time
            if (pearlCost(p, pl.landing(), p.getXRot(), p.getYRot()) == null) return;
            if (InputSim.use()) {
                phase = Phase.THROWN;
                why = "pearl thrown";
            }
            return;
        }
        if (pl.clickIn() > 0) return;
        if (pl.kind() == Kind.WIND) {
            if (p.getCooldowns().isOnCooldown(held)) return;
            // the throw goes along the view as it is now: it has to burst in time from there (a little more of the
            // margin may go, the camera can stop a hair off the planned view)
            double mult = multiplier(groundAt(pl.landing()), pl.landing().y(), sneaking || InputSim.sneakHeldPhysically());
            if (windBurst(p, pl.landing(), 0, p.getXRot(), p.getYRot(), cachedFloor(), pl.damage(),
                    p.getHealth() + p.getAbsorptionAmount(), mult, 0.05) == null) {
                return;
            }
            if (InputSim.use()) {
                phase = Phase.THROWN;
                why = "wind charge thrown";
            }
            return;
        }
        HitResult hit = Crosshair.current();
        if (!(hit instanceof BlockHitResult bh) || bh.getType() != HitResult.Type.BLOCK || bh.getDirection() != Direction.UP
                || Math.abs(bh.getLocation().y - pl.ty()) > 0.01 || !overFootprint(bh.getLocation(), pl.landing())) {
            return;
        }
        if (clicks >= 3) return;
        if (InputSim.use()) {
            clicks++;
            clickedAt = ticks;
            clickedWith = held.copy();
            BlockState at = mc.level.getBlockState(bh.getBlockPos());
            boolean logged = pl.kind() == Kind.WATER && at.getBlock() instanceof net.minecraft.world.level.block.LiquidBlockContainer;
            placedAt = logged ? bh.getBlockPos() : bh.getBlockPos().above();
            phase = Phase.PLACED;
        }
    }

    /** After the click: watch it go down, click again if it didn't, and see the landing. */
    private void placed(LocalPlayer p, boolean down) {
        keepAim();
        if (down) {
            if (sneaking) { // crouching in water sinks you; the crouch was only for the reach
                InputSim.sneak(InputSim.sneakHeldPhysically());
                sneaking = false;
            }
            boolean bucket = plan.kind() == Kind.WATER || plan.kind() == Kind.SNOW;
            if (bucket && pickUp.get()) {
                phase = Phase.PICKUP;
                ticks = 0;
                clicks = 0;
                clickedAt = -2;
                why = "picking up";
            } else {
                finish(true);
            }
            return;
        }
        // still falling: if the item is still in hand untouched the server turned the click down, so try again
        ItemStack held = p.getMainHandItem();
        if (ItemStack.matches(held, clickedWith) && ticks - clickedAt >= 2) {
            phase = Phase.ARMED;
            decide(p, false);
        }
    }

    /**
     * Fills the bucket again from what it put down, from a tick or two after landing. You may be walking off by then,
     * so the camera follows the source, and the click waits until the bucket's own raycast (fluid sources and block
     * outlines, BucketItem.use) is on it: off it, the click would land on flowing water, which a bucket can't take.
     */
    private void pickup(LocalPlayer p) {
        BlockState at = placedAt == null ? null : mc.level.getBlockState(placedAt);
        FluidState fluid = at == null ? null : at.getFluidState();
        boolean water = fluid != null && fluid.is(FluidTags.WATER) && fluid.isSource();
        boolean powder = at != null && at.getBlock() instanceof PowderSnowBlock;
        Vec3 eye = p.getEyePosition();
        Vec3 spot = placedAt == null ? eye : Vec3.atCenterOf(placedAt);
        if (!water && !powder || !p.getMainHandItem().is(Items.BUCKET) || clicks >= 3 || ticks > 25
                || eye.distanceTo(spot) > p.blockInteractionRange()) {
            finish(true);
            return;
        }
        // A source one cell above the feet (put down on a single snow layer, which has no collision) has the eye inside
        // it: a ray from inside its shape misses it, so the bucket would never fill. Jump until the eye is over it.
        if (placedAt != null && eye.y >= placedAt.getY()) {
            double top = placedAt.getY() + (fluid != null && fluid.is(FluidTags.WATER)
                    ? fluid.getHeight(mc.level, placedAt) : 1.0);
            if (eye.y < top) {
                if (!mc.options.keyJump.isDown()) {
                    mc.options.keyJump.setDown(true);
                    jumpHeldBack = true;
                }
                return;
            }
        }
        if (jumpHeldBack) {
            mc.options.keyJump.setDown(InputSim.heldPhysically(mc.options.keyJump));
            jumpHeldBack = false;
        }
        Vec3 to = spot.subtract(eye);
        double flat = Math.sqrt(to.x * to.x + to.z * to.z);
        aimYaw = flat < 0.2 ? p.getYRot() : (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        aimPitch = (float) Math.toDegrees(-Math.atan2(to.y, flat));
        keepAim();
        if (ticks < 2) return;
        Vec3 view = Vec3.directionFromRotation(p.getXRot(), p.getYRot());
        BlockHitResult ray = mc.level.clip(new ClipContext(eye, eye.add(view.scale(p.blockInteractionRange())),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, p));
        if (ray.getType() != HitResult.Type.BLOCK || !ray.getBlockPos().equals(placedAt)) return;
        if (ticks - clickedAt >= 2 && InputSim.use()) {
            clicks++;
            clickedAt = ticks;
        }
    }

    // =====================================================================================================
    // Planning
    // =====================================================================================================

    /** Whether a fall can hurt here at all, and the module may act. */
    private boolean eligible(LocalPlayer p) {
        if (p.isCreative() || p.isSpectator() || p.getAbilities().mayfly || p.getAbilities().invulnerable) return false;
        if (p.isFallFlying() || p.hasEffect(MobEffects.SLOW_FALLING) || p.hasEffect(MobEffects.LEVITATION)) return false;
        if (mc.gui.screen() != null || Freecam.active() != null) return false;
        // a click on someone is on its way: if it was a smash the fall is gone, and the server says so a ping later. This
        // also ends a plan already begun (the slot is the mace again, nothing clicked): the aim comes back to the player
        if (hitWait > 0) {
            heldOff = "hit";
            return false;
        }
        // Block Clutch is catching the fall on blocks at the bridge's height: wait. If it can't (no time, no blocks),
        // it lets go and this one plans the fall as usual
        if (phase == Phase.IDLE && (BlockClutch.catching() || AutoPearlCatch.catching())) {
            heldOff = BlockClutch.catching() ? "block clutch" : "pearl catch";
            return false;
        }
        return true;
    }

    /**
     * Follows the attack clicks, the player's own ({@link PlayerActs}) and those a module made for them (Trigger Bot,
     * Auto Clicker, Auto Mace). One on someone under the crosshair that can be a smash holds the clutch off until the
     * server has answered it. Once the clutch has the hands, only one with the mace or the spear back in hand does.
     */
    private void trackClicks(LocalPlayer p, boolean down) {
        int attacks = PlayerActs.attacks(), clicks = InputSim.attackCount();
        boolean clicked = attacks != seenAttacks || clicks != seenClicks;
        seenAttacks = attacks;
        seenClicks = clicks;
        if (clicked) swungAt = p.tickCount;
        if (hitWait > 0) hitWait--;
        if (down) hitWait = 0;
        else if (clicked && maceDives.get() && slotOf(p, Items.MACE) >= 0 && p.fallDistance - fallOffset > 1.5 && aimed(p)
                && (phase == Phase.IDLE || diveWeapon(p.getMainHandItem()))) {
            hitWait = pingTicks() + HIT_SLACK;
        }
    }

    /** What a fall has to do with a mace smash. */
    private enum Dive {
        /** Nobody it can reach: the fall is the clutch's. */
        NONE,
        /** Someone could still be reached, but the player isn't going for them, or only just can: the last moment. */
        POSSIBLE,
        /** On its way to someone the player is going for: theirs. */
        ON
    }

    /** Whether this fall can still be a smash on someone ({@link DiveHold#effort}), and whether the player wants it. */
    private Dive dive(LocalPlayer p, ClutchMath.Landing l) {
        // a spear in hand changes to the mace on the way down, but without one nothing resets the fall
        if (slotOf(p, Items.MACE) < 0) return Dive.NONE;
        Vec3 eye = p.getEyePosition(), v = p.getDeltaMovement(), push = AutoMace.keyPush();
        double land = l.y() + p.getEyeHeight();
        double fallen = Math.max(0, p.fallDistance - fallOffset);
        boolean byModule = AutoMace.smashPossible();
        Dive dive = Dive.NONE;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity o) || o == p || !o.isAlive() || o.getY() >= p.getY()
                    || p.distanceToSqr(o) > DIVE_LOOK * DIVE_LOOK || !opponent(o)) {
                continue;
            }
            DiveHold.Mark mark = new DiveHold.Mark(o.getX(), o.getY(), o.getZ(), o.getBbWidth() / 2, o.getBbHeight(),
                    o.getX() - o.xo, o.getZ() - o.zo);
            DiveHold.Sight sight = (x, y, z) -> clear(p, new Vec3(x, y, z), o);
            double reach = p.entityInteractionRange();
            if (DiveHold.effort(new DiveHold.Fall(eye.x, eye.y, eye.z, v.x, v.y, v.z, p.getGravity(), fallen, land, 0, 0),
                    mark, reach, sight) > 1) {
                continue;
            }
            dive = Dive.POSSIBLE;
            if ((byModule || wants(p, o, push)) && DiveHold.effort(new DiveHold.Fall(eye.x, eye.y, eye.z, v.x, v.y, v.z,
                    p.getGravity(), fallen, land, push.x, push.z), mark, reach, sight) <= DiveHold.EASY) {
                return Dive.ON;
            }
        }
        return dive;
    }

    /** Someone a smash may be meant for: a player who isn't a friend or on the team, or what Auto Mace goes for. */
    private static boolean opponent(LivingEntity o) {
        if (o instanceof Player q && !q.isSpectator() && !q.isCreative() && !TriggerBot.spared(q)) return true;
        return AutoMace.goesFor(o);
    }

    /** Whether the player is going for them: the weapon out, looking their way, or steering at them. */
    private static boolean wants(LocalPlayer p, LivingEntity o, Vec3 push) {
        if (diveWeapon(p.getMainHandItem())) return true;
        Vec3 to = o.getBoundingBox().getCenter().subtract(p.getEyePosition());
        if (Math.toDegrees(Math.acos(Math.clamp(to.normalize().dot(p.getViewVector(1f)), -1, 1))) <= LOOKING_AT) return true;
        return DiveHold.towards(push.x, push.z, to.x, to.z);
    }

    /** Whether no block is between an eye here and the nearest point of them. */
    private static boolean clear(LocalPlayer p, Vec3 eye, LivingEntity o) {
        var box = o.getBoundingBox();
        Vec3 near = new Vec3(Math.clamp(eye.x, box.minX, box.maxX), Math.clamp(eye.y, box.minY, box.maxY),
                Math.clamp(eye.z, box.minZ, box.maxZ));
        return mc.level.clip(new ClipContext(eye, near, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType()
                == HitResult.Type.MISS;
    }

    private static boolean diveWeapon(ItemStack s) {
        return s.is(Items.MACE) || s.is(ItemTags.SPEARS) || WeaponMath.spear(s);
    }

    /** The opponent the crosshair is on, by the game's own pick, so a swing with nothing here is a miss. */
    private static boolean aimed(LocalPlayer p) {
        HitResult hit = Crosshair.current();
        if (!(hit instanceof EntityHitResult e)) return false;
        if (!(e.getEntity() instanceof Player o) || o == p || !o.isAlive() || o.isSpectator() || o.isCreative()) {
            return false;
        }
        return p.distanceTo(o) <= p.entityInteractionRange() + 0.5;
    }

    /** Whether a fall along this path could still be steered onto an opponent, wherever the player looks. */
    private static boolean someoneBelow(LocalPlayer p, java.util.function.IntFunction<double[]> at, int land,
                                        double landY) {
        for (Player o : mc.level.players()) {
            if (o == p || !o.isAlive() || o.isSpectator() || o.isCreative() || TriggerBot.spared(o)) continue;
            double top = o.getY() + o.getBbHeight();
            if (top >= p.getY() || top < landY) continue;
            int t = 0;
            while (t < land && at.apply(t)[1] > top) t++;
            if (DiveHold.within(Math.hypot(at.apply(t)[0] - o.getX(), at.apply(t)[2] - o.getZ()), t)) return true;
        }
        return false;
    }

    /**
     * Whether a fall along {@code path} is a dive: a mace or a spear in hand and someone below you could reach, or a
     * smash Auto Mace can make. Block Clutch leaves such a jump off a height alone.
     */
    static boolean diving(LocalPlayer p, double[][] path, int land) {
        return AutoMace.smashPossible() || diveWeapon(p.getMainHandItem())
                && someoneBelow(p, t -> path[Math.min(t, land)], land, path[land][1]);
    }

    /** Whether what the feet come down on at this spot takes all or most of a fall: water, slime, hay, powder snow. */
    static boolean softLanding(double[] feet) {
        return multiplier(BlockPos.containing(feet[0], feet[1] - 1.0E-4, feet[2]), feet[1], false) <= 0.2;
    }

    /** How many more ticks this catch can wait and still work, with the camera turning from where it is now. */
    private int spare(LocalPlayer p, Plan next) {
        double pitch = Float.isNaN(next.pitch()) ? 90 : next.pitch();
        double yaw = Float.isNaN(next.yaw()) ? 0 : Mth.wrapDegrees(next.yaw() - p.getYRot());
        int ticks = BridgeMath.turnTicks(Math.hypot(pitch - p.getXRot(), yaw), RUSH_TOL, RUSH_EASE,
                turnSpeed.low(), turnSpeed.high());
        if (next.kind() != Kind.PEARL) return DiveHold.spare(next.clickIn(), ticks);
        // a pearl can go any tick it still lands well before you do: wait while one thrown after the turn would
        int at = ticks + DiveHold.CLICK_SPARE + 1;
        ClutchMath.Landing l = next.landing();
        if (at >= l.tick()) return 0;
        double[] from = l.at(at), before = l.at(at - 1);
        Vec3 v = new Vec3(from[0] - before[0], from[1] - before[1], from[2] - before[2]);
        Double cost = pearlCost(new Vec3(from[0], from[1] + p.getEyeHeight(), from[2]), v, l.tick() - at,
                ClutchMath.pearlPitch(-v.y), next.yaw());
        Double now = pearlCost(p, l, next.pitch(), next.yaw());
        // nor for a throw that hurts more: a pearl takes you the last of its way down at the speed you had
        return cost != null && now != null && cost <= now + 1 && cost < next.damage() ? 1 : 0;
    }

    /** Where this fall goes and lands with this much added to its speed by the movement keys each tick. */
    private ClutchMath.Landing forecast(LocalPlayer p, Vec3 push) {
        Vec3 v = p.getDeltaMovement();
        return ClutchMath.land(p.getX(), p.getY(), p.getZ(), v.x, v.y, v.z, p.getGravity(), p.getBbWidth() / 2,
                Math.max(0, p.fallDistance - fallOffset), push.x, push.z, this::floor, 200);
    }

    private Plan plan(LocalPlayer p) {
        Vec3 push = AutoMace.keyPush();
        ClutchMath.Landing l = forecast(p, push);
        if (l == null) return null;
        BlockPos ground = groundAt(l);
        double fall = l.fall();
        if (!Double.isNaN(impactY)) fall = Math.min(fall, impactY - l.y());
        boolean sneak = InputSim.sneakHeldPhysically();
        double dmg = damage(fall, multiplier(ground, l.y(), sneak || sneaking));
        double hp = p.getHealth() + p.getAbsorptionAmount();
        boolean dies = dmg >= hp;
        boolean wanted = dmg >= minDamage.get() * 2 || (dies && lethal.get());
        if (!wanted || ground == null) return null;

        // Where the click will land: the highest outline over the ground, which may be a block that does not collide (a
        // single snow layer has an outline 0.125 high but no collision, so the feet go through it and the crosshair hits
        // the outline over the ground). A bucket then puts its water one cell above it, inside your body; a block stands
        // on it, so its clearance also covers the cell above. A block too tall to aim over leaves no click plan: the
        // water would go over your head.
        double[] outlineTops = new double[2];
        for (int up = 1; up <= 2; up++) {
            BlockPos over = ground.above(up);
            VoxelShape shape = mc.level.getBlockState(over).getShape(mc.level, over);
            outlineTops[up - 1] = shape.isEmpty() ? Double.NaN : over.getY() + shape.max(Direction.Axis.Y);
        }
        ClutchMath.ClickTarget click = ClutchMath.clickTarget(ground.getX(), ground.getY(), ground.getZ(), l.y(), outlineTops);
        double tx = 0, ty = 0, tz = 0, clickLift = 0;
        boolean evaporates = false;
        if (click != null) {
            tx = Math.clamp(l.x(), click.x() + 0.15, click.x() + 0.85);
            tz = Math.clamp(l.z(), click.z() + 0.15, click.z() + 0.85);
            ty = click.top();
            clickLift = click.lift();
            evaporates = mc.level.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES,
                    new BlockPos(click.x(), click.y() + 1, click.z()));
        }
        double reach = p.blockInteractionRange();

        if (click != null && water.get() && !evaporates) {
            Plan w = clickPlan(p, Kind.WATER, slotOf(p, Items.WATER_BUCKET), l, tx, ty, tz, reach, dmg, dies, 0);
            if (w != null) return w;
        }
        if (click != null && snow.get()) {
            Plan s = clickPlan(p, Kind.SNOW, slotOf(p, Items.POWDER_SNOW_BUCKET), l, tx, ty, tz, reach, dmg, dies, clickLift);
            if (s != null) return s;
        }
        if (click != null && slime.get() && !sneak) {
            Plan s = clickPlan(p, Kind.SLIME, slotOf(p, Items.SLIME_BLOCK), l, tx, ty, tz, reach, dmg, dies, clickLift);
            if (s != null) return s;
        }
        // A wind charge has one tick to catch you on most falls (past about 12 blocks), and misses whenever the server
        // gets one of your moves a tick early or late, which lag and slow frames do; a pearl doesn't mind. One at the
        // edge of its reach also misses for the smallest knock on the way. So it goes first only when it bursts close
        // under you, and, when the fall would kill you, catches you a tick either side too. Otherwise it is what's left
        // when nothing else can work.
        if (wind.get()) {
            Plan w = windPlan(p, l, ground, dmg, dies, hp, true);
            if (w != null) return w;
        }
        // hay and honey take 80% off a fall one block shorter: only worth it if that brings it under the line
        if (click != null && cushions.get()) {
            double cushioned = damage(fall - 1, 0.2);
            if (cushioned < dmg && (cushioned < minDamage.get() * 2 || (dies && cushioned < hp))) {
                int slot = slotOf(p, Items.HAY_BLOCK);
                if (slot < 0) slot = slotOf(p, Items.HONEY_BLOCK);
                Plan c = clickPlan(p, Kind.CUSHION, slot, l, tx, ty, tz, reach, dmg, dies, clickLift);
                if (c != null) return c;
            }
        }
        if (pearl.get()) {
            Plan pp = pearlPlan(p, l, dmg, dies, hp);
            if (pp != null) return pp;
        }
        return wind.get() ? windPlan(p, l, ground, dmg, dies, hp, false) : null;
    }

    private Plan clickPlan(LocalPlayer p, Kind kind, int slot, ClutchMath.Landing l, double tx, double ty, double tz,
                           double reach, double dmg, boolean dies, double lift) {
        if (slot < 0) return null;
        double now = p.getEyeHeight();
        double[] eye;
        if (kind.crouches && crouch.get()) {
            // the server crouches the tick after it hears the sneak key: count on the lower eye from the third tick on
            int held = sneaking ? sneakTicks : 0;
            eye = new double[3];
            for (int i = 0; i < 3; i++) eye[i] = held + i >= 2 ? ClutchMath.CROUCH_EYE : Math.max(now, ClutchMath.STAND_EYE);
        } else {
            eye = new double[]{sneaking ? ClutchMath.STAND_EYE : now};
        }
        int t = ClutchMath.clickTick(l, tx, ty, tz, kind.clearance + lift, reach, eye);
        if (t < 0) return null;
        return new Plan(kind, slot, t, tx, ty, tz, l, dmg, dies, Float.NaN, Float.NaN);
    }

    private Plan pearlPlan(LocalPlayer p, ClutchMath.Landing l, double dmg, boolean dies, double hp) {
        int slot = slotOf(p, Items.ENDER_PEARL);
        if (slot < 0 || p.getCooldowns().isOnCooldown(p.getInventory().getItem(slot))) return null;
        if (!(dmg >= pearlAt.get() * 2 || (dies && lethal.get()))) return null;
        // the way you face first (the least turn), then the other three, for a pearl that would land somewhere worse
        float yaw0 = p.getYRot(), pitch = ClutchMath.pearlPitch(-p.getDeltaMovement().y);
        for (int k = 0; k < 4; k++) {
            float yaw = yaw0 + 90f * k;
            Double cost = pearlCost(p, l, pitch, yaw);
            if (cost != null && cost < dmg && cost < hp) {
                return new Plan(Kind.PEARL, slot, 0, p.getX(), l.y(), p.getZ(), l, dmg, dies, yaw, pitch);
            }
        }
        return null;
    }

    /**
     * The best wind charge throw in the last {@link #WIND_LOOK} ticks that bursts on the ground with your feet still in
     * its reach ({@link ClutchMath.Burst#score}: close under you first, then one that still catches you when the server
     * gets a move early or late), with a far turn counting against it. With {@code firm} only one that bursts close under you
     * ({@link ClutchMath.Burst#solid}), and that catches you a tick either side too when the fall would kill you.
     */
    private Plan windPlan(LocalPlayer p, ClutchMath.Landing held, BlockPos ground, double dmg, boolean dies, double hp,
                          boolean firm) {
        int slot = slotOf(p, Items.WIND_CHARGE);
        if (slot < 0 || p.getCooldowns().isOnCooldown(p.getInventory().getItem(slot))) return null;
        // the movement keys are held up for the throw (see act), so this is the fall without them, also while a finger
        // is still on one
        ClutchMath.Landing l = AutoMace.keyPush().equals(Vec3.ZERO) ? held : forecast(p, Vec3.ZERO);
        if (l == null) return null;
        ClutchMath.Floor below = cachedFloor();
        double mult = multiplier(ground, l.y(), sneaking || InputSim.sneakHeldPhysically());
        float yaw0 = p.getYRot(), pitch0 = p.getXRot();
        // Once the camera is on its way to a throw, that throw stays: several are about as good, and picking afresh each
        // tick turned it from one side to the other until the last tick had gone by with no throw at all
        Plan now = plan;
        // other throws are quarter turns from the one under way, not from a view that is still moving towards it: each new
        // one was another quarter turn off then, and the camera never got to any
        float base = yaw0;
        if (phase == Phase.ARMED && now != null && now.kind() == Kind.WIND && now.slot() == slot) {
            base = now.yaw();
            int i = l.tick() - (now.landing().tick() - now.clickIn());
            // on its tick, the view the camera has: it only has to work, not to be the one planned
            boolean due = i <= 0;
            if (due) i = 0;
            float yaw = due ? yaw0 : now.yaw(), pitch = due ? pitch0 : now.pitch();
            ClutchMath.Burst b = i >= l.tick() - 1 ? null : windBurst(p, l, i, pitch, yaw, below, dmg, hp, mult, 0.05);
            // safe a tick either way was for choosing it: that comes and goes with a hair of speed
            if (b != null && (!firm || b.solid())) {
                return new Plan(Kind.WIND, slot, i, b.x(), b.y(), b.z(), l, dmg, dies, yaw, pitch);
            }
        }
        Plan best = null;
        double bestScore = Double.MAX_VALUE;
        for (int i = Math.max(0, l.tick() - WIND_LOOK); i < l.tick() - 1; i++) {
            for (int k = 0; k < 4; k++) {
                float yaw = base + 90f * k;
                // steepest first; only a throw whose neighbours two degrees either way work too: the steepest that just
                // clears your own body missed it by a few hundredths of a degree of camera, and then wasn't thrown
                ClutchMath.Burst steeper = null, b = null;
                for (int pitch = 90; pitch >= 38; pitch -= 2) {
                    ClutchMath.Burst flatter = windBurst(p, l, i, pitch, yaw, below, dmg, hp, mult, 0);
                    int at = pitch + 2;
                    if (b != null && flatter != null && (steeper != null || at == 90)
                            && !(firm && (!b.solid() || dies && !b.sure()))) {
                        double score = b.score() + Math.hypot(at - pitch0, Mth.wrapDegrees(yaw - yaw0)) / WIND_TURN;
                        if (score < bestScore) {
                            bestScore = score;
                            best = new Plan(Kind.WIND, slot, i, b.x(), b.y(), b.z(), l, dmg, dies, yaw, at);
                        }
                    }
                    steeper = b;
                    b = flatter;
                }
            }
        }
        return best;
    }

    /**
     * Where a wind charge thrown on tick {@code i} of the fall along this view bursts, if it catches you there with room
     * to spare and brings the fall under what it would cost now; null if not.
     */
    private ClutchMath.Burst windBurst(LocalPlayer p, ClutchMath.Landing l, int i, float pitch, float yaw, ClutchMath.Floor below,
                                       double dmg, double hp, double mult, double slack) {
        // the throw takes on the movement the server last heard of you (Projectile.shootFromRotation, getKnownMovement):
        // now that is the last tick's, later the forecast's
        double kx, ky, kz;
        if (i == 0) {
            kx = p.getX() - p.xo;
            ky = p.getY() - p.yo;
            kz = p.getZ() - p.zo;
        } else {
            double[] a = l.at(i - 1), b = l.at(i);
            kx = b[0] - a[0];
            ky = b[1] - a[1];
            kz = b[2] - a[2];
        }
        ClutchMath.Burst b = ClutchMath.wind(l, i, kx, ky, kz, p.getEyeHeight(), pitch, yaw, p.getBbWidth() / 2, below);
        if (b == null || b.distance() > ClutchMath.WIND_REACH - WIND_MARGIN - WIND_SPREAD * b.tick() + slack) return null;
        // the scatter can also make it reach the ground a tick later or sooner: it has to hit well inside its move
        if (b.slack() < WIND_SPREAD * (b.tick() + 1) - slack) return null;
        double caught = l.at(i + b.tick() + 1)[1] - l.y();
        double cost = damage(caught, mult);
        return cost < dmg && cost < hp ? b : null;
    }

    /**
     * What a pearl thrown now along this view costs: its own 5 damage, and the fall from where it teleports you (where it
     * started its last tick, with your speed kept) to what it hit. Null if it doesn't land well before you do.
     */
    private Double pearlCost(LocalPlayer p, ClutchMath.Landing l, float pitch, float yaw) {
        return pearlCost(p.getEyePosition(), p.getDeltaMovement(), l.tick(), pitch, yaw);
    }

    /** The same for a pearl thrown from this eye with this motion, that many ticks before you land. */
    private Double pearlCost(Vec3 eye, Vec3 v, int landsIn, float pitch, float yaw) {
        double[] hit = ClutchMath.pearl(eye.x, eye.y, eye.z, v.x, v.y, v.z, pitch, yaw, this::floor, 200);
        if (hit == null || hit[0] > landsIn - PEARL_MARGIN) return null;
        BlockPos at = BlockPos.containing(hit[1], hit[4] - 1.0E-4, hit[3]);
        double after = damage(hit[2] - hit[4], multiplier(at, hit[4], sneaking || InputSim.sneakHeldPhysically()));
        return FallHit.reduced(mc.player, ClutchMath.PEARL_DAMAGE) + after;
    }

    // =====================================================================================================
    // Camera and hands
    // =====================================================================================================

    private void aimAt(LocalPlayer p, Plan pl) {
        if (pl.kind() == Kind.PEARL || pl.kind() == Kind.WIND) {
            aimYaw = pl.yaw();
            aimPitch = pl.pitch();
        } else {
            Vec3 eye = p.getEyePosition();
            double dx = pl.tx() - eye.x, dy = pl.ty() - eye.y, dz = pl.tz() - eye.z;
            double flat = Math.sqrt(dx * dx + dz * dz);
            // nearly straight down: keep the yaw, so the view doesn't spin round for a few centimetres
            aimYaw = flat < 0.2 ? p.getYRot() : (float) Math.toDegrees(Math.atan2(-dx, dz));
            aimPitch = flat < 0.2 ? 90 : (float) Math.min(90, Math.toDegrees(-Math.atan2(dy, flat)));
        }
        turned = true;
    }

    private void keepAim() {
        if (!turned || mc.player == null) return;
        float yaw = mc.player.getYRot();
        MouseSim.aim(yaw + Mth.wrapDegrees(aimYaw - yaw), aimPitch, profile(), true);
    }

    /** The turn to the catch: prompt, as a short fall leaves no time for a hand's slower start. */
    private MouseSim.Profile profile() {
        MouseSim.Profile d = MouseSim.Profile.DEFAULT;
        float top = (float) (turnSpeed.high() * (1 + ThreadLocalRandom.current().nextGaussian() * 0.04));
        top = (float) Math.clamp(top, turnSpeed.low(), turnSpeed.high());
        return new MouseSim.Profile(top, turnSpeed.lowFloat(), rushed ? RUSH_EASE : d.ease(), d.curve(), 0f,
                d.overshootDeg(), d.overshootMin()).promptly();
    }

    private static net.minecraft.client.KeyMapping[] steering() {
        var o = mc.options;
        return new net.minecraft.client.KeyMapping[]{o.keyUp, o.keyDown, o.keyLeft, o.keyRight};
    }

    /** Done or called off: crouch and use key as the player holds them, slot and view back, the hands let go. */
    private void finish(boolean giveBack) {
        if (sneaking) {
            InputSim.sneak(InputSim.sneakHeldPhysically());
            sneaking = false;
        }
        if (steerHeldBack) {
            steerHeldBack = false;
            for (var key : steering()) InputSim.handBack(key);
        }
        if (attackHeldBack) {
            attackHeldBack = false;
            InputSim.handBack(mc.options.keyAttack);
        }
        if (useHeldBack) {
            useHeldBack = false;
            if (mc.gui.screen() == null) mc.options.keyUse.setDown(InputSim.heldPhysically(mc.options.keyUse));
        }
        if (jumpHeldBack) {
            jumpHeldBack = false;
            mc.options.keyJump.setDown(InputSim.heldPhysically(mc.options.keyJump));
        }
        if (giveBack && mc.player != null) {
            if (swapBack.get() && originalSlot >= 0 && ourSlot >= 0 && InputSim.selectedSlot() == ourSlot
                    && originalSlot != ourSlot && mc.gui.screen() == null) {
                InputSim.selectSlot(originalSlot);
            }
            if (turned) {
                if (lookBack.get()) MouseSim.returnTo(startYaw, startPitch, profile(), 0);
                else if (MouseSim.aimingAt(aimYaw, aimPitch)) MouseSim.stop();
            }
        } else if (turned && MouseSim.aimingAt(aimYaw, aimPitch)) {
            MouseSim.stop();
        }
        InputLock.release(this);
        reset();
    }

    private void reset() {
        phase = Phase.IDLE;
        plan = null;
        ticks = 0;
        originalSlot = -1;
        ourSlot = -1;
        turned = false;
        clicks = 0;
        clickedWith = ItemStack.EMPTY;
        placedAt = null;
        sneakTicks = 0;
    }

    // =====================================================================================================
    // The world below
    // =====================================================================================================

    /**
     * The highest thing under a footprint that ends a fall: the top of a block's collision (taken with the player as the
     * one colliding, so powder snow stops a fall at 0.9) or the surface of water.
     */
    private double floor(double minX, double minZ, double maxX, double maxZ, double fromY, double toY) {
        return floor(AutoClutch::topOf, minX, minZ, maxX, maxZ, fromY, toY);
    }

    /**
     * {@link #floor} remembering each block's top: the wind charge plan follows a few hundred throws over the same blocks
     * in one tick.
     */
    private ClutchMath.Floor cachedFloor() {
        Long2DoubleOpenHashMap tops = new Long2DoubleOpenHashMap();
        java.util.function.ToDoubleFunction<BlockPos> top = pos -> {
            long key = pos.asLong();
            if (tops.containsKey(key)) return tops.get(key);
            double t = topOf(pos);
            tops.put(key, t);
            return t;
        };
        return (minX, minZ, maxX, maxZ, fromY, toY) -> floor(top, minX, minZ, maxX, maxZ, fromY, toY);
    }

    static double floor(java.util.function.ToDoubleFunction<BlockPos> topOf, double minX, double minZ, double maxX,
                                double maxZ, double fromY, double toY) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int x0 = Mth.floor(minX), z0 = Mth.floor(minZ);
        // a point (a pearl) has a footprint of no width: it is still in the block it is in
        int x1 = Math.max(x0, Mth.floor(maxX - 1.0E-7)), z1 = Math.max(z0, Mth.floor(maxZ - 1.0E-7));
        for (int y = Mth.floor(fromY); y >= Mth.floor(toY) - 1; y--) {
            double best = Double.NEGATIVE_INFINITY;
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    pos.set(x, y, z);
                    double top = topOf.applyAsDouble(pos);
                    if (top <= fromY + 1.0E-6) best = Math.max(best, top);
                }
            }
            if (best != Double.NEGATIVE_INFINITY) return best;
        }
        return Double.NEGATIVE_INFINITY;
    }

    /**
     * {@link #floor} for a player's footprint, taking each block's collision shape as it lies inside the footprint
     * instead of its single highest point. On the lower half of a stair the upper step is above the feet, so asking for
     * the block's top and skipping it when that is above the feet made the stair under the hitbox vanish: a walk down a
     * floating staircase was forecast as a fall into the void. Water counts at its surface, as in {@link #topOf}.
     */
    static double floorShape(LocalPlayer p, double minX, double minZ, double maxX, double maxZ, double fromY,
                             double toY) {
        return ClutchMath.shapeFloor(tops(p), minX, minZ, maxX, maxZ, fromY, toY);
    }

    /** The tops of the level's blocks as this player comes down on them, water at its surface. */
    static ClutchMath.Tops tops(LocalPlayer p) {
        CollisionContext ctx = CollisionContext.of(p);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        return (x, y, z, fx0, fz0, fx1, fz1, feet) -> {
            pos.set(x, y, z);
            BlockState state = mc.level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(mc.level, pos, ctx);
            double top = Double.NEGATIVE_INFINITY;
            if (!shape.isEmpty()) {
                if (Block.isShapeFullBlock(shape)) {
                    if (y + 1 <= feet + 1.0E-6) top = y + 1;
                } else {
                    top = shapeTop(shape, x, y, z, fx0, fz0, fx1, fz1, feet);
                }
            }
            FluidState fluid = state.getFluidState();
            if (fluid.is(FluidTags.WATER)) {
                double water = y + fluid.getHeight(mc.level, pos);
                if (water <= feet + 1.0E-6) top = Math.max(top, water);
            }
            return top;
        };
    }

    /** Top of one block's collision shape inside the footprint: its parts, not its highest point. */
    private static double shapeTop(VoxelShape shape, int x, int y, int z, double minX, double minZ, double maxX,
                                   double maxZ, double fromY) {
        List<AABB> parts = shape.toAabbs();
        List<double[]> boxes = new ArrayList<>(parts.size());
        for (AABB b : parts) {
            boxes.add(new double[]{x + b.minX, y + b.minY, z + b.minZ, x + b.maxX, y + b.maxY, z + b.maxZ});
        }
        return ClutchMath.shapeTop(boxes, minX, minZ, maxX, maxZ, fromY);
    }

    /** The block the landing is on: the one under the middle of the hitbox if it holds you up, else another under it. */
    private BlockPos groundAt(ClutchMath.Landing l) {
        double hw = mc.player.getBbWidth() / 2;
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        int y = Mth.floor(l.y() - 1.0E-4);
        for (int x = Mth.floor(l.x() - hw); x <= Mth.floor(l.x() + hw - 1.0E-7); x++) {
            for (int z = Mth.floor(l.z() - hw); z <= Mth.floor(l.z() + hw - 1.0E-7); z++) {
                for (int dy = 0; dy >= -1; dy--) {
                    BlockPos pos = new BlockPos(x, y + dy, z);
                    if (Math.abs(topOf(pos) - l.y()) > 1.0E-4) continue;
                    double cx = x + 0.5 - l.x(), cz = z + 0.5 - l.z();
                    double d = cx * cx + cz * cz;
                    if (d < bestD) {
                        bestD = d;
                        best = pos;
                    }
                }
            }
        }
        return best;
    }

    static double topOf(BlockPos pos) {
        BlockState state = mc.level.getBlockState(pos);
        VoxelShape shape = state.getCollisionShape(mc.level, pos, CollisionContext.of(mc.player));
        double top = shape.isEmpty() ? Double.NEGATIVE_INFINITY : pos.getY() + shape.max(Direction.Axis.Y);
        FluidState fluid = state.getFluidState();
        if (fluid.is(FluidTags.WATER)) top = Math.max(top, pos.getY() + fluid.getHeight(mc.level, pos));
        return top;
    }

    /** What landing on this block multiplies the fall damage by ({@code Block.fallOn} and its overrides). */
    private static double multiplier(BlockPos ground, double top, boolean sneak) {
        if (ground == null) return 1;
        BlockState state = mc.level.getBlockState(ground);
        if (state.getFluidState().is(FluidTags.WATER)) return 0; // in water before the ground: the fall is reset
        Block b = state.getBlock();
        if (b instanceof PowderSnowBlock) return 0;
        if (b instanceof SlimeBlock) return sneak ? 1 : 0;
        if (b instanceof HayBlock || b instanceof HoneyBlock) return 0.2;
        if (b instanceof BedBlock) return sneak ? 1 : 0.5;
        return 1;
    }

    private boolean overFootprint(Vec3 at, ClutchMath.Landing l) {
        double hw = mc.player.getBbWidth() / 2 + 0.3;
        return Math.abs(at.x - l.x()) <= hw && Math.abs(at.z - l.z()) <= hw;
    }

    // =====================================================================================================
    // Damage
    // =====================================================================================================

    /** The damage a fall would do after attributes, enchantments and Resistance, in health points. */
    private double damage(double fall, double blockMultiplier) {
        LocalPlayer p = mc.player;
        int raw = ClutchMath.rawDamage(fall, p.getAttributeValue(Attributes.SAFE_FALL_DISTANCE), blockMultiplier,
                p.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER));
        return FallHit.reduced(mc.player, raw);
    }

    /** The tab list's ping in whole ticks, at most 10. */
    private int pingTicks() {
        if (mc.getConnection() == null || mc.player == null) return 2;
        var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? 2 : Math.min(10, Math.max(0, Math.round(info.getLatency() / 50f)));
    }

    /** The hotbar slot holding this item, or -1: the one in hand first. */
    private static int slotOf(LocalPlayer p, Item item) {
        int sel = p.getInventory().getSelectedSlot();
        if (p.getInventory().getItem(sel).is(item)) return sel;
        for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).is(item)) return i;
        return -1;
    }
}
