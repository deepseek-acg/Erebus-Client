package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The stun slam: falling onto a player who holds a shield up at you, an axe hit disables the shield and a mace smash
 * right after lands in full. Why that works is in {@link StunSlamMath}.
 *
 * <p>It acts when you fall with your crosshair on a player whose shield is raised towards you, and both an axe and a
 * mace are in your hotbar. The roll and the reaction time start when the crosshair first finds them, up to 12 blocks
 * off, so they pass on the way down: a fall keeps someone in reach for only a few ticks. The axe is picked by its number key and clicked in one input step; Mace delay ticks
 * later the mace is picked and clicked the same way, as long as you are still in the air and the crosshair is still on
 * them. Then your slot goes back. It never aims: the crosshair is yours, or Auto Mace's, which keeps turning onto them
 * and leaves the hit to this module.
 *
 * <p>The axe only goes out when the fall leaves room for the mace: each tick it flies your fall on, through the
 * blocks, and checks you will still be in the air, in reach and past the smash's fall when the mace is due. With Hit
 * timing on Late it waits for the last tick that still allows that, so the smash has the most fall behind it.
 *
 * <p>Real input only: hotbar keys and attack clicks, through the game's own input step and packets.
 */
public final class AutoStunSlam extends Module {
    private static AutoStunSlam instance;

    private enum Stage { IDLE, MACE, BACK }

    /** How far ahead the fall is flown each tick. */
    private static final int LOOKAHEAD = 12;
    /** Ticks past the mace's due tick it may still wait for the crosshair to come back onto them. */
    private static final int MACE_GRACE = 3;
    /** How far off a player is first seen and rolled for, so the reaction time can pass before they are in reach. */
    private static final double PLAN_RANGE = 12;

    private final NumberSetting successRate;
    private final RangeSetting reaction;
    private final ModeSetting timing;
    private final NumberSetting maceDelay;
    private final NumberSetting minFall;
    private final BoolSetting swapBack;
    private final RangeSetting backDelay;

    private Stage stage = Stage.IDLE;
    private Player target;
    private int axeSlot = -1;
    private int maceSlot = -1;
    private int originalSlot = -1;
    private int stageTicks;
    private int wait;
    /** The player under the crosshair the next slam is planned on, once seen and rolled for. */
    private Player planned;
    /** Players already rolled for in this fall, so a failed roll stays failed until you land. */
    private final Set<Integer> rolled = new HashSet<>();
    /**
     * Players whose roll passed in this fall, with the time their reaction runs out: kept when the crosshair slips off
     * them for a moment, so coming back onto them neither rolls again nor loses the slam.
     */
    private final Map<Integer, Long> passed = new HashMap<>();
    /** This fall's Mace delay with its sub-tick jitter, -1 until it is rolled. */
    private int gapRoll = -1;
    private boolean slammedThisFall;
    /**
     * Who the last of its clicks went at, and on which of its ticks: the game runs the click later in the tick, after
     * the stage has moved on, and Hit Select asks about it then.
     */
    private Player clicked;
    private int clickedTick;
    private int ticks;
    private String why;

    public AutoStunSlam() {
        super("Auto Stun Slam", "Falling onto a player with a shield up at you: an axe hit disables the shield, and a mace "
                + "smash on the next tick lands in full. Picks both from your hotbar with their number keys, clicks "
                + "attack for each, and puts your slot back. You (or Auto Mace) aim; it never turns the camera.",
                Category.COMBAT);
        group("Chance and timing");
        successRate = add(new NumberSetting("Success rate", "How often it goes for the slam when one is there. It rolls "
                + "once per player per fall; a failed roll leaves that fall to you (or Auto Mace), as if you hadn't "
                + "reacted.", 100, 0, 100, 1).unit("%"));
        reaction = add(new RangeSetting("Reaction", "Random time from first seeing the raised shield under your crosshair "
                + "(up to 12 blocks off) before the axe may go out. It runs while you fall towards them, so the hit "
                + "still waits for reach after it.", 0, 50, 0, 300, 5)
                .unit(" ms"));
        timing = add(new ModeSetting("Hit timing", "Early: the axe goes out as soon as the slam fits. Late: it waits for "
                + "the last tick that still leaves room for the mace before you land or pass them, so the smash has the "
                + "most fall behind it (more damage, but it relies on your crosshair staying on them).",
                "Early", "Early", "Late"));
        maceDelay = add(new NumberSetting("Mace delay", "Ticks from the axe hit to the mace hit. 1 is the next tick, the "
                + "soonest real input allows; the shield stays down for 5 seconds, so more only spends fall time.",
                1, 1, 4, 1).unit(" ticks"));
        minFall = add(new NumberSetting("Min fall", "The fall the mace hit should have behind it at least. The game needs "
                + "more than 1.5 blocks for a smash at all, and the smash grows with the fall.", 2, 1.5, 20, 0.5)
                .unit(" blocks"));
        group("Hands");
        swapBack = add(new BoolSetting("Swap back", "Go back to the slot you had after the mace hit.", true));
        backDelay = add(new RangeSetting("Swap back after", "Random ticks after the mace hit before your slot goes back.",
                1, 2, 1, 10, 1).unit(" ticks").visibleWhen(swapBack::get));
        instance = this;
    }

    // =====================================================================================================
    // What other modules ask
    // =====================================================================================================

    /**
     * Whether this module is about to slam this player or is in the middle of it: Auto Mace leaves the hit to it (its
     * smash would only meet the shield), and Shield Breaker leaves the shield to its axe.
     */
    public static boolean handles(Entity e) {
        AutoStunSlam m = instance;
        if (m == null || !m.isEnabled() || mc.player == null || e == null) return false;
        if (m.clicked == e && m.ticks - m.clickedTick <= 1) return true;
        if (m.stage == Stage.MACE) return m.target == e;
        if (m.stage != Stage.IDLE || m.slammedThisFall || m.planned != e) return false;
        return m.blockingAtYou(m.planned) && m.findAxe() >= 0 && m.findMace() >= 0;
    }

    @Override
    public String modernOnly() {
        return "A 1.8 server has no shields or maces: there is nothing to slam.";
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
        if (stage != Stage.IDLE) finish();
        InputLock.release(this);
        reset();
    }

    private void reset() {
        stage = Stage.IDLE;
        target = null;
        planned = null;
        rolled.clear();
        passed.clear();
        gapRoll = -1;
        slammedThisFall = false;
        clicked = null;
        originalSlot = -1;
        why = null;
    }

    // =====================================================================================================
    // The tick
    // =====================================================================================================

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            if (stage != Stage.IDLE) InputLock.release(this);
            reset();
            return;
        }
        if (mc.player.onGround()) {
            // a new fall starts fresh: new rolls, a new slam
            rolled.clear();
            passed.clear();
            gapRoll = -1;
            planned = null;
            slammedThisFall = false;
        }
        stageTicks++;
        ticks++;
        switch (stage) {
            case IDLE -> look();
            case MACE -> mace();
            case BACK -> {
                if (--wait > 0) return;
                finish();
            }
        }
    }

    /** Waits for a slam to fit, and throws the axe hit when it does. */
    private void look() {
        Player p = lookedAtPlayer(PLAN_RANGE);
        if (p == null || !airborne() || slammedThisFall || !blockingAtYou(p) || TriggerBot.spared(p) || p.isCreative()) {
            planned = null;
            if (!slammedThisFall) why = null;
            return;
        }
        int axe = findAxe(), mace = findMace();
        if (axe < 0 || mace < 0) {
            planned = null;
            why = axe < 0 ? "no axe in hotbar" : "no mace in hotbar";
            return;
        }
        if (rolled.add(p.getId()) && ThreadLocalRandom.current().nextDouble() * 100 < successRate.get()) {
            // the roll, once per player per fall: a miss leaves the whole fall alone
            double lo = reaction.low(), hi = reaction.high();
            passed.put(p.getId(), System.nanoTime()
                    + Jitter.nanos((long) ((lo + ThreadLocalRandom.current().nextDouble() * (hi - lo)) * 1e6)));
        }
        Long ready = passed.get(p.getId());
        if (ready == null) {
            planned = null; // the roll missed this fall
            return;
        }
        planned = p;
        if (System.nanoTime() < ready) return; // still reacting
        if (crosshairPlayer() != p) {
            why = "closing in"; // planned from afar: the hit waits for them to come into reach
            return;
        }
        if (!free()) return;
        // Mace delay with the sub-tick jitter, rolled once a fall: the plan and the hit after it use the same gap
        if (gapRoll < 0) gapRoll = Jitter.ticks(maceDelay.intValue());
        int gap = gapRoll;
        double[] fall = new double[LOOKAHEAD + 1];
        boolean[] ok = window(p, LOOKAHEAD, fall);
        StunSlamMath.Call call = StunSlamMath.decide(ok, fall, gap, timing.is("Late"), minFall.get());
        if (call == StunSlamMath.Call.NO) {
            why = "no room for the mace";
            return;
        }
        if (call == StunSlamMath.Call.WAIT) {
            why = "waiting";
            return;
        }
        if (!InputLock.tryClaim(this)) {
            why = InputLock.holderName() + " has the hands";
            return;
        }
        originalSlot = InputSim.selectedSlot();
        axeSlot = axe;
        maceSlot = mace;
        InputSim.selectSlot(axe); // read before the click in the same input step: the axe is what hits
        if (!InputSim.click(mc.options.keyAttack)) {
            why = "bind attack";
            finish();
            return;
        }
        clicked(p);
        target = p;
        stage = Stage.MACE;
        stageTicks = 0;
        why = "slamming";
    }

    /** The mace hit, once the delay is up, while you are still falling with them under the crosshair. */
    private void mace() {
        if (InputLock.lost(this)) {
            stage = Stage.IDLE; // another module took the hands over: leave the slot to it
            target = null;
            return;
        }
        int gap = gapRoll >= 0 ? gapRoll : maceDelay.intValue();
        if (stageTicks < gap) return;
        if (!airborne() || mc.player.fallDistance <= StunSlamMath.SMASH_FALL || target == null || !target.isAlive()
                || stageTicks > gap + MACE_GRACE || !free()) {
            why = "slam missed";
            slammedThisFall = true;
            finish(); // landed, or they're gone: a mace hit now would be no smash
            return;
        }
        if (crosshairPlayer() != target) return; // the crosshair slipped off them: wait a little for it
        if (!isMace(mc.player.getInventory().getItem(maceSlot))) maceSlot = findMace();
        if (maceSlot < 0) {
            why = "no mace in hotbar";
            finish();
            return;
        }
        InputSim.selectSlot(maceSlot);
        if (InputSim.click(mc.options.keyAttack)) clicked(target);
        slammedThisFall = true;
        why = "slammed";
        if (swapBack.get() && originalSlot >= 0 && originalSlot != maceSlot) {
            stage = Stage.BACK;
            int lo = backDelay.lowInt(), hi = backDelay.highInt();
            wait = Jitter.ticks(lo + ThreadLocalRandom.current().nextInt(Math.max(1, hi - lo + 1)));
        } else {
            finish();
        }
    }

    // =====================================================================================================
    // The fall
    // =====================================================================================================

    /**
     * For this tick and the next ones, whether you will be in the air with this player in reach (they are taken to
     * keep moving as now), and the fall you will have. A click on tick {@code k} is made from where the move of tick
     * {@code k - 1} left you, so entry {@code k} is your state after {@code k} moves.
     */
    private boolean[] window(Player p, int ticks, double[] fall) {
        boolean[] ok = new boolean[ticks + 1];
        var me = mc.player;
        double x = me.getX(), y = me.getY(), z = me.getZ();
        double eye = me.getEyeY() - y;
        Vec3 v = me.getDeltaMovement();
        double vx = v.x, vy = v.y, vz = v.z;
        AABB box = me.getBoundingBox();
        double g = me.getGravity();
        double range = me.entityInteractionRange();
        Vec3 tm = p.position().subtract(p.xo, p.yo, p.zo);
        AABB tb = p.getBoundingBox();
        boolean air = airborne();
        double fd = me.fallDistance;
        fall[0] = fd;
        ok[0] = air && reach(x, y + eye, z, tb, range);
        for (int k = 1; k <= ticks; k++) {
            if (!air) {
                fall[k] = 0;
                continue;
            }
            Vec3 m = Entity.collideBoundingBox(me, new Vec3(vx, vy, vz), box.move(x - me.getX(), y - me.getY(),
                    z - me.getZ()), mc.level, List.of());
            boolean landed = vy < 0 && m.y > vy + 1e-7;
            x += m.x;
            y += m.y;
            z += m.z;
            if (m.y < 0) fd -= m.y;
            if (Math.abs(m.x - vx) > 1e-7) vx = 0;
            if (Math.abs(m.z - vz) > 1e-7) vz = 0;
            vy = (vy - g) * 0.98;
            vx *= 0.91;
            vz *= 0.91;
            air = !landed;
            fall[k] = air ? fd : 0;
            ok[k] = air && reach(x, y + eye, z, tb.move(tm.x * k, tm.y * k, tm.z * k), range);
        }
        return ok;
    }

    /** Whether a box is within reach of the eyes, the way the game measures it for an attack. */
    private static boolean reach(double ex, double ey, double ez, AABB b, double range) {
        double dx = Math.max(Math.max(b.minX - ex, 0), ex - b.maxX);
        double dy = Math.max(Math.max(b.minY - ey, 0), ey - b.maxY);
        double dz = Math.max(Math.max(b.minZ - ez, 0), ez - b.maxZ);
        return dx * dx + dy * dy + dz * dz <= range * range;
    }

    /** In the air on your own: a glide, water, a ladder or a ride is no smash. */
    private static boolean airborne() {
        var me = mc.player;
        return !me.onGround() && !me.isFallFlying() && !me.isInLiquid() && !me.onClimbable() && !me.isPassenger();
    }

    // =====================================================================================================
    // Who and what
    // =====================================================================================================

    /** The player under the crosshair, in reach, or null: who a click now would hit. */
    private static Player crosshairPlayer() {
        var camera = mc.getCameraEntity();
        if (camera == null) return null;
        HitResult hit = mc.player.raycastHitResult(1f, camera);
        return hit instanceof EntityHitResult e && e.getEntity() instanceof Player p && p != mc.player ? p : null;
    }

    /**
     * The player the crosshair is on out to {@code range} blocks, blocks in the way stopping it, or null. Seeing them
     * this early lets the roll and the reaction time pass while you fall towards them.
     */
    private static Player lookedAtPlayer(double range) {
        var camera = mc.getCameraEntity();
        if (camera == null) return null;
        Vec3 eye = camera.getEyePosition(1f);
        Vec3 dir = camera.getViewVector(1f);
        Vec3 end = eye.add(dir.scale(range));
        HitResult block = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE,
                camera));
        double max = block.getType() == HitResult.Type.MISS ? range : block.getLocation().distanceTo(eye);
        AABB area = camera.getBoundingBox().expandTowards(dir.scale(max)).inflate(1);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(camera, eye, eye.add(dir.scale(max)), area,
                e -> e instanceof Player && e != mc.player && !e.isSpectator() && e.isPickable(), max * max);
        return hit != null && hit.getEntity() instanceof Player p ? p : null;
    }

    /** Whether their shield is up (past its raise time) and faces you, so a hit from you would be blocked. */
    private boolean blockingAtYou(Player p) {
        if (p == null || !p.isAlive() || !p.isBlocking()) return false;
        ItemStack using = p.getUseItem();
        BlocksAttacks blocks = using.get(DataComponents.BLOCKS_ATTACKS);
        if (blocks == null) return false;
        double angle = 0;
        for (var r : blocks.damageReductions()) angle = Math.max(angle, r.horizontalBlockingAngle());
        if (angle <= 0) return false;
        return StunSlamMath.facing(p.getYHeadRot(), mc.player.getX() - p.getX(), mc.player.getZ() - p.getZ(), angle);
    }

    /** Whether the hands, the view and the screen are free for the clicks. */
    private boolean free() {
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed() || Freecam.active() != null) return false;
        if (mc.player.isUsingItem() || mc.player.isHandsBusy() || mc.player.isDeadOrDying()) return false;
        return !InputLock.heldByOther(this);
    }

    private static boolean isAxe(ItemStack s) {
        return s.is(ItemTags.AXES);
    }

    private static boolean isMace(ItemStack s) {
        return s.is(Items.MACE);
    }

    private int findAxe() {
        if (isAxe(mc.player.getMainHandItem())) return InputSim.selectedSlot();
        for (int i = 0; i < 9; i++) if (isAxe(mc.player.getInventory().getItem(i))) return i;
        return -1;
    }

    private int findMace() {
        if (isMace(mc.player.getMainHandItem())) return InputSim.selectedSlot();
        for (int i = 0; i < 9; i++) if (isMace(mc.player.getInventory().getItem(i))) return i;
        return -1;
    }

    private void clicked(Player p) {
        clicked = p;
        clickedTick = ticks;
    }

    /** Puts your slot back (if it was changed and nobody picked another since) and frees the hands. */
    private void finish() {
        if (swapBack.get() && originalSlot >= 0 && mc.player != null && mc.screen == null && !InputLock.lost(this)
                && InputSim.selectedSlot() != originalSlot
                && (InputSim.selectedSlot() == maceSlot || InputSim.selectedSlot() == axeSlot)) {
            InputSim.selectSlot(originalSlot);
        }
        originalSlot = -1;
        stage = Stage.IDLE;
        target = null;
        planned = null;
        InputLock.release(this);
    }
}
