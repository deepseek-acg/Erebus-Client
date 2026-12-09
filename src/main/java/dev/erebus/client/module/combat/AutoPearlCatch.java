package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.WorldRender;
import dev.erebus.client.module.combat.pearl.PearlCatchMath;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ColorSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * One press: looks straight up, throws an ender pearl, then a wind charge up into it. The pearl catches the charge in
 * mid-air and its owner is teleported to where the pearl was at the catch, which is a pearl catch: the fastest way to
 * gain height for a mace, or a short teleport.
 *
 * <p>The throw is the Nyx pearl-up. The pearl is thrown with the view at pitch −90; the wind charge follows on the same
 * line while you are still and it passes with a safe margin, and is aimed at the pearl's future point while you move.
 * The pearl falls and slows; the wind charge has no gravity and keeps all of its speed, so it runs into the pearl from
 * below. The charge goes out after a short delay (five ticks by default, the same as Nyx), and the camera stays on the
 * line until it is out.
 *
 * <p>Both throws pick up the thrower's movement ({@code Projectile.shootFromRotation} adds it). Moving opens a gap that
 * grows with the catch's height, so the straight line is trusted only when you are still and it passes with a safe
 * margin. A stop, a jump or a fall can take the pearl further off it. When you move, or the line is thin or gone, the
 * module points the charge at the pearl's future point, by one direct point-at turn with the charge's own movement
 * taken out of it. That plan is replayed tick by tick and chosen only when it passes closer than the straight line; no
 * charge is spent when nothing catches.
 *
 * <p>Real use clicks and simulated mouse movement only: the camera turns through the player's sensitivity in whole
 * mouse steps, and the game sends both throws with the view it has at each click. The slot comes back after the charge.
 * The line is checked against blocks and entities on the way; water is not modelled.
 */
public final class AutoPearlCatch extends Module {
    private enum Stage { PEARL, CHARGE, CONFIRM }

    /** The whole sequence gives up after this many ticks. */
    private static final int TIMEOUT = 120;
    /** How long the pearl throw may take to line up before it is given up. */
    private static final int AIM_WAIT = 40;
    /** How long a catch may take to appear in the pearl's path before it is given up. */
    private static final int CATCH_WAIT = 45;
    /** The view both throws are made with: straight up. */
    private static final float UP_PITCH = -90f;

    private final NumberSetting chargeDelay;
    private final RangeSetting turnSpeed;
    private final BoolSetting swapBack;
    private final BoolSetting showPath;
    private final ColorSetting pathColor;

    private Stage stage;
    private int ticks;
    private int stageTicks;
    private int pearlTick = -1;
    private int originalSlot = -1;
    private int pickedSlot = -1;
    private int pickMark;
    private int pearlSlot = -1;
    private int chargeSlot = -1;
    private float pearlYaw;
    private float pearlPitch;
    private Vec3 throwEye;
    private double knownX, knownY, knownZ;
    private boolean throwOnGround;
    private int pearlId = -1;
    private boolean pearlSeen;
    private Set<Integer> olderPearls = Set.of();
    private PearlCatchMath.Plan plan;
    private Vec3 planEye;
    private boolean chargeSent;
    private boolean released;
    /** Where the player was at the end of the last tick, to tell the pearl's teleport from walking. */
    private Vec3 before;
    private boolean turning;
    private float lastYaw, lastPitch;
    private int confirmTicks;
    private int pearlsBefore = -1;

    public AutoPearlCatch() {
        super("Auto Pearl Catch", "One press: throws an ender pearl straight up, then a wind charge up into it. "
                + "The charge follows the same line while you are still and it catches with a margin; while you move, one "
                + "direct turn aims it at the pearl's future point. It is held back when no catch exists. Real use clicks, "
                + "simulated mouse movement, and your slot goes back.", Category.COMBAT);
        group("Throw");
        chargeDelay = add(new NumberSetting("Charge delay", "Ticks after the pearl before the wind charge goes out. Five "
                + "is the classic Nyx timing: quick, and still high enough for a mace. The module waits longer only while "
                + "the camera settles, and it never throws when no catch exists.", 5, 1, 20, 1)
                .unit(" ticks"));
        group("Camera");
        turnSpeed = add(new RangeSetting("Turn speed", "How fast the camera turns, in degrees per second: it starts at the high "
                + "end and eases down to the low end.", 350, 1500, 50, 3000, 10).unit("°/s").logScale());
        swapBack = add(new BoolSetting("Swap back", "Go back to the slot you had after the charge is thrown.", true));
        group("Render");
        showPath = add(new BoolSetting("Show path", "Draw the charge's line and the catch point while it lines up.", true));
        pathColor = add(new ColorSetting("Path color", 0xFF7DD3FC).visibleWhen(showPath::get));
        addVisuals("Labels the catch point with how soon and how high it is.");
    }

    @Override
    public String modernOnly() {
        return "Wind charges are a 1.21 item: a 1.8 server has none to throw.";
    }

    @Override
    protected boolean announcesToggle() {
        return false;
    }

    // =====================================================================================================
    // Start and stop
    // =====================================================================================================

    @Override
    protected void onEnable() {
        reset();
        if (mc.player == null || mc.level == null) { // restored from the config at startup
            setEnabled(false, false);
            return;
        }
        if (mc.player.isDeadOrDying() || mc.player.isSpectator()) {
            setEnabled(false, false);
            return;
        }
        originalSlot = InputSim.selectedSlot();
        if (mc.screen != null || Freecam.active() != null) {
            fail("close menus and freecam first");
            return;
        }
        if (mc.player.isUsingItem()) {
            fail("stop using your item first");
            return;
        }
        pearlSlot = hotbarSlot(Items.ENDER_PEARL);
        chargeSlot = hotbarSlot(Items.WIND_CHARGE);
        if (!hasPearl()) {
            fail("no ender pearls in your hotbar or offhand");
            return;
        }
        if (!hasCharge()) {
            fail("no wind charges in your hotbar or offhand");
            return;
        }
        InputLock.take(this); // the player pressed the key: the hands are ours
        stage = Stage.PEARL;
        stageTicks = 0;
        pearlYaw = mc.player.getYRot();
        pearlPitch = UP_PITCH;
    }

    @Override
    protected void onDisable() {
        releaseAim();
        if (!released) restoreSlot();
        InputLock.release(this);
        stage = null;
        plan = null;
        planEye = null;
        turning = false;
        info = null;
    }

    private void reset() {
        stage = null;
        ticks = 0;
        stageTicks = 0;
        pearlTick = -1;
        originalSlot = -1;
        pickedSlot = -1;
        pickMark = 0;
        pearlSlot = -1;
        chargeSlot = -1;
        pearlYaw = 0;
        pearlPitch = 0;
        throwEye = null;
        knownX = knownY = knownZ = 0;
        throwOnGround = false;
        pearlId = -1;
        pearlSeen = false;
        olderPearls = Set.of();
        plan = null;
        planEye = null;
        chargeSent = false;
        released = false;
        before = null;
        turning = false;
        confirmTicks = 0;
        pearlsBefore = -1;
        info = null;
    }

    /** Ends the sequence with a message to the player. */
    private void fail(String reason) {
        chat(reason);
        setEnabled(false, false);
    }

    // =====================================================================================================
    // The tick
    // =====================================================================================================

    @Override
    public void onPreTick() {
        if (stage == null) return;
        if (mc.player == null || mc.level == null) {
            setEnabled(false, false);
            return;
        }
        ticks++;
        if (mc.player.isDeadOrDying()) {
            setEnabled(false, false);
            return;
        }
        // only the two throws need the hands; the catch after them is watched without the lock
        if (stage != Stage.CONFIRM) {
            if (InputLock.lost(this)) {
                setEnabled(false, false); // another module took the hands: drop it
                return;
            }
            if (mc.screen != null) {
                fail("a menu opened");
                return;
            }
        }
        if (ticks > TIMEOUT) {
            fail("took too long");
            return;
        }
        stageTicks++;
        switch (stage) {
            case PEARL -> throwPearl();
            case CHARGE -> throwCharge();
            case CONFIRM -> confirmTick();
        }
    }

    /** The charge is out: the hands go back at the end of this tick, and only the teleport is still watched. */
    @Override
    public void onTick() {
        if (!chargeSent) return;
        chargeSent = false;
        releaseHands();
    }

    // ---- the pearl -----------------------------------------------------------------------------------

    private void throwPearl() {
        if (!pearlInHand()) {
            if (!hasPearl()) {
                fail("no ender pearls in your hotbar or offhand");
                return;
            }
            pickPearl();
            if (stageTicks > AIM_WAIT) fail("couldn't get a pearl in hand");
            return; // the game handles the pick later this tick
        }
        ItemStack pearl = mc.player.getMainHandItem().is(Items.ENDER_PEARL)
                ? mc.player.getMainHandItem() : mc.player.getOffhandItem();
        if (mc.player.getCooldowns().isOnCooldown(pearl)) {
            info = "pearl cooldown";
            if (stageTicks > AIM_WAIT) fail("ender pearl on cooldown");
            return;
        }
        aimAt(pearlYaw, UP_PITCH);
        if (!MouseSim.settled()) {
            info = "aiming up";
            if (stageTicks > AIM_WAIT) fail("the camera couldn't line up the throw");
            return;
        }
        if (!useReady()) {
            info = "waiting";
            if (stageTicks > AIM_WAIT) fail("can't throw right now");
            return;
        }
        // the exact state the use packet will carry: the view, the eyes, and the movement the server will add
        throwEye = new Vec3(mc.player.getX(), mc.player.getEyeY(), mc.player.getZ());
        pearlYaw = mc.player.getYRot();
        pearlPitch = mc.player.getXRot();
        knownX = mc.player.getX() - mc.player.xo;
        knownY = mc.player.getY() - mc.player.yo;
        knownZ = mc.player.getZ() - mc.player.zo;
        throwOnGround = mc.player.onGround();
        olderPearls = ownPearlIds();
        pearlId = -1;
        pearlSeen = false;
        pearlsBefore = countPearls();
        if (!InputSim.use()) {
            fail("the use key has no bind");
            return;
        }
        pearlTick = ticks;
        stage = Stage.CHARGE;
        stageTicks = 0;
        info = "pearl out";
    }

    // ---- the charge ----------------------------------------------------------------------------------

    private void throwCharge() {
        int elapsed = ticks - pearlTick;
        // hold the cam on the line while the pearl is on its way; once a rescue plan turns it, hold that instead
        if (turning) aimAt(lastYaw, lastPitch);
        if (!pearlWentOut()) {
            info = "waiting for the pearl";
            int wait = 3 + pingTicks() / 2;
            if (mc.player.hasInfiniteMaterials() && wait < 20) wait = 20;
            if (elapsed > wait) fail("the pearl didn't go out");
            return; // never spend a charge on a pearl that is not there
        }
        if (!chargeInHand()) {
            if (!hasCharge()) {
                fail("no wind charges in your hotbar or offhand");
                return;
            }
            pickCharge();
            if (stageTicks > AIM_WAIT) fail("couldn't get a wind charge in hand");
            return; // the game handles the pick later this tick
        }
        ItemStack charge = mc.player.getMainHandItem().is(Items.WIND_CHARGE)
                ? mc.player.getMainHandItem() : mc.player.getOffhandItem();
        if (mc.player.getCooldowns().isOnCooldown(charge)) {
            info = "charge cooldown";
            if (stageTicks > AIM_WAIT) fail("wind charge on cooldown");
            return;
        }
        if (!useReady()) {
            info = "waiting";
            if (stageTicks > AIM_WAIT) fail("can't throw right now");
            return;
        }
        PearlCatchMath.Pearl pearl = pearlNow();
        if (pearl == null) {
            fail("the pearl landed before the charge");
            return;
        }
        double mx = mc.player.getX() - mc.player.xo;
        double my = mc.player.getY() - mc.player.yo;
        double mz = mc.player.getZ() - mc.player.zo;
        List<Entity> blockers = nearbyBlockers();
        PearlCatchMath.Plan p = PearlCatchMath.solve(pearl, mc.player.getX(), mc.player.getEyeY(), mc.player.getZ(),
                mx, my, mz, mc.player.onGround(), mc.player.getYRot(),
                (fx, fy, fz, tx, ty, tz) -> clipHit(fx, fy, fz, tx, ty, tz, blockers));
        if (p == null) {
            info = "no catch";
            if (elapsed > CATCH_WAIT) fail("no catch before the pearl lands");
            return;
        }
        plan = p;
        planEye = new Vec3(mc.player.getX(), mc.player.getEyeY(), mc.player.getZ());
        info = p.straight() ? "straight up, in " + p.tick() : "steering, in " + p.tick();
        aimAt(p.yaw(), p.pitch());
        if (elapsed < chargeDelay.intValue()) return;
        if (!MouseSim.settled() || !viewOn(p)) return;
        if (!InputSim.use()) {
            fail("the use key has no bind");
            return;
        }
        chargeSent = true;
        before = mc.player.position();
        stage = Stage.CONFIRM;
        confirmTicks = 0;
        info = "checking";
    }

    // ---- the catch -----------------------------------------------------------------------------------

    /** Watches for the teleport to the catch point: the pearl puts you where it was when it caught the charge. */
    private void confirmTick() {
        confirmTicks++;
        if (pearlId < 0) ownPearl(); // the pearl can show up after the charge; mark it for Auto Hit Crystal
        Vec3 pos = mc.player.position();
        double jump = before == null ? 0 : pos.distanceTo(before);
        double moving = mc.player.getDeltaMovement().length();
        boolean teleported = jump > Math.max(1.6, moving * 2 + 0.6); // faster than the player's own movement
        boolean atCatch = plan != null && pos.distanceTo(new Vec3(plan.x(), plan.y(), plan.z())) < 1.75;
        before = pos;
        if (teleported || atCatch) {
            info = "caught";
            setEnabled(false, false);
            return;
        }
        int wait = (plan == null ? 10 : plan.tick()) + 12 + pingTicks();
        if (confirmTicks > wait) fail("the charge missed");
    }

    // =====================================================================================================
    // Hands, items and the camera
    // =====================================================================================================

    private boolean useReady() {
        return mc.screen == null && mc.mouseHandler.isMouseGrabbed()
                && !mc.player.isUsingItem() && !mc.player.isHandsBusy();
    }

    private static boolean passive(ItemStack s) {
        return s.isEmpty() || s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES) || s.is(ItemTags.PICKAXES)
                || s.is(ItemTags.SHOVELS) || s.is(ItemTags.HOES) || s.is(Items.MACE) || s.is(Items.TOTEM_OF_UNDYING);
    }

    private boolean pearlInHand() {
        return mc.player.getMainHandItem().is(Items.ENDER_PEARL)
                || (mc.player.getOffhandItem().is(Items.ENDER_PEARL) && passive(mc.player.getMainHandItem()));
    }

    private boolean chargeInHand() {
        return mc.player.getMainHandItem().is(Items.WIND_CHARGE)
                || (mc.player.getOffhandItem().is(Items.WIND_CHARGE) && passive(mc.player.getMainHandItem()));
    }

    private boolean hasPearl() {
        return pearlSlot >= 0 || mc.player.getOffhandItem().is(Items.ENDER_PEARL);
    }

    private boolean hasCharge() {
        return chargeSlot >= 0 || mc.player.getOffhandItem().is(Items.WIND_CHARGE);
    }

    private void pickPearl() {
        if (pearlSlot >= 0) {
            pick(pearlSlot);
            return;
        }
        int slot = passiveSlot(); // the offhand's pearl is used only while the main hand's item does nothing
        if (slot >= 0) pick(slot);
    }

    private void pickCharge() {
        if (chargeSlot >= 0) {
            pick(chargeSlot);
            return;
        }
        int slot = passiveSlot(); // likewise, the offhand's charge needs a main hand the game passes over
        if (slot >= 0) pick(slot);
    }

    private void pick(int slot) {
        InputSim.selectSlot(slot);
        pickedSlot = slot;
        pickMark = InputSim.pickCount();
    }

    /** A hotbar slot that does not use right-click, or the current one when it already is one. */
    private static int passiveSlot() {
        if (passive(mc.player.getMainHandItem())) return InputSim.selectedSlot();
        for (int i = 0; i < 9; i++) {
            if (passive(mc.player.getInventory().getItem(i))) return i;
        }
        return -1;
    }

    private void restoreSlot() {
        if (!swapBack.get() || mc.player == null) return;
        if (InputLock.heldByOther(this)) return; // someone else's hands: not ours to put the slot back
        if (pickedSlot < 0 || originalSlot < 0 || pickedSlot == originalSlot) return;
        if (InputSim.selectedSlot() != pickedSlot || InputSim.pickCount() != pickMark) return; // the player picked another
        InputSim.selectSlot(originalSlot);
        pickedSlot = -1;
    }

    private void releaseHands() {
        releaseAim();
        restoreSlot(); // before the lock goes: another module could pick a slot in between
        InputLock.release(this);
        pickedSlot = -1;
        released = true;
    }

    private static int hotbarSlot(net.minecraft.world.item.Item item) {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getItem(i).is(item)) return i;
        }
        return -1;
    }

    private MouseSim.Profile profile() {
        return new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), 16f, 0.08f, 0f, 0f, 1e9f);
    }

    private void aimAt(float yaw, float pitch) {
        MouseSim.aim(yaw, pitch, profile(), true);
        lastYaw = yaw;
        lastPitch = pitch;
        turning = true;
    }

    /** Gives the camera back only when this module is the one holding it. */
    private void releaseAim() {
        if (turning && MouseSim.active() && MouseSim.turningTo(lastYaw, lastPitch)) MouseSim.stop();
        turning = false;
    }

    private static boolean viewOn(PearlCatchMath.Plan p) {
        return Math.abs(Mth.wrapDegrees(mc.player.getYRot() - p.yaw())) <= 0.75f
                && Math.abs(mc.player.getXRot() - p.pitch()) <= 0.75f;
    }

    private static int pingTicks() {
        if (mc.getConnection() == null || mc.player == null) return 2;
        var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? 2 : Math.min(30, Math.max(0, Math.round(info.getLatency() / 50f)));
    }

    // =====================================================================================================
    // The pearl's state
    // =====================================================================================================

    /**
     * The pearl as it is now: the real entity once the server has sent it, otherwise the throw flown from the exact
     * state the use click was made with. Null once a pearl we saw is gone: it has landed or been caught, and a charge
     * now has nothing to meet.
     */
    private PearlCatchMath.Pearl pearlNow() {
        var real = ownPearl();
        if (real != null) {
            pearlSeen = true;
            Vec3 v = real.getDeltaMovement();
            return new PearlCatchMath.Pearl(real.getX(), real.getY(), real.getZ(), v.x, v.y, v.z);
        }
        if (pearlSeen) return null;
        PearlCatchMath.Pearl p = PearlCatchMath.Pearl.launch(throwEye.x, throwEye.y, throwEye.z,
                pearlYaw, pearlPitch, knownX, knownY, knownZ, throwOnGround);
        for (int i = 0; i < ticks - pearlTick; i++) p = p.step();
        return p;
    }

    /** This throw's pearl, or null. The newest pearl of ours that was not in the air before the click. */
    private ThrownEnderpearl ownPearl() {
        if (pearlId >= 0) {
            var e = mc.level.getEntity(pearlId);
            if (e instanceof ThrownEnderpearl p && p.getOwner() == mc.player && !p.isRemoved()) {
                markCatchPearl(pearlId);
                return p;
            }
            return null;
        }
        AABB around = mc.player.getBoundingBox().inflate(48);
        ThrownEnderpearl best = null;
        for (var e : mc.level.getEntitiesOfClass(ThrownEnderpearl.class, around)) {
            if (e.getOwner() != mc.player || olderPearls.contains(e.getId())) continue;
            if (best == null || e.tickCount > best.tickCount) best = e;
        }
        if (best != null) {
            pearlId = best.getId();
            markCatchPearl(pearlId);
        }
        return best;
    }

    /** Every pearl of ours in the air right now, so the one about to go out is told apart from them. */
    private Set<Integer> ownPearlIds() {
        Set<Integer> ids = new HashSet<>();
        for (var e : mc.level.getEntitiesOfClass(ThrownEnderpearl.class, mc.player.getBoundingBox().inflate(48))) {
            if (e.getOwner() == mc.player) ids.add(e.getId());
        }
        return ids;
    }

    /** The throw left the hand: a pearl of ours is out, or the stack's count or cooldown says it went. */
    private boolean pearlWentOut() {
        if (ownPearl() != null) return true;
        if (countPearls() < pearlsBefore) return true;
        ItemStack hand = mc.player.getMainHandItem();
        if (!hand.is(Items.ENDER_PEARL)) hand = mc.player.getOffhandItem();
        return hand.is(Items.ENDER_PEARL) && mc.player.getCooldowns().isOnCooldown(hand);
    }

    private static int countPearls() {
        int n = mc.player.getOffhandItem().is(Items.ENDER_PEARL) ? mc.player.getOffhandItem().getCount() : 0;
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (s.is(Items.ENDER_PEARL)) n += s.getCount();
        }
        return n;
    }

    // =====================================================================================================
    // Auto Hit Crystal
    // =====================================================================================================

    /** Pearls this module threw, so Auto Hit Crystal knows not to follow one after the hands go back. */
    private static final Map<Integer, Long> CATCH_PEARLS = new HashMap<>();
    private static final long CATCH_MARK_MS = 5000;

    /** True while this pearl is one this module threw for a catch. */
    public static boolean ownsPearl(int id) {
        Long at = CATCH_PEARLS.get(id);
        if (at == null) return false;
        if (System.currentTimeMillis() - at > CATCH_MARK_MS) {
            CATCH_PEARLS.remove(id);
            return false;
        }
        return true;
    }

    private static void markCatchPearl(int id) {
        long now = System.currentTimeMillis();
        CATCH_PEARLS.put(id, now);
        if (CATCH_PEARLS.size() > 8) CATCH_PEARLS.entrySet().removeIf(e -> now - e.getValue() > CATCH_MARK_MS);
    }

    /** Where along a move a block or an entity stops a projectile, as the fraction travelled, or -1. */
    private static double clipHit(double fx, double fy, double fz, double tx, double ty, double tz,
                                  List<Entity> blockers) {
        if (mc.level == null || mc.player == null) return 1;
        Vec3 from = new Vec3(fx, fy, fz);
        Vec3 to = new Vec3(tx, ty, tz);
        double len = from.distanceTo(to);
        if (len < 1e-9) return -1;
        double best = -1;
        BlockHitResult hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() != HitResult.Type.MISS) {
            best = Math.max(0, Math.min(1, from.distanceTo(hit.getLocation()) / len));
        }
        AABB path = new AABB(from, to).inflate(0.3);
        for (Entity e : blockers) {
            AABB box = e.getBoundingBox().inflate(0.3);
            if (!path.intersects(box)) continue;
            var at = box.clip(from, to);
            if (at.isEmpty()) continue;
            double f = from.distanceTo(at.get()) / len;
            if (f < 0 || f > 1) continue;
            if (best < 0 || f < best) best = f;
        }
        return best;
    }

    /** Entities that can stop a throw on the way: not you, not the pearl, not spectators. */
    private static List<Entity> nearbyBlockers() {
        AABB around = mc.player.getBoundingBox().inflate(24);
        List<Entity> list = new ArrayList<>();
        for (Entity e : mc.level.getEntities(mc.player, around,
                candidate -> candidate != mc.player && !candidate.isSpectator()
                        && !(candidate instanceof ThrownEnderpearl) && candidate.canBeHitByProjectile())) {
            list.add(e);
        }
        return list;
    }

    // =====================================================================================================
    // Status and render
    // =====================================================================================================

    @Override
    public String suffix() {
        if (stage == null) return null;
        return switch (stage) {
            case PEARL -> "aiming";
            case CHARGE -> plan == null ? "waiting" : "in " + plan.tick();
            case CONFIRM -> "checking";
        };
    }

    @Override
    public void onRenderWorld(WorldRender ctx) {
        PearlCatchMath.Plan p = plan;
        if (!showPath.get() || p == null || planEye == null) return;
        if (stage != Stage.CHARGE && stage != Stage.CONFIRM) return;
        Vec3 at = new Vec3(p.x(), p.y(), p.z());
        int color = pathColor.get();
        Gizmos.line(planEye, at, color, 2f).setAlwaysOnTop();
        AABB box = new AABB(at.x - 0.3, at.y - 0.3, at.z - 0.3, at.x + 0.3, at.y + 0.3, at.z + 0.3);
        dev.erebus.client.render.Visuals.glowBox(box, color, 1.6f, 0x50);
    }

    @Override
    public void onRenderOverlay(dev.erebus.client.gui.Ui ui) {
        PearlCatchMath.Plan p = plan;
        if (!visuals() || p == null || planEye == null || mc.options.hideGui) return;
        if (stage != Stage.CHARGE && stage != Stage.CONFIRM) return;
        String detail = String.format(Locale.ROOT, "in %d ticks · %.1f high", p.tick(), p.y() - planEye.y);
        dev.erebus.client.render.Visuals.label(ui, new Vec3(p.x(), p.y() + 1.2, p.z()),
                dev.erebus.client.render.font.Icon.TARGET, "Pearl catch", detail, pathColor.get());
    }
}
