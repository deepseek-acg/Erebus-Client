package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.mixin.MinecraftAccess;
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
import net.minecraft.world.item.component.AttackRange;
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
 * <p>It acts when you fall towards a player whose shield is raised towards you, and both an axe and a mace are in
 * your hotbar. The roll and the reaction time start when they are first found up to 12 blocks off (under or near the
 * crosshair, or Auto Mace's target), so they pass on the way down: a fall keeps someone in reach for only a few ticks.
 * The axe is picked by its number key and clicked in one input step, and with a gap of 0 the mace hit goes
 * out in that same step: attack is clicked twice, and the moment the axe hit has been sent the scroll wheel turns
 * to the mace, so the game sends the mace as held before the second attack. Both hits reach the server in one packet
 * run and are handled in one of its ticks: the axe takes the shield down, the mace smash lands in full. A slam then needs
 * just one tick with them in reach and you still in the air, which every fall has, however fast. With a gap of 1 to 4
 * the mace is picked by its number key and clicked that many ticks later instead, as long as you are still in the air
 * and the crosshair is still on them. Then your slot goes back. It never aims: the crosshair is yours, or Auto Mace's, which keeps turning onto them (a little sooner for a
 * slam) and leaves the hit to this module.
 *
 * <p>The gap is rolled from the Mace gap range for each fall, so not every slam looks the same. When the fall is too
 * fast for the one rolled, the slam goes out with the largest gap in the range that still fits instead of being lost.
 * The range starts at 1 by default: a gap of 0 changes the slot between two attacks of one tick, which the game's own
 * input never does (it reads the hotbar keys before the clicks), and Grim's PacketOrderE flags every one. Both hits
 * only share a tick within the plain 3-block reach: a spear stretches the axe hit alone, and Grim's Reach drops the
 * mace hit behind it. From further out the gap is at least 1.
 *
 * <p>The axe only goes out when the fall leaves room for the mace: each tick it flies your fall on, through the
 * blocks, and checks you will still be in the air, in reach and past the smash's fall when the mace is due. With Hit
 * timing on Late it waits for the last tick that still allows that, so the smash has the most fall behind it.
 *
 * <p>With a gap above 0, a real dive is too fast: falling a block and a half or more a tick, you pass through the
 * 3-block reach in one tick, and two hits on two ticks don't fit. Two things make room. With a spear in the hotbar (Spear reach), the pick for either
 * hit can be made with it the way {@link SpearSwap} does, so the axe goes out from up to 5.5 blocks and the mace follows
 * a tick later. And when there is still no room (Axe alone), the axe goes out on its own: the shield is then down for 5
 * seconds, so the next smash lands in full, where a smash into it would have been blocked whole.
 *
 * <p>A shield counts as up once the server will have it blocking by the time the hit gets there: it blocks after 5
 * ticks raised, and what you see of it is half a ping late, with the hit another half on the way.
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
    /** How far off the crosshair, in degrees, the player a fall is going at may be before the crosshair is on them. */
    private static final double PLAN_CONE = 20;
    /**
     * The farthest a hit picked with the spear goes out from. The server takes an axe or mace hit up to 6 blocks off
     * (the 3-block reach plus its 3 to spare, {@code ServerGamePacketListenerImpl.handleInteract}), measured to where it
     * has them, which is ahead of where you see them: half a block is kept for that.
     */
    private static final double SPEAR_CAP = 5.5;
    /** What {@link #via} answers when neither pick is on them. */
    private static final int NO_PICK = -2;
    /** What {@link #via} answers when the plain pick is on them. */
    private static final int PLAIN = -1;

    private final NumberSetting successRate;
    private final RangeSetting reaction;
    private final ModeSetting timing;
    private final RangeSetting maceGap;
    private final NumberSetting minFall;
    private final BoolSetting spearReach;
    private final BoolSetting axeAlone;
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
    /** A same-tick slam whose axe hit has not been confirmed yet (see attackSent). */
    private boolean slamPending;
    /**
     * Who the last of its clicks went at, and on which of its ticks: the game runs the click later in the tick, after
     * the stage has moved on, and Hit Select asks about it then.
     */
    private Player clicked;
    private int clickedTick;
    /** With Mace gap 0: the mace's slot, to scroll to once this tick's axe hit is sent (-1: none due). */
    private int maceAfterAxe = -1;
    private int maceAfterAxeTick = -1;
    private int ticks;
    private String why;

    public AutoStunSlam() {
        super("Auto Stun Slam", "Breaks your opponent's shield with an axe and smashes them with a mace right "
                + "after while you fall. You aim, it handles the swaps and clicks.",
                Category.COMBAT);
        group("Chance and timing");
        successRate = add(new NumberSetting("Success rate", "Chance to attempt the slam on each fall, rolled once per "
                + "player.", 100, 0, 100, 1).unit("%"));
        reaction = add(new RangeSetting("Reaction", "Reaction time between seeing the raised shield and hitting with the "
                + "axe.", 0, 50, 0, 300, 5).unit(" ms"));
        timing = add(new ModeSetting("Hit timing", "Early: swing as soon as there's time for both hits. Late: wait "
                + "for the last moment that works.", "Early", "Early", "Late"));
        maceGap = add(new RangeSetting("Mace gap",
                "Ticks between the axe and the mace, picked at random from this range "
                + "for each slam. 0 hits with both in the same tick, which some anticheats notice; hits past "
                + "3 blocks always leave at least 1.",
                1, 2, 0, 4, 1).unit(" ticks").legacyExact(0).formerDefault(4, 0, 1));
        minFall = add(new NumberSetting("Min fall", "Minimum fall distance behind the mace hit.", 2, 1.5, 20, 0.5)
                .unit(" blocks"));
        group("Fast dives");
        spearReach = add(new BoolSetting("Spear reach", "Use a spear from your hotbar for more reach on fast dives. "
                + "Turn this off on servers that don't allow the extra reach.", true));
        axeAlone = add(new BoolSetting("Axe alone", "Still hit with the axe if you can't fit both hits in. Disables "
                + "their shield for 5 seconds.", true));
        group("Hands");
        swapBack = add(new BoolSetting("Swap back", "Return to your previous slot after the mace hit.", true));
        backDelay = add(new RangeSetting("Swap back after", "Ticks after the mace hit before returning to your slot.",
                1, 2, 1, 10, 1).unit(" ticks").visibleWhen(swapBack::get));
        instance = this;
        advanced("Hit timing", "Mace gap", "Min fall", "Swap back after");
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
        if (e instanceof Player p && m.stage == Stage.IDLE && ShieldNuker.takes(p)) return false; // the nuker's fall
        if (m.clicked == e && m.ticks - m.clickedTick <= 1) return true;
        if (m.stage == Stage.MACE) return m.target == e;
        if (m.stage != Stage.IDLE || m.slammedThisFall || m.planned != e) return false;
        return m.blockingAtYou(m.planned) && m.findAxe() >= 0 && m.findMace() >= 0;
    }

    @Override
    public String modernOnly() {
        return "Shields and maces need 1.21, so there is nothing to slam on a 1.8 server.";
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
        maceAfterAxe = -1;
        rolled.clear();
        passed.clear();
        gapRoll = -1;
        slammedThisFall = false;
        slamPending = false;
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
        if (slamPending) {
            // the axe hit was not confirmed on its tick: the two clicks did not go at them, so this fall is not spent
            slamPending = false;
            slammedThisFall = false;
            why = "slam missed";
        }
        if (mc.player.onGround()) {
            // a new fall starts fresh: new rolls, a new slam
            rolled.clear();
            passed.clear();
            gapRoll = -1;
            planned = null;
            slammedThisFall = false;
            slamPending = false;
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
        Player p = planTarget();
        if (p == null || !airborne() || slammedThisFall || !blockingAtYou(p) || TriggerBot.spared(p) || p.isCreative()) {
            planned = null;
            if (!slammedThisFall) why = null;
            return;
        }
        if (ShieldNuker.takes(p)) {
            planned = null; // Shield Nuker breaks this shield with mace hits instead: the two can't share a fall
            why = "shield nuker";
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
        int via = via(p);
        if (via == NO_PICK) {
            why = "closing in"; // planned from afar: the hit waits for them to come into reach
            return;
        }
        if (!free()) return;
        // rolled once a fall, with the sub-tick jitter: the plan and the hit after it use the same gap
        if (gapRoll < 0) {
            gapRoll = Jitter.ticks(StunSlamMath.rollGap(maceGap.lowInt(), maceGap.highInt(),
                    ThreadLocalRandom.current().nextDouble()));
        }
        // the plain reach first: a slam it fits gets the most fall and needs nothing past it. The spear's reach only for
        // a fall too fast for that
        double[] fall = new double[LOOKAHEAD + 1];
        double plain = mc.player.entityInteractionRange();
        boolean[] ok = window(p, LOOKAHEAD, fall, plain);
        StunSlamMath.Fit fit = StunSlamMath.fit(ok, fall, gapRoll, maceGap.lowInt(), timing.is("Late"), minFall.get(),
                via == PLAIN && plainReach(p));
        double far = planReach();
        if (fit.call() == StunSlamMath.Call.NO && far > plain) {
            ok = window(p, LOOKAHEAD, fall, far);
            // never both hits in one tick out here: the spear only stretches the first
            fit = StunSlamMath.fit(ok, fall, Math.max(1, gapRoll), Math.max(1, maceGap.lowInt()), timing.is("Late"),
                    minFall.get());
        }
        StunSlamMath.Call call = fit.call();
        if (call == StunSlamMath.Call.WAIT) {
            why = "waiting";
            return;
        }
        // no room for the mace this fall: in a dive the axe still goes out alone (the shield is down for the next
        // smash); otherwise the fall is left to the other modules
        boolean alone = call == StunSlamMath.Call.NO;
        if (alone && !(axeAlone.get() && mc.player.fallDistance > StunSlamMath.SMASH_FALL)) {
            planned = null;
            why = "no room for the mace";
            return;
        }
        if (!InputLock.tryClaim(this)) {
            why = InputLock.holderName() + " has the hands";
            return;
        }
        originalSlot = InputSim.selectedSlot();
        axeSlot = axe;
        maceSlot = mace;
        if (via >= 0) InputSim.scrollTo(via); // the spear in hand for this tick's pick (see SpearSwap)
        InputSim.selectSlot(axe); // read before the click in the same input step: the axe is what hits
        if (!InputSim.click(mc.options.keyAttack)) {
            why = "bind attack";
            finish();
            return;
        }
        clicked(p);
        target = p;
        int gap = gapRoll = fit.gap(); // the one this slam goes with: shorter than the roll when the fall is too fast
        if (!alone && gap == 0) {
            // the mace hit in this same input step: a second attack click, with the mace scrolled to as soon as the
            // axe hit is out (attackSent). The pick both clicks use is this tick's, so both go at them
            InputSim.click(mc.options.keyAttack);
            maceAfterAxe = mace;
            maceAfterAxeTick = ticks;
            slamPending = true;
            slammedThisFall = true;
            why = "slammed";
            stageTicks = 0;
            afterHit(mace);
            return;
        }
        if (alone) {
            slammedThisFall = true;
            why = "axe alone";
            stageTicks = 0;
            afterHit(axe);
            return;
        }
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
        int gap = gapRoll; // set by the axe hit
        if (stageTicks < gap) return;
        if (!airborne() || mc.player.fallDistance <= StunSlamMath.SMASH_FALL || target == null || !target.isAlive()
                || stageTicks > gap + MACE_GRACE) {
            why = "slam missed";
            slammedThisFall = true;
            finish(); // landed, or they're gone: a mace hit now would be no smash
            return;
        }
        // A click now would be dropped by the game's miss cooldown or a one-tick item use. The axe already took the
        // shield down, so wait inside the grace instead of throwing the mace hit away and marking the fall done.
        if (!free()) return;
        int via = via(target);
        if (via == NO_PICK) return; // the crosshair slipped off them: wait a little for it
        if (!isMace(mc.player.getInventory().getItem(maceSlot))) maceSlot = findMace();
        if (maceSlot < 0) {
            why = "no mace in hotbar";
            finish();
            return;
        }
        if (via >= 0) InputSim.scrollTo(via);
        InputSim.selectSlot(maceSlot);
        if (InputSim.click(mc.options.keyAttack)) clicked(target);
        slammedThisFall = true;
        why = "slammed";
        afterHit(maceSlot);
    }

    /**
     * An attack has gone out (the attack's TAIL, after its packet). With Mace gap 0, the axe hit of this tick's slam:
     * the wheel turns to the mace now, so the second attack click of the same input step is the mace hit. The game
     * sends the slot it holds before each attack ({@code ensureHasSentCarriedItem}), so the server gets the axe hit,
     * the mace as held, and the mace hit, in that order, and handles all three in one of its ticks.
     */
    public static void attackSent(Player p, Entity hit) {
        AutoStunSlam m = instance;
        if (m == null || m.maceAfterAxe < 0 || mc.player == null || p != mc.player) return;
        int mace = m.maceAfterAxe;
        m.maceAfterAxe = -1;
        if (m.maceAfterAxeTick != m.ticks || hit != m.target || !isAxe(mc.player.getMainHandItem())) return;
        if (!isMace(mc.player.getInventory().getItem(mace))) return;
        m.slamPending = false; // the axe hit really went at them: this slam is real
        InputSim.scrollTo(mace);
    }

    /** After the last hit: the slot goes back after Swap back after, or now. */
    private void afterHit(int used) {
        if (swapBack.get() && originalSlot >= 0 && originalSlot != used) {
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
    private boolean[] window(Player p, int ticks, double[] fall, double range) {
        boolean[] ok = new boolean[ticks + 1];
        var me = mc.player;
        double x = me.getX(), y = me.getY(), z = me.getZ();
        double eye = me.getEyeY() - y;
        Vec3 v = me.getDeltaMovement();
        double vx = v.x, vy = v.y, vz = v.z;
        AABB box = me.getBoundingBox();
        double g = me.getGravity();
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
    static boolean airborne() {
        var me = mc.player;
        return !me.onGround() && !me.isFallFlying() && !me.isInLiquid() && !me.onClimbable() && !me.isPassenger();
    }

    // =====================================================================================================
    // Who and what
    // =====================================================================================================

    /** The player under the crosshair, in reach, or null: who a click now would hit. */
    static Player crosshairPlayer() {
        var camera = mc.getCameraEntity();
        if (camera == null) return null;
        HitResult hit = mc.player.raycastHitResult(1f, camera);
        return hit instanceof EntityHitResult e && e.getEntity() instanceof Player p && p != mc.player ? p : null;
    }

    /**
     * The player this fall is going at, or null: the one under the crosshair out to {@link #PLAN_RANGE}, else Auto
     * Mace's target, else the one in sight nearest the crosshair within {@link #PLAN_CONE} degrees. A long fall only
     * has the crosshair on them in its last ticks (Auto Mace turns onto them just in time), and the roll and the
     * reaction time start when they are first found here, so they have to be found well before that.
     */
    static Player planTarget() {
        Player p = lookedAtPlayer(PLAN_RANGE);
        if (p != null) return p;
        if (AutoMace.target() instanceof Player m && m != mc.player && m.isAlive() && mc.player.distanceTo(m) <= PLAN_RANGE) {
            return m;
        }
        Player best = null;
        double bestAngle = PLAN_CONE;
        for (Player q : mc.level.players()) {
            if (q == mc.player || q.isSpectator() || !q.isAlive() || mc.player.distanceTo(q) > PLAN_RANGE) continue;
            double a = Targets.angleTo(q);
            if (a < bestAngle && Targets.visible(q)) {
                best = q;
                bestAngle = a;
            }
        }
        return best;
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

    /**
     * Whether their shield is up and faces you, so a hit from you would be blocked. Up means blocking by the time a hit
     * sent now reaches the server: a shield blocks once it has been raised for its block delay (5 ticks,
     * {@code LivingEntity.getItemBlockingWith}), and the raise you see started half a ping earlier on the server, with
     * the hit taking the other half to get there. Waiting for the client's own {@code isBlocking} would start the slam a
     * ping late, after the smash had already gone into the shield.
     */
    private boolean blockingAtYou(Player p) {
        return shieldUpAt(p);
    }

    /** Whether {@code p}'s shield is up and faces you by the time a hit sent now arrives ({@link #blockingAtYou}). */
    static boolean shieldUpAt(Player p) {
        if (p == null || !p.isAlive() || !p.isUsingItem()) return false;
        ItemStack using = p.getUseItem();
        BlocksAttacks blocks = using.get(DataComponents.BLOCKS_ATTACKS);
        if (blocks == null || p.getTicksUsingItem() + pingTicks() < blocks.blockDelayTicks()) return false;
        double angle = 0;
        for (var r : blocks.damageReductions()) angle = Math.max(angle, r.horizontalBlockingAngle());
        if (angle <= 0) return false;
        return StunSlamMath.facing(p.getYHeadRot(), mc.player.getX() - p.getX(), mc.player.getZ() - p.getZ(), angle);
    }

    /**
     * How a click this tick reaches {@code p}: {@link #PLAIN} when the game's own pick is on them, the hotbar slot of a
     * spear when only a pick made with it is (and they are within {@link #SPEAR_CAP}), or {@link #NO_PICK}.
     */
    private int via(Player p) {
        if (crosshairPlayer() == p) return PLAIN;
        int spear = spear();
        if (spear < 0) return NO_PICK;
        EntityHitResult far = SpearSwap.pickWith(mc.player.getInventory().getItem(spear));
        if (far == null || far.getEntity() != p) return NO_PICK;
        return Math.sqrt(p.getBoundingBox().distanceToSqr(mc.player.getEyePosition())) <= SPEAR_CAP ? spear : NO_PICK;
    }

    /** Whether the crosshair is on {@code p} within the plain reach, whatever a spear in hand would add to it. */
    private static boolean plainReach(Player p) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 end = eye.add(mc.player.getViewVector(1f).scale(mc.player.entityInteractionRange()));
        AABB box = p.getBoundingBox();
        return box.contains(eye) || box.clip(eye, end).isPresent();
    }

    /**
     * The spear in the hotbar the picks may be made with, or -1: none, Spear reach off, a spear already in hand (it picks
     * at its own reach), or creative, where a number key can load a saved hotbar instead of picking a slot.
     */
    private int spear() {
        if (!spearReach.get() || mc.player.hasInfiniteMaterials()) return -1;
        if (mc.player.getMainHandItem().has(DataComponents.ATTACK_RANGE)) return -1;
        if (((MinecraftAccess) mc).erebus$missTime() > 0) return -1;
        return SpearSwap.spearSlot();
    }

    /** How far the hits can go out from this tick: the plain reach, or a spear's pick up to {@link #SPEAR_CAP}. */
    private double planReach() {
        double reach = mc.player.entityInteractionRange();
        int spear = spear();
        AttackRange r = spear < 0 ? null : mc.player.getInventory().getItem(spear).get(DataComponents.ATTACK_RANGE);
        return r == null ? reach : Math.max(reach, Math.min(SPEAR_CAP, SpearSwap.reach(r)));
    }

    /**
     * Whether a stun slam could be made now: the module on, with an axe and a mace in the hotbar. Shield Nuker leaves a
     * fall it rolled out of to it only then.
     */
    static boolean canSlam() {
        AutoStunSlam m = instance;
        return m != null && m.isEnabled() && mc.player != null && m.findAxe() >= 0 && m.findMace() >= 0;
    }

    /** The tab list's ping in whole ticks, at most 10. */
    private static int pingTicks() {
        if (mc.getConnection() == null || mc.player == null) return 2;
        var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? 2 : Math.min(10, Math.max(0, Math.round(info.getLatency() / 50f)));
    }

    /** Whether the hands, the view and the screen are free for the clicks, with the reason when they are not. */
    private boolean free() {
        if (mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed()) {
            why = "menu open";
            return false;
        }
        if (Freecam.active() != null) {
            why = "freecam";
            return false;
        }
        if (mc.player.isUsingItem()) {
            why = "using an item";
            return false;
        }
        if (mc.player.isDeadOrDying()) return false;
        if (mc.player.isHandsBusy()) {
            why = "hands busy";
            return false;
        }
        // The game drops attack clicks while its miss cooldown runs (ten ticks after a swing that hit nothing).
        // Queueing the axe or mace now would mark this fall as slammed while both clicks are thrown away.
        if (((MinecraftAccess) mc).erebus$missTime() > 0) {
            why = "attack cooldown";
            return false;
        }
        if (InputLock.heldByOther(this)) {
            why = InputLock.holderName() + " has the hands";
            return false;
        }
        return true;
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
        if (swapBack.get() && originalSlot >= 0 && mc.player != null && mc.gui.screen() == null && !InputLock.lost(this)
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
