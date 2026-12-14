package dev.erebus.client.module.combat;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.input.PlayerActs;
import dev.erebus.client.mixin.KeyMappingAccess;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.crystal.WeaponMath;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Raises your shield against a mace smash or an elytra mace dive before it lands. Every tick it follows the players
 * around you, keeps their fall distance the way the server counts it, and plays their dive forward ({@link ShieldMath}):
 * when one will reach you with a smash in the next few ticks, the use key goes down with a shield in hand, early enough
 * for the shield's 5-tick raise and your ping, and the camera looks at them while the shield is up for a dive that is on
 * its way (a smash that is only possible raises the shield but leaves the view alone). Once the threat is over it lets go
 * after a short random wait.
 *
 * <p>Why it looks right at them: the shield only takes a hit from within 90 degrees of where you face, measured flat,
 * from where they are on the server when they swing. That is not where they are drawn (they are shown a few ticks late,
 * and later by your ping), they may swing on any tick from the first one in reach to the last before they land, and a
 * diver nearly overhead switches sides with a tenth of a block of drift. Turning only once they were well off to the side
 * left all of that to the margin that was left over, and your own mouse could take the shield off them mid-dive. So the
 * yaw is aimed at the middle of every tick they could swing from ({@link ShieldMath.Contact#coverYaw}), kept there every
 * tick, and the camera tilts up to them so you see them come.
 *
 * <p>Who counts as a threat: someone holding a mace who will have fallen more than 1.5 blocks when they reach you (a
 * smash); with Any faller, also anyone falling further than Min fall, since a mace can be swapped to on the hit's own
 * tick; with Gliders, anyone diving at you on an elytra, who can swap the wings off and smash at the last moment.
 *
 * <p>With Fast approaches it doesn't wait for them to be on course for you, since by the time that shows (a few ticks
 * late, and later by your ping) the shield would be late too. Someone in the air facing you with a Lunge spear can
 * jab it at nothing and be thrown at you at 0.458 blocks a tick per level, then swap to a mace for the hit; an elytra
 * flyer heading your way can turn straight at you at the speed they already have. Each is played forward as if they
 * did it this tick, and if that would bring a smash to you within the shield's lead, the shield goes up for them.
 *
 * <p>Your own input wins over it. Switching slots yourself (a number key or the scroll wheel) makes it stand down for a
 * moment: the shield comes down and stays down, so the pearl you reached for is yours to use. A click of yours lowers a
 * shield that is only held after a dive or only up for a smash that could come (a lunge they could jab, a glider who
 * could turn at you), and those are left alone for Stand down for; the game throws away attack clicks while an item is
 * in use, so the click is held over the tick the shield comes down and given back on the next. A smash that is on its
 * way keeps the shield up through your clicks: standing down for every click left you open in the middle of a fight,
 * which is when dives come. While Auto Mace has a smash of yours coming, it stays down too: a raised shield would hold
 * the use key through your own hit.
 *
 * <p>Eating and drinking are never stopped, whatever Interrupt items says: raising the shield switches your slot,
 * which would throw the rest of the food or potion away.
 *
 * <p>The lead is your measured round trip ({@link dev.erebus.client.util.Ping}), not the tab list's ping, which reads 0
 * for the first half minute and often after: with it the shield went up a whole raise too late.
 *
 * <p>Real input only: the use key held down, the hotbar keys, and simulated mouse movement for the turn. A mace never
 * disables a shield, so a shield that is up in time takes the whole smash (an axe does: see Shield Breaker for yours).
 */
public final class AutoShield extends Module {
    /** How far ahead dives are followed, in ticks. */
    private static final int HORIZON = 30;
    /** Players further than this are not followed. */
    private static final double WATCH_RANGE = 48;
    /** A lunge goes where they face: someone facing further off you than this isn't lining one up. */
    private static final double LUNGE_FACING = 45;
    /** An elytra flyer heading further off you than this isn't coming for you (yet). */
    private static final double GLIDE_HEADING = 60;
    /** An elytra flyer slower than this, in blocks a tick, is gliding, not diving at anyone. */
    private static final double GLIDE_FAST = 0.6;
    /** How high a jump goes, about: someone going up this close to the ground has just jumped off it. */
    private static final double JUMP_HEIGHT = 1.3;
    /** Looking higher than this up at someone overhead turns the camera into a spin around the vertical: kept below it. */
    private static final float MAX_LOOK_UP = -80;

    private final BoolSetting anyFaller;
    private final NumberSetting minFall;
    private final BoolSetting gliders;
    private final BoolSetting fastApproach;
    private final NumberSetting extraLead;
    private final RangeSetting releaseAfter;
    private final BoolSetting faceAttacker;
    private final BoolSetting lookUp;
    private final RangeSetting turnSpeed;
    private final BoolSetting useHotbarShield;
    private final BoolSetting interrupt;
    private final BoolSetting swapBack;
    private final BoolSetting yieldToSwaps;
    private final BoolSetting yieldToHits;
    private final BoolSetting yieldToSmash;
    private final NumberSetting standDown;

    /** Each watched player's fall distance as the server counts it, by entity id. */
    private final Map<Integer, Double> falls = new HashMap<>();
    /** The tick each watched player was last seen swinging a spear (a jab, which can throw them with Lunge). */
    private final Map<Integer, Integer> jabbedAt = new HashMap<>();
    /**
     * A spear needs a full charge for its next jab ({@code minecraft:minimum_attack_charge} 1.0), about a second: someone
     * who jabbed less than this many ticks ago can't be thrown at you by another one.
     */
    private static final int JAB_RECHARGE = 15;
    private boolean shielding;
    /** Whether this module pressed the use key (so it gives it back as the player holds it). */
    private boolean pressedUse;
    /** The slot it picked for the shield (or for a harmless main hand), and the one to go back to. */
    private int ourSlot = -1;
    private int originalSlot = -1;
    /** Ticks left to hold after the last threat; rolled when the threat ends. */
    private int holdLeft;
    private boolean threatLastTick;
    /** The attacker being shielded against, and the yaw that covers every tick they could hit from, for the turn and the suffix. */
    private Player attacker;
    private float coverYaw;
    private int contactIn = -1;
    private String why;
    /** The player's slot switches and attack presses seen so far ({@link PlayerActs}), and the ticks left standing down. */
    private int seenSlots;
    private int seenAttacks;
    private int standDownLeft;
    /** Ticks left during which a click of yours keeps the shield down for smashes that are only possible (see threat). */
    private int clickQuietLeft;
    /** The tick the shield was first found not up, or -1; the raise is given up on after RAISE_WAIT. */
    private int waitingSince = -1;
    /** A tick to let the game release an item whose use key was let go before the shield press. */
    private int releaseWait;
    /** The tick its use key was last pressed (-1: not yet). */
    private int pressedAt = -1;
    /** Ticks left before a shield that wouldn't go up is tried again (see hold): nothing changes in between. */
    private int giveUpLeft;
    /** Ticks the current gap in the forecast has been bridged (see onPreTick). */
    private int gapTicks;
    /** The longest gap bridged: someone hovering over you can't keep the shield up by it. */
    private static final int MAX_GAP = 10;
    /** How long the shield is given to come up before the hands go back: a press the game threw away is seen by then. */
    private static final int RAISE_WAIT = 6;
    /** How long a raise that failed is left alone before another is tried (a real dive clears it, see onPreTick). */
    private static final int RETRY_PAUSE = 15;
    /** Whether the shield is up for a smash that is only possible, not on its way (Fast approaches). */
    private boolean anticipatedThreat;
    /** The player's attack clicks taken off the tick the shield came down, to give back on the next one. */
    private int heldClicks;
    private static AutoShield instance;

    public AutoShield() {
        super("Auto Shield", "Raises your shield before a mace smash or an elytra mace dive lands on you: it follows the "
                + "players above you, counts their fall the way the server does, and puts the shield up early enough for "
                + "its 5-tick raise and your ping, looking at them while it is up so the shield faces them when they swing. "
                + "Real use key, hotbar keys and mouse movement only.", Category.COMBAT);
        instance = this;
        group("Threats");
        anyFaller = add(new BoolSetting("Any faller", "Also shield against anyone falling at you further than Min fall, "
                + "whatever is in their hand: a mace can be swapped to on the tick of the hit. Off: only a mace already in "
                + "their hand (which counts from a 1.5-block fall, the least a smash needs).", true));
        minFall = add(new NumberSetting("Min fall", "With Any faller, how far someone without a mace in hand has to have "
                + "fallen by the time they reach you. A jump falls about 1.25 blocks, so a jump crit never counts.", 4, 1.5,
                20, 0.5).unit(" blocks").visibleWhen(anyFaller::get));
        gliders = add(new BoolSetting("Gliders", "Also shield against anyone diving at you on an elytra: they can take the "
                + "wings off and smash in the last ticks.", true));
        fastApproach = add(new BoolSetting("Fast approaches", "Don't wait for someone to be on course for you: someone in "
                + "the air facing you with a Lunge spear (who can jab, be thrown at you and swap to a mace), or an elytra "
                + "flyer heading your way (who can turn straight at you), counts as coming if doing it now would bring a "
                + "smash to you before the shield could go up.", true));
        group("Timing");
        extraLead = add(new NumberSetting("Extra lead", "Ticks to raise it earlier than it needs: the shield blocks after "
                + "5 ticks up, plus your ping both ways, and this on top for someone who speeds up.", 1, 0, 6, 1)
                .unit(" ticks"));
        releaseAfter = add(new RangeSetting("Lower after", "Once nobody is coming any more, how long the shield stays up: a "
                + "random time in this range. A raised shield slows you to a walk, so this is kept short.", 1, 3, 0, 40, 1)
                .unit(" ticks").formerDefault(3, 8));
        group("Input");
        faceAttacker = add(new BoolSetting("Face attacker", "Look at whoever the shield is up for, the whole time it is up: "
                + "a shield only blocks within 90 degrees of where you face, from where they are when they swing. It aims "
                + "at the middle of every moment they could swing from and keeps there, so lag and a diver drifting over "
                + "your head don't get around it.", true));
        lookUp = add(new BoolSetting("Look up at them", "Also tilt the camera up to them, so you see them coming. Off: "
                + "only the side-to-side turn the shield needs.", true).visibleWhen(faceAttacker::get));
        turnSpeed = add(new RangeSetting("Turn speed", "How fast the camera turns, in degrees per second: it starts at the high "
                + "end and eases down to the low end as it lines up.", 120, 1400, 5, 3000, 5).unit("°/s").logScale()
                .visibleWhen(faceAttacker::get));
        useHotbarShield = add(new BoolSetting("Hotbar shield", "With no shield in your offhand, pick the one in your hotbar.",
                true));
        interrupt = add(new BoolSetting("Interrupt items", "Stop other item uses for the shield, drawing a bow or charging "
                + "a trident. Off: something you're using is left alone. Eating and drinking are never stopped either way: "
                + "the slot switch would throw the food or potion away.", true));
        swapBack = add(new BoolSetting("Swap back", "Go back to the slot you had once the shield is down.", true));
        yieldToSwaps = add(new BoolSetting("Stand down on swap", "When you switch slots yourself, with a number key or the "
                + "scroll wheel, lower the shield and keep it down for a moment: you're reaching for a pearl, a wind charge "
                + "or a weapon, and the shield would take the slot back or hold your right click.", true));
        yieldToHits = add(new BoolSetting("Clicks lower it", "When you press attack yourself, lower a shield that is only "
                + "held after a dive or up for a smash that is only possible (a lunge they could jab, a glider who could turn "
                + "at you); the click goes out a tick later, and those could-be smashes are left alone for Stand down for. "
                + "While a smash is on its way the shield stays up. Clicks from modules don't count.", true));
        standDown = add(new NumberSetting("Stand down for", "How long it stays down after you switch slots (and how long a "
                + "click of yours keeps it down for could-be smashes). Doing it again starts it over.", 30, 5, 100, 1).unit(" ticks")
                .visibleWhen(() -> yieldToSwaps.get() || yieldToHits.get()));
        yieldToSmash = add(new BoolSetting("Yield to your smash", "Keep the shield down while Auto Mace has a smash of yours "
                + "coming: the shield would hold the use key through your own hit.", true));
    }

    @Override
    public String modernOnly() {
        return "A 1.8 server has no maces and no shield blocking like this: there is nothing for it to raise against.";
    }

    @Override
    protected void onEnable() {
        falls.clear();
        jabbedAt.clear();
        reset();
        seenSlots = PlayerActs.slots();
        seenAttacks = PlayerActs.attacks();
        standDownLeft = 0;
        giveUpLeft = 0;
        clickQuietLeft = 0;
        heldClicks = 0;
    }

    @Override
    protected void onDisable() {
        lower(true);
        falls.clear();
        jabbedAt.clear();
        giveClicksBack();
    }

    @Override
    public String suffix() {
        if (shielding && attacker != null) {
            return contactIn >= 0 ? String.format(Locale.ROOT, "%s in %d", attacker.getName().getString(), contactIn)
                    : attacker.getName().getString();
        }
        return why;
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            falls.clear();
            jabbedAt.clear();
            reset();
            return;
        }
        giveClicksBack();
        trackFalls();
        if (AutoPearlCatch.catching()) {
            // the catch is yours, pressed by hand: it needs the use key, the slot and the camera from the press until the
            // teleport, and a shield going up for a dive meanwhile would take all three (and you are about to leave)
            if (shielding) lower(true);
            forget();
            why = "pearl catch";
            return;
        }
        if (yieldToSmash.get() && AutoMace.smashComing()) {
            if (shielding) lower(true);
            forget();
            why = "your smash";
            return;
        }
        // this tick's dive goes to the click check: a click that comes the very tick a dive is first seen must not lower
        // the shield for it, or the shield starts its 5 ticks over and the smash lands in the middle of them
        Threat t = threat();
        if (standingDown(t)) return;
        if (giveUpLeft > 0 && !shielding) {
            // a shield that would not go up is not tried again every few ticks: the hands and the slot would churn for
            // nothing. A dive that really comes clears the wait and gets a fresh try: a raise that failed once must not
            // leave the shield down for the next one, which can land inside the wait.
            if (t == null) {
                giveUpLeft--;
                forget();
                why = "shield won't raise";
                return;
            }
            giveUpLeft = 0;
        }
        if (t == null && shielding && threatLastTick && attacker != null && gapTicks < MAX_GAP && stillComing(attacker)) {
            // a gap in the forecast mid-dive: the anticipated lunge stops counting at the jab a tick or two before the
            // throw it starts reads as on its way, and a fall can read short for a tick. Lowered here, the shield would
            // go straight back up and start its 5 ticks over, and the smash lands in the middle of them
            gapTicks++;
            if (free()) hold();
            else lower(true);
            return;
        }
        if (t != null) gapTicks = 0;
        if (t != null) {
            anticipatedThreat = t.anticipated;
            attacker = t.who;
            // a smash that is only possible is played as if it started now, and a lunge played that way can carry them
            // over your head, turning the cover round to behind you. They would hit from their own side (a spear
            // reaches 4.5 blocks), so face where they are
            coverYaw = t.anticipated ? ShieldMath.yawTo(t.who.getX() - mc.player.getX(), t.who.getZ() - mc.player.getZ()) : t.coverYaw;
            contactIn = t.tick;
            threatLastTick = true;
        } else if (threatLastTick) {
            // the dive is over (landed, missed or turned away): the shield stays up a moment longer, like a hand would
            threatLastTick = false;
            contactIn = -1;
            int lo = releaseAfter.lowInt(), hi = releaseAfter.highInt();
            holdLeft = Jitter.ticks(lo + (hi > lo ? ThreadLocalRandom.current().nextInt(hi - lo + 1) : 0));
        }
        if (t == null && (!shielding || holdLeft-- <= 0)) {
            if (shielding) lower(true);
            return;
        }
        if (!free()) {
            if (shielding) lower(true);
            return;
        }
        if (!shielding && !raise()) return;
        hold();
    }

    /**
     * Whether the player has just acted by hand. A slot switch of theirs (a pearl, a wind charge, a weapon to get away)
     * lowers the shield where it is and keeps it down for Stand down for ticks.
     *
     * <p>An attack press doesn't stand it down: in a fight you click all the time, and keeping the shield down for a
     * moment after every click left it down for nearly every dive (and a dive seen during that moment was never shielded
     * at all). Instead: while a smash is on its way the shield stays up (the game throws that click away either way, and
     * a blocked smash is worth more than it); while the shield is only held after a dive (Lower after), or up for a
     * smash that is only possible (a lunge they could jab, a glider who could turn at you), the click lowers it and goes
     * out a tick later, and the could-be smashes are left alone for Stand down for ticks. A dive that is on its way still
     * raises it, including one first seen on this very tick ({@code now}).
     */
    private boolean standingDown(Threat now) {
        int slots = PlayerActs.slots(), attacks = PlayerActs.attacks();
        boolean switched = slots != seenSlots && yieldToSwaps.get();
        boolean hit = attacks != seenAttacks && yieldToHits.get();
        seenSlots = slots;
        seenAttacks = attacks;
        if (clickQuietLeft > 0) clickQuietLeft--;
        if (switched) {
            standDownLeft = standDown.intValue();
            if (shielding) lower(false);
        } else if (hit) {
            clickQuietLeft = standDown.intValue();
            boolean onItsWay = now != null && !now.anticipated() || threatLastTick && !anticipatedThreat;
            if (shielding && !onItsWay) {
                if (usingShield()) holdClicks();
                lower(true);
                forget();
            }
        }
        if (standDownLeft <= 0) return false;
        standDownLeft--;
        forget(); // a dive still coming once this runs out is picked up fresh, with the lead it needs then
        why = standDownLeft > 0 ? "stood down" : null;
        return true;
    }

    /** Whether the player the shield is up for is still in the air near you, so their dive isn't over. */
    private boolean stillComing(Player p) {
        return p.isAlive() && !p.isRemoved() && !standing(p) && !p.isInWater() && p.distanceTo(mc.player) <= 16;
    }

    /** Drops the dive being followed, so the next one is taken up fresh. */
    private void forget() {
        gapTicks = 0;
        threatLastTick = false;
        anticipatedThreat = false;
        contactIn = -1;
        attacker = null;
    }

    /**
     * Takes the attack clicks queued for this tick off the key: with the shield still in use when the game reads them,
     * {@code Minecraft.handleKeybinds} would throw them away. They go back on the key next tick, with the shield down.
     */
    private void holdClicks() {
        KeyMappingAccess key = (KeyMappingAccess) mc.options.keyAttack;
        heldClicks += key.erebus$clickCount();
        key.erebus$setClickCount(0);
    }

    /** Puts the clicks {@link #holdClicks} took back on the attack key. */
    private void giveClicksBack() {
        if (heldClicks <= 0) return;
        KeyMappingAccess key = (KeyMappingAccess) mc.options.keyAttack;
        if (mc.screen == null) key.erebus$setClickCount(key.erebus$clickCount() + heldClicks);
        heldClicks = 0;
    }

    // =====================================================================================================
    // Who is coming
    // =====================================================================================================

    /** A dive that will reach you with a smash in time for the shield to matter. */
    private record Threat(Player who, int tick, float coverYaw, boolean anticipated) {
    }

    /** Keeps every nearby player's fall distance, tick by tick, the way the server counts it. */
    private void trackFalls() {
        Map<Integer, Double> seen = new HashMap<>();
        for (Player p : mc.level.players()) {
            if (p == mc.player || p.distanceToSqr(mc.player) > WATCH_RANGE * WATCH_RANGE) continue;
            double fall = falls.getOrDefault(p.getId(), 0.0);
            if (standing(p) || p.isInWater() || p.onClimbable() || p.isPassenger() || p.getAbilities().flying) fall = 0;
            else fall = ShieldMath.nextFall(fall, p.getY() - p.yo, p.isFallFlying());
            seen.put(p.getId(), fall);
            // the server shows other players' swings: a fresh one with a spear in hand is a jab
            if (p.swinging && p.swingTime <= 1 && WeaponMath.spear(p.getMainHandItem())) jabbedAt.put(p.getId(), mc.player.tickCount);
        }
        falls.clear();
        falls.putAll(seen);
        jabbedAt.keySet().retainAll(seen.keySet());
    }

    /**
     * Whether they are on the ground, or have just left it. Another player's on-ground flag comes from the server's
     * position updates, and their shown position is smoothed between those, so the tick they touch down between two hops
     * can be missed entirely: the fall of a player hopping on flat ground then grew hop after hop until it read as a
     * smash. So the blocks right under their feet count too, and so does going up within a jump's height of the ground,
     * which they can only have done off it.
     */
    private boolean standing(Player p) {
        if (p.onGround() || !mc.level.noCollision(p, p.getBoundingBox().move(0, -0.1, 0))) return true;
        double feet = p.getY();
        return feet > p.yo && groundBelow(p.getX(), p.getZ(), feet, feet - JUMP_HEIGHT) > Double.NEGATIVE_INFINITY;
    }

    /**
     * The ground in a column, from the blocks' collision shapes: the top of the highest one between {@code toY} and
     * {@code fromY} (where feet going down this tick would meet it), or minus infinity for none.
     */
    private double groundBelow(double x, double z, double fromY, double toY) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int bx = Mth.floor(x), bz = Mth.floor(z);
        for (int y = Mth.floor(fromY); y >= Mth.floor(toY) - 1; y--) {
            pos.set(bx, y, bz);
            VoxelShape shape = mc.level.getBlockState(pos).getCollisionShape(mc.level, pos);
            if (shape.isEmpty()) continue;
            double top = y + shape.max(Direction.Axis.Y);
            if (top <= fromY + 1.0E-6) return top;
        }
        return Double.NEGATIVE_INFINITY;
    }

    /** The soonest dive that will smash you within the lead the shield needs, or null. */
    private Threat threat() {
        int lead = ShieldMath.lead(pingTicks(), extraLead.intValue());
        AABB me = mc.player.getBoundingBox();
        double[] box = {me.minX, me.minY, me.minZ, me.maxX, me.maxY, me.maxZ};
        double[] mv = {mc.player.getX() - mc.player.xo, mc.player.getZ() - mc.player.zo};
        Threat best = null;
        for (Player p : mc.level.players()) {
            // a player Trigger Bot spares can still smash you: spares are about your hits, not theirs
            if (p == mc.player || !p.isAlive() || p.isSpectator() || p.isCreative()) continue;
            Double fall = falls.get(p.getId());
            if (fall == null || standing(p)) continue;
            // a spear in hand counts as the mace it is swapped to for the hit (Spear Swap): its 1.5-block smash, not
            // Min fall's 4, or a lunge-and-swap from 8 blocks up is seen as a threat only 7 ticks out
            boolean mace = p.getMainHandItem().is(Items.MACE) || WeaponMath.spear(p.getMainHandItem());
            boolean gliding = p.isFallFlying();
            boolean watched = gliding ? gliders.get() || mace : mace || anyFaller.get();
            // a Lunge spear in hand is looked at whatever Any faller says: the mace for the hit comes after the jab
            boolean lunger = !gliding && fastApproach.get() && lungeLevel(p.getMainHandItem()) > 0;
            if (!watched && !lunger) continue;
            double[] eye = {p.getX(), p.getEyeY(), p.getZ()};
            double[] v = {p.getX() - p.xo, p.getY() - p.yo, p.getZ() - p.zo};
            ShieldMath.Contact c = watched ? smash(ShieldMath.contact(eye, v, gliding, fall, box, mv, reach(p),
                    HORIZON, this::groundBelow), gliding, mace, lead) : null;
            boolean anticipated = false;
            // a click of yours stands the could-be smashes down for a moment, never one already on its way
            if (c == null && fastApproach.get() && clickQuietLeft <= 0) {
                c = fastApproach(p, eye, v, gliding, mace, fall, box, mv, lead);
                anticipated = c != null;
            }
            if (c != null && (best == null || rank(anticipated, c.tick()) < rank(best.anticipated(), best.tick))) {
                best = new Threat(p, c.tick(), c.coverYaw(), anticipated);
            }
        }
        return best;
    }

    /**
     * How threats sort: a smash on its way before one that is only possible, then the sooner one. A click of yours must
     * not lower the shield for a real dive because a could-be one happens to be a tick nearer.
     */
    private static long rank(boolean anticipated, int tick) {
        return (anticipated ? 1L << 32 : 0) + tick;
    }

    /**
     * The contact if it is a smash due within the lead, else null: not coming, or not yet (raised too early it only
     * blocks your hits). A glider takes the wings off for the hit, so their fall at contact is what they bring once they
     * drop; a faller has to bring a smash's worth (or Min fall's, with no mace to be seen).
     */
    private ShieldMath.Contact smash(ShieldMath.Contact c, boolean gliding, boolean mace, int lead) {
        if (c == null || c.tick() > lead + 1) return null;
        if (!gliding && c.fall() <= (mace ? ShieldMath.SMASH_FALL : Math.max(ShieldMath.SMASH_FALL, minFall.get()))) return null;
        return c;
    }

    /**
     * A smash that isn't on course for you yet but could be in time: someone in the air facing you with a Lunge spear,
     * played forward as if they jabbed now; an elytra flyer heading your way, as if they turned straight at you now.
     */
    private ShieldMath.Contact fastApproach(Player p, double[] eye, double[] v, boolean gliding, boolean mace, double fall,
                                            double[] box, double[] mv, int lead) {
        double[] me = {mc.player.getX(), mc.player.getY() + mc.player.getBbHeight() / 2, mc.player.getZ()};
        if (gliding) {
            if (!gliders.get() && !mace) return null;
            double speed = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
            if (speed < GLIDE_FAST || ShieldMath.headingOff(eye, v, me) > GLIDE_HEADING) return null;
            return smash(ShieldMath.contact(eye, ShieldMath.glideAt(eye, v, me), true, fall, box, mv, reach(p),
                    HORIZON, this::groundBelow), true, mace, lead);
        }
        // a lunge can't be made gliding, in water or riding (the enchantment's own conditions)
        if (p.isInWater() || p.isPassenger()) return null;
        int level = lungeLevel(p.getMainHandItem());
        if (level <= 0 || ShieldMath.offAngle(p.getYRot(), me[0] - eye[0], me[2] - eye[2]) > LUNGE_FACING) return null;
        // just jabbed: the throw they are on is the one played forward as it is; another lunge on top of it would carry
        // them over your head, and the shield turned to face behind you for it
        Integer jab = jabbedAt.get(p.getId());
        if (jab != null && mc.player.tickCount - jab < JAB_RECHARGE) return null;
        // they swap to the mace for the hit, so it is held to a mace's smash fall whatever is in their hand now
        return smash(ShieldMath.contact(eye, ShieldMath.lunge(eye, v, me, level), false, fall, box, mv, reach(p),
                HORIZON, this::groundBelow), false, true, lead);
    }

    /**
     * How far they can hit you from, eye to your box: the reach of what they hold ({@code minecraft:attack_range}, with
     * its hitbox margin), at least a hand's 3 blocks. A spear's is 4.5: picked with the spear and swapped to a mace for
     * the hit (Spear Swap does it), the smash comes from there, two ticks sooner than from 3 blocks at a lunge's speed.
     */
    private static double reach(Player p) {
        net.minecraft.world.item.component.AttackRange r = p.getMainHandItem().get(net.minecraft.core.component.DataComponents.ATTACK_RANGE);
        return r == null ? ShieldMath.REACH : Math.max(ShieldMath.REACH, r.maxRange() + r.hitboxMargin());
    }

    /** The level of Lunge on a stack, 0 when it has none or the world has no such enchantment. */
    private int lungeLevel(ItemStack stack) {
        if (stack.isEmpty() || !WeaponMath.spear(stack)) return 0;
        try {
            Holder<Enchantment> h = mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LUNGE);
            return EnchantmentHelper.getItemEnchantmentLevel(h, stack);
        } catch (RuntimeException e) { // a datapack without it
            return 0;
        }
    }

    // =====================================================================================================
    // The shield
    // =====================================================================================================

    /** Whether the shield can go up now: in game, not in a menu or freecam, the hands not taken by another module. */
    private boolean free() {
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed() || Freecam.active() != null) {
            why = "menu open";
            return false;
        }
        if (mc.player.isSpectator() || mc.player.isDeadOrDying()) return false;
        if (InputLock.heldByOther(this)) {
            why = InputLock.holderName() + " has the hands";
            return false;
        }
        if (mc.player.isUsingItem() && !usingShield()) {
            boolean eating = eating();
            if (eating || !interrupt.get()) {
                why = eating ? "eating" : "using an item";
                return false;
            }
        }
        return true;
    }

    /** Picks the hands for the shield and claims them; false when there's no shield to raise. */
    private boolean raise() {
        ItemStack offhand = mc.player.getOffhandItem();
        int slot;
        // a shield an axe has hit can't block until its 5 seconds are up: the hands aren't taken for one
        if (offhand.is(Items.SHIELD) && !mc.player.getCooldowns().isOnCooldown(offhand)) {
            // the use key goes to the main hand first: it has to hold something a right click does nothing with
            slot = harmless(mc.player.getMainHandItem()) ? InputSim.selectedSlot() : harmlessSlot();
            if (slot < 0) {
                why = "nothing harmless in hand";
                return false;
            }
        } else {
            slot = useHotbarShield.get() ? slotOf() : -1; // the shield itself in the main hand
            if (slot < 0) {
                why = offhand.is(Items.SHIELD) ? "shield disabled" : "no shield";
                return false;
            }
            if (mc.player.getCooldowns().isOnCooldown(mc.player.getInventory().getItem(slot))) {
                why = "shield disabled";
                return false;
            }
        }
        if (!InputLock.tryClaim(this)) {
            why = InputLock.holderName() + " has the hands";
            return false;
        }
        if (mc.player.isUsingItem() && !usingShield()) {
            // Interrupt items: a bow in use takes the use key, and the shield would never start. Let the key up and let
            // the game's own input step send the release; acting on the player here would send it outside that input.
            // The press waits up to two ticks so the release goes first and the key is not pressed into the item
            // (eating and drinking never come here: free() waits).
            if (mc.options.keyUse.isDown()) mc.options.keyUse.setDown(false);
            pressedUse = true; // the key is ours to give back, even if the player was holding it for the bow
            releaseWait = 2;
        } else {
            releaseWait = 0;
        }
        if (InputSim.selectedSlot() != slot) {
            if (originalSlot < 0) originalSlot = InputSim.selectedSlot();
            InputSim.selectSlot(slot);
            ourSlot = slot;
        }
        shielding = true;
        waitingSince = -1;
        pressedAt = -1;
        giveUpLeft = 0;
        why = null;
        return true;
    }

    /**
     * Keeps the use key down and, while someone is coming, the camera on them: the yaw on the middle of their hit window,
     * re-aimed every tick so the shield follows them and a pull on the mouse doesn't take it off them, and the pitch up at
     * them.
     */
    private void hold() {
        if (releaseWait > 0) {
            releaseWait--;
            if (mc.player.isUsingItem() && !usingShield()) {
                if (releaseWait > 0) {
                    if (mc.options.keyUse.isDown()) mc.options.keyUse.setDown(false);
                    return; // the game has not let the other item go yet: give it another tick
                }
                // it did not let go in two ticks: no shield this time, and the hands go back
                why = "shield won't raise";
                giveUpLeft = RETRY_PAUSE;
                lower(true);
                forget();
                return;
            }
            return; // the key stays up for this tick; the press goes on the next
        }
        if (!usingShield()) {
            if (waitingSince < 0) waitingSince = mc.player.tickCount;
            // The game throws a use key press away while a right click is still on its delay, a slot is switching, or an
            // item use was just let go. Holding the key down after that never starts the shield, and the camera turned
            // for nothing: press it again instead, letting go first so the game counts a new click, two ticks apart.
            if (pressedAt < 0 || mc.player.tickCount - pressedAt >= 2) {
                if (mc.options.keyUse.isDown()) mc.options.keyUse.setDown(false);
                // a real click, not only the key down: the game starts an item use from the key's click count, and a key
                // already held has none. The click puts the key back down, so the shield stays up once it starts.
                InputSim.click(mc.options.keyUse);
                pressedAt = mc.player.tickCount;
                pressedUse = true;
            }
            if (mc.player.tickCount - waitingSince >= RAISE_WAIT) {
                // nothing in hand raises it (an item that takes the click, a shield that won't go up): give it back, and
                // leave it alone for a moment
                why = "shield won't raise";
                giveUpLeft = RETRY_PAUSE;
                lower(true);
                forget();
                return;
            }
        } else {
            waitingSince = -1; // it is up: a later disable gets a fresh raise window
            if (!mc.options.keyUse.isDown()) {
                mc.options.keyUse.setDown(true);
                pressedUse = true;
            }
        }
        float yaw = mc.player.getYRot();
        float pitch = mc.player.getXRot();
        // The camera only turns for a shield that is really up: a view locked on someone you are not blocking behind is
        // worse than no shield at all. A could-be smash (a lunge they could jab) has no aim to make yet either.
        boolean turn = faceAttacker.get() && attacker != null && contactIn >= 0 && !anticipatedThreat && usingShield();
        float wantYaw = yaw;
        if (turn) {
            wantYaw = coverYaw;
            if (lookUp.get()) pitch = Math.max(MAX_LOOK_UP, pitchTo(attacker));
        }
        // the use key is down: a crosshair on a chest or a door would open it instead of raising the shield
        if (Crosshair.current() instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && AnchorSequence.isClickable(mc.level.getBlockState(b.getBlockPos()))) pitch = Math.min(pitch, -20);
        if (turn || pitch != mc.player.getXRot()) {
            // the shortest way round from where the camera is
            MouseSim.aim(yaw + Mth.wrapDegrees(wantYaw - yaw), pitch, profile(), false);
        }
    }

    /** The pitch from your eye to the middle of their body as you see it now. */
    private float pitchTo(Player p) {
        double dx = p.getX() - mc.player.getX(), dz = p.getZ() - mc.player.getZ();
        double dy = p.getBoundingBox().getCenter().y - mc.player.getEyeY();
        return ShieldMath.pitchTo(dy, Math.sqrt(dx * dx + dz * dz));
    }

    /**
     * Lets go of the use key (back to how the player holds it), the slot back unless {@code restoreSlot} is false (the
     * player picked their own), and the hands free.
     */
    private void lower(boolean restoreSlot) {
        if (pressedUse && mc.options != null) mc.options.keyUse.setDown(InputSim.heldPhysically(mc.options.keyUse));
        pressedUse = false;
        if (shielding && MouseSim.active() && !MouseSim.returning()) MouseSim.stop();
        if (restoreSlot && swapBack.get() && originalSlot >= 0 && ourSlot >= 0 && mc.player != null && mc.screen == null
                && InputSim.selectedSlot() == ourSlot) {
            InputSim.selectSlot(originalSlot);
        }
        shielding = false;
        InputLock.release(this);
        reset();
    }

    /**
     * Lowers the shield at once for Auto Pearl Catch, the moment its key is pressed: the use key goes back to how you
     * hold it and your slot comes back, so the catch starts from your own slot and puts you back on it after. True if a
     * shield of this module's was up (it stays in use until the game reads the released key this tick).
     */
    public static boolean yieldToCatch() {
        AutoShield m = instance;
        if (m == null || !m.shielding || mc.player == null) return false;
        m.lower(true);
        m.forget();
        return true;
    }

    private void reset() {
        shielding = false;
        pressedUse = false;
        waitingSince = -1;
        releaseWait = 0;
        pressedAt = -1;
        ourSlot = -1;
        originalSlot = -1;
        holdLeft = 0;
        gapTicks = 0;
        threatLastTick = false;
        anticipatedThreat = false;
        attacker = null;
        contactIn = -1;
    }

    private boolean usingShield() {
        return mc.player.isUsingItem() && mc.player.getUseItem().is(Items.SHIELD);
    }

    /**
     * Whether you are eating or drinking. The shield never stops these: raising it switches your slot, which throws the
     * rest of the food or potion away, and the meal is usually worth more than the shield.
     */
    private boolean eating() {
        ItemUseAnimation use = mc.player.getUseItem().getUseAnimation();
        return use == ItemUseAnimation.EAT || use == ItemUseAnimation.DRINK;
    }

    /**
     * Whether the use key does nothing with this in the main hand, so it falls through to the offhand shield: nothing,
     * a sword, a mace, a totem. An axe would strip a log under the crosshair, a spear charges, food is eaten.
     */
    private static boolean harmless(ItemStack s) {
        return s.isEmpty() || s.is(ItemTags.SWORDS) || s.is(Items.MACE) || s.is(Items.TOTEM_OF_UNDYING);
    }

    /** A hotbar slot whose right click does nothing, the held one first; -1 for none. */
    private int harmlessSlot() {
        int held = InputSim.selectedSlot();
        if (harmless(mc.player.getInventory().getItem(held))) return held;
        for (int i = 0; i < 9; i++) if (harmless(mc.player.getInventory().getItem(i))) return i;
        return -1;
    }

    /** The hotbar slot with a shield, the held one first; -1 for none. */
    private int slotOf() {
        if (mc.player.getMainHandItem().is(Items.SHIELD)) return InputSim.selectedSlot();
        for (int i = 0; i < 9; i++) if (mc.player.getInventory().getItem(i).is(Items.SHIELD)) return i;
        return -1;
    }

    private MouseSim.Profile profile() {
        MouseSim.Profile d = MouseSim.Profile.DEFAULT;
        return new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), d.ease(), d.curve(), 0f,
                d.overshootDeg(), d.overshootMin());
    }

    /** Your round trip in whole ticks, at most 10: measured where it can be, as a 4-tick guess before that. */
    private int pingTicks() {
        if (mc.getConnection() == null || mc.player == null) return 2;
        // measured from your own clicks where it can be: the tab list read 0 at a 240 ms round trip, and the shield
        // went up 5 ticks late. With nothing known, 4 ticks: raising a tick early slows you, a tick late takes the smash
        return Math.min(10, Math.max(0, dev.erebus.client.util.Ping.ticks(4)));
    }
}
