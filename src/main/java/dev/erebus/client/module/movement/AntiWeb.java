package dev.erebus.client.module.movement;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.AutoPearlCatch;
import dev.erebus.client.module.combat.AutoPot;
import dev.erebus.client.module.combat.AutoShield;
import dev.erebus.client.module.combat.AutoTotem;
import dev.erebus.client.module.combat.CrystalGuard;
import dev.erebus.client.module.combat.FireballDeflect;
import dev.erebus.client.module.combat.pearl.PearlPhysics;
import dev.erebus.client.module.combat.teams.Teams;
import dev.erebus.client.module.movement.antiweb.WaterFlow;
import dev.erebus.client.module.movement.antiweb.WaterFlow.Cell;
import dev.erebus.client.module.movement.antiweb.WebRules;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.util.BreakTime;
import dev.erebus.client.util.Ping;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Gets you out of cobwebs. Running water breaks a web, so it empties a water bucket where the water runs through every
 * web you hang in the soonest ({@link WaterFlow}): with webs at your feet or your head that is on top of them, which a
 * look down does, as a bucket clicked at a web from inside it goes to the side you look away from. Once the webs are
 * gone it fills the bucket again. Where water can't go (the Nether, no bucket, no room) an ender pearl takes you out to
 * a spot clear of webs, away from the nearest enemy; webs don't stop a pearl.
 *
 * <p>Between the two clicks of the bucket the water needs half a second, and the hands, the slot and the view are yours
 * again meanwhile. Real input only: the camera turns, the number key picks the item and the use key is clicked.
 */
public final class AntiWeb extends Module {
    /** Ticks the turn to a click may take before it is given up. */
    private static final int AIM_TICKS = 20;
    /** How far ahead the water is followed: what takes longer is no way out. */
    private static final int FLOW_TICKS = 25;
    /** Ticks between a click and the swap back: the server takes the click first. */
    private static final int SWAP_BACK_TICKS = 2;
    /** Ticks past the ping in which water put down may still have to show up. */
    private static final int ANSWER_SLACK = 5;
    /** Ticks the bucket may take to be filled again once the webs are gone. */
    private static final int PICK_UP_TICKS = 40;
    /** Ticks a place whose water did nothing, or a pearl the server took back, isn't tried again. */
    private static final int FAILED_TICKS = 100;
    /** Ticks it waits for another module's hands before it takes them. */
    private static final int PATIENCE = 4;
    /** Clicks on one source before it is left where it is. */
    private static final int MAX_CLICKS = 3;
    /** The longest pearl flight considered, in ticks. */
    private static final int MAX_FLIGHT = 40;
    /** How deep a drop under a pearl's landing may be. */
    private static final int MAX_DROP = 4;
    /** Degrees a view may be off and still has to click the same block, as the camera is still moving. */
    private static final float SLACK_DEG = 4;
    /** Degrees from the planned throw at which the pearl goes. */
    private static final double THROW_DEG = 2;
    private static final float[] PITCHES = {90, 70, 55, 35, 10, -10, -35, -55, -70, -90};
    private static final float[] THROWS = {26, 16, 8, 0, -8, -20, -45, -65};
    private static final int YAWS = 16;
    private static final float EASE = 16f;

    private enum Phase { IDLE, AIM_WATER, WAIT, PICK_UP, AIM_PEARL, THROWN }

    private final BoolSetting water;
    private final BoolSetting pickUp;
    private final BoolSetting pearl;
    private final NumberSetting enemyRange;
    private final RangeSetting delay;
    private final RangeSetting turnSpeed;

    private Phase phase = Phase.IDLE;
    /** Ticks in this phase. */
    private int ticks;
    /** Since when you have been in a web, 0 for not, and how long it waits this time. */
    private long stuckSince;
    private double waitMs;
    /** Ticks the hands have been somebody else's while it wanted them. */
    private int waited;
    private int slot = -1, originalSlot = -1;
    /** Whether the slot in hand is one it picked, and whether the use and attack keys are held up. */
    private boolean slotOurs, clicksHeld;
    private float startYaw, startPitch;
    /** The webs the water put down last gets to, and where that water is. */
    private Set<Cell> webs = Set.of();
    private BlockPos source;
    private int clicks, clickedAt;
    private Throw plan;
    /** Pearls held before a throw, and ticks until another may go. */
    private int pearlsBefore, holdOff;
    /** Water put down here did nothing, until this tick of the player. */
    private final Map<Cell, Integer> failed = new HashMap<>();
    /** What the water from a place does to the webs of this tick. */
    private final Map<Cell, Map<Cell, Integer>> flows = new HashMap<>();
    private Set<Cell> flowsFor = Set.of();
    private String why;

    /** A view that empties the bucket into {@code cell}, and what getting out that way costs. */
    private record Pour(float yaw, float pitch, Cell cell, double cost) {
    }

    /** A pearl throw, the ticks it flies and what its landing is worth. */
    private record Throw(float yaw, float pitch, int flight, double worth) {
    }

    public AntiWeb() {
        super("Anti Web", "Gets you out of cobwebs by washing them away with a water bucket, or by pearling out when "
                + "water isn't an option.", Category.MOVEMENT);
        water = add(new BoolSetting("Water bucket", "Wash the webs away with a water bucket from your hotbar. Always "
                + "used before a pearl.", true));
        pickUp = add(new BoolSetting("Pick water back up", "Refill the bucket once the webs are gone.", true));
        pearl = add(new BoolSetting("Ender pearl", "Pearl out of the webs when water can't be used, like in the Nether "
                + "or without a bucket.", true));
        enemyRange = add(new NumberSetting("Enemy range", "Only pearl out when an enemy is at least this close. 0 "
                + "always pearls. Water doesn't need an enemy.", 12, 0, 32, 1).unit(" blocks"));
        delay = add(new RangeSetting("Delay", "How long you have to be stuck before it does anything. Each time is "
                + "random in this range.", 50, 120, 0, 1000, 10).unit(" ms"));
        turnSpeed = add(new RangeSetting("Turn speed", "How fast the camera turns, in degrees per second.",
                700, 1000, 100, 1500, 10).unit("°/s"));
        pickUp.visibleWhen(water::get);
        enemyRange.visibleWhen(pearl::get);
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
        release(true);
        reset();
    }

    private void reset() {
        phase = Phase.IDLE;
        stuckSince = 0;
        waited = 0;
        holdOff = 0;
        source = null;
        failed.clear();
        flows.clear();
        flowsFor = Set.of();
        why = null;
    }

    @Override
    public void onPreTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || p.isDeadOrDying()) {
            release(false);
            reset();
            return;
        }
        if (holdOff > 0) holdOff--;
        ticks++;
        boolean hands = phase != Phase.IDLE && phase != Phase.WAIT;
        if (hands && (mc.gui.screen() != null || Freecam.active() != null || InputLock.lost(this))) {
            release(false);
            // the water is still there to pick up, a turn that never clicked is started afresh
            enter(source != null ? Phase.WAIT : Phase.IDLE);
            return;
        }
        switch (phase) {
            case IDLE -> idle(p);
            case AIM_WATER -> aimWater(p);
            case WAIT -> await(p);
            case PICK_UP -> pickUp(p);
            case AIM_PEARL -> aimPearl(p);
            case THROWN -> thrown(p);
        }
    }

    private void enter(Phase next) {
        phase = next;
        ticks = 0;
    }

    // ------------------------------------------------------------------------------------------------ when

    private void idle(LocalPlayer p) {
        Set<Cell> in = touching(p);
        if (in.isEmpty()) {
            stuckSince = 0;
            waited = 0;
            why = null;
            return;
        }
        long now = System.currentTimeMillis();
        if (stuckSince == 0) {
            stuckSince = now;
            waitMs = delay.low() + (delay.high() - delay.low()) * ThreadLocalRandom.current().nextDouble();
        }
        if (mc.gui.screen() != null || Freecam.active() != null || p.isPassenger()
                || !mc.gameMode.getPlayerMode().isSurvival() || now - stuckSince < waitMs) {
            return;
        }
        if (p.isUsingItem()) { // eating or blocking: yours to finish
            why = "item in use";
            return;
        }
        if (cutting(p, in)) {
            why = "cutting";
            return;
        }
        int bucket = water.get() ? slotOf(p, Items.WATER_BUCKET) : -1;
        Pour pour = bucket < 0 ? null : pour(p, in);
        if (pour != null) {
            if (!claim()) return;
            start(p, bucket);
            enter(Phase.AIM_WATER);
            aimWater(p);
            return;
        }
        int pearls = pearl.get() ? slotOf(p, Items.ENDER_PEARL) : -1;
        why = pearls < 0 ? bucket < 0 ? "no water" : "no room for water" : null;
        if (pearls < 0 || holdOff > 0) return;
        if (p.getCooldowns().isOnCooldown(p.getInventory().getItem(pearls))) {
            why = "pearl cooldown";
            return;
        }
        List<Player> enemies = enemies(p);
        if (enemyRange.get() > 0 && enemies.stream().noneMatch(e -> e.distanceTo(p) <= enemyRange.get())) {
            why = "no enemy near";
            return;
        }
        plan = plan(p, enemies);
        if (plan == null) {
            why = "no landing";
            return;
        }
        if (!claim()) return;
        start(p, pearls);
        enter(Phase.AIM_PEARL);
        aimPearl(p);
    }

    /** The webs your body is in: any of them holds you. */
    private static Set<Cell> touching(LocalPlayer p) {
        AABB b = p.getBoundingBox().deflate(1.0E-5);
        Set<Cell> out = new HashSet<>();
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(b.minX, b.minY, b.minZ),
                BlockPos.containing(b.maxX, b.maxY, b.maxZ))) {
            if (web(pos)) out.add(new Cell(pos.getX(), pos.getY(), pos.getZ()));
        }
        return out;
    }

    private static boolean web(BlockPos pos) {
        return mc.level.getBlockState(pos).is(Blocks.COBWEB);
    }

    /** Whether you are breaking your last web by hand and will be through it as soon as water would. */
    private static boolean cutting(LocalPlayer p, Set<Cell> in) {
        if (in.size() > 1 || !mc.options.keyAttack.isDown() || !mc.gameMode.isDestroying()
                || !(mc.hitResult instanceof BlockHitResult hit) || !in.contains(cell(hit.getBlockPos()))) {
            return false;
        }
        BlockState state = mc.level.getBlockState(hit.getBlockPos());
        return WebRules.leaveToHand(BreakTime.ticks(p, p.getMainHandItem(), state, hit.getBlockPos()),
                Math.max(0, mc.gameMode.getDestroyStage()) / 10.0, 2 * WaterFlow.STEP);
    }

    /**
     * Takes the hands. Whoever attacks with them has to give way after a moment, as you go nowhere until you are out;
     * whatever is saving your life goes first.
     */
    private boolean claim() {
        if (InputLock.tryClaim(this)) {
            waited = 0;
            return true;
        }
        Object holder = InputLock.holder();
        boolean saving = holder instanceof AutoTotem || holder instanceof AutoPot || holder instanceof AutoClutch
                || holder instanceof AntiVoid || holder instanceof BlockClutch || holder instanceof AutoPearlCatch
                || holder instanceof CrystalGuard || holder instanceof AutoShield || holder instanceof FireballDeflect;
        if (saving || ++waited <= PATIENCE) {
            why = "hands busy";
            return false;
        }
        waited = 0;
        InputLock.take(this);
        return true;
    }

    private void start(LocalPlayer p, int with) {
        slot = with;
        slotOurs = false;
        clicks = 0;
        originalSlot = InputSim.playerSlot();
        if (!MouseSim.returningFor(this)) { // else your own view is still the one before the last turn
            startYaw = p.getYRot();
            startPitch = p.getXRot();
        }
    }

    // ------------------------------------------------------------------------------------------------ water

    /** Turns to where the bucket has to be emptied, and empties it once the view as it is does as well. */
    private void aimWater(LocalPlayer p) {
        Set<Cell> in = touching(p);
        Pour best = in.isEmpty() || !p.getInventory().getItem(slot).is(Items.WATER_BUCKET) || ticks > AIM_TICKS
                ? null : pour(p, in);
        if (best == null) {
            release(true);
            enter(Phase.IDLE);
            return;
        }
        why = "water";
        holdClicks();
        MouseSim.aim(p.getYRot() + Mth.wrapDegrees(best.yaw() - p.getYRot()), best.pitch(), profile(), true);
        Pour here = pour(in, p.getYRot(), p.getXRot(), 0);
        if (here == null || here.cost() > cost(in, best.cell(), 0) || !free(p)) return;
        pick();
        if (!InputSim.use()) return;
        // only the ones it gets to: with others left it goes again from there, rather than wait for them
        webs = new HashSet<>(in);
        webs.retainAll(flows.get(here.cell()).keySet());
        source = new BlockPos(here.cell().x(), here.cell().y(), here.cell().z());
        enter(Phase.WAIT);
    }

    /** The cheapest view that empties the bucket where its water breaks the webs you are in, or null. */
    private Pour pour(LocalPlayer p, Set<Cell> in) {
        failed.values().removeIf(until -> p.tickCount >= until || until - p.tickCount > FAILED_TICKS);
        if (!in.equals(flowsFor)) {
            flows.clear();
            flowsFor = in;
        }
        List<Pour> found = new ArrayList<>();
        for (float pitch : PITCHES) {
            // straight up or down every yaw is the same one
            for (int i = 0; i < (Math.abs(pitch) == 90 ? 1 : YAWS); i++) {
                float yaw = p.getYRot() + i * 360f / YAWS;
                double turn = Math.hypot(Mth.wrapDegrees(yaw - p.getYRot()), pitch - p.getXRot());
                Pour one = pour(in, yaw, pitch, turn);
                if (one != null) found.add(one);
            }
        }
        found.sort(Comparator.comparingDouble(Pour::cost));
        for (Pour one : found) {
            if (steady(one)) return one;
        }
        return null;
    }

    private Pour pour(Set<Cell> in, float yaw, float pitch, double turn) {
        Cell cell = pouredInto(yaw, pitch);
        if (cell == null || failed.containsKey(cell)) return null;
        double cost = cost(in, cell, turn);
        return cost == Double.MAX_VALUE ? null : new Pour(yaw, pitch, cell, cost);
    }

    private double cost(Set<Cell> in, Cell from, double turn) {
        return WebRules.waterCost(in, flows.computeIfAbsent(from, c -> WaterFlow.reach(AntiWeb::open, c, FLOW_TICKS)),
                turn + (pickUp.get() ? turnBack(from) : 0));
    }

    /** The degrees from your own view to water in this block, to pick it up again: none with your eye in it. */
    private double turnBack(Cell c) {
        LocalPlayer p = mc.player;
        Vec3 eye = p.getEyePosition();
        if (cell(BlockPos.containing(eye)).equals(c) && eye.y - c.y() < Fluids.WATER.getSource().getOwnHeight()) {
            return 0;
        }
        float[] to = towards(eye, new BlockPos(c.x(), c.y(), c.z()), p.getYRot());
        boolean turned = phase == Phase.AIM_WATER || MouseSim.returningFor(this);
        return Math.hypot(Mth.wrapDegrees(to[0] - (turned ? startYaw : p.getYRot())),
                to[1] - (turned ? startPitch : p.getXRot()));
    }

    /** The yaw and pitch from the eye to the middle of a block; the yaw as it is when that is right above or below. */
    private static float[] towards(Vec3 eye, BlockPos pos, float yaw) {
        Vec3 to = Vec3.atCenterOf(pos).subtract(eye);
        double flat = Math.hypot(to.x, to.z);
        return new float[]{flat < 0.2 ? yaw : (float) Math.toDegrees(Math.atan2(-to.x, to.z)),
                (float) Math.toDegrees(-Math.atan2(to.y, flat))};
    }

    /** Whether the views right beside this one click the same block. */
    private static boolean steady(Pour one) {
        for (int i = -1; i <= 1; i += 2) {
            if (!one.cell().equals(pouredInto(one.yaw() + i * SLACK_DEG, one.pitch()))) return false;
            float pitch = Math.clamp(one.pitch() + i * SLACK_DEG, -90, 90);
            if (!one.cell().equals(pouredInto(one.yaw(), pitch))) return false;
        }
        return true;
    }

    /**
     * Where a water bucket clicked with this view goes ({@code BucketItem.use}): beside the block its ray meets, on the
     * side it comes from. A ray that starts inside a web meets that very web, on the side it comes from as well. Null
     * when it goes nowhere, or the block would take the click itself.
     */
    private static Cell pouredInto(float yaw, float pitch) {
        BlockHitResult hit = ray(yaw, pitch, ClipContext.Fluid.NONE);
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        BlockState on = mc.level.getBlockState(hit.getBlockPos());
        if (AutoPot.clickable(on) || on.getBlock() instanceof LiquidBlockContainer) return null;
        BlockPos at = hit.getBlockPos().relative(hit.getDirection());
        BlockState there = mc.level.getBlockState(at);
        if (!there.isAir() && !there.canBeReplaced(Fluids.WATER) || there.getFluidState().isSource()
                || mc.level.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES, at)) {
            return null;
        }
        return cell(at);
    }

    /** What a use click with this view meets, by the ray buckets make themselves: block outlines, no entities. */
    private static BlockHitResult ray(float yaw, float pitch, ClipContext.Fluid fluid) {
        LocalPlayer p = mc.player;
        Vec3 eye = p.getEyePosition();
        return mc.level.clip(new ClipContext(eye,
                eye.add(p.calculateViewVector(pitch, yaw).scale(p.blockInteractionRange())),
                ClipContext.Block.OUTLINE, fluid, p));
    }

    /**
     * Whether water runs into this block ({@code FlowingFluid.canHoldAnyFluid}), as far as the shapes tell. By the
     * blocks themselves and not the game's tag for it, which an older server doesn't send.
     */
    private static boolean open(int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        BlockState s = mc.level.getBlockState(pos);
        return (!s.isSolid() || s.is(Blocks.COBWEB)) && s.getCollisionShape(mc.level, pos).isEmpty()
                && !(s.getBlock() instanceof LiquidBlockContainer) && !(s.getBlock() instanceof DoorBlock)
                && !s.is(BlockTags.SIGNS) && !s.is(Blocks.LADDER) && !s.is(Blocks.SUGAR_CANE)
                && !s.is(Blocks.NETHER_PORTAL) && !s.is(Blocks.END_PORTAL) && !s.is(Blocks.END_GATEWAY);
    }

    /** The water is running: gives everything back until the webs are gone. */
    private void await(LocalPlayer p) {
        why = "washing";
        if (ticks == SWAP_BACK_TICKS) release(true);
        boolean there = isSource();
        int answer = Ping.ticks(2) + ANSWER_SLACK;
        if (ticks > answer && !there) { // the server took the water back, or somebody has it in their bucket
            if (webs.stream().anyMatch(AntiWeb::stands)) failed.put(cell(source), p.tickCount + FAILED_TICKS);
            done();
            return;
        }
        boolean gone = webs.stream().noneMatch(AntiWeb::stands);
        boolean late = ticks > answer + FLOW_TICKS;
        if (ticks <= SWAP_BACK_TICKS || !gone && !late) return;
        if (!gone) failed.put(cell(source), p.tickCount + FAILED_TICKS);
        if (!pickUp.get() || ticks > answer + FLOW_TICKS + PICK_UP_TICKS || !inReach(p)
                || slotOf(p, Items.BUCKET) < 0) {
            done();
            return;
        }
        if (mc.gui.screen() != null || Freecam.active() != null || p.isUsingItem() || !claim()) return;
        start(p, slotOf(p, Items.BUCKET));
        clickedAt = -SWAP_BACK_TICKS;
        enter(Phase.PICK_UP);
        pickUp(p);
    }

    private static boolean stands(Cell c) {
        return web(new BlockPos(c.x(), c.y(), c.z()));
    }

    private boolean isSource() {
        return source != null && mc.level.getFluidState(source).is(FluidTags.WATER)
                && mc.level.getFluidState(source).isSource();
    }

    private boolean inReach(LocalPlayer p) {
        return p.getEyePosition().distanceTo(Vec3.atCenterOf(source)) <= p.blockInteractionRange();
    }

    /** Fills the bucket again. With your eye in the source any view does, else the camera goes to it. */
    private void pickUp(LocalPlayer p) {
        why = "picking up";
        boolean filled = !isSource();
        if (filled && ticks - clickedAt < SWAP_BACK_TICKS) return;
        if (filled || clicks >= MAX_CLICKS || ticks > PICK_UP_TICKS || !inReach(p)
                || !p.getInventory().getItem(slot).is(Items.BUCKET)) {
            done();
            return;
        }
        holdClicks();
        if (ray(p.getYRot(), p.getXRot(), ClipContext.Fluid.SOURCE_ONLY).getBlockPos().equals(source)) {
            if (ticks - clickedAt < SWAP_BACK_TICKS || !free(p)) return;
            pick();
            if (!InputSim.use()) return;
            clicks++;
            clickedAt = ticks;
            return;
        }
        float[] to = towards(p.getEyePosition(), source, p.getYRot());
        MouseSim.aim(p.getYRot() + Mth.wrapDegrees(to[0] - p.getYRot()), to[1], profile(), true);
    }

    private void done() {
        release(true);
        source = null;
        webs = Set.of();
        stuckSince = 0;
        enter(Phase.IDLE);
    }

    // ------------------------------------------------------------------------------------------------ pearl

    private void aimPearl(LocalPlayer p) {
        if (touching(p).isEmpty() || !p.getInventory().getItem(slot).is(Items.ENDER_PEARL) || ticks > AIM_TICKS) {
            release(true);
            enter(Phase.IDLE);
            return;
        }
        why = "pearl";
        holdClicks();
        float yaw = p.getYRot() + Mth.wrapDegrees(plan.yaw() - p.getYRot());
        MouseSim.aim(yaw, plan.pitch(), profile(), true);
        if (Math.hypot(yaw - p.getYRot(), plan.pitch() - p.getXRot()) > THROW_DEG || !free(p)) return;
        Throw here = fly(p, p.getYRot(), p.getXRot(), enemies(p));
        if (here == null) { // they moved into its way, or you did
            plan = plan(p, enemies(p));
            if (plan == null) {
                release(true);
                enter(Phase.IDLE);
            }
            return;
        }
        pick();
        pearlsBefore = p.getInventory().countItem(Items.ENDER_PEARL);
        if (!InputSim.use()) return;
        holdOff = here.flight() + Ping.ticks(2) + ANSWER_SLACK;
        enter(Phase.THROWN);
    }

    private void thrown(LocalPlayer p) {
        if (ticks < SWAP_BACK_TICKS) return;
        // the client takes the pearl off the stack as it sends the throw: still there, nothing was sent
        if (p.getInventory().countItem(Items.ENDER_PEARL) >= pearlsBefore) holdOff = SWAP_BACK_TICKS;
        release(true);
        stuckSince = 0;
        enter(Phase.IDLE);
    }

    /** The throw with the best landing, or null when none is any good. */
    private Throw plan(LocalPlayer p, List<Player> enemies) {
        Throw best = null;
        for (int i = 0; i < YAWS; i++) {
            for (float pitch : THROWS) {
                Throw t = fly(p, p.getYRot() + i * 360f / YAWS, pitch, enemies);
                if (t != null && (best == null || t.worth() > best.worth())) best = t;
            }
        }
        return best;
    }

    /** Flies a pearl along this view; null when it lands nowhere you would want to be. */
    private static Throw fly(LocalPlayer p, float yaw, float pitch, List<Player> enemies) {
        double[] v = PearlPhysics.launch(yaw, pitch, 0, 0, p.getX() - p.xo, p.getY() - p.yo, p.getZ() - p.zo,
                p.onGround());
        PearlPhysics.Flight f = PearlPhysics.fly(p.getX(), p.getEyeY() - PearlPhysics.EYE_DROP, p.getZ(), v, MAX_FLIGHT,
                world(enemies), false);
        if (!f.landed() || !standable(p, f.landX(), f.landY(), f.landZ())) return null;
        double enemy = 1000;
        for (Player e : enemies) {
            enemy = Math.min(enemy, Math.sqrt(e.distanceToSqr(f.landX(), f.landY(), f.landZ())));
        }
        double away = Math.sqrt(p.distanceToSqr(f.landX(), f.landY(), f.landZ()));
        double turn = Math.hypot(Mth.wrapDegrees(yaw - p.getYRot()), pitch - p.getXRot());
        double worth = WebRules.pearlWorth(enemy, away, f.ticks(), turn);
        return worth == Double.NEGATIVE_INFINITY ? null : new Throw(yaw, pitch, f.ticks(), worth);
    }

    /** Whether you come to rest from here: ground close below, no web, lava or fire on the way down to it. */
    private static boolean standable(LocalPlayer p, double x, double y, double z) {
        BlockPos feet = BlockPos.containing(x, y, z);
        for (int up = 0; up <= 1; up++) {
            BlockPos in = feet.above(up);
            if (!mc.level.getBlockState(in).getCollisionShape(mc.level, in).isEmpty()) return false;
        }
        AABB body = p.getDimensions(p.getPose()).makeBoundingBox(x, y, z);
        for (int drop = 0; drop <= MAX_DROP; drop++) {
            AABB at = body.move(0, -drop, 0);
            if (mc.level.getBlockStates(at).anyMatch(s -> s.is(Blocks.COBWEB) || s.is(BlockTags.FIRE)
                    || s.getFluidState().is(FluidTags.LAVA) || s.is(Blocks.POWDER_SNOW))) {
                return false;
            }
            BlockPos below = feet.below(drop + 1);
            BlockState ground = mc.level.getBlockState(below);
            if (!ground.getCollisionShape(mc.level, below).isEmpty()) {
                return !ground.is(Blocks.MAGMA_BLOCK) && !ground.is(Blocks.CACTUS) && !ground.is(BlockTags.CAMPFIRES);
            }
        }
        return false;
    }

    /** The level as a pearl meets it: colliders, which a web has none of, and the other players. */
    private static PearlPhysics.World world(List<Player> enemies) {
        return new PearlPhysics.World() {
            @Override
            public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
                Vec3 from = new Vec3(fx, fy, fz), to = new Vec3(tx, ty, tz);
                BlockHitResult r = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, mc.player));
                double len = from.distanceTo(to);
                double at = r.getType() == HitResult.Type.MISS ? -1
                        : len < 1e-9 ? 0 : from.distanceTo(r.getLocation()) / len;
                double margin = PearlPhysics.entityMargin(tick);
                for (Player e : enemies) {
                    AABB b = e.getBoundingBox().inflate(margin);
                    double t = PearlPhysics.segmentBox(fx, fy, fz, tx - fx, ty - fy, tz - fz, b.minX, b.minY, b.minZ,
                            b.maxX, b.maxY, b.maxZ);
                    if (t >= 0 && (at < 0 || t < at)) at = t;
                }
                return at;
            }

            @Override
            public boolean water(double x, double y, double z) {
                return mc.level.getFluidState(BlockPos.containing(x, y, z)).is(FluidTags.WATER);
            }

            @Override
            public boolean pointless(double x, double y, double z, double vx, double vy, double vz) {
                return y < mc.level.getMinY();
            }
        };
    }

    private static List<Player> enemies(LocalPlayer p) {
        List<Player> out = new ArrayList<>();
        for (Player o : mc.level.players()) {
            if (o != p && o.isAlive() && !o.isSpectator() && !o.isCreative() && !Teams.mate(o)) out.add(o);
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ hands

    /** Whether the game takes a use click this tick: it drops them while you use an item or break a block. */
    private static boolean free(LocalPlayer p) {
        return !p.isUsingItem() && !mc.gameMode.isDestroying()
                && !(Crosshair.current() instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && AutoPot.clickable(mc.level.getBlockState(b.getBlockPos())));
    }

    /** Picks the item. The game reads the number key before the use key, so both go out on one tick. */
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

    /** Gives slot, view, keys and hands back; without {@code smoothly} only what can go back at once. */
    private void release(boolean smoothly) {
        if (clicksHeld) {
            clicksHeld = false;
            for (KeyMapping k : new KeyMapping[]{mc.options.keyUse, mc.options.keyAttack}) {
                k.setDown(mc.gui.screen() == null && InputSim.heldPhysically(k));
            }
        }
        boolean ours = !InputLock.lost(this);
        if (ours && mc.player != null) {
            if (slotOurs && originalSlot >= 0 && InputSim.selectedSlot() == slot) InputSim.returnSlot(originalSlot);
            if (MouseSim.active() && !MouseSim.returning()) {
                if (smoothly && mc.gui.screen() == null) MouseSim.returnWithHand(startYaw, startPitch, profile(), this);
                else MouseSim.stop();
            }
        }
        slotOurs = false;
        InputLock.release(this);
    }

    private static int slotOf(LocalPlayer p, Item item) {
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(item)) return i;
        }
        return -1;
    }

    private static Cell cell(BlockPos pos) {
        return new Cell(pos.getX(), pos.getY(), pos.getZ());
    }

    private MouseSim.Profile profile() {
        return new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), EASE, 0.06f, 0f, 0f, 1e9f).promptly();
    }
}
