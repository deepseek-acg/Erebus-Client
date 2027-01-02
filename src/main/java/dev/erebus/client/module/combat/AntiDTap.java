package dev.erebus.client.module.combat;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.CursorLock;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.SlotGuard;
import dev.erebus.client.mixin.ContainerScreenAccess;
import dev.erebus.client.mixin.KeyMappingAccess;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.crystal.PlaceRules;
import dev.erebus.client.module.combat.dtap.TapHold;
import dev.erebus.client.module.combat.dtap.TapMath;
import dev.erebus.client.module.combat.pot.PotMath;
import dev.erebus.client.module.movement.AntiVoid;
import dev.erebus.client.module.movement.BlockClutch;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.setting.TextSetting;
import dev.erebus.client.util.ExplosionDamage;
import dev.erebus.client.util.Hovered;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Switches to a totem in your hotbar the moment an opponent is about to land a crystal on you, and back to your own
 * slot right after.
 *
 * <p>A totem of undying works in either hand, so this is a hotbar pick, not an offhand swap. The chosen slot is kept
 * stocked from your inventory (by opening it and pressing its hotbar key on a totem, with the cursor held where the
 * module put it), and when a crystal is about to go off the module picks that slot, holds it while the danger lasts,
 * and puts your slot back.
 *
 * <p>With a totem already in your offhand it still picks, for a blast that would pop you: the game spends the main
 * hand's totem first, so the offhand's is left for the second crystal of the double pop, which comes too soon after the
 * first for any refill. A blast that wouldn't pop you is left alone then, so your hand stays yours.
 *
 * <p>"About to" is two things. A crystal already standing near you that an opponent can hit is immediate: every tick
 * counts, so the switch is made at once. Before that, an opponent holding a crystal who can reach an obsidian or
 * bedrock base near you, and is looking at that base (a crystal placement needs the crosshair on it), is a warning:
 * the switch is made after a short Gaussian reaction time. The slot change leaves with the client's next tick, so a
 * place-and-hit in a single tick cannot be beaten by any client-side switch; the look at the base is what gives this
 * module its warning. Crystals you put down yourself (by hand or through Crystal Aura) are never counted as the
 * opponent's threat, so the module doesn't fight your own aura. It never fights you either: a slot you pick yourself
 * is left alone, and the swap back happens only while the slot is still the one it picked. It waits for other modules
 * unless Take over is on and the blast could kill you, and never takes the hands from Auto Totem or Auto Pot, whose
 * own survival actions finish first. If another module does take the hands for a moment, the slot is put back once
 * they let go and no crystal threat is left.
 */
public final class AntiDTap extends Module {
    /** A crystal blast reaches 12 blocks (power 6); a base farther than this can't hurt you. */
    private static final double BLAST_RADIUS = 12;
    /** How far around you bases are searched for. */
    private static final int SCAN_RADIUS = 6;
    /** Ticks between restocking attempts, so a failed swap isn't retried every tick. */
    private static final int STOCK_COOLDOWN = 20;

    /** A dangerous blast: how much it would do, and whether a crystal is already standing (rather than a base). */
    private record Threat(float damage, boolean placed) {
        static final Threat NONE = new Threat(0, false);

        boolean any() {
            return damage > 0;
        }
    }

    private enum Stock { IDLE, OPENING, MOVING, PRESS, CLOSING }

    // totem
    private final NumberSetting slotSetting;
    private final BoolSetting stock;
    // trigger
    private final NumberSetting dangerDamage;
    private final NumberSetting opponentReach;
    private final BoolSetting aimingOnly;
    private final BoolSetting takeOver;
    private final TextSetting ignoreNames;
    // timing
    private final RangeSetting react;
    private final RangeSetting holdAfter;
    // inventory
    private final RangeSetting openPause;
    private final NumberSetting cursorTime;
    private final RangeSetting closePause;

    private int ticks;
    private Threat threat = Threat.NONE;
    private String why;

    /** The slot this module switched from and the totem slot it picked, with the hold/restore step it is at. */
    private final TapHold hold = new TapHold();
    private int holdTicks;
    /** A predicted threat is being reacted to, and when that reaction is due (System.nanoTime). */
    private boolean reacting;
    private long reactAt;
    /** You picked a slot yourself during a threat: don't fight you for the rest of it. */
    private boolean yielded;

    // restocking, which works in an inventory screen
    private Stock stockPhase = Stock.IDLE;
    private int wait;
    private int stockIndex = -1;
    private boolean openedByUs;
    private double[] from, to, cursorBack;
    private int steps, step, pressTries, openTicks;
    private int stockPauseUntil;

    /** The world and body the saved slot belongs to: a respawn or another dimension is a new one. */
    private net.minecraft.client.multiplayer.ClientLevel seenLevel;
    private net.minecraft.client.player.LocalPlayer seenPlayer;

    // crystals this player put down (by hand or through Crystal Aura) are never the opponent's threat
    private final IntOpenHashSet seenCrystals = new IntOpenHashSet();
    private final IntOpenHashSet ownCrystals = new IntOpenHashSet();
    private final ArrayDeque<long[]> recentLooks = new ArrayDeque<>();
    private int crystalInHandTick = -100;

    // the second crystal of a double pop: after a pop, or a hit that one more like it would pop, it is expected until
    // this tick, whether or not anything shows it coming (TapMath.FOLLOW_UP_TICKS)
    private int followUntil = -1;
    private float lastHp = -1;
    private long seenPopAt;

    /** The one Anti D-Tap, for Auto Totem to fill its slot too. */
    private static AntiDTap instance;

    public AntiDTap() {
        super("Anti D-Tap",
                "Switches to a totem in your hotbar when a crystal is about to hurt you, which helps you "
                + "survive double taps. Restocks the slot when you aren't attacking.",
                Category.COMBAT);
        group("Totem");
        slotSetting = add(new NumberSetting("Totem slot", "The hotbar slot your totem goes in.", 9, 1, 9, 1));
        stock = add(new BoolSetting("Keep it stocked", "Refill the slot with a totem from your inventory when you "
                + "aren't attacking and have no good spot to crystal. Auto Totem also refills it along with your "
                + "offhand.", true));

        group("Trigger");
        dangerDamage = add(new NumberSetting("Danger damage", "How much damage a crystal has to deal before you "
                + "switch. Crystals that would kill you always count. With a totem in your offhand, only ones that "
                + "would pop it count.", 8, 1, 36, 0.5));
        opponentReach = add(new NumberSetting("Opponent reach", "How far from a crystal or base an opponent can still "
                + "use it.", 5, 3, 6.5, 0.1).unit(" blocks"));
        aimingOnly = add(new BoolSetting("Only when they aim at it", "Only count blocks your opponent is looking at. "
                + "Turning this off reacts earlier, but makes you hold the totem longer.",
                true));
        takeOver = add(new BoolSetting("Take over", "Take over from other modules when a crystal could kill you. "
                + "Never interrupts Auto Totem or Auto Pot.",
                true));
        ignoreNames = add(Friends.list(new TextSetting("Ignore names", "Player names that never count as a threat, "
                + "separated by commas.", "", 256).personal()));

        group("Timing");
        react = add(new RangeSetting("React", "How long it takes to react before switching. Crystals that are already "
                + "placed skip this.", 0, 50, 0, 300, 5).unit(" ms"));
        holdAfter = add(new RangeSetting("Switch back after", "How long to keep holding the totem after the danger is "
                + "gone. Helps against a second crystal.", 2, 6, 0, 20, 1)
                .unit(" ticks"));

        group("Inventory");
        openPause = add(new RangeSetting("Open pause", "Pause after opening the inventory before the cursor moves.", 30, 90, 0, 500, 5).unit(" ms"));
        cursorTime = add(new NumberSetting("Cursor time", "Time for the cursor to reach the totem, in milliseconds.", 80, 0, 400, 10).unit(" ms"));
        closePause = add(new RangeSetting("Close pause", "Pause after pressing the hotbar key before closing the inventory.", 40, 110, 0, 500, 5).unit(" ms"));
        advanced("Danger damage", "Opponent reach", "Switch back after", "Open pause", "Cursor time", "Close pause");
        instance = this;
    }

    @Override
    public String[] formerNames() {
        return new String[]{"Auto Double Hand"};
    }

    // =====================================================================================================
    // Lifecycle
    // =====================================================================================================

    @Override
    public String modernOnly() {
        return "1.8 servers have no totems of undying or end crystals.";
    }

    @Override
    protected void onEnable() {
        ticks = 0;
        threat = Threat.NONE;
        why = null;
        hold.clear();
        holdTicks = 0;
        reacting = false;
        reactAt = 0;
        yielded = false;
        seenCrystals.clear();
        ownCrystals.clear();
        recentLooks.clear();
        crystalInHandTick = -100;
        followUntil = -1;
        lastHp = -1;
        seenPopAt = dev.erebus.client.util.Pops.selfPopAt();
        stockPauseUntil = 0;
        resetStock();
        seenLevel = mc.level;
        seenPlayer = mc.player;
    }

    @Override
    protected void onDisable() {
        if (stockPhase != Stock.IDLE) {
            closeInventory();
            releaseStock();
        }
        // the player switched the module off: give the slot back if it is still the one this module picked
        if (hold.state() != TapHold.State.NONE && mc.player != null && !InputLock.heldByOther(this)
                && TapMath.mayRestore(hold.original(), hold.slot(), InputSim.selectedSlot())) {
            InputSim.returnSlot(hold.original());
        }
        forgetHold();
        // whatever path led here: no guard may outlive the module
        CursorLock.release(this);
        SlotGuard.release(this);
        InputLock.release(this);
        threat = Threat.NONE;
        why = null;
    }

    @Override
    public String suffix() {
        return mc.player == null ? null : why;
    }

    @Override
    public void onPreTick() {
        try {
            tick();
        } catch (Throwable t) {
            // one bad tick must not leave the hands (or the mouse) locked for the rest of the session
            resetStock();
            forgetHold();
            CursorLock.release(this);
            SlotGuard.release(this);
            InputLock.release(this);
            throw t;
        }
    }

    private void tick() {
        if (mc.player == null || mc.level == null) {
            clearSaved();
            return;
        }
        if (seenLevel != null && mc.level != seenLevel) {
            // another dimension: the old world's slot means nothing here
            clearSaved();
            seenLevel = mc.level;
            seenPlayer = mc.player;
            return;
        }
        seenLevel = mc.level;
        if (seenPlayer != null && mc.player != seenPlayer) {
            // a respawn in the same world: never put the old body's slot on the new one
            clearSaved();
            seenPlayer = mc.player;
            return;
        }
        seenPlayer = mc.player;
        ticks++;
        if (mc.player.isDeadOrDying() || mc.player.isSpectator()) {
            clearSaved();
            return;
        }

        trackCrystals();
        trackHits();
        threat = scan();
        why = null;

        if (stockPhase != Stock.IDLE) {
            if (threat.any() || AutoTotem.needsInventory()) {
                // never work in the inventory while a crystal could land, or keep your offhand waiting: close it now
                abortStock();
                if (mc.gui.screen() != null) return; // the player's own inventory: it has to close before a switch
                // an inventory this module opened is closed: go on to protect in the same tick
            } else {
                stockTick();
                return;
            }
        }
        if (hold.state() != TapHold.State.NONE) {
            boolean wasPending = hold.state() == TapHold.State.PENDING;
            holdTick();
            // a pending record that resolved this tick lets the rest of the tick run, as it did before
            if (!wasPending || hold.state() != TapHold.State.NONE) return;
        }
        if (threat.any()) {
            protect();
            return;
        }

        // nothing to do
        yielded = false;
        reacting = false;
        maybeStock();
    }

    /** No world, a new one, or a new body: close any work, drop saved slots without putting them anywhere. */
    private void clearSaved() {
        resetStock();
        forgetHold();
        CursorLock.release(this);
        SlotGuard.release(this);
        InputLock.release(this);
        threat = Threat.NONE;
        why = null;
        yielded = false;
        seenCrystals.clear();
        ownCrystals.clear();
        recentLooks.clear();
        crystalInHandTick = -100;
        followUntil = -1;
        lastHp = -1;
        seenPopAt = dev.erebus.client.util.Pops.selfPopAt();
    }

    private static double gauss() {
        return ThreadLocalRandom.current().nextGaussian();
    }

    /** A Gaussian time in a range, in whole ticks (at least one). */
    private static int ticksIn(RangeSetting range) {
        return Math.max(1, PotMath.ticks(Jitter.ms(PotMath.gaussianIn(range.low(), range.high(), gauss())),
                ThreadLocalRandom.current().nextDouble()));
    }

    // =====================================================================================================
    // Threat
    // =====================================================================================================

    /**
     * Notes crystals this player puts down, so the threat scan leaves them out: while a crystal is in hand, the block
     * being looked at is remembered; a crystal that then appears on that base is ours. Anti Crystal tracks its own
     * the same way, for the same reason.
     */
    private void trackCrystals() {
        Player p = mc.player;
        // a crystal is yours only when you actually used one: holding one while looking at a base is not a placement.
        // A click is a use, and so is the use key held down: the game repeats the use every 4 ticks while it is
        // (MC Minecraft.java:2016, rightClickDelay = 4 at :1689), with no click counted. Either hand places: the use
        // tries the main hand and then the offhand (MC Minecraft.java:1694), so an offhand crystal behind a sword is too.
        // Not while eating or blocking: that use went to the main hand, and the crystal stayed in the offhand.
        boolean used = ((KeyMappingAccess) mc.options.keyUse).erebus$clickCount() != 0 || mc.options.keyUse.isDown();
        boolean crystal = p.getMainHandItem().is(Items.END_CRYSTAL)
                || p.getOffhandItem().is(Items.END_CRYSTAL) && !p.isUsingItem();
        if (used && crystal) {
            crystalInHandTick = ticks;
            if (Crosshair.current() instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                    && PlaceRules.isBase(mc.level.getBlockState(b.getBlockPos()))
                    && mc.level.getBlockState(b.getBlockPos().above()).isAir()) {
                recentLooks.addLast(new long[]{b.getBlockPos().asLong(), ticks});
            }
        }
        while (!recentLooks.isEmpty() && ticks - recentLooks.peekFirst()[1] > 6) recentLooks.removeFirst();
        IntOpenHashSet alive = new IntOpenHashSet();
        for (EndCrystal c : mc.level.getEntitiesOfClass(EndCrystal.class, p.getBoundingBox().inflate(16), e -> !e.isRemoved())) {
            alive.add(c.getId());
            if (seenCrystals.add(c.getId()) && ticks - crystalInHandTick <= 6) {
                long base = BlockPos.containing(c.position()).below().asLong();
                for (var it = recentLooks.iterator(); it.hasNext(); ) {
                    long[] look = it.next();
                    if (look[0] == base) {
                        ownCrystals.add(c.getId());
                        it.remove(); // that placement is accounted for: a later crystal on this base isn't yours
                        break;
                    }
                }
            }
        }
        // entity ids can be reused once a crystal is gone: keep only the ones still standing, so an old id can't
        // hide an opponent's new crystal
        seenCrystals.retainAll(alive);
        ownCrystals.retainAll(alive);
    }

    /**
     * Opens the follow-up window on a pop of yours (the totem event the server sends), or on a hit that left you where
     * one more like it would pop you. Either way the next crystal comes when your hurt time is over, and a d-tap gives
     * no warning a switch could still beat.
     */
    private void trackHits() {
        Player me = mc.player;
        float hp = me.getHealth() + me.getAbsorptionAmount();
        long pop = dev.erebus.client.util.Pops.selfPopAt();
        if (pop != seenPopAt) {
            seenPopAt = pop;
            followUntil = ticks + TapMath.FOLLOW_UP_TICKS;
        } else if (lastHp >= 0 && hp < lastHp && TapMath.followUpOpens(lastHp - hp, hp)) {
            followUntil = ticks + TapMath.FOLLOW_UP_TICKS;
        }
        lastHp = hp;
    }

    /**
     * The follow-up of a double pop, as a threat: inside the window opened by {@link #trackHits}, while an opponent who
     * could land it is near (after a pop anyone in range; after a hit, one holding a crystal). Rated as the health you
     * have left, so it counts as a blast that could pop you, and as already standing: there is no time to react in.
     */
    private Threat followUp(List<Player> foes, float hp) {
        if (ticks > followUntil || foes.isEmpty()) return Threat.NONE;
        boolean popped = seenPopAt != 0 && System.currentTimeMillis() - seenPopAt <= TapMath.FOLLOW_UP_TICKS * 50L + 500;
        if (!popped) {
            boolean armed = false;
            for (Player p : foes) armed |= p.getMainHandItem().is(Items.END_CRYSTAL) || p.getOffhandItem().is(Items.END_CRYSTAL);
            if (!armed) return Threat.NONE;
        }
        return new Threat(Math.max(hp, 0.5f), true);
    }

    /**
     * The worst dangerous blast an opponent could land on you now: a crystal already standing that they can hit, or a
     * base they hold a crystal for and are looking at. {@link Threat#NONE} when there is nothing.
     */
    private Threat scan() {
        Player me = mc.player;
        if (me == null || mc.level == null || me.isCreative() || me.isSpectator() || me.isDeadOrDying()) return Threat.NONE;
        double reach = opponentReach.get();
        // a crystal can be up to a blast radius from you and still be hit from another reach beyond it (the extra
        // block covers feet-to-eye geometry between Targets' feet distance and the eye-based reach test)
        List<Player> foes = foes(BLAST_RADIUS + reach + 1);
        if (foes.isEmpty()) return Threat.NONE;
        ExplosionDamage.Reduction red = ExplosionDamage.reduction(me);
        float hp = me.getHealth() + me.getAbsorptionAmount();
        float threshold = dangerDamage.floatValue();
        // with a totem in the offhand only a blast that pops it is worth the main hand (TapMath.dangerous)
        boolean offhandTotem = me.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
        float least = TapMath.floor(hp, threshold, offhandTotem);

        // a crystal already standing: every tick counts, and there is no need to look for spots
        float worst = 0;
        for (EndCrystal c : mc.level.getEntitiesOfClass(EndCrystal.class, me.getBoundingBox().inflate(BLAST_RADIUS),
                e -> e.isAlive())) {
            if (ownCrystals.contains(c.getId())) continue; // a crystal you put down yourself is not the opponent's
            if (!reachedBy(foes, c.getBoundingBox(), reach)) continue; // nobody who could hit it
            float d = ExplosionDamage.damage(me, c.position(), ExplosionDamage.CRYSTAL_POWER, null, null, red);
            if (TapMath.dangerous(d, hp, threshold, offhandTotem)) worst = Math.max(worst, d);
        }
        if (worst > 0) return new Threat(worst, true);

        // a base they could put one on now; only worth walking while someone is holding a crystal to put there
        List<Player> armed = new ArrayList<>();
        for (Player p : foes) {
            if (p.getMainHandItem().is(Items.END_CRYSTAL) || p.getOffhandItem().is(Items.END_CRYSTAL)) armed.add(p);
        }
        if (armed.isEmpty()) return followUp(foes, hp);

        List<Entity> entities = null;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockPos feet = me.blockPosition();
        for (int dy = -4; dy <= 2; dy++) {
            for (int dx = -SCAN_RADIUS; dx <= SCAN_RADIUS; dx++) {
                for (int dz = -SCAN_RADIUS; dz <= SCAN_RADIUS; dz++) {
                    m.set(feet.getX() + dx, feet.getY() + dy, feet.getZ() + dz);
                    if (!PlaceRules.isBase(mc.level.getBlockState(m))) continue;
                    Vec3 center = new Vec3(m.getX() + 0.5, m.getY() + 1, m.getZ() + 0.5);
                    if (center.distanceToSqr(me.position()) > BLAST_RADIUS * BLAST_RADIUS) continue;
                    if (!mc.level.getBlockState(m.above()).isAir()) continue;
                    // a cheap upper bound first: full exposure is the most this crystal could ever do
                    if (ExplosionDamage.maxDamage(me, center, ExplosionDamage.CRYSTAL_POWER, red) < least) continue;
                    if (!reachedAndAimed(armed, m, reach)) continue;
                    if (entities == null) {
                        entities = mc.level.getEntities((Entity) null, me.getBoundingBox().inflate(SCAN_RADIUS + 4),
                                e -> !e.isSpectator() && !e.isRemoved());
                    }
                    if (!PlaceRules.crystalFits(mc.level, m, entities, null, List.of())) continue;
                    float d = ExplosionDamage.damage(me, center, ExplosionDamage.CRYSTAL_POWER, null, null, red);
                    if (TapMath.dangerous(d, hp, threshold, offhandTotem)) worst = Math.max(worst, d);
                }
            }
        }
        return worst > 0 ? new Threat(worst, false) : followUp(foes, hp);
    }

    private List<Player> foes(double range) {
        List<Player> out = new ArrayList<>();
        for (var found : Targets.find(range, false, true, false, ignoreNames.get()).list()) {
            if (found instanceof Player p) out.add(p);
        }
        return out;
    }

    /** Whether any of {@code armed} can reach this base, and (unless that's off) is looking at it. */
    private boolean reachedAndAimed(List<Player> armed, BlockPos base, double reach) {
        AABB box = new AABB(base);
        for (Player p : armed) {
            if (!reachedBy(p, box, reach)) continue;
            if (!aimingOnly.get() || aimingAt(p, base)) return true;
        }
        return false;
    }

    /** Whether any of {@code who} has {@code box} within {@code reach} of their eyes. */
    private static boolean reachedBy(List<Player> who, AABB box, double reach) {
        for (Player p : who) if (reachedBy(p, box, reach)) return true;
        return false;
    }

    private static boolean reachedBy(Player p, AABB box, double reach) {
        Vec3 eye = p.getEyePosition();
        double x = clamp(eye.x, box.minX, box.maxX);
        double y = clamp(eye.y, box.minY, box.maxY);
        double z = clamp(eye.z, box.minZ, box.maxZ);
        return eye.distanceToSqr(x, y, z) <= reach * reach;
    }

    /**
     * Whether the opponent's crosshair is on this block: a crystal can only be placed on a block they are looking at,
     * so this is the difference between "they could place one" and "they are placing one".
     */
    private boolean aimingAt(Player p, BlockPos base) {
        double range = p.blockInteractionRange() - 0.05;
        if (range <= 0) return false;
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.getViewVector(1f).scale(range));
        HitResult hit = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit instanceof BlockHitResult b && b.getBlockPos().equals(base);
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    /** Up to five GUI pixels off a slot's centre, drawn from a bell curve. */
    private static double wobble() {
        return clamp(gauss() * 2.5, -5, 5);
    }

    // =====================================================================================================
    // Picking the totem
    // =====================================================================================================

    /** Switches to the totem if everything still allows it, after the reaction time for a predicted threat. */
    private void protect() {
        Player me = mc.player;
        int slot = TapMath.hotbarIndex(slotSetting.intValue());
        float hp = me.getHealth() + me.getAbsorptionAmount();

        if (mc.gui.screen() != null) {
            why = "menu open";
            return;
        }
        if (Freecam.active() != null) {
            why = "freecam";
            return;
        }
        // An offhand totem is no reason to stay put: the main hand's totem pops first, so picking one keeps the offhand's
        // for the second crystal of a double pop. Waiting for the offhand to be used left the switch to the moment the
        // second crystal went down, and a d-tap hits it a tick or two later, before any switch reaches the server.
        // (The scan already counts only blasts that would pop you while the offhand holds one.)
        if (me.getMainHandItem().is(Items.TOTEM_OF_UNDYING)) {
            why = "totem held";
            return;
        }
        if (!me.getInventory().getItem(slot).is(Items.TOTEM_OF_UNDYING)) {
            why = "slot " + (slot + 1) + " empty";
            return;
        }
        if (yielded) {
            why = "you took the slot";
            return;
        }
        // eating or drinking is a decision too: don't cancel it for a threat that may pass. A crystal already
        // standing (or one that could kill) still gets the totem.
        if (!threat.placed && threat.damage() < hp && me.isUsingItem()) {
            why = "using an item";
            return;
        }
        if (!threat.placed) {
            if (!reacting) {
                reacting = true;
                reactAt = System.nanoTime() + (long) (Jitter.ms(PotMath.gaussianIn(react.low(), react.high(), gauss())) * 1e6);
            }
            if (System.nanoTime() < reactAt) {
                why = "reacting";
                return;
            }
        }
        // a press the game already has queued goes out with the item it was queued for: switch a tick later, whether
        // the crystal is already standing or still coming
        if (clickQueued()) {
            why = "reacting";
            return;
        }

        // the hands: a free set is claimed; one that could kill you may be taken from another module
        boolean lethal = threat.damage() >= hp;
        boolean taken = InputLock.heldByOther(this);
        if (taken) {
            Object holder = InputLock.holder();
            // Auto Totem's swap, Auto Pot's heal, Block Clutch's catch and Anti Void's throw are survival too, and
            // finish quickly: never take from them. So does a pearl catch, which takes you away from the crystal
            if (!lethal || !takeOver.get() || holder instanceof AutoTotem || holder instanceof AutoPot
                    || holder instanceof BlockClutch || holder instanceof AntiVoid || holder instanceof AutoPearlCatch) {
                why = "waiting: " + InputLock.holderName();
                return;
            }
            InputLock.take(this);
        } else if (!InputLock.tryClaim(this)) {
            why = "waiting";
            return;
        }

        // the last look before the press: the slot must still hold a totem and no screen may have opened
        if (mc.gui.screen() != null || !me.getInventory().getItem(slot).is(Items.TOTEM_OF_UNDYING)) {
            InputLock.release(this);
            why = mc.gui.screen() != null ? "menu open" : "slot " + (slot + 1) + " empty";
            return;
        }
        // The hotbar key is only queued here: in survival the game changes the slot later in this tick. Record the
        // hold now and let holdTick confirm it next tick; checking selectedSlot() here would always fail. The original
        // slot is read first because selectSlot's fallback (an unbound key) changes it at once.
        // Taken from another module, the slot in hand is the one it borrowed (Crystal Aura's crystal, say): going back
        // to that would leave you without the sword you had.
        int original = InputSim.slotToGiveBack(taken);
        InputSim.selectSlot(slot);
        hold.queueSwitch(original, slot);
        holdTicks = Math.max(0, Jitter.ticks(PotMath.gaussianIn(holdAfter.low(), holdAfter.high(), gauss())));
        reacting = false;
        yielded = false;
        why = "totem " + Math.round(threat.damage());
    }

    /** While the totem is in hand: keep it while the danger lasts, then put the player's slot back. */
    private void holdTick() {
        Player me = mc.player;
        if (InputLock.lost(this) && hold.shouldHoldLock()) {
            // another module took the hands (Auto Totem, Freecam): it owns them now, and this module doesn't fight it.
            // Your slot is still ours to put back once the hands are free and the danger has passed.
            hold.lost();
            why = "waiting: " + InputLock.holderName();
            return;
        }
        if (InputSim.selectedSlot() != hold.slot()) {
            // the player picked a slot: the hand is theirs, and what they held before means nothing now
            forgetHold();
            yielded = true;
            return;
        }
        if (hold.state() == TapHold.State.PENDING) {
            if (threat.any() && me.getInventory().getItem(hold.slot()).is(Items.TOTEM_OF_UNDYING)) {
                why = "totem held"; // still the slot that protects: leave the swap back for when the danger passes
                return;
            }
            // the danger is gone (or the totem is): put your slot back as soon as the hands allow it
            restoreHeld();
            return;
        }
        if (hold.state() == TapHold.State.SWITCHING) {
            if (!me.getInventory().getItem(hold.slot()).is(Items.TOTEM_OF_UNDYING)) {
                hold.release(); // it popped before the switch even landed
                restoreHeld();
                return;
            }
            hold.landed(); // the queued hotbar key applied: this is the hold now
        }
        if (hold.slot() != TapMath.hotbarIndex(slotSetting.intValue())) { // the Totem slot setting changed
            hold.release();
            why = "slot changed";
        } else if (!me.getInventory().getItem(hold.slot()).is(Items.TOTEM_OF_UNDYING)) {
            // it popped or was moved: the slot protects nothing now, so don't stay on it
            hold.release();
            why = "totem used";
        }
        if (hold.state() == TapHold.State.RELEASING) {
            restoreHeld();
            return;
        }
        if (threat.any()) {
            hold.calmOver(true, holdTicks);
            why = "totem " + Math.round(threat.damage());
            return;
        }
        if (hold.calmOver(false, holdTicks)) {
            hold.release();
            restoreHeld();
        } else {
            why = "totem";
        }
    }

    /**
     * Puts the player's slot back once no screen stands in the way, keeping the totem meanwhile. The hold owns the
     * hands while releasing; after a lost lock it claims them briefly just for the swap.
     */
    private void restoreHeld() {
        if (mc.player == null) {
            forgetHold();
            return;
        }
        if (mc.gui.screen() != null) {
            // the slot is still ours; the swap back waits for the screen to close
            why = hold.state() == TapHold.State.PENDING ? "menu open" : "totem";
            return;
        }
        if (!TapMath.mayRestore(hold.original(), hold.slot(), InputSim.selectedSlot())) {
            forgetHold(); // someone else's pick now: never switch it (the tick checks this first)
            return;
        }
        if (InputLock.heldByOther(this)) {
            why = "waiting: " + InputLock.holderName();
            return;
        }
        if (!hold.shouldHoldLock() && !InputLock.tryClaim(this)) return;
        InputSim.selectSlot(hold.original());
        forgetHold();
        why = null;
    }

    /** Drops the hold without touching the slot (a new body, a lost lock, a player pick, or the module being turned off). */
    private void forgetHold() {
        hold.clear();
        reacting = false;
        InputLock.release(this);
    }

    /** Whether a use or attack press is queued for this tick and not handled yet. */
    private static boolean clickQueued() {
        return InputSim.clickOrSlotQueued();
    }

    // =====================================================================================================
    // Restocking
    // =====================================================================================================

    /** The hotbar slot (0-8) that Keep it stocked wants a totem in right now, or -1. */
    static int slotToStock() {
        AntiDTap d = instance;
        if (d == null || !d.isEnabled() || !d.stock.get() || mc.player == null) return SpareTotem.NONE;
        int slot = TapMath.hotbarIndex(d.slotSetting.intValue());
        return mc.player.getInventory().getItem(slot).is(Items.TOTEM_OF_UNDYING) ? SpareTotem.NONE : slot;
    }

    /** Moves a totem into the chosen slot from the inventory when it's missing and that interrupts nothing. */
    private void maybeStock() {
        if (!stock.get() || mc.player == null || ticks < stockPauseUntil) return;
        int slot = TapMath.hotbarIndex(slotSetting.intValue());
        if (mc.player.getInventory().getItem(slot).is(Items.TOTEM_OF_UNDYING)) return;
        if (mc.player.isCreative() || mc.player.isDeadOrDying()) return;
        if (mc.player.isUsingItem() || mc.player.isHandsBusy()) return;
        if (Freecam.active() != null) return;
        if (mc.gui.screen() != null && !(mc.gui.screen() instanceof InventoryScreen)) return;
        if (mc.gui.screen() instanceof InventoryScreen && !mc.player.containerMenu.getCarried().isEmpty()) return;
        int source = findTotem(9, 36); // never steal from another hotbar slot or the offhand
        if (source < 0) {
            why = "no spare totem";
            return;
        }
        // Auto Totem opening the inventory for your offhand brings this one along
        if (AutoTotem.needsInventory() || !SpareTotem.mayRefill()) return;
        if (!InputLock.tryClaim(this)) return;
        startStock(source);
    }

    private void startStock(int index) {
        stockIndex = index;
        pressTries = 0;
        SlotGuard.take(this); // the player's number keys and clicks stay off the inventory while it's ours
        if (mc.gui.screen() instanceof InventoryScreen) { // already open (the player's): work in it and leave it open
            openedByUs = false;
            cursorBack = InputSim.cursorGui(); // their inventory, their cursor: put it back where they had it
            startMove();
            return;
        }
        if (!InputSim.click(mc.options.keyInventory)) {
            why = "bind inventory";
            releaseStock();
            return;
        }
        openedByUs = true;
        openTicks = 0;
        stockPhase = Stock.OPENING;
        wait = ticksIn(openPause);
    }

    private void stockTick() {
        why = "stocking";
        if (stockPhase == Stock.MOVING || stockPhase == Stock.PRESS) {
            if (!(mc.gui.screen() instanceof InventoryScreen)) {
                releaseStock();
                return;
            }
            if (!carriedEmpty()) { // something on the cursor: don't press on a slot with it
                abortStock();
                return;
            }
        }
        switch (stockPhase) {
            case OPENING -> {
                if (mc.gui.screen() instanceof InventoryScreen) {
                    if (--wait > 0) return;
                    startMove();
                } else if (mc.gui.screen() != null || ++openTicks > 10) { // it never opened, or something else did
                    releaseStock();
                }
            }
            case MOVING -> {
                step++;
                double t = Math.min(1, (double) step / steps);
                double e = t * t * (3 - 2 * t); // eased, like a hand
                double wob = t < 1 ? 1.2 : 0;
                InputSim.moveCursorGui(from[0] + (to[0] - from[0]) * e + gauss() * wob,
                        from[1] + (to[1] - from[1]) * e + gauss() * wob);
                if (step >= steps) stockPhase = Stock.PRESS; // the screen picks up the hovered slot on its next frame
            }
            case PRESS -> pressStock();
            case CLOSING -> {
                if (!(mc.gui.screen() instanceof InventoryScreen)) { // closed by the player
                    releaseStock();
                    return;
                }
                if (--wait > 0) return;
                closeInventory();
                releaseStock(); // the player's own inventory is left open, where they had it
            }
        }
    }

    private void startMove() {
        double[] at = slotCenter(stockIndex);
        if (at == null) {
            abortStock();
            return;
        }
        CursorLock.take(this); // from here to the press the cursor is ours: the player's mouse can't drag it off
        from = InputSim.cursorGui();
        // somewhere on the slot, not always its exact centre
        to = new double[]{at[0] + wobble(), at[1] + wobble()};
        steps = Math.max(1, PotMath.ticks(Jitter.ms(cursorTime.get()), ThreadLocalRandom.current().nextDouble()));
        step = 0;
        stockPhase = Stock.MOVING;
    }

    private void pressStock() {
        var screen = (InventoryScreen) mc.gui.screen();
        Slot hovered = Hovered.slot(screen);
        // the slot has to still be the one picked, and still hold a totem: the server can move items, and pressing
        // on whatever is there now would swap the wrong item into the hotbar
        if (hovered == null || hovered.container != mc.player.getInventory() || hovered.getContainerSlot() != stockIndex
                || !hovered.getItem().is(Items.TOTEM_OF_UNDYING)) {
            if (++pressTries > 3) { // can't get onto it: give up for now
                abortStock();
                return;
            }
            double[] at = slotCenter(stockIndex);
            if (at != null) InputSim.moveCursorGui(at[0], at[1]);
            return;
        }
        if (!InputSim.pressInScreen(mc.options.keyHotbarSlots[TapMath.hotbarIndex(slotSetting.intValue())])) {
            why = "bind hotbar keys";
            abortStock();
            return;
        }
        stockPhase = Stock.CLOSING;
        wait = ticksIn(closePause);
    }

    /** The cursor and the slot keys are done with; a number key the player pressed meanwhile is picked now. */
    private void releaseStock() {
        if (cursorBack != null && mc.player != null && mc.gui.screen() instanceof AbstractContainerScreen<?>) {
            InputSim.moveCursorGui(cursorBack[0], cursorBack[1]);
        }
        CursorLock.release(this);
        int pick = SlotGuard.release(this);
        if (pick >= 0 && mc.player != null && mc.gui.screen() == null) InputSim.selectSlot(pick);
        InputLock.release(this);
        resetStock();
        stockPauseUntil = ticks + STOCK_COOLDOWN;
    }

    /** Closes an inventory this module opened; the player's own stays open. */
    private void closeInventory() {
        if (!openedByUs || !(mc.gui.screen() instanceof InventoryScreen)) return;
        InputSim.closeScreen();
        KeyMapping.setAll(); // a screen lets go of every key: pick up the ones still held
    }

    /**
     * Stops mid-sequence without pressing: close an inventory we opened straight away, then release everything. A
     * threat is exactly when this module is needed, so it never waits out a close pause or leaves the close half done.
     */
    private void abortStock() {
        closeInventory();
        releaseStock(); // the player's own inventory is left open, theirs to close
    }

    private void resetStock() {
        stockPhase = Stock.IDLE;
        stockIndex = -1;
        openedByUs = false;
        cursorBack = null;
        from = to = null;
        steps = step = pressTries = openTicks = 0;
        wait = 0;
    }

    private boolean carriedEmpty() {
        return mc.player.containerMenu.getCarried().isEmpty();
    }

    /** Screen position (GUI coordinates) of the middle of the slot holding inventory index {@code index}, or null. */
    private double[] slotCenter(int index) {
        if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) return null;
        var acc = (ContainerScreenAccess) screen;
        for (Slot s : screen.getMenu().slots) {
            if (s.container == mc.player.getInventory() && s.getContainerSlot() == index) {
                return new double[]{acc.erebus$leftPos() + s.x + 8, acc.erebus$topPos() + s.y + 8};
            }
        }
        return null;
    }

    /** Inventory index of a totem in [from, to), or -1. */
    private int findTotem(int from, int to) {
        for (int i = from; i < to; i++) if (mc.player.getInventory().getItem(i).is(Items.TOTEM_OF_UNDYING)) return i;
        return -1;
    }
}
