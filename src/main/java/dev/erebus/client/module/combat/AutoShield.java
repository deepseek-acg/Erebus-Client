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
 * for the shield's 5-tick raise and your ping, and the camera looks at them for as long as the shield is up for them.
 * Once the threat is over it lets go after a short random wait.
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
 * <p>Your own input wins over it. Switching slots yourself (a number key or the scroll wheel) or pressing attack makes
 * it stand down for a moment: the shield comes down and stays down, so the pearl you reached for is yours to use and
 * your hit goes out (the game throws away attack clicks while an item is in use, so a click made with the shield up is
 * held over the tick the shield comes down and given back on the next). While Auto Mace has a smash of yours coming,
 * it stays down too: a raised shield would hold the use key through your own hit.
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
    /** The player's attack clicks taken off the tick the shield came down, to give back on the next one. */
    private int heldClicks;

    public AutoShield() {
        super("Auto Shield", "Raises your shield before a mace smash or an elytra mace dive lands on you: it follows the "
                + "players above you, counts their fall the way the server does, and puts the shield up early enough for "
                + "its 5-tick raise and your ping, looking at them while it is up so the shield faces them when they swing. "
                + "Real use key, hotbar keys and mouse movement only.", Category.COMBAT);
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
                + "random time in this range.", 3, 8, 0, 40, 1).unit(" ticks"));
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
        interrupt = add(new BoolSetting("Interrupt items", "Stop eating, drinking or drawing a bow for the shield. Off: "
                + "something you're using is left alone.", true));
        swapBack = add(new BoolSetting("Swap back", "Go back to the slot you had once the shield is down.", true));
        yieldToSwaps = add(new BoolSetting("Stand down on swap", "When you switch slots yourself, with a number key or the "
                + "scroll wheel, lower the shield and keep it down for a moment: you're reaching for a pearl, a wind charge "
                + "or a weapon, and the shield would take the slot back or hold your right click.", true));
        yieldToHits = add(new BoolSetting("Stand down on hit", "When you press attack yourself, lower the shield and keep "
                + "it down for a moment: with a shield up the game throws your clicks away. A click made with the shield up "
                + "goes out a tick later, once it is down. Clicks from modules don't count.", true));
        standDown = add(new NumberSetting("Stand down for", "How long it stays down after you switch slots or press attack. "
                + "Doing either again starts it over.", 30, 5, 100, 1).unit(" ticks")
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
        reset();
        seenSlots = PlayerActs.slots();
        seenAttacks = PlayerActs.attacks();
        standDownLeft = 0;
        heldClicks = 0;
    }

    @Override
    protected void onDisable() {
        lower(true);
        falls.clear();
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
            reset();
            return;
        }
        giveClicksBack();
        trackFalls();
        if (standingDown()) return;
        if (yieldToSmash.get() && AutoMace.smashComing()) {
            if (shielding) lower(true);
            forget();
            why = "your smash";
            return;
        }
        Threat t = threat();
        if (t != null) {
            attacker = t.who;
            coverYaw = t.coverYaw;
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
     * Whether the player has just acted by hand: switched slots, or pressed attack. Then the shield comes down and stays
     * down for Stand down for ticks. After a switch it comes down where it is (a swap back would undo their pick); after
     * a hit the slot goes back to theirs, and the clicks the game would throw away this tick (the shield is still in use
     * when it reads them) are held for the next.
     */
    private boolean standingDown() {
        int slots = PlayerActs.slots(), attacks = PlayerActs.attacks();
        boolean switched = slots != seenSlots && yieldToSwaps.get();
        boolean hit = attacks != seenAttacks && yieldToHits.get();
        seenSlots = slots;
        seenAttacks = attacks;
        if (switched || hit) {
            standDownLeft = standDown.intValue();
            if (shielding) {
                if (hit && usingShield()) holdClicks();
                lower(!switched);
            }
        }
        if (standDownLeft <= 0) return false;
        standDownLeft--;
        forget(); // a dive still coming once this runs out is picked up fresh, with the lead it needs then
        why = standDownLeft > 0 ? "stood down" : null;
        return true;
    }

    /** Drops the dive being followed, so the next one is taken up fresh. */
    private void forget() {
        threatLastTick = false;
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
    private record Threat(Player who, int tick, float coverYaw) {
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
        }
        falls.clear();
        falls.putAll(seen);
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
            if (p == mc.player || !p.isAlive() || p.isSpectator() || p.isCreative() || TriggerBot.spared(p)) continue;
            Double fall = falls.get(p.getId());
            if (fall == null || standing(p)) continue;
            boolean mace = p.getMainHandItem().is(Items.MACE);
            boolean gliding = p.isFallFlying();
            boolean watched = gliding ? gliders.get() || mace : mace || anyFaller.get();
            // a Lunge spear in hand is looked at whatever Any faller says: the mace for the hit comes after the jab
            boolean lunger = !gliding && fastApproach.get() && lungeLevel(p.getMainHandItem()) > 0;
            if (!watched && !lunger) continue;
            double[] eye = {p.getX(), p.getEyeY(), p.getZ()};
            double[] v = {p.getX() - p.xo, p.getY() - p.yo, p.getZ() - p.zo};
            ShieldMath.Contact c = watched ? smash(ShieldMath.contact(eye, v, gliding, fall, box, mv, ShieldMath.REACH,
                    HORIZON, this::groundBelow), gliding, mace, lead) : null;
            if (c == null && fastApproach.get()) c = fastApproach(p, eye, v, gliding, mace, fall, box, mv, lead);
            if (c != null && (best == null || c.tick() < best.tick)) best = new Threat(p, c.tick(), c.coverYaw());
        }
        return best;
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
            return smash(ShieldMath.contact(eye, ShieldMath.glideAt(eye, v, me), true, fall, box, mv, ShieldMath.REACH,
                    HORIZON, this::groundBelow), true, mace, lead);
        }
        // a lunge can't be made gliding, in water or riding (the enchantment's own conditions)
        if (p.isInWater() || p.isPassenger()) return null;
        int level = lungeLevel(p.getMainHandItem());
        if (level <= 0 || ShieldMath.offAngle(p.getYRot(), me[0] - eye[0], me[2] - eye[2]) > LUNGE_FACING) return null;
        // they swap to the mace for the hit, so it is held to a mace's smash fall whatever is in their hand now
        return smash(ShieldMath.contact(eye, ShieldMath.lunge(eye, v, me, level), false, fall, box, mv, ShieldMath.REACH,
                HORIZON, this::groundBelow), false, true, lead);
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
        if (mc.player.isUsingItem() && !usingShield() && !interrupt.get()) {
            why = "using an item";
            return false;
        }
        return true;
    }

    /** Picks the hands for the shield and claims them; false when there's no shield to raise. */
    private boolean raise() {
        int slot;
        if (mc.player.getOffhandItem().is(Items.SHIELD)) {
            // the use key goes to the main hand first: it has to hold something a right click does nothing with
            slot = harmless(mc.player.getMainHandItem()) ? InputSim.selectedSlot() : harmlessSlot();
            if (slot < 0) {
                why = "nothing harmless in hand";
                return false;
            }
        } else {
            slot = useHotbarShield.get() ? slotOf() : -1; // the shield itself in the main hand
            if (slot < 0) {
                why = "no shield";
                return false;
            }
        }
        if (!InputLock.tryClaim(this)) {
            why = InputLock.holderName() + " has the hands";
            return false;
        }
        if (InputSim.selectedSlot() != slot) {
            if (originalSlot < 0) originalSlot = InputSim.selectedSlot();
            InputSim.selectSlot(slot);
            ourSlot = slot;
        }
        shielding = true;
        why = null;
        return true;
    }

    /**
     * Keeps the use key down and, while someone is coming, the camera on them: the yaw on the middle of their hit window,
     * re-aimed every tick so the shield follows them and a pull on the mouse doesn't take it off them, and the pitch up at
     * them.
     */
    private void hold() {
        if (!mc.options.keyUse.isDown()) {
            mc.options.keyUse.setDown(true);
            pressedUse = true;
        }
        float yaw = mc.player.getYRot();
        float pitch = mc.player.getXRot();
        boolean turn = faceAttacker.get() && attacker != null && contactIn >= 0;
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

    private void reset() {
        shielding = false;
        pressedUse = false;
        ourSlot = -1;
        originalSlot = -1;
        holdLeft = 0;
        threatLastTick = false;
        attacker = null;
        contactIn = -1;
    }

    private boolean usingShield() {
        return mc.player.isUsingItem() && mc.player.getUseItem().is(Items.SHIELD);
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

    /** The tab list's ping in whole ticks, at most 10. */
    private int pingTicks() {
        if (mc.getConnection() == null || mc.player == null) return 2;
        var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? 2 : Math.min(10, Math.max(0, Math.round(info.getLatency() / 50f)));
    }
}
