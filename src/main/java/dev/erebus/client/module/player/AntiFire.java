package dev.erebus.client.module.player;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.pot.PotMath;
import dev.erebus.client.module.combat.trap.FightLog;
import dev.erebus.client.module.combat.trap.Hands;
import dev.erebus.client.module.combat.trap.OwnLiquid;
import dev.erebus.client.module.combat.trap.Placing;
import dev.erebus.client.module.combat.trap.TrapMath;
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
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Puts you out with a water bucket from your hotbar when you are on fire, and turns an opponent's lava near you to
 * obsidian.
 *
 * <ul>
 *   <li>On fire, it looks straight down and pours the water at your feet.</li>
 *   <li>Lava that shows up near you (someone empties a bucket) gets water beside it: a lava source with water next to
 *       it or on top of it turns to obsidian at once. Lava you stand in gets the water poured into it instead.</li>
 * </ul>
 *
 * <p>Either way the water is scooped back up a few ticks later, before it can flow: water spreads five game ticks after
 * it is put down. It waits while you eat or drink, and while you have the upper hand in a fight (ahead on health, or in
 * the middle of a combo), when the turn would cost you more than a little burning; low on health, or in lava, it goes
 * anyway.
 *
 * <p>Real input only: the camera turns, the number key picks the bucket and the use key is clicked.
 */
public final class AntiFire extends Module {
    private static final int AIM_TICKS = 15;
    private static final int MAX_CLICKS = 2;
    private static final int ANSWER_SLACK = 4;
    /** Ticks after your hit in which you count as mid-combo, as long as they haven't hit back. */
    private static final int COMBO_TICKS = 15;
    /** How far the opponent you are ahead of can be, in blocks. */
    private static final double FIGHT_RANGE = 8;
    /** Ticks after you empty a lava bucket yourself in which new lava is yours. */
    private static final int OWN_TICKS = 40;
    /** How far below your eyes the straight-down aim point is: under your feet, whatever you stand on. */
    private static final double DOWN = 2.5;
    private static final float EASE = 22f;

    private enum Phase { IDLE, WAIT, AIM, CONFIRM, STAY, SCOOP, SCOOPED, AFTER }

    /** What a go is for: fire on you, lava you stand in, or lava near you to turn to obsidian. */
    private enum Kind { FIRE, IN_LAVA, LAVA }

    /** A go: what it is for, the cell the water goes in, and the point to aim at (straight down), or null to solve. */
    private record Task(Kind kind, BlockPos cell, Vec3 point) {
    }

    private final BoolSetting obsidian;
    private final NumberSetting lavaRange;
    private final BoolSetting notAhead;
    private final NumberSetting aheadBy;
    private final BoolSetting notCombo;
    private final NumberSetting alwaysBelow;
    private final RangeSetting reaction;
    private final NumberSetting stay;
    private final RangeSetting turnSpeed;
    private final BoolSetting lookBack;
    private final BoolSetting swapBack;
    private final RangeSetting swapBackAfter;

    private final Hands hands = new Hands(this);
    private Phase phase = Phase.IDLE;
    private int ticks, clicks, clickedAt;
    private long dueAt, swapAt;
    private Task task;
    private String why;

    /** Lava sources of the last scan, the blocks it looked at (or none when the scan wasn't whole), and the world. */
    private Set<Long> lastLava = new HashSet<>();
    private int[] lastBox;
    private ClientLevel lastLevel;
    /** New lava from someone else, by place, with when it showed up. Forgotten once it's gone. */
    private final Map<Long, Long> threats = new HashMap<>();
    /** Lava and empty buckets in your inventory last tick, and until when new lava is yours. */
    private int lavaBuckets, emptyBuckets, ownLavaUntil;

    public AntiFire() {
        super("Anti Fire", "Puts you out with a water bucket when you're on fire, and turns your opponent's lava near "
                + "you to obsidian.", Category.PLAYER);
        group("When");
        obsidian = add(new BoolSetting("Lava to obsidian", "Water beside lava someone puts down near you, which turns "
                + "it to obsidian. Lava you stand in gets the water poured into it.", true));
        lavaRange = add(new NumberSetting("Lava range", "How close to you new lava has to show up for Lava to "
                + "obsidian.", 3, 1, 5, 0.5).unit(" blocks").visibleWhen(obsidian::get));
        notAhead = add(new BoolSetting("Not while ahead", "Wait while you have more health than the player you fight: "
                + "a hit is worth more than a little burning.", true));
        aheadBy = add(new NumberSetting("Ahead by", "How much more health you need to count as ahead, absorption "
                + "included.", 4, 1, 20, 1).unit(" hp").visibleWhen(notAhead::get));
        notCombo = add(new BoolSetting("Not mid combo", "Wait while you are comboing someone: you hit them just now "
                + "and they haven't hit back.", true));
        alwaysBelow = add(new NumberSetting("Always below", "Below this much health it goes even while you are ahead.",
                8, 1, 20, 1).unit(" hp"));

        group("Timing");
        reaction = add(new RangeSetting("Reaction", "How long after you catch fire or lava shows up it starts to "
                + "turn. Each time is random in this range.", 150, 300, 0, 1000, 10).unit(" ms"));
        stay = add(new NumberSetting("Water stays", "How long the water stays before it is scooped back up. Water "
                + "starts to flow 5 ticks after it is put down, so it never gets the chance.", 3, 1, 4, 1)
                .unit(" ticks"));

        group("Camera");
        turnSpeed = add(new RangeSetting("Turn speed", "How fast the camera turns, in degrees per second.",
                700, 1000, 100, 1800, 10).unit("°/s"));
        lookBack = add(new BoolSetting("Look back", "Turn back to where you were looking afterwards.", true));
        swapBack = add(new BoolSetting("Swap back", "Switch back to the item you held afterwards.", true));
        swapBackAfter = add(new RangeSetting("Swap back after", "How long after the last click it switches back. Each "
                + "time is random in this range.", 50, 150, 0, 500, 10).unit(" ms").visibleWhen(swapBack::get));
        advanced("Lava range", "Ahead by", "Always below", "Reaction", "Water stays", "Turn speed", "Swap back after");
    }

    @Override
    public String suffix() {
        return why;
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        hands.release(true, swapBack.get(), lookBack.get(), profile());
        reset();
    }

    private void reset() {
        phase = Phase.IDLE;
        if (task != null) OwnLiquid.unmark(task.cell());
        task = null;
        why = null;
        lastLava = new HashSet<>();
        lastBox = null;
        threats.clear();
    }

    @Override
    public void onPreTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || p.isDeadOrDying()) {
            if (hands.claimed()) hands.release(false, false, false, profile());
            reset();
            lastLevel = null;
            return;
        }
        if (mc.level != lastLevel) { // a new world or dimension: nothing seen before counts as new
            reset();
            lastLevel = mc.level;
        }
        FightLog.tick();
        Hands.tickShared();
        noteOwnLava(p);
        scanLava(p);
        ticks++;
        if (phase != Phase.IDLE && phase != Phase.WAIT
                && (mc.gui.screen() != null || Freecam.active() != null || hands.lost())) {
            hands.release(false, swapBack.get(), lookBack.get(), profile());
            if (task != null) OwnLiquid.unmark(task.cell());
            task = null;
            phase = Phase.IDLE;
            return;
        }
        switch (phase) {
            case IDLE -> idle(p);
            case WAIT -> waiting(p);
            case AIM -> aim(p);
            case CONFIRM -> confirm(p);
            case STAY -> stay(p);
            case SCOOP -> scoop(p);
            case SCOOPED -> scooped(p);
            case AFTER -> after();
        }
    }

    private void enter(Phase next) {
        phase = next;
        ticks = 0;
    }

    // ------------------------------------------------------------------------------------------------ lava near you

    /** Marks new lava as yours for a moment after one of your lava buckets empties. */
    private void noteOwnLava(LocalPlayer p) {
        int lava = count(p, Items.LAVA_BUCKET), empty = count(p, Items.BUCKET);
        if (DrainRules.emptied(lavaBuckets, lava, emptyBuckets, empty)) ownLavaUntil = p.tickCount + OWN_TICKS;
        lavaBuckets = lava;
        emptyBuckets = empty;
    }

    /**
     * Looks at every block within Lava range for lava sources, and notes the ones that weren't there a tick before,
     * at a place that was looked at then: lava you walk up to was there all along and isn't someone's bucket.
     */
    private void scanLava(LocalPlayer p) {
        if (!obsidian.get()) {
            threats.clear();
            lastBox = null;
            return;
        }
        AABB body = p.getBoundingBox();
        double r = lavaRange.get();
        int[] box = {Mth.floor(body.minX - r), Mth.floor(body.minY - 1), Mth.floor(body.minZ - r),
                Mth.floor(body.maxX + r), Mth.floor(body.maxY + 1), Mth.floor(body.maxZ + r)};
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
                    if (!f.isSource() || !f.is(FluidTags.LAVA)) continue;
                    long key = pos.asLong();
                    sources.add(key);
                    if (threats.containsKey(key)) continue;
                    boolean seen = lastBox != null && x >= lastBox[0] && x <= lastBox[3] && y >= lastBox[1]
                            && y <= lastBox[4] && z >= lastBox[2] && z <= lastBox[5];
                    boolean yours = OwnLiquid.has(pos) || p.tickCount <= ownLavaUntil;
                    if (DrainRules.appeared(seen, lastLava.contains(key), true) && !yours) threats.put(key, now);
                }
            }
        }
        threats.keySet().retainAll(sources);
        lastLava = sources;
        lastBox = whole ? box : null;
    }

    private static boolean loaded(int x, int z) {
        return mc.level.hasChunk(x >> 4, z >> 4);
    }

    // ------------------------------------------------------------------------------------------------ the moment

    private void idle(LocalPlayer p) {
        why = null;
        if (!waterStays(p)) return;
        Task t = next(p, false);
        if (t == null) {
            if (burning(p) && inFire(p)) why = "standing in fire";
            return;
        }
        if (Hands.slotOf(p, Items.WATER_BUCKET) < 0) {
            why = "no water";
            return;
        }
        dueAt = System.currentTimeMillis() + Math.round(gaussMs(reaction));
        enter(Phase.WAIT);
    }

    private void waiting(LocalPlayer p) {
        if (next(p, false) == null || !waterStays(p)) {
            enter(Phase.IDLE);
            return;
        }
        if (System.currentTimeMillis() < dueAt) return;
        Task first = next(p, false);
        String wait = holdOff(p, first.kind() == Kind.IN_LAVA);
        if (wait != null) {
            why = wait; // still needed: it goes as soon as that changes
            return;
        }
        int slot = Hands.slotOf(p, Items.WATER_BUCKET);
        Task t = slot < 0 ? null : next(p, true);
        if (t == null) {
            why = slot < 0 ? "no water" : "no spot";
            return;
        }
        if (!hands.claim(p)) {
            why = "hands busy";
            return;
        }
        task = t;
        clicks = 0;
        enter(Phase.AIM);
        aim(p);
    }

    /**
     * The go to make now, most urgent first: lava you stand in, then fire on you, then the nearest new lava near you.
     * With {@code solved}, only one with a view that pours into its cell.
     */
    private Task next(LocalPlayer p, boolean solved) {
        if (obsidian.get()) {
            BlockPos in = lavaOnYou(p);
            if (in != null) {
                Task t = straightDown(p, Kind.IN_LAVA, in);
                if (t != null || !solved) return t != null ? t : new Task(Kind.IN_LAVA, in, null);
                if (Placing.solve(p, in, Placing.Kind.WATER) != null) return new Task(Kind.IN_LAVA, in, null);
            }
        }
        if (burning(p) && !inFire(p)) {
            BlockPos feet = BlockPos.containing(p.getX(), p.getY() + 1e-3, p.getZ());
            for (BlockPos c : new BlockPos[]{feet, feet.above()}) {
                if (!takesWater(p, c, false) || !p.getBoundingBox().intersects(new AABB(c))) continue;
                Task t = straightDown(p, Kind.FIRE, c);
                if (t != null) return t;
            }
            for (BlockPos c : new BlockPos[]{feet, feet.above()}) {
                if (!takesWater(p, c, false) || !p.getBoundingBox().intersects(new AABB(c))) continue;
                if (!solved || Placing.solve(p, c, Placing.Kind.WATER) != null) return new Task(Kind.FIRE, c, null);
            }
        }
        if (obsidian.get() && !threats.isEmpty()) return obsidianTask(p, solved);
        return null;
    }

    /**
     * A go aimed straight down at your feet, when a click from there pours into the cell. Looking down is the turn you
     * make anyway to put yourself out, and it doesn't depend on where anyone is.
     */
    private static Task straightDown(LocalPlayer p, Kind kind, BlockPos cell) {
        Vec3 down = p.getEyePosition().add(0, -DOWN, 0);
        float[] view = Hands.viewTo(p, down);
        return cell.equals(Placing.landing(p, view[0], view[1], Placing.Kind.WATER)) ? new Task(kind, cell, down)
                : null;
    }

    /**
     * Water for the nearest new lava: in a cell beside it or on top of it, which turns the source to obsidian at once.
     * When no such cell has a view, the water goes into the lava itself, which at least puts it out.
     */
    private Task obsidianTask(LocalPlayer p, boolean solved) {
        BlockPos lava = null;
        double best = Double.MAX_VALUE;
        for (long key : threats.keySet()) {
            BlockPos pos = BlockPos.of(key);
            double d = p.getEyePosition().distanceTo(Vec3.atCenterOf(pos));
            if (d < best) {
                best = d;
                lava = pos;
            }
        }
        if (lava == null || !Placing.nearEnough(p, lava)) return null;
        if (!solved) return new Task(Kind.LAVA, lava, null);
        BlockPos pick = null;
        double pickTurn = Double.MAX_VALUE;
        for (Direction d : new Direction[]{Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST,
                Direction.WEST}) {
            BlockPos c = lava.relative(d);
            if (!takesWater(p, c, true) || threats.containsKey(c.asLong())) continue;
            Vec3 point = Placing.solve(p, c, Placing.Kind.WATER);
            if (point == null) continue;
            float[] view = Hands.viewTo(p, point);
            double turn = Hands.turnTo(p, view[0], view[1]);
            if (turn < pickTurn) {
                pickTurn = turn;
                pick = c;
            }
        }
        if (pick != null) return new Task(Kind.LAVA, pick, null);
        return Placing.solve(p, lava, Placing.Kind.WATER) != null ? new Task(Kind.LAVA, lava, null) : null;
    }

    /**
     * Whether your body is in a fire block. A bucket aimed down at it hits its thin outline and pours above it, so the
     * water puts you out but leaves the fire, which lights you again once the water is gone: step out of it instead.
     */
    private static boolean inFire(LocalPlayer p) {
        return mc.level.getBlockStates(p.getBoundingBox().deflate(1e-3))
                .anyMatch(s -> s.getBlock() instanceof BaseFireBlock);
    }

    /** A lava source your body is in, or null. */
    private static BlockPos lavaOnYou(LocalPlayer p) {
        AABB b = p.getBoundingBox().deflate(1e-3);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(b.minX, b.minY, b.minZ),
                BlockPos.containing(b.maxX, b.maxY, b.maxZ))) {
            FluidState f = mc.level.getFluidState(pos);
            if (f.isSource() && f.is(FluidTags.LAVA)) return pos.immutable();
        }
        return null;
    }

    /** Whether you are burning and water at your feet would help: not immune, not in water, rain or lava already. */
    private static boolean burning(LocalPlayer p) {
        return p.isOnFire() && !p.fireImmune() && !p.hasEffect(MobEffects.FIRE_RESISTANCE) && !p.isInWaterOrRain()
                && !p.isInLava() && !p.getAbilities().invulnerable;
    }

    /** Whether water can be put down here at all: not in the Nether, where it boils away. */
    private static boolean waterStays(LocalPlayer p) {
        return !mc.level.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES, p.blockPosition());
    }

    /**
     * Why it holds off for now, or null to go: a screen, eating, another module's hands, or the upper hand. With
     * {@code urgent} (lava you stand in) the upper hand doesn't count.
     */
    private String holdOff(LocalPlayer p, boolean urgent) {
        if (mc.gui.screen() != null || Freecam.active() != null) return "waiting";
        if (p.isUsingItem()) return "item in use";
        if (InputLock.holder() != null) return "hands busy";
        if (mc.gameMode.getPlayerMode().isBlockPlacingRestricted()) return "can't place";
        double health = p.getHealth() + p.getAbsorptionAmount();
        if (urgent || health < alwaysBelow.get()) return null;
        int now = p.tickCount;
        if (notCombo.get() && TrapMath.comboing(now, FightLog.lastHit(), FightLog.lastHurt(), COMBO_TICKS)) {
            return "mid combo";
        }
        LivingEntity foe = FightLog.lastTarget();
        if (notAhead.get() && FightLog.fighting() && foe != null && foe.distanceTo(p) <= FIGHT_RANGE
                && TrapMath.ahead(health, foe.getHealth() + foe.getAbsorptionAmount(), aheadBy.get())) {
            return "ahead";
        }
        return null;
    }

    /**
     * Whether water can go in this cell: empty enough, or a block that holds water (a slab, a fence). Lava only
     * {@code intoLava}: a lava source is put out by water poured into it, flowing lava is washed away.
     */
    private static boolean takesWater(LocalPlayer p, BlockPos c, boolean intoLava) {
        BlockState s = mc.level.getBlockState(c);
        FluidState f = mc.level.getFluidState(c);
        if (f.is(FluidTags.WATER) && f.isSource()) return false;
        if (s.getBlock() instanceof LiquidBlockContainer box && box.canPlaceLiquid(p, mc.level, c, s, Fluids.WATER.getSource())) {
            return true;
        }
        return s.canBeReplaced(Fluids.WATER) && (intoLava || !f.is(FluidTags.LAVA));
    }

    // ------------------------------------------------------------------------------------------------ hands

    private void aim(LocalPlayer p) {
        why = task.kind() == Kind.LAVA ? "obsidian" : "putting out";
        int slot = Hands.slotOf(p, Items.WATER_BUCKET);
        if (slot < 0 || ticks > AIM_TICKS || !stillWanted(p)) {
            done();
            return;
        }
        if (task.point() != null) {
            // straight down from where your eyes are now, so walking doesn't tilt it
            hands.preferPoint(p.getEyePosition().add(0, -DOWN, 0), task.cell(), Placing.Kind.WATER);
        }
        Hands.Step step = hands.aimAndClick(p, task.cell(), Placing.Kind.WATER, slot, profile());
        if (step == Hands.Step.CLICKED) {
            clicks++;
            clickedAt = p.tickCount;
            enter(Phase.CONFIRM);
        } else if (step == Hands.Step.NO_VIEW) {
            done();
        }
    }

    /** Whether the go is still worth making: still burning, the lava still there. */
    private boolean stillWanted(LocalPlayer p) {
        return switch (task.kind()) {
            case FIRE -> burning(p);
            case IN_LAVA -> lava(task.cell());
            case LAVA -> !threats.isEmpty();
        };
    }

    /** Waits for the water to show, and clicks again when it didn't. */
    private void confirm(LocalPlayer p) {
        if (water(task.cell())) {
            OwnLiquid.mark(task.cell());
            enter(Phase.STAY);
            stay(p);
            return;
        }
        if (ticks <= Ping.ticks(2) + ANSWER_SLACK) return;
        if (clicks >= MAX_CLICKS) {
            done();
            return;
        }
        phase = Phase.AIM;
        ticks = 0;
    }

    /** The water does its work for a few ticks, and is scooped before it can flow. */
    private void stay(LocalPlayer p) {
        if (!water(task.cell())) {
            done();
            return;
        }
        if (p.tickCount - clickedAt < stay.get().intValue()) return;
        clicks = 0;
        enter(Phase.SCOOP);
        scoop(p);
    }

    private void scoop(LocalPlayer p) {
        why = "picking up";
        int slot = Hands.slotOf(p, Items.BUCKET);
        if (slot < 0 || ticks > AIM_TICKS || !water(task.cell())) {
            done();
            return;
        }
        if (task.point() != null) {
            hands.preferPoint(p.getEyePosition().add(0, -DOWN, 0), task.cell(), Placing.Kind.SCOOP);
        }
        Hands.Step step = hands.aimAndClick(p, task.cell(), Placing.Kind.SCOOP, slot, profile());
        if (step == Hands.Step.CLICKED) {
            clicks++;
            hands.lookBackNow(lookBack.get(), profile());
            enter(Phase.SCOOPED);
        } else if (step == Hands.Step.NO_VIEW) {
            done(); // walked away from it: it stays where it is
        }
    }

    private void scooped(LocalPlayer p) {
        if (!water(task.cell())) {
            done();
            return;
        }
        if (ticks <= Ping.ticks(2) + ANSWER_SLACK) return;
        if (clicks >= MAX_CLICKS) {
            done();
            return;
        }
        phase = Phase.SCOOP;
        ticks = 0;
    }

    private void done() {
        if (task != null) OwnLiquid.unmark(task.cell());
        swapAt = System.currentTimeMillis() + Math.round(gaussMs(swapBackAfter));
        enter(Phase.AFTER);
    }

    private void after() {
        why = null;
        if (System.currentTimeMillis() < swapAt) return;
        hands.release(true, swapBack.get(), lookBack.get(), profile());
        task = null;
        enter(Phase.IDLE);
    }

    private static boolean water(BlockPos c) {
        FluidState f = mc.level.getFluidState(c);
        return f.isSource() && f.is(FluidTags.WATER);
    }

    private static boolean lava(BlockPos c) {
        FluidState f = mc.level.getFluidState(c);
        return f.isSource() && f.is(FluidTags.LAVA);
    }

    private static int count(LocalPlayer p, Item item) {
        int n = 0;
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).is(item)) n += inv.getItem(i).getCount();
        }
        return n;
    }

    private static double gaussMs(RangeSetting r) {
        return Jitter.ms(PotMath.gaussianIn(r.low(), r.high(), ThreadLocalRandom.current().nextGaussian()));
    }

    private MouseSim.Profile profile() {
        return new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), EASE, 0.06f, 0f, 0f, 1e9f).promptly();
    }
}
