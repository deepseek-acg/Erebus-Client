package dev.erebus.client.module.movement;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.util.Ping;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.pearl.PearlPhysics;
import dev.erebus.client.module.combat.teams.Teams;
import dev.erebus.client.module.movement.antivoid.DeferRules;
import dev.erebus.client.module.movement.antivoid.VoidFall;
import dev.erebus.client.module.movement.antivoid.VoidPearlPlanner;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Saves a fall into the void with an ender pearl. Each tick in the air the fall is forecast with air physics
 * ({@link VoidFall}); when it ends below the Void kill height, {@link VoidPearlPlanner} searches throws, within a
 * time budget per tick, for the earliest landing on standable ground before you pass that height. Block Clutch gets
 * the first go: while it is catching, the throw waits until the last ticks a pearl can still land in time. Then the
 * number key picks the pearl, the camera turns to the planned view, the use key is clicked on the first tick the view
 * is within a degree of it and the throw still lands from where you are now, and after 2 ticks the slot and the view
 * go back. Real input only; the hands are held with {@link InputLock}. The rules for when to throw are
 * {@link DeferRules}.
 */
public final class AntiVoid extends Module {
    /** The fall is forecast this far ahead: more than a 100-block drop with the default kill height. */
    private static final int MAX_FALL_TICKS = 240;
    /** Ticks the camera turn is expected to take, on top of the round trip. */
    private static final int TURN_LEAD_TICKS = 2;
    /** Ticks to wait after a throw before planning again: the pearl is in the air. */
    private static final int THROWN_HOLD_TICKS = 60;
    /** Ticks between the use click and the swap back: the server takes the click first. */
    private static final int SWAP_BACK_TICKS = 2;
    /** How close the view has to be to the planned one before the click goes out. */
    private static final float AIM_SLACK = 1f;
    /** Sideways motion change (blocks a tick) that makes a plan stale: a hit, or a knock that changes the throw. */
    private static final double MOTION_SLACK = 0.05;
    /** Vertical change a plan still stands: gravity alone adds 0.08 a tick to the fall. */
    private static final double FALL_SLACK = 0.3;

    private static AntiVoid instance;

    private final NumberSetting killHeight;
    private final NumberSetting pearlRange;
    private final NumberSetting planBudget;
    private final RangeSetting turnSpeed;
    private final BoolSetting swapBack;

    private enum Phase { IDLE, AIM, THROWN }

    private ClientLevel level;
    private Phase phase = Phase.IDLE;
    /** Where you last stood on safe ground. */
    private double homeX;
    private double homeZ;
    private boolean voidAhead;
    private VoidPearlPlanner planner;
    private VoidPearlPlanner.Setup planning;
    private VoidPearlPlanner.Landing plan;
    /** Ticks before another throw may be tried after one went out. */
    private int holdOff;
    private float aimYaw;
    private float aimPitch;
    private float startYaw;
    private float startPitch;
    private int originalSlot = -1;
    private int ourSlot = -1;
    private int thrownTicks;
    /** Why nothing is being thrown while idle, or null. */
    private String why;

    public AntiVoid() {
        super("Anti Void", "Throws an ender pearl to the safe ground it lands you on soonest when a fall into the void "
                + "would kill you and Block Clutch can't save it, with real number-key, camera and use input.",
                Category.MOVEMENT);
        instance = this;
        group("Trigger");
        killHeight = add(new NumberSetting("Void kill height", "Height below which the server kills you. BedWars1058 "
                + "arenas use -1 unless set otherwise.", -1, -128, 320, 1));
        pearlRange = add(new NumberSetting("Pearl range", "The longest pearl flight to consider, in ticks.", 40, 10,
                80, 1).unit(" ticks"));
        group("Throw");
        turnSpeed = add(new RangeSetting("Turn speed", "Camera turn speed in degrees per second. Starts at the high "
                + "end and eases to the low end as it lines up.", 700, 1000, 100, 1500, 10).unit("°/s"));
        swapBack = add(new BoolSetting("Swap back", "Put the slot you held before the throw back afterwards.", true));
        planBudget = add(new NumberSetting("Plan budget", "How long the pearl search may run each tick, in "
                + "milliseconds.", 2, 0.5, 5, 0.5).unit(" ms"));
    }

    /** A void fall is forecast and a throw is planned or under way: the Bedwars Intel sheet closes for it. */
    public static boolean needs() {
        AntiVoid m = instance;
        return m != null && m.isEnabled() && m.voidAhead
                && (m.plan != null || m.planner != null || m.phase != Phase.IDLE);
    }

    @Override
    protected void onEnable() {
        level = mc.level;
        clearPlan();
        phase = Phase.IDLE;
        holdOff = 0;
        voidAhead = false;
        why = null;
    }

    @Override
    protected void onDisable() {
        release(Phase.IDLE, false);
        clearPlan();
        voidAhead = false;
        why = null;
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            release(Phase.IDLE, false);
            return;
        }
        LocalPlayer p = mc.player;
        if (level != mc.level) { // home, plan and slots belong to the old world
            level = mc.level;
            release(Phase.IDLE, false);
            clearPlan();
            homeX = 0;
            homeZ = 0;
        }
        if (holdOff > 0) holdOff--;
        if (phase != Phase.IDLE) {
            // a screen open, or another module taking the hands: the pearl must not stay in hand
            if (mc.screen != null || InputLock.lost(this)) {
                release(Phase.IDLE, false);
                return;
            }
            if (phase == Phase.THROWN) {
                thrownTicks++;
                if (thrownTicks >= SWAP_BACK_TICKS) release(Phase.IDLE, true);
                return;
            }
        }
        if (p.onGround()) {
            homeX = p.getX();
            homeZ = p.getZ();
        }
        boolean airborne = !p.onGround() && !p.isInWater() && !p.isFallFlying() && !p.onClimbable() && !p.isSpectator()
                && !p.isDeadOrDying() && !p.isPassenger();
        Vec3 motion = p.getDeltaMovement();
        VoidFall.Result fall = airborne
                ? VoidFall.forecast(p.getX(), p.getY(), p.getZ(), motion.x, motion.y, motion.z, killHeight.get(),
                        ground(), MAX_FALL_TICKS)
                : null;
        voidAhead = fall != null;
        if (phase == Phase.AIM) {
            aim(p, motion);
            return;
        }
        why = null;
        if (fall == null || holdOff > 0) { // on safe ground, or the pearl is still in the air
            clearPlan();
            return;
        }
        int slot = pearlSlot(p);
        boolean havePearl = slot >= 0;
        boolean cooldown = havePearl && p.getCooldowns().isOnCooldown(p.getInventory().getItem(slot));
        if (planner == null || planning == null || motionChanged(planning, motion)) {
            planning = setup(p, motion, fall);
            planner = new VoidPearlPlanner(planning, world(), ground());
            plan = null;
        }
        if (!planner.finished()) planner.step((long) (planBudget.get() * 1_000_000.0));
        plan = planner.finished() ? planner.best() : null;
        int throwTicks = plan == null ? 0 : planning.leadTicks() + plan.ticks();
        DeferRules.Decision d = DeferRules.decide(true, havePearl, cooldown, mc.screen != null, BlockClutch.catching(),
                fall.ticksToVoid(), throwTicks, plan != null);
        why = d.why();
        if (d.act() == DeferRules.Act.WAIT && planner.finished() && plan == null) why = "no landing";
        if (d.act() != DeferRules.Act.THROW || plan == null) return;
        // at the deadline take the hands from Block Clutch: the void is worse than a half-built bridge
        if (BlockClutch.catching()) InputLock.take(this);
        else if (!InputLock.tryClaim(this)) {
            why = "hands busy";
            return;
        }
        startThrow(p, slot, plan);
    }

    private void startThrow(LocalPlayer p, int slot, VoidPearlPlanner.Landing l) {
        phase = Phase.AIM;
        aimYaw = l.yaw();
        aimPitch = l.pitch();
        startYaw = p.getYRot();
        startPitch = p.getXRot();
        originalSlot = InputSim.selectedSlot();
        ourSlot = slot;
        why = "throwing";
        InputSim.selectSlot(slot);
        MouseSim.aim(aimYaw, aimPitch, profile(), true);
    }

    /** One tick of the turn: keeps aiming, and clicks the use key once the view is on the planned one. */
    private void aim(LocalPlayer p, Vec3 motion) {
        why = "throwing";
        if (InputSim.selectedSlot() != ourSlot) InputSim.selectSlot(ourSlot);
        MouseSim.aim(aimYaw, aimPitch, profile(), true);
        if (Math.abs(Mth.wrapDegrees(p.getYRot() - aimYaw)) > AIM_SLACK
                || Math.abs(p.getXRot() - aimPitch) > AIM_SLACK) {
            return;
        }
        if (p.isUsingItem()) return; // the game drops use clicks while an item is in use
        if (!p.getInventory().getItem(ourSlot).is(Items.ENDER_PEARL)
                || p.getCooldowns().isOnCooldown(p.getInventory().getItem(ourSlot))) {
            release(Phase.IDLE, true);
            return;
        }
        // the throw goes along the view as it is now: that view must still land the pearl in time, from where you are
        if (checkThrow(p, motion) == null) {
            release(Phase.IDLE, true);
            clearPlan();
            return;
        }
        if (mc.options.keyUse.isUnbound()) {
            release(Phase.IDLE, true);
            why = "use key unbound";
            return;
        }
        if (!InputSim.click(mc.options.keyUse)) return;
        phase = Phase.THROWN;
        thrownTicks = 0;
        why = "thrown";
        holdOff = THROWN_HOLD_TICKS;
    }

    /** The landing a throw along the view right now would make with your motion too, or null when it saves nothing. */
    private VoidPearlPlanner.Landing checkThrow(LocalPlayer p, Vec3 motion) {
        VoidFall.Result fall = VoidFall.forecast(p.getX(), p.getY(), p.getZ(), motion.x, motion.y, motion.z,
                killHeight.get(), ground(), MAX_FALL_TICKS);
        if (fall == null) return null;
        Vec3 eye = p.getEyePosition();
        VoidPearlPlanner.Setup now = new VoidPearlPlanner.Setup(eye.x, eye.y, eye.z, motion.x, motion.y, motion.z,
                fall.ticksToVoid(), fall.path(), 0, homeX, homeZ, enemies(p), pearlRange.intValue());
        return VoidPearlPlanner.check(now, world(), ground(), p.getYRot(), p.getXRot());
    }

    /** Ends the throw: the slot goes back (when {@code giveBack}) and the view too, and the hands are let go. */
    private void release(Phase next, boolean giveBack) {
        LocalPlayer p = mc.player;
        boolean ours = !InputLock.heldByOther(this);
        if (p != null && ourSlot >= 0 && originalSlot >= 0 && originalSlot != ourSlot
                && InputSim.selectedSlot() == ourSlot && swapBack.get()) {
            if (giveBack && ours && mc.screen == null) InputSim.selectSlot(originalSlot);
            // no key press can go out now: set the slot as the scroll wheel does
            else p.getInventory().setSelectedSlot(originalSlot);
        }
        if (ours && phase == Phase.AIM && MouseSim.active() && !MouseSim.returning()) {
            if (giveBack && mc.screen == null && mc.mouseHandler.isMouseGrabbed()) {
                MouseSim.returnTo(startYaw, startPitch, profile(), 0, this);
            } else {
                MouseSim.stop();
            }
        }
        if (ours) InputLock.release(this);
        phase = next;
        ourSlot = -1;
        originalSlot = -1;
        thrownTicks = 0;
    }

    private void clearPlan() {
        planner = null;
        planning = null;
        plan = null;
    }

    private VoidPearlPlanner.Setup setup(LocalPlayer p, Vec3 motion, VoidFall.Result fall) {
        Vec3 eye = p.getEyePosition();
        // the turn comes first, then the round trip to the server; the pearl's flight is the landing's own ticks
        int lead = Ping.ticks(2) + TURN_LEAD_TICKS;
        return new VoidPearlPlanner.Setup(eye.x, eye.y, eye.z, motion.x, motion.y, motion.z, fall.ticksToVoid(),
                fall.path(), lead, homeX, homeZ, enemies(p), pearlRange.intValue());
    }

    /**
     * Whether the motion changed too much for the plan: sideways more than {@link #MOTION_SLACK} (a hit, a key held),
     * up or down more than {@link #FALL_SLACK} (free fall alone changes it by about 0.1 a tick, so a flat small limit
     * would re-plan every tick and no plan would ever finish).
     */
    private static boolean motionChanged(VoidPearlPlanner.Setup s, Vec3 m) {
        return Math.abs(s.vx() - m.x) > MOTION_SLACK || Math.abs(s.vz() - m.z) > MOTION_SLACK
                || Math.abs(s.vy() - m.y) > FALL_SLACK;
    }

    /** The level as the pearl's world: blocks by their colliders (a pearl that hits a player is out of our hands). */
    private PearlPhysics.World world() {
        return new PearlPhysics.World() {
            @Override
            public double hit(double fx, double fy, double fz, double tx, double ty, double tz, int tick) {
                Vec3 from = new Vec3(fx, fy, fz);
                Vec3 to = new Vec3(tx, ty, tz);
                BlockHitResult r = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, mc.player));
                if (r.getType() == HitResult.Type.MISS) return -1;
                double len = to.subtract(from).length();
                return len < 1e-9 ? 0 : from.distanceTo(r.getLocation()) / len;
            }

            @Override
            public boolean water(double x, double y, double z) {
                FluidState f = mc.level.getFluidState(BlockPos.containing(x, y, z));
                return f.is(FluidTags.WATER);
            }

            /** A pearl already below the kill height can only land where you would be dead: stop flying it. */
            @Override
            public boolean pointless(double x, double y, double z, double vx, double vy, double vz) {
                return y < killHeight.get();
            }
        };
    }

    /** Safe ground in the level: a sturdy top face with two blocks without collision above it. */
    private VoidFall.Ground ground() {
        return (x, y, z) -> {
            BlockPos pos = new BlockPos(x, y, z);
            if (y + 1 < killHeight.get() || mc.level.isOutsideBuildHeight(pos)) return false;
            BlockState state = mc.level.getBlockState(pos);
            if (!state.isFaceSturdy(mc.level, pos, Direction.UP)) return false;
            BlockPos one = pos.above();
            BlockPos two = one.above();
            return mc.level.getBlockState(one).getCollisionShape(mc.level, one).isEmpty()
                    && !mc.level.isOutsideBuildHeight(two)
                    && mc.level.getBlockState(two).getCollisionShape(mc.level, two).isEmpty();
        };
    }

    /** The feet of the players who are not your teammates. */
    private List<double[]> enemies(LocalPlayer p) {
        List<double[]> out = new ArrayList<>();
        for (Player other : mc.level.players()) {
            if (other == p || Teams.mate(other)) continue;
            out.add(new double[]{other.getX(), other.getY(), other.getZ()});
        }
        return out;
    }

    private static int pearlSlot(LocalPlayer p) {
        int sel = p.getInventory().getSelectedSlot();
        if (p.getInventory().getItem(sel).is(Items.ENDER_PEARL)) return sel;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(Items.ENDER_PEARL)) return i;
        }
        return -1;
    }

    /** The turn to the throw: prompt, as the pearl has to leave on the planned tick. */
    private MouseSim.Profile profile() {
        return new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), 16f, 0.06f, 0f, 0f, 1e9f).promptly();
    }

    @Override
    public String suffix() {
        return switch (phase) {
            case IDLE -> why;
            case AIM -> "throwing";
            case THROWN -> "thrown";
        };
    }
}
