package dev.erebus.client.module.player;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.HeldView;
import dev.erebus.client.input.InputFreeze;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.misc.BedwarsIntel;
import dev.erebus.client.module.misc.bedwars.BedCover;
import dev.erebus.client.module.misc.bedwars.IntelModel;
import dev.erebus.client.module.misc.bedwars.TeamIntel;
import dev.erebus.client.module.movement.BlockClutch;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.module.render.bedesp.BedEspRules;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.util.BreakTime;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Walls you in while you dig through a big bed defense, so nobody hits you in the back meanwhile. It counts the layers
 * the bed is covered with, whatever they are made of, and steps in from <b>Min layers</b> on ({@link BedCover}). The
 * layers you have already dug through still count: it goes by how big the defense is, not by what is left of it.
 *
 * <p>Once you have been mining a block of that defense for a moment, it places blocks on the open sides of you at your
 * feet and your head, and over your head where there is something to place against, and leaves the way to the bed open
 * ({@link BurrowRules}). Each block is the one of your hotbar that would hold an iron-geared opponent up the longest.
 * It starts at the beginning of a block, as looking away loses the progress on it, then looks back at the block and
 * lets the mining go on. Moving up the tunnel opens your back again, and it closes that too.
 *
 * <p>All real input: the left button is let up, the camera turns, the number key picks the block and the use key places
 * it. Until it has looked back your own input is held off ({@link InputFreeze}), letting go of left click included, as
 * a step or a turn halfway leaves a hole. Being hit or losing the ground gives everything back at once, and so does
 * Escape, switching it off, or another module taking the hands.
 */
public final class AutoBurrow extends Module {
    /** Ticks of mining it may throw away by looking away from a block already started. */
    private static final int MAX_LOSS = 10;
    /** Ticks you must have been standing and mining the defense before it steps in: a stray click is not a dig. */
    private static final int MINING_FOR = 3;
    /** Ticks one block may take before that spot is given up on, and how long it then stays given up. */
    private static final int SPOT_TICKS = 12, SKIP_TICKS = 60;
    /** Ticks a clicked block may take to show up or be taken back by the server before the spot is looked at again. */
    private static final int CONFIRM_TICKS = 10;
    /** Ticks between the last block and the swap back: some anticheats look at the held item a tick or two later. */
    private static final int SETTLE = 2;
    /** The longest the look back may take before left click goes down again regardless. */
    private static final int BACK_TICKS = 20;
    /**
     * Faster than this sideways, in blocks a tick, you are still on your way to the block you mine, and a box around
     * where you are now would be left behind. Walking against the block counts as standing.
     */
    private static final double STILL = 0.08;
    /** The longest your input is held off for one run, whatever is still open then. */
    private static final int MAX_RUN = 100;
    /** Ticks it stays away after a run of which the server took every block back. */
    private static final int REFUSED_TICKS = 100;
    /** Blocks of a run gone later than this were broken by somebody rather than taken back by the server. */
    private static final int REFUSED_WITHIN = 40;
    private static final float EASE = 24f;

    private enum Phase { IDLE, PLACE, SETTLE, BACK }

    private final NumberSetting minLayers;
    private final RangeSetting delay;
    private final RangeSetting turnSpeed;
    private final BoolSetting keepView;

    private Phase phase = Phase.IDLE;
    private int ticks;
    /** Ticks since this run began. */
    private int runFor;
    private int miningFor;
    /** Spots not to try before this tick of the player: given up on, or just clicked. */
    private final Map<BlockPos, Integer> skip = new HashMap<>();
    private Spot spot;
    private int spotTicks;
    private long nextAt;
    private int placed;
    /** The spots clicked in the last run, each only once, and until when it stays away because none of them held. */
    private final Set<BlockPos> clicked = new HashSet<>();
    private int refusedUntil, ranAt;
    private int originalSlot = -1, ourSlot = -1;
    private BlockPos mined;
    private float startYaw, startPitch;
    /** The hurt time of the last tick: it only goes up when you are hit. */
    private int hurtBefore;
    private boolean viewHeld;
    /** The bed found around {@link #bedFor}, looked up again when another block is mined or a second has passed. */
    private BlockPos bed, bedFor;
    private int bedAt;
    private String why;

    /** A block to place: where, what it is clicked against, and the view that does it. */
    private record Spot(BlockPos cell, BlockPos support, Direction face, Crosshair.Aim aim) {
    }

    public AutoBurrow() {
        super("Auto Burrow", "Boxes you in with your strongest blocks while you break through a big bed defense, so "
                + "nobody can hit you from behind.", Category.PLAYER);
        minLayers = add(new NumberSetting("Min layers", "Only burrow when the bed is covered with at least this many "
                + "layers, whatever they're made of. Layers you already dug through still count.", 2, 1, 6, 1));
        delay = add(new RangeSetting("Place delay", "The wait between two blocks. Each one is random in this range.",
                50, 120, 0, 500, 10).unit(" ms"));
        turnSpeed = add(new RangeSetting("Turn speed", "How fast the camera turns to place, in degrees per second.",
                900, 1300, 100, 3000, 25).unit("°/s"));
        keepView = add(new BoolSetting("Keep view", "Keep your screen still while your player turns to place the "
                + "blocks. Others still see you turn.", false));
    }

    @Override
    public String suffix() {
        return why;
    }

    @Override
    protected void onEnable() {
        skip.clear();
        clicked.clear();
        refusedUntil = 0;
        miningFor = 0;
        why = null;
    }

    @Override
    protected void onDisable() {
        stop();
        bed = bedFor = null;
        why = null;
    }

    @Override
    public void onPreTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null) {
            stop();
            skip.clear();
            clicked.clear();
            refusedUntil = 0;
            bed = bedFor = null;
            why = null;
            return;
        }
        if (phase == Phase.IDLE) {
            idle(p);
            return;
        }
        if (mc.gui.screen() != null || InputLock.lost(this) || p.isDeadOrDying() || Freecam.active() != null
                || p.hurtTime > hurtBefore || !p.onGround()) {
            stop(); // hit or falling: the keys are yours again to do something about it
            return;
        }
        hurtBefore = p.hurtTime;
        InputFreeze.hold(this);
        ticks++;
        runFor++;
        if (viewHeld && phase != Phase.BACK) HeldView.hold(this, profile());
        switch (phase) {
            case PLACE -> place(p);
            case SETTLE -> settle();
            default -> lookedBack();
        }
    }

    // ------------------------------------------------------------------------------------------------ when

    /** Watches what you mine, and starts when it is worth it. */
    private void idle(LocalPlayer p) {
        BlockPos at = mining(p);
        if (at == null) {
            miningFor = 0;
            why = null;
            return;
        }
        miningFor = p.onGround() && still(p) && !walking(p) ? miningFor + 1 : 0;
        BlockPos b = bedNear(p, at);
        if (b == null || !towards(p, at, b)) {
            why = null;
            return;
        }
        int layers = BedCover.layers(mc.level, b);
        if (layers < minLayers.intValue()) {
            why = layers == 1 ? "1 layer" : layers + " layers";
            return;
        }
        if (miningFor < MINING_FOR || p.hurtTime > 0) return;
        if (InputLock.heldByOther(this)) return;
        if (refused(p)) {
            why = "can't build here";
            return;
        }
        BlockState state = mc.level.getBlockState(at);
        int now = BreakTime.ticks(p, p.getMainHandItem(), state, at);
        if (BurrowRules.losesTooMuch(now, Math.max(0, mc.gameMode.getDestroyStage()) / 10.0, MAX_LOSS)) return;
        if (blockSlot(p) < 0) {
            why = "no blocks";
            return;
        }
        mined = at;
        Spot first = next(p, b);
        if (first == null) {
            why = "burrowed";
            return;
        }
        if (!InputLock.tryClaim(this)) return;
        start(p, first);
    }

    /** The block you are mining by hand, or null. */
    private BlockPos mining(LocalPlayer p) {
        if (mc.gui.screen() != null || Freecam.active() != null || p.isUsingItem() || p.isPassenger()) return null;
        if (!mc.options.keyAttack.isDown() || !InputSim.attackHeldPhysically()) return null;
        if (!mc.gameMode.getPlayerMode().isSurvival()) return null;
        return mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && !(mc.level.getBlockState(hit.getBlockPos()).getBlock() instanceof BedBlock)
                ? hit.getBlockPos() : null;
    }

    private static boolean still(LocalPlayer p) {
        return p.getDeltaMovement().horizontalDistanceSqr() < STILL * STILL;
    }

    /** Whether your keys are taking you somewhere: the first step is still slower than {@link #STILL}. */
    private static boolean walking(LocalPlayer p) {
        var o = mc.options;
        return !p.horizontalCollision && (o.keyUp.isDown() != o.keyDown.isDown()
                || o.keyLeft.isDown() != o.keyRight.isDown());
    }

    /**
     * Whether the server took back every block of the last run (a protected area). Trying again right away would hold
     * your input off over and over for nothing.
     */
    private boolean refused(LocalPlayer p) {
        if (!clicked.isEmpty()) {
            int since = p.tickCount - ranAt;
            boolean none = since >= 0 && since < REFUSED_WITHIN && clicked.stream()
                    .allMatch(c -> mc.level.getBlockState(c).canBeReplaced());
            clicked.clear();
            refusedUntil = none ? p.tickCount + REFUSED_TICKS : 0;
        }
        return p.tickCount < refusedUntil && refusedUntil - p.tickCount <= REFUSED_TICKS;
    }

    /** Whether the block being mined is on the way to the bed rather than somewhere beside it. */
    private static boolean towards(LocalPlayer p, BlockPos at, BlockPos bed) {
        Vec3 eye = p.getEyePosition();
        Vec3 toBed = Vec3.atCenterOf(bed).subtract(eye), toBlock = Vec3.atCenterOf(at).subtract(eye);
        return toBlock.length() < toBed.length() + 0.5 && toBlock.normalize().dot(toBed.normalize()) > 0.35;
    }

    /** The nearest bed around a block that isn't your own team's (as far as Bedwars Intel knows your team), or null. */
    private BlockPos bedNear(LocalPlayer p, BlockPos at) {
        if (at.equals(bedFor) && p.tickCount >= bedAt && p.tickCount - bedAt < 20) return bed;
        bedFor = at;
        bedAt = p.tickCount;
        IntelModel intel = BedwarsIntel.model();
        TeamIntel mine = intel == null ? null : intel.yourTeam();
        bed = BedCover.nearest(mc.level, at,
                b -> !BedEspRules.own(b.getColor().getName(), mine == null ? null : mine.name));
        return bed;
    }

    // ------------------------------------------------------------------------------------------------ placing

    private void start(LocalPlayer p, Spot first) {
        phase = Phase.PLACE;
        ticks = 0;
        runFor = 0;
        placed = 0;
        clicked.clear();
        hurtBefore = p.hurtTime;
        spot = first;
        spotTicks = 0;
        nextAt = 0;
        originalSlot = InputSim.selectedSlot();
        ourSlot = -1;
        startYaw = p.getYRot();
        startPitch = p.getXRot();
        InputFreeze.hold(this);
        viewHeld = keepView.get() && !HeldView.engaged();
        if (viewHeld) HeldView.hold(this, profile());
        why = "burrowing";
        aim();
    }

    private void place(LocalPlayer p) {
        if (runFor > MAX_RUN) {
            phase = Phase.SETTLE;
            ticks = 0;
            return;
        }
        boolean gone = spot != null && !free(p, spot.cell());
        if (spot != null && !gone && ++spotTicks > SPOT_TICKS) {
            skip.put(spot.cell(), p.tickCount + SKIP_TICKS);
            gone = true;
        }
        if (spot == null || gone) {
            spot = null;
            if (!still(p)) return; // pushed: your keys are up, so this lasts a few ticks at most
            if (bed != null) spot = next(p, bed);
            spotTicks = 0;
            if (spot == null) {
                phase = Phase.SETTLE;
                ticks = 0;
                return;
            }
        }
        if (spotTicks > 2) { // not on it yet: you moved a little, or something is in the way of that point now
            Crosshair.Aim again = Crosshair.solve(spot.support(), spot.face());
            if (again != null) spot = new Spot(spot.cell(), spot.support(), spot.face(), again);
        }
        aim();
        // the left button came up this tick: the game stops the break before it takes a use click, on the next one
        if (mc.gameMode.isDestroying() || p.isUsingItem() || System.currentTimeMillis() < nextAt) return;
        if (!Crosshair.hits(Crosshair.current(), spot.support(), spot.face())) return;
        int slot = blockSlot(p);
        if (slot < 0) {
            phase = Phase.SETTLE;
            ticks = 0;
            return;
        }
        if (InputSim.selectedSlot() != slot) {
            InputSim.selectSlot(slot);
            ourSlot = slot;
        }
        if (!InputSim.use()) return;
        placed++;
        why = placed + (placed == 1 ? " block" : " blocks");
        skip.put(spot.cell(), p.tickCount + CONFIRM_TICKS);
        clicked.add(spot.cell());
        nextAt = System.currentTimeMillis() + ToolRules.delay(delay.low(), delay.high(),
                ThreadLocalRandom.current().nextDouble());
        spot = null; // the next one is chosen on the next tick, with this block in the world
    }

    /** The open side needing the smallest turn that can be placed on from here, or null when there is none. */
    private Spot next(LocalPlayer p, BlockPos bed) {
        skip.values().removeIf(until -> p.tickCount >= until || until - p.tickCount > SKIP_TICKS);
        AABB body = p.getBoundingBox();
        List<int[]> shell = BurrowRules.shell(body.minX, body.minZ, body.maxX, body.maxZ, Mth.floor(p.getY() + 0.01));
        int[] m = {mined.getX(), mined.getY(), mined.getZ()};
        Spot best = null;
        double turn = Double.MAX_VALUE;
        for (int[] c : shell) {
            BlockPos cell = new BlockPos(c[0], c[1], c[2]);
            if (skip.containsKey(cell) || !free(p, cell)) continue;
            if (phase == Phase.PLACE && clicked.contains(cell)) continue; // taken back by the server: once is enough
            if (BurrowRules.tunnel(c, m, p.getX(), p.getZ(), bed.getX() + 0.5, bed.getZ() + 0.5)) continue;
            for (Direction d : Direction.values()) {
                BlockPos support = cell.relative(d);
                if (!BlockClutch.supports(mc.level.getBlockState(support), support)) continue;
                Crosshair.Aim a = Crosshair.solve(support, d.getOpposite());
                if (a == null) continue;
                double t = Math.hypot(Mth.wrapDegrees(a.yaw() - p.getYRot()), a.pitch() - p.getXRot());
                if (t >= turn) continue;
                turn = t;
                best = new Spot(cell, support, d.getOpposite(), a);
            }
        }
        return best;
    }

    /** Whether a block fits there: nothing solid yet and nobody in the way. */
    private static boolean free(LocalPlayer p, BlockPos cell) {
        AABB box = new AABB(cell);
        return mc.level.getBlockState(cell).canBeReplaced() && !p.getBoundingBox().intersects(box)
                && mc.level.getEntities(p, box, e -> e.blocksBuilding && !e.isRemoved()).isEmpty();
    }

    /** The hotbar slot of the block that takes someone with iron tools the longest to break, the bigger of equals. */
    private static int blockSlot(LocalPlayer p) {
        int best = -1, ticks = 0, count = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!BlockClutch.usable(s)) continue;
            int t = holds(((BlockItem) s.getItem()).getBlock().defaultBlockState(), p.blockPosition());
            if (best < 0 || t > ticks || t == ticks && s.getCount() > count) {
                best = i;
                ticks = t;
                count = s.getCount();
            }
        }
        return best;
    }

    private static int holds(BlockState state, BlockPos pos) {
        int least = BreakTime.NEVER;
        for (var tool : List.of(Items.IRON_PICKAXE, Items.IRON_AXE, Items.IRON_SHOVEL, Items.SHEARS)) {
            least = Math.min(least, BreakTime.plainTicks(new ItemStack(tool), state, pos));
        }
        return least;
    }

    private void aim() {
        float yaw = mc.player.getYRot();
        MouseSim.aim(yaw + Mth.wrapDegrees(spot.aim().yaw() - yaw), spot.aim().pitch(), profile(), true);
    }

    private MouseSim.Profile profile() {
        double top = turnSpeed.low() + (turnSpeed.high() - turnSpeed.low()) * ThreadLocalRandom.current().nextDouble();
        return new MouseSim.Profile((float) top, turnSpeed.lowFloat() / 4, EASE, 0.08f, 0f, 0f, 1e9f).promptly();
    }

    // ------------------------------------------------------------------------------------------------ going back

    /** The walls are up: your tool back in hand, then the camera back on the block. */
    private void settle() {
        if (ticks < SETTLE) return;
        slotBack();
        if (viewHeld) HeldView.release(this);
        else MouseSim.returnTo(startYaw, startPitch, profile(), 0, this);
        phase = Phase.BACK;
        ticks = 0;
    }

    /** Left click stays up until the camera is back, or it would start on the walls it passes over. */
    private void lookedBack() {
        boolean turning = viewHeld ? HeldView.syncing() : MouseSim.returningFor(this);
        boolean onBlock = mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(mined);
        if (!turning || onBlock || ticks >= BACK_TICKS) finish();
    }

    private void slotBack() {
        if (ourSlot >= 0 && originalSlot >= 0 && InputSim.selectedSlot() == ourSlot && mc.gui.screen() == null) {
            InputSim.scrollTo(originalSlot);
        }
        ourSlot = -1;
    }

    /** Ends it from wherever it is: slot, view, left click and hands go back. */
    private void stop() {
        if (phase == Phase.IDLE) return;
        if (mc.player != null) {
            boolean ours = !InputLock.lost(this); // whoever took the hands has the slot and the camera now
            if (ours) slotBack();
            if (viewHeld) HeldView.release(this);
            else if (ours && phase != Phase.BACK) MouseSim.returnTo(startYaw, startPitch, profile(), 0, this);
        }
        finish();
    }

    private void finish() {
        InputFreeze.release(this);
        if (mc.player != null) ranAt = mc.player.tickCount;
        viewHeld = false;
        InputLock.release(this);
        phase = Phase.IDLE;
        spot = null;
        miningFor = 0;
        ourSlot = originalSlot = -1;
    }
}
