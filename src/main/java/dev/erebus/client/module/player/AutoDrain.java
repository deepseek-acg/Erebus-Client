package dev.erebus.client.module.player;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.AutoPot;
import dev.erebus.client.module.combat.pot.PotMath;
import dev.erebus.client.module.player.drain.DrainRules;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.util.Ping;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Scoops up lava and water that shows up near you, like a bucket someone empties on you, with an empty bucket from the
 * hotbar. It looks at the blocks around you every tick, so a source that wasn't there the tick before is a newcomer;
 * one that only came into view as you walked up was there all along. Your own buckets are left alone.
 *
 * <p>Real input only: the camera turns to the source, the number key picks the bucket and the use key is clicked.
 */
public final class AutoDrain extends Module {
    /** Ticks the turn to a source may take before it is given up. */
    private static final int AIM_TICKS = 20;
    /** Clicks on one source before it is left where it is. */
    private static final int MAX_CLICKS = 3;
    /** Ticks past the ping in which a scooped source may still show as there. */
    private static final int ANSWER_SLACK = 5;
    /** Ticks after you empty a bucket yourself in which a new source of it is yours. */
    private static final int OWN_TICKS = 40;
    /** Ticks a source it couldn't scoop isn't tried again. */
    private static final int FAILED_TICKS = 100;
    /** Milliseconds past its reaction a source may still wait for the hands before it is let go. */
    private static final long STALE_MS = 2000;
    private static final float EASE = 16f;
    /** Degrees of your own mouse movement after the scoop that mean you took the view over: no look back then. */
    private static final double TAKEN_OVER_DEG = 8;

    private enum Phase { IDLE, AIM, CONFIRM, AFTER }

    private final BoolSetting lava;
    private final BoolSetting water;
    private final NumberSetting range;
    private final NumberSetting chance;
    private final RangeSetting reaction;
    private final BoolSetting onlyNew;
    private final BoolSetting ignoreOwn;
    private final RangeSetting turnSpeed;
    private final BoolSetting lookBack;
    private final BoolSetting swapBack;
    private final RangeSetting swapBackAfter;

    private Phase phase = Phase.IDLE;
    private int ticks;
    /** Sources waiting for their reaction to pass, by place, with when they are due. */
    private final Map<Long, Long> due = new HashMap<>();
    /** Sources it isn't going for: a roll of the chance missed, or it is yours. Forgotten once they are gone. */
    private final Set<Long> passed = new HashSet<>();
    /** Sources it couldn't scoop, until this tick of the player. */
    private final Map<Long, Integer> failed = new HashMap<>();
    /** The sources of the last scan, and the blocks it looked at (inclusive), or none when the scan wasn't whole. */
    private Set<Long> lastSources = new HashSet<>();
    private int[] lastBox;
    private ClientLevel lastLevel;
    /** Buckets in the inventory last tick: water, lava, empty. */
    private int[] buckets = new int[3];
    private int ownWaterUntil, ownLavaUntil;
    private BlockPos target;
    private int slot = -1, originalSlot = -1;
    private int clicks, clickedAt;
    private long swapAt;
    /** Whether the slot in hand is one it picked, whether the click keys are held up, and whether it turned you. */
    private boolean slotOurs, clicksHeld, turned;
    private float startYaw, startPitch;
    private String why;

    public AutoDrain() {
        super("Auto Drain", "Scoops up lava and water that appears near you with an empty bucket from your hotbar.",
                Category.PLAYER);
        group("Liquids");
        lava = add(new BoolSetting("Lava", "Scoop up lava.", true));
        water = add(new BoolSetting("Water", "Scoop up water.", true));

        group("When");
        range = add(new NumberSetting("Reaction range", "How close to you liquid has to show up for it to react, "
                + "counted from your body. It also has to be within reach of the bucket.", 3.5, 1, 6, 0.5)
                .unit(" blocks"));
        chance = add(new NumberSetting("Chance", "How often it reacts to new liquid. Each source is rolled once.",
                90, 0, 100, 5).unit("%"));
        reaction = add(new RangeSetting("Reaction", "How long after the liquid shows up it starts to turn. Each time "
                + "is random in this range.", 150, 250, 0, 1000, 10).unit(" ms"));
        onlyNew = add(new BoolSetting("Only new liquid", "Only liquid that shows up while you are near, like a "
                + "bucket someone empties. Off: also lakes and pools around you.", true));
        ignoreOwn = add(new BoolSetting("Ignore your own", "Leave liquid you emptied yourself, including a bucket "
                + "another module used for you.", true));

        group("Camera");
        turnSpeed = add(new RangeSetting("Turn speed", "How fast the camera turns, in degrees per second.",
                600, 900, 100, 1500, 10).unit("°/s"));
        lookBack = add(new BoolSetting("Look back", "Turn back to where you were looking afterwards.", true));
        swapBack = add(new BoolSetting("Swap back", "Switch back to the item you held afterwards.", true));
        swapBackAfter = add(new RangeSetting("Swap back after", "How long after the last scoop it switches back. Each "
                + "time is random in this range.", 50, 150, 0, 500, 10).unit(" ms").visibleWhen(swapBack::get));
        advanced("Only new liquid", "Ignore your own", "Swap back after");
    }

    @Override
    public String suffix() {
        return why;
    }

    @Override
    protected void onEnable() {
        forget();
    }

    @Override
    protected void onDisable() {
        release(true);
        forget();
    }

    private void forget() {
        phase = Phase.IDLE;
        due.clear();
        passed.clear();
        failed.clear();
        lastSources = new HashSet<>();
        lastBox = null;
        lastLevel = null;
        buckets = new int[3];
        ownWaterUntil = ownLavaUntil = 0;
        target = null;
        why = null;
    }

    @Override
    public void onPreTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || p.isDeadOrDying()) {
            release(false);
            forget();
            return;
        }
        if (mc.level != lastLevel) { // a new world or dimension: nothing seen before counts
            forget();
            lastLevel = mc.level;
        }
        noteOwnBuckets(p);
        scan(p);
        ticks++;
        boolean hands = phase != Phase.IDLE;
        if (hands && (mc.gui.screen() != null || Freecam.active() != null || InputLock.lost(this))) {
            release(false);
            enter(Phase.IDLE);
            return;
        }
        switch (phase) {
            case IDLE -> idle(p);
            case AIM -> aim(p);
            case CONFIRM -> confirm(p);
            case AFTER -> after();
        }
    }

    private void enter(Phase next) {
        phase = next;
        ticks = 0;
    }

    // ------------------------------------------------------------------------------------------------ seeing

    /** Marks the next few ticks as yours for a liquid whose bucket you just emptied. */
    private void noteOwnBuckets(LocalPlayer p) {
        int[] now = {count(p, Items.WATER_BUCKET), count(p, Items.LAVA_BUCKET), count(p, Items.BUCKET)};
        if (DrainRules.emptied(buckets[0], now[0], buckets[2], now[2])) ownWaterUntil = p.tickCount + OWN_TICKS;
        if (DrainRules.emptied(buckets[1], now[1], buckets[2], now[2])) ownLavaUntil = p.tickCount + OWN_TICKS;
        buckets = now;
    }

    /** Looks at every block within the reaction range for sources, and queues the new ones it goes for. */
    private void scan(LocalPlayer p) {
        AABB body = p.getBoundingBox();
        double r = range.get();
        int[] box = {Mth.floor(body.minX - r), Mth.floor(body.minY - r), Mth.floor(body.minZ - r),
                Mth.floor(body.maxX + r), Mth.floor(body.maxY + r), Mth.floor(body.maxZ + r)};
        // in a chunk that hasn't arrived nothing is seen, so whatever it holds would look new once it does
        boolean whole = loaded(box[0], box[2]) && loaded(box[3], box[2]) && loaded(box[0], box[5])
                && loaded(box[3], box[5]);
        Set<Long> sources = new HashSet<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        long now = System.currentTimeMillis();
        for (int x = box[0]; x <= box[3]; x++) {
            for (int z = box[2]; z <= box[5]; z++) {
                for (int y = box[1]; y <= box[4]; y++) {
                    pos.set(x, y, z);
                    FluidState f = mc.level.getFluidState(pos);
                    boolean isLava = f.is(FluidTags.LAVA);
                    if (!f.isSource() || !isLava && !f.is(FluidTags.WATER)) continue;
                    long key = pos.asLong();
                    sources.add(key);
                    if (due.containsKey(key) || passed.contains(key) || failed.containsKey(key)) continue;
                    boolean seen = lastBox != null && x >= lastBox[0] && x <= lastBox[3] && y >= lastBox[1]
                            && y <= lastBox[4] && z >= lastBox[2] && z <= lastBox[5];
                    boolean fresh = DrainRules.appeared(seen, lastSources.contains(key), true);
                    if (onlyNew.get() ? !fresh : !whole) continue;
                    if (!(isLava ? lava.get() : water.get()) || distance(body, pos) > r) continue;
                    consider(p, pos.immutable(), key, isLava, fresh, now);
                }
            }
        }
        due.keySet().retainAll(sources);
        passed.retainAll(sources);
        failed.values().removeIf(until -> until <= p.tickCount);
        lastSources = sources;
        lastBox = whole ? box : null;
    }

    /** Rolls once for a source it could go for, and queues it when it does. */
    private void consider(LocalPlayer p, BlockPos pos, long key, boolean isLava, boolean fresh, long now) {
        boolean own = fresh && ignoreOwn.get() && p.tickCount <= (isLava ? ownLavaUntil : ownWaterUntil)
                || dev.erebus.client.module.combat.trap.OwnLiquid.has(pos); // Auto Lava's or Anti Fire's to pick up
        if (own || DrainRules.regrows(!isLava, sourcesBeside(pos), held(pos))
                || !DrainRules.passes(ThreadLocalRandom.current().nextDouble(), chance.get())) {
            passed.add(key);
            return;
        }
        due.put(key, now + Math.round(gaussMs(reaction)));
    }

    private static boolean loaded(int x, int z) {
        return mc.level.hasChunk(x >> 4, z >> 4);
    }

    private static int sourcesBeside(BlockPos pos) {
        int n = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            FluidState f = mc.level.getFluidState(pos.relative(d));
            if (f.isSource() && f.is(FluidTags.WATER)) n++;
        }
        return n;
    }

    /** Whether the block under a source holds water up: a solid top, or a water source itself. */
    private static boolean held(BlockPos pos) {
        BlockPos below = pos.below();
        FluidState f = mc.level.getFluidState(below);
        return mc.level.getBlockState(below).isFaceSturdy(mc.level, below, Direction.UP)
                || f.isSource() && f.is(FluidTags.WATER);
    }

    /** How far a block's middle is from your body, 0 when it is inside it. */
    private static double distance(AABB body, BlockPos pos) {
        Vec3 c = Vec3.atCenterOf(pos);
        double dx = Math.max(0, Math.max(body.minX - c.x, c.x - body.maxX));
        double dy = Math.max(0, Math.max(body.minY - c.y, c.y - body.maxY));
        double dz = Math.max(0, Math.max(body.minZ - c.z, c.z - body.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // ------------------------------------------------------------------------------------------------ scooping

    private void idle(LocalPlayer p) {
        why = null;
        BlockPos next = next(p);
        if (next == null) return;
        if (!mc.gameMode.getPlayerMode().isSurvival() || mc.gui.screen() != null || Freecam.active() != null) return;
        int bucket = slotOf(p, Items.BUCKET);
        if (bucket < 0) {
            why = "no bucket";
            return;
        }
        if (p.isUsingItem()) { // eating or blocking: yours to finish
            why = "item in use";
            return;
        }
        if (!InputLock.tryClaim(this)) {
            why = "hands busy";
            return;
        }
        slot = bucket;
        slotOurs = false;
        originalSlot = InputSim.playerSlot();
        if (!MouseSim.returningFor(this)) { // else your own view is still the one before the last turn
            startYaw = p.getYRot();
            startPitch = p.getXRot();
        }
        go(p, next);
    }

    /** The due source to scoop next: lava before water, then the nearest. Null for none. */
    private BlockPos next(LocalPlayer p) {
        long now = System.currentTimeMillis();
        due.values().removeIf(at -> now - at > STALE_MS); // waited too long for the hands to still be a reaction
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (Map.Entry<Long, Long> e : due.entrySet()) {
            if (e.getValue() > now) continue;
            BlockPos pos = BlockPos.of(e.getKey());
            if (!inReach(p, pos)) continue;
            boolean isLava = mc.level.getFluidState(pos).is(FluidTags.LAVA);
            double score = p.getEyePosition().distanceTo(Vec3.atCenterOf(pos)) - (isLava ? 100 : 0);
            if (score < bestScore) {
                bestScore = score;
                best = pos;
            }
        }
        return best;
    }

    private void go(LocalPlayer p, BlockPos to) {
        target = to;
        due.remove(to.asLong());
        clicks = 0;
        clickedAt = -AIM_TICKS;
        enter(Phase.AIM);
        aim(p);
    }

    /** Turns to the source, and clicks the bucket once the view as it is would scoop it. */
    private void aim(LocalPlayer p) {
        why = "draining";
        if (!isSource(target) || !inReach(p, target) || ticks > AIM_TICKS
                || !p.getInventory().getItem(slot).is(Items.BUCKET)) {
            failed.put(target.asLong(), p.tickCount + FAILED_TICKS);
            moveOn(p);
            return;
        }
        holdClicks();
        BlockHitResult ray = ray(p, p.getYRot(), p.getXRot());
        if (ray.getType() == HitResult.Type.BLOCK && ray.getBlockPos().equals(target) && free(p)) {
            pick();
            if (!InputSim.use()) return;
            clicks++;
            clickedAt = ticks;
            enter(Phase.CONFIRM);
            return;
        }
        Vec3 to = Vec3.atCenterOf(target).subtract(p.getEyePosition());
        double flat = Math.hypot(to.x, to.z);
        float yaw = flat < 0.2 ? p.getYRot() : (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        float pitch = (float) Math.toDegrees(-Math.atan2(to.y, flat));
        MouseSim.aim(p.getYRot() + Mth.wrapDegrees(yaw - p.getYRot()), pitch, profile(), true);
        turned = true;
    }

    /** Waits for the server to take the scoop, and clicks again when it didn't. */
    private void confirm(LocalPlayer p) {
        if (!isSource(target)) {
            moveOn(p);
            return;
        }
        if (ticks <= Ping.ticks(2) + ANSWER_SLACK) return;
        if (clicks >= MAX_CLICKS) {
            failed.put(target.asLong(), p.tickCount + FAILED_TICKS);
            moveOn(p);
            return;
        }
        phase = Phase.AIM; // the same turn goes on, with its tick count
        ticks = 0;
    }

    /** Goes for the next due source while there is an empty bucket, else gives everything back after a moment. */
    private void moveOn(LocalPlayer p) {
        target = null;
        BlockPos next = next(p);
        int bucket = slotOf(p, Items.BUCKET);
        if (next != null && bucket >= 0) {
            slot = bucket;
            go(p, next);
            return;
        }
        swapAt = System.currentTimeMillis() + Math.round(gaussMs(swapBackAfter));
        enter(Phase.AFTER);
    }

    private void after() {
        why = null;
        if (System.currentTimeMillis() < swapAt) return;
        release(true);
        enter(Phase.IDLE);
    }

    // ------------------------------------------------------------------------------------------------ hands

    private boolean isSource(BlockPos pos) {
        FluidState f = mc.level.getFluidState(pos);
        return f.isSource() && (f.is(FluidTags.LAVA) || f.is(FluidTags.WATER));
    }

    private static boolean inReach(LocalPlayer p, BlockPos pos) {
        return p.getEyePosition().distanceTo(Vec3.atCenterOf(pos)) <= p.blockInteractionRange();
    }

    /** What a use click with this view meets, by the ray a bucket makes: block outlines and sources, no entities. */
    private static BlockHitResult ray(LocalPlayer p, float yaw, float pitch) {
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.calculateViewVector(pitch, yaw).scale(p.blockInteractionRange()));
        return mc.level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, p));
    }

    /** Whether the game takes a use click this tick: it drops them while you use an item or break a block. */
    private static boolean free(LocalPlayer p) {
        return !p.isUsingItem() && !mc.gameMode.isDestroying()
                && !(Crosshair.current() instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && AutoPot.clickable(mc.level.getBlockState(b.getBlockPos())));
    }

    /** Picks the bucket. The game reads the number key before the use key, so both go out on one tick. */
    private void pick() {
        if (InputSim.selectedSlot() == slot) return;
        InputSim.selectSlot(slot);
        slotOurs = true;
    }

    /** Your use and attack keys stay up until the click: held, one would click early and the other blocks clicks. */
    private void holdClicks() {
        clicksHeld = true;
        for (KeyMapping k : new KeyMapping[]{mc.options.keyUse, mc.options.keyAttack}) {
            k.setDown(false);
            while (k.consumeClick()) ;
        }
    }

    /** Gives keys, slot, view and hands back; without {@code smoothly} only what can go back at once. */
    private void release(boolean smoothly) {
        if (clicksHeld) {
            clicksHeld = false;
            for (KeyMapping k : new KeyMapping[]{mc.options.keyUse, mc.options.keyAttack}) {
                k.setDown(mc.gui.screen() == null && InputSim.heldPhysically(k));
            }
        }
        boolean ours = !InputLock.lost(this);
        if (ours && mc.player != null) {
            if (swapBack.get() && slotOurs && originalSlot >= 0 && InputSim.selectedSlot() == slot) {
                InputSim.returnSlot(originalSlot);
            }
            // the turn has usually ended by now, as the view isn't held while the scoop is waited for: the look back is
            // started afresh, unless you have turned the view yourself since
            boolean back = turned && smoothly && lookBack.get() && mc.gui.screen() == null && !MouseSim.returning()
                    && !MouseSim.userMoved(TAKEN_OVER_DEG, 400);
            if (back) MouseSim.returnWithHand(startYaw, startPitch, profile(), this);
            else if (MouseSim.active() && !MouseSim.returning()) MouseSim.stop();
        }
        slotOurs = false;
        turned = false;
        target = null;
        InputLock.release(this);
    }

    private static int slotOf(LocalPlayer p, Item item) {
        for (int i = 0; i < Inventory.getSelectionSize(); i++) {
            if (p.getInventory().getItem(i).is(item)) return i;
        }
        return -1;
    }

    private static int count(LocalPlayer p, Item item) {
        int n = 0;
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).is(item)) n += inv.getItem(i).getCount();
        }
        return n;
    }

    /** A Gaussian time in a range's milliseconds, with the client-wide sub-tick jitter on top. */
    private static double gaussMs(RangeSetting r) {
        return Jitter.ms(PotMath.gaussianIn(r.low(), r.high(), ThreadLocalRandom.current().nextGaussian()));
    }

    private MouseSim.Profile profile() {
        return new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), EASE, 0.06f, 0f, 0f, 1e9f).promptly();
    }
}
