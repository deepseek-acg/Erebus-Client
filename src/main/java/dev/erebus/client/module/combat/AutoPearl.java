package dev.erebus.client.module.combat;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.input.PlayerActs;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.WorldRender;
import dev.erebus.client.module.combat.pearl.PearlPlanner;
import dev.erebus.client.module.movement.AntiVoid;
import dev.erebus.client.module.movement.AutoClutch;
import dev.erebus.client.module.movement.BlockClutch;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ColorSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * One press: pearl to the best spot near the opponent and hit them as you arrive. On the modern side the hit can be
 * handed to Crystal Aura for the hit crystal; on the legacy (1.8) side it is a plain hit, with no crystal chain.
 *
 * <ol>
 * <li><b>Plan.</b> {@link PearlPlanner} flies every throw worth considering through the world and rates where each
 * puts you (reach, the low ground, terrain cover, line of sight, safety, flight time, the throw's spread, and a
 * crystal spot on the modern side) against
 * staying where you are. If you're already in reach and nothing beats it, there's no pearl: straight to the hit.</li>
 * <li><b>Aim and throw.</b> Pearl slot by its number key, the camera turned by synthetic mouse movement, and right
 * before the use click the throw is flown again from the exact view the camera landed on and from where you stand by
 * then. If it no longer lands well it falls back to the next best throw, or plans again.</li>
 * <li><b>Fly.</b> Your weapon goes in hand as the pearl leaves (so it charges in flight) and the camera turns to
 * where the opponent will be from where you'll land.</li>
 * <li><b>Hit and chain.</b> Once the teleport lands: aim at them, wait for the charge (already full on the 1.8 side),
 * and attack with the game's own click. On the modern side Crystal Aura is told the hit is coming in the same tick and runs its "After a hit" hit
 * crystal on them with its own settings (even if it's off, or set to another activation); the legacy side stops here.</li>
 * </ol>
 *
 * <p>Simulated input only. Press the key again to cancel. Another module taking the controls (Auto Totem) stops it.
 */
public final class AutoPearl extends Module {
    private enum Stage { PLAN, AIM, FLY, ENGAGE }

    /** Most time a planning tick may spend on the search before it continues next tick. */
    private static final long PLAN_BUDGET = 12_000_000L;
    /** The whole sequence gives up after this many ticks. */
    private static final int TIMEOUT = 200;
    /** A re-check this much worse than the plan means the landing has changed. */
    private static final double DEGRADED = 15;
    private static final float CHARGED = 0.9f;

    // pearl
    private final ModeSetting goal;
    private final NumberSetting range;
    private final BoolSetting skipInReach;
    private final NumberSetting minGain;
    private final NumberSetting maxFlight;
    private final NumberSetting minHealth;
    private final BoolSetting avoidCrystals;
    private final BoolSetting targetMobs;
    // hit crystal
    private final BoolSetting chain;
    private final ModeSetting weapon;
    private final BoolSetting waitCharge;
    private final NumberSetting reachWait;
    // camera
    private final RangeSetting turnSpeed;
    private final NumberSetting settleTicks;
    private final BoolSetting swapBack;
    // render
    private final BoolSetting showPath;
    private final ColorSetting pathColor;

    private Stage stage;
    private LivingEntity target;
    private PearlPlanner planner;
    private PearlPlanner.Plan plan;
    private int finalist;
    private int ticks;
    private int stageTick;
    private int settled;
    private final Jitter.Held settleRoll = new Jitter.Held();
    private int replans;
    private int originalSlot = -1;
    /** The slot this module picked last, so a swap back never undoes the player's own pick. */
    private int ourSlot = -1;
    /** Pearls already in the air when the click went out: none of them is this throw. */
    private java.util.Set<Integer> olderPearls = java.util.Set.of();
    private boolean offhandPearl;
    private int throwTick = -1;
    private int throwTries;
    private boolean throwConfirmed;
    private int pearlsBefore;
    private Vec3 lastPos;
    private int landedTick = -1;
    /** Our pearl's entity id once seen (−1 before), and the tick it was gone from the world (−1 while it flies). */
    private int pearlId = -1;
    private int pearlGoneTick = -1;
    private boolean hitSent;
    /** What the player does by hand meanwhile: their own slot pick ends the sequence. */
    private final PlayerActs.Watch hands = new PlayerActs.Watch();
    private int blockedTicks;

    @Override
    public String[] formerNames() {
        return new String[]{"Pearl Crystal"}; // until 0.9.6
    }

    public AutoPearl() {
        super("Auto Pearl", "Pearls to the best spot near your opponent and hits them as you land. Won't throw if the "
                + "landing isn't safe or if you're better off staying where you are.", Category.COMBAT);
        group("Pearl");
        goal = add(new ModeSetting("Goal", "Engage: land close enough to hit right away. Cover: land behind terrain, "
                + "but close enough to keep fighting. Auto: finds a balance between the two.",
                "Auto", "Auto", "Engage", "Cover"));
        range = add(new NumberSetting("Target range", "How far away an opponent can be, in blocks.", 16, 4, 32, 0.5).unit(" blocks"));
        skipInReach = add(new BoolSetting("Skip if in reach", "If your opponent is already in reach, only throw for a "
                + "much better spot. Otherwise just hit them.", true));
        minGain = add(new NumberSetting("Min gain", "How much better the new spot has to be than staying where you "
                + "are. Higher values throw less often.", 10, 0, 40, 1));
        maxFlight = add(new NumberSetting("Max flight", "The longest pearl flight to go for, in ticks. Longer flights "
                + "give your opponent more time to move.",
                40, 10, 80, 1).unit(" ticks"));
        minHealth = add(new NumberSetting("Min health after", "How much health you need to have left after the pearl "
                + "and any fall damage, in half hearts.", 6, 0, 20, 0.5));
        avoidCrystals = add(new BoolSetting("Avoid crystals", "Reject landings where an existing crystal could kill you. Hidden on the 1.8 side.", true).visibleWhen(() -> !LegacyMode.active()));
        targetMobs = add(new BoolSetting("Target mobs", "Also target hostile mobs.", false));

        group("Hit");
        chain = add(new BoolSetting("Chain hit crystal", "Follow up your hit with a hit crystal, using your Crystal "
                + "Aura settings. Works even if Crystal Aura is off. Modern side only.",
                true).visibleWhen(() -> !LegacyMode.active()));
        weapon = add(new ModeSetting("Weapon", "The weapon to hit with. It's taken out as you throw, so it charges "
                + "during the flight. Keep: don't switch.", "Sword", "Sword", "Axe", "Any", "Keep"));
        waitCharge = add(new BoolSetting("Wait for charge", "Wait until your weapon is charged, so you deal full "
                + "damage and can crit. Modern side only.", true).visibleWhen(() -> !LegacyMode.active()));
        reachWait = add(new NumberSetting("Reach wait", "Ticks to wait for the opponent to come into reach after landing.",
                20, 5, 60, 1).unit(" ticks"));

        group("Camera");
        turnSpeed = add(new RangeSetting("Turn speed", "How fast the camera turns, in degrees per second. It starts "
                + "fast and slows down as it lines up.", 400, 2000, 50, 3000, 10).unit("°/s").logScale());
        settleTicks = add(new NumberSetting("Settle time", "Ticks the camera must hold steady on the throw before the pearl is released.",
                1, 0, 5, 1));
        swapBack = add(new BoolSetting("Swap back", "Return to your previous slot if the throw is cancelled.", true));

        group("Render");
        showPath = add(new BoolSetting("Show path", "Draw the planned pearl path and landing spot.", true));
        pathColor = add(new ColorSetting("Path color", 0xFF7DD3FC).visibleWhen(showPath::get));
        addVisuals("Labels the landing with its reach, height, cover, and on modern servers its crystal spot.");
        advanced("Min gain", "Max flight", "Min health after", "Reach wait", "Settle time");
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
        stage = null;
        planner = null;
        plan = null;
        finalist = 0;
        ticks = 0;
        settled = 0;
        replans = 0;
        throwTick = -1;
        throwTries = 0;
        throwConfirmed = false;
        ourSlot = -1;
        olderPearls = java.util.Set.of();
        landedTick = -1;
        pearlId = -1;
        pearlGoneTick = -1;
        hitSent = false;
        blockedTicks = 0;
        offhandPearl = false;
        info = null;
        hands.reset();
        if (mc.player == null || mc.level == null) { // restored from the config at startup
            setEnabled(false, false);
            return;
        }
        lastPos = mc.player.position();
        originalSlot = InputSim.selectedSlot();
        if (mc.gui.screen() != null || Freecam.active() != null) {
            fail("close menus and freecam first");
            return;
        }
        target = pickTarget();
        if (target == null) {
            fail("no opponent within " + Math.round(range.get()) + " blocks");
            return;
        }
        if (InputLock.holder() instanceof AutoTotem || InputLock.holder() instanceof BlockClutch
                || InputLock.holder() instanceof AutoClutch || InputLock.holder() instanceof AntiVoid) {
            fail(holder() + " is saving you, try again");
            return;
        }
        // the player pressed the key: the hands are ours, whoever else had them
        InputLock.take(this);
        boolean inReach = reachTo(target) <= mc.player.entityInteractionRange() - 0.1 && Targets.visible(target);
        if (mc.player.isPassenger()) {
            if (inReach) engage();
            else fail("can't pearl while riding");
            return;
        }
        if (mc.player.getHealth() + mc.player.getAbsorptionAmount() - 5 < minHealth.get()) {
            if (inReach) engage();
            else fail("too low on health for the pearl's 5 damage");
            return;
        }
        if (!hasPearl()) {
            if (inReach) engage();
            else fail("no ender pearls in your hotbar or offhand");
            return;
        }
        // already in reach with the weapon charged: the hit can go out now, and a pearl would only cost it (the pearl
        // slot resets the charge, and the throw takes the best part of a second)
        if (inReach && skipInReach.get() && weaponOk(mc.player.getMainHandItem())
                && (!waitCharge.get() || LegacyMode.charge(mc.player) > CHARGED)) {
            engage();
            return;
        }
        // the pearl stays in the hotbar while the search runs: the weapon in hand keeps charging, and if the plan is
        // to stay, nothing was swapped for nothing
        planner = new PearlPlanner(target, options());
        setStage(Stage.PLAN);
    }

    @Override
    protected void onDisable() {
        // only stop a turn this module started: with no stage it never aimed, and the camera may be another module's
        boolean ours = stage != null && !InputLock.heldByOther(this);
        // a throw that never went out leaves the pearl in hand: put the player's slot back, unless they picked one
        boolean neverThrew = stage == Stage.PLAN || stage == Stage.AIM || (stage == Stage.FLY && !throwConfirmed);
        if (ours && MouseSim.active() && !MouseSim.returning()) MouseSim.stop();
        if (ours && neverThrew && mc.player != null && swapBack.get() && ourSlot >= 0
                && InputSim.selectedSlot() == ourSlot && originalSlot >= 0 && InputSim.selectedSlot() != originalSlot) {
            InputSim.returnSlot(originalSlot);
        }
        ourSlot = -1;
        InputLock.release(this);
        stage = null;
        planner = null;
        plan = null;
        target = null;
        info = null;
    }

    /** Ends the sequence with a message to the player. */
    private void fail(String why) {
        chat(why);
        setEnabled(false, false);
    }

    private void setStage(Stage s) {
        stage = s;
        stageTick = ticks;
        settled = 0;
    }

    private PearlPlanner.Options options() {
        PearlPlanner.Goal g = switch (goal.get()) {
            case "Engage" -> PearlPlanner.Goal.ENGAGE;
            case "Cover" -> PearlPlanner.Goal.COVER;
            default -> PearlPlanner.Goal.AUTO;
        };
        // no crystals in 1.8; Manual override refuses chained hit crystals, so do not plan landings around one
        boolean chainable = chain.get() && !LegacyMode.active() && hasItem(Items.END_CRYSTAL) && CrystalAura.chainingAllowed();
        float[] limits = chainable ? CrystalAura.chainLimits(target) : null; // the chained hit crystal is held to the aura's own limits
        float minCrystal = limits != null ? limits[0] : 4, maxSelf = limits != null ? limits[1] : 20;
        boolean avoid = avoidCrystals.get() && !LegacyMode.active(); // no crystals in 1.8
        return new PearlPlanner.Options(g, maxFlight.intValue(), minHealth.floatValue(), avoid,
                chainable, hotbarSlot(Items.OBSIDIAN) >= 0, minCrystal, maxSelf);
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
        Vec3 pos = mc.player.position();
        Vec3 before = lastPos;
        lastPos = pos;
        if (mc.player.isDeadOrDying()) {
            setEnabled(false, false);
            return;
        }
        if (InputLock.lost(this)) {
            if (stage == Stage.PLAN || stage == Stage.AIM) chat("stopped: " + holder() + " is using your hands");
            setEnabled(false, false);
            return;
        }
        hands.poll();
        if (hands.picked()) {
            // their key is only handled later this tick, so the slot held now still looks like ours: keep off it
            ourSlot = -1;
            fail("stopped: you switched slots");
            return;
        }
        if (ticks > TIMEOUT) {
            fail("took too long");
            return;
        }
        if (mc.gui.screen() != null && stage != Stage.FLY) {
            fail("a menu opened");
            return;
        }
        switch (stage) {
            case PLAN -> plan();
            case AIM -> aim();
            case FLY -> fly(before, pos);
            case ENGAGE -> engageTick();
        }
    }

    /** The hit went out this tick: the hands go back, so Crystal Aura can take them on its next tick. */
    @Override
    public void onTick() {
        if (!hitSent) return;
        hitSent = false;
        if (MouseSim.active() && !MouseSim.returning() && !InputLock.heldByOther(this)) MouseSim.stop();
        InputLock.release(this);
        setEnabled(false, false);
    }

    // ---- plan ----------------------------------------------------------------------------------------

    private void plan() {
        if (!targetValid()) {
            fail("the opponent is gone");
            return;
        }
        if (!hasPearl()) {
            fail("no ender pearls in your hotbar or offhand");
            return;
        }
        boolean reachable = inReachNow();
        if (!planner.step(PLAN_BUDGET)) {
            info = "planning";
            // the search takes a few ticks: the camera spends them on what's likely next, the opponent when they're in
            // reach (staying is likely), otherwise the best throw so far (the final one is usually close to it)
            PearlPlanner.Plan so = planner.provisional();
            if (reachable) MouseSim.aim(viewYaw(target), viewPitch(target), profile(), false);
            else if (so != null) MouseSim.aim(so.yaw(), so.pitch(), profile(), false);
            return;
        }
        PearlPlanner.Plan best = planner.best();
        boolean inReach = reachable;
        if (best == null) {
            if (inReach) engage();
            else fail("no pearl: " + planner.failure());
            return;
        }
        double gain = best.landing().score() - planner.stay().score();
        if (gain < minGain.get()) {
            if (inReach) engage();
            else fail("no throw beats where you stand");
            return;
        }
        if (inReach && skipInReach.get() && gain < minGain.get() * 2) {
            engage(); // in reach already: a pearl only costs time (and 5 damage) unless it's a clear win
            return;
        }
        plan = best;
        finalist = 0;
        info = null;
        setStage(Stage.AIM);
    }

    // ---- aim and throw -------------------------------------------------------------------------------

    private void aim() {
        if (!targetValid()) {
            fail("the opponent is gone");
            return;
        }
        if (!pearlInHand()) {
            // the pearl comes out only now the throw is decided; the camera starts its turn in the same tick
            MouseSim.aim(plan.yaw(), plan.pitch(), profile(), true);
            if (!selectPearl()) fail("no ender pearls in your hotbar or offhand");
            return; // the pick is handled by the game later this tick
        }
        ItemStack pearl = offhandPearl ? mc.player.getOffhandItem() : mc.player.getMainHandItem();
        if (mc.player.getCooldowns().isOnCooldown(pearl)) {
            if (mc.player.getCooldowns().getCooldownPercent(pearl, 0f) > 0.5f) {
                fail("ender pearl on cooldown");
                return;
            }
            info = "pearl cooldown";
        }
        MouseSim.aim(plan.yaw(), plan.pitch(), profile(), true);
        if (!MouseSim.settled()) {
            settled = 0;
            if (ticks - stageTick > 40) fallback("the camera couldn't line up the throw");
            return;
        }
        // Settle time with the sub-tick jitter, rolled once per still streak (the tick it began keys it)
        if (++settled <= settleRoll.ticks(settleTicks.intValue(), ticks - settled)) return;
        if (mc.player.getCooldowns().isOnCooldown(pearl)) return;
        if (mc.player.isUsingItem()) {
            info = "using an item";
            return;
        }
        // the use click goes to whatever the crosshair is on first: a chest, a door or an entity would take it
        HitResult look = Crosshair.current();
        // a player or a monster under the crosshair passes the click on to the pearl; anything else (a villager, a
        // horse, an item frame, a boat) may take it for itself
        boolean blocked = (look instanceof EntityHitResult eh && !(eh.getEntity() instanceof Player)
                && !(eh.getEntity() instanceof net.minecraft.world.entity.monster.Enemy))
                || (look instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && AnchorSequence.isClickable(mc.level.getBlockState(b.getBlockPos())));
        if (blocked) {
            info = "something clickable in the way";
            if (++blockedTicks > 4) {
                blockedTicks = 0;
                fallback("something clickable is in the way");
            }
            return;
        }
        // only now fly the throw again: with something in the way, re-checking it every tick was wasted work
        // the throw as the server will fly it: the exact view the camera is on, from where you stand now
        float yaw = mc.player.getYRot(), pitch = mc.player.getXRot();
        PearlPlanner.Plan now = planner.recheck(yaw, pitch);
        double stay = planner.stay().score();
        boolean good = now != null && now.landing().ok() && now.landing().score() >= plan.landing().score() - DEGRADED
                && now.landing().score() >= stay + minGain.get() * 0.5;
        if (!good) {
            fallback(now == null ? "it no longer lands" : now.landing().ok() ? "the landing got worse" : now.landing().why());
            return;
        }
        pearlsBefore = countPearls();
        olderPearls = ownPearlIds(); // a pearl thrown by hand a moment ago is not this throw
        if (!InputSim.use()) {
            fail("the use key has no bind");
            return;
        }
        plan = now;
        throwTick = ticks;
        throwConfirmed = false;
        info = null;
        setStage(Stage.FLY);
    }

    /** The plan stopped working: the next finalist, a fresh plan, or (in reach) just the hit. */
    private void fallback(String why) {
        var list = planner.finalists();
        while (++finalist < list.size()) {
            PearlPlanner.Plan p = planner.recheck(list.get(finalist).yaw(), list.get(finalist).pitch());
            if (p != null && p.landing().ok() && p.landing().score() >= planner.stay().score() + minGain.get() * 0.5) {
                plan = list.get(finalist);
                setStage(Stage.AIM); // a fresh turn, with its own time to line up
                return;
            }
        }
        if (replans++ < 2) {
            planner = new PearlPlanner(target, options());
            finalist = 0; // the new plan's first finalist, not the old list's second entry
            throwTries = 0;
            setStage(Stage.PLAN);
            return;
        }
        if (inReachNow()) engage();
        else fail("no pearl: " + why);
    }

    // ---- flight --------------------------------------------------------------------------------------

    private void fly(Vec3 before, Vec3 pos) {
        if (!throwConfirmed) {
            ItemStack pearl = offhandPearl ? mc.player.getOffhandItem() : mc.player.getMainHandItem();
            boolean gone = countPearls() < pearlsBefore || (pearl.is(Items.ENDER_PEARL) && mc.player.getCooldowns().isOnCooldown(pearl))
                    || ownPearl() != null;
            // the count and the cooldown are the client's own prediction, there the tick after the click; in creative
            // neither changes, and only the pearl itself (a round trip later) shows the throw went out
            int wait = mc.player.hasInfiniteMaterials() ? 20 : 3;
            if (gone) {
                throwConfirmed = true;
                selectWeapon(); // charges while the pearl flies
            } else if (ticks - throwTick >= wait) {
                if (throwTries++ < 1) {
                    setStage(Stage.AIM); // the click didn't take: once more
                    return;
                }
                fail("the throw didn't go out");
                return;
            } else {
                return;
            }
        }
        // our pearl, followed once it shows up: the server removes it in the tick it teleports you, so its removal is
        // the landing even when the teleport is too short to tell from walking
        if (pearlId < 0) {
            var e = ownPearl();
            if (e != null) pearlId = e.getId();
        } else if (pearlGoneTick < 0) {
            var e = mc.level.getEntity(pearlId);
            if (e == null || e.isRemoved()) pearlGoneTick = ticks;
        }
        // the teleport: a jump between two ticks that movement can't explain
        double jump = before == null ? 0 : pos.distanceTo(before);
        double moving = mc.player.getDeltaMovement().length();
        if (jump > Math.max(1.6, moving * 2 + 0.6)) {
            landedTick = ticks;
            engage();
            return;
        }
        if (pearlGoneTick >= 0 && ticks - pearlGoneTick >= 1) {
            // gone a tick ago and no jump since: a short teleport (or one that came in with the removal)
            landedTick = ticks;
            engage();
            return;
        }
        if (ticks - throwTick > plan.landing().ticks() + 40) {
            fail("the pearl never landed");
            return;
        }
        // meanwhile, turn to where they'll be from where you'll be
        if (targetValid()) {
            Vec3 eye = plan.landing().feet().add(0, mc.player.getEyeHeight(), 0);
            Vec3 to = target.getBoundingBox().getCenter().subtract(eye);
            float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
            float pitch = (float) Math.toDegrees(-Math.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)));
            MouseSim.aim(yaw, pitch, profile(), false);
        }
        info = "pearl in flight";
    }

    // ---- hit and chain -------------------------------------------------------------------------------

    private void engage() {
        if (landedTick < 0) landedTick = ticks;
        selectWeapon();
        setStage(Stage.ENGAGE);
    }

    private void engageTick() {
        if (!targetValid()) {
            fail("the opponent is gone");
            return;
        }
        int wslot = weaponSlot();
        if (wslot >= 0 && InputSim.selectedSlot() != wslot && !weaponOk(mc.player.getMainHandItem())) {
            InputSim.selectSlot(wslot);
            return;
        }
        double reach = reachTo(target);
        if (reach > mc.player.entityInteractionRange()) {
            info = "waiting for reach";
            MouseSim.aim(viewYaw(target), viewPitch(target), profile(), false);
            if (ticks - landedTick > reachWait.intValue()) fail(target.getName().getString() + " stayed out of reach");
            return;
        }
        Crosshair.Aim a = Crosshair.solve(target, Crosshair.AimPoint.NEAREST);
        if (a != null) MouseSim.aim(a.yaw(), a.pitch(), profile(), true);
        else MouseSim.aim(viewYaw(target), viewPitch(target), profile(), false);
        if (ticks - landedTick > reachWait.intValue() + 20) {
            fail("couldn't get a clean hit on " + target.getName().getString());
            return;
        }
        if (waitCharge.get() && LegacyMode.charge(mc.player) <= CHARGED) {
            info = "charging";
            return;
        }
        if (!handsReady()) return;
        if (!Crosshair.hits(Crosshair.current(), target)) {
            info = "lining up";
            return;
        }
        if (mc.options.keyAttack.isUnbound()) {
            fail("the attack key has no bind"); // don't arm the aura for a hit that can't go out
            return;
        }
        if (chain.get() && !LegacyMode.active()) { // nowhere to chain a crystal to on a 1.8 server
            String why = CrystalAura.chain(target); // before the click: it has to be listening when the attack goes out
            if (why != null) chat("hit without the crystal: " + why);
        }
        if (!InputSim.click(mc.options.keyAttack)) {
            fail("the attack key has no bind");
            return;
        }
        hitSent = true; // the hands go back at the end of this tick (onTick)
        info = null;
    }

    private boolean handsReady() {
        if (mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed()) return false;
        if (mc.player.isUsingItem() || mc.player.isHandsBusy()) return false;
        // the game drops an attack click right after a swing at nothing
        return ((dev.erebus.client.mixin.MinecraftAccess) mc).erebus$missTime() <= 0;
    }

    // =====================================================================================================
    // Helpers
    // =====================================================================================================

    private LivingEntity pickTarget() {
        Targets.Found f = Targets.find(range.get(), targetMobs.get(), false, false, "");
        LivingEntity best = null;
        double bestScore = Double.MAX_VALUE;
        for (LivingEntity le : f.list()) {
            if (le instanceof Player p && TriggerBot.spared(p)) continue;
            if (le.isPassenger()) continue;
            // the one you're looking at, then the closest
            double s = Targets.angleTo(le) * 0.5 + mc.player.distanceTo(le) * 2;
            if (s < bestScore) {
                bestScore = s;
                best = le;
            }
        }
        return best;
    }

    private boolean targetValid() {
        return PearlPlanner.plannable(target) && target.level() == mc.level && mc.player.distanceTo(target) <= range.get() + 16;
    }

    private boolean inReachNow() {
        return targetValid() && reachTo(target) <= mc.player.entityInteractionRange() - 0.1 && Targets.visible(target);
    }

    /** From your eyes to the nearest point of their hitbox: how the game measures attack reach. */
    private static double reachTo(LivingEntity le) {
        return Math.sqrt(le.getBoundingBox().distanceToSqr(mc.player.getEyePosition()));
    }

    private static float viewYaw(LivingEntity le) {
        Vec3 to = le.getBoundingBox().getCenter().subtract(mc.player.getEyePosition());
        return (float) Math.toDegrees(Math.atan2(-to.x, to.z));
    }

    private static float viewPitch(LivingEntity le) {
        Vec3 to = le.getBoundingBox().getCenter().subtract(mc.player.getEyePosition());
        return (float) Math.toDegrees(-Math.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)));
    }

    private MouseSim.Profile profile() {
        return new MouseSim.Profile(turnSpeed.highFloat(), turnSpeed.lowFloat(), 16f, 0.06f, 0f, 0f, 1e9f);
    }

    private String holder() {
        String h = InputLock.holderName();
        return h == null ? "another module" : h;
    }

    /** Whether a pearl is ready to throw: in the main hand, or in the offhand with nothing in the main hand to use first. */
    private boolean pearlInHand() {
        if (mc.player.getMainHandItem().is(Items.ENDER_PEARL)) {
            offhandPearl = false;
            return true;
        }
        if (mc.player.getOffhandItem().is(Items.ENDER_PEARL) && passive(mc.player.getMainHandItem())) {
            offhandPearl = true;
            return true;
        }
        return false;
    }

    /** Whether there is a pearl to throw, in the hotbar or the offhand (without picking it). */
    private boolean hasPearl() {
        return hotbarSlot(Items.ENDER_PEARL) >= 0 || mc.player.getOffhandItem().is(Items.ENDER_PEARL);
    }

    /** Gets a pearl ready: the hotbar's by its number key (picked later this tick), or the offhand's. */
    private boolean selectPearl() {
        if (pearlInHand()) return true;
        int slot = hotbarSlot(Items.ENDER_PEARL);
        if (slot >= 0) {
            InputSim.selectSlot(slot);
            ourSlot = slot;
            offhandPearl = false;
            return true;
        }
        if (mc.player.getOffhandItem().is(Items.ENDER_PEARL)) {
            // the main hand would use its own item first: put something passive there
            for (int i = 0; i < 9; i++) {
                if (passive(mc.player.getInventory().getItem(i))) {
                    InputSim.selectSlot(i);
                    ourSlot = i;
                    offhandPearl = true;
                    return true;
                }
            }
        }
        return false;
    }

    /** Puts the weapon in hand, unless one that fits already is (a swap resets the charge, even to another sword). */
    private void selectWeapon() {
        if (!weapon.is("Keep") && weaponOk(mc.player.getMainHandItem())) return;
        int slot = weaponSlot();
        if (slot >= 0) {
            InputSim.selectSlot(slot);
            ourSlot = slot;
        }
    }

    /** The hotbar slot of the weapon to hit with, or −1 to keep what's in hand. */
    private int weaponSlot() {
        if (weapon.is("Keep")) return -1;
        int any = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (weapon.is("Sword") && s.is(ItemTags.SWORDS)) return i;
            if (weapon.is("Axe") && s.is(ItemTags.AXES)) return i;
            if (any < 0 && Targets.weapon(s)) any = i;
        }
        return any;
    }

    private boolean weaponOk(ItemStack s) {
        if (weapon.is("Sword")) return s.is(ItemTags.SWORDS);
        if (weapon.is("Axe")) return s.is(ItemTags.AXES);
        return Targets.weapon(s);
    }

    private static boolean passive(ItemStack s) {
        return s.isEmpty() || s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES) || s.is(ItemTags.PICKAXES) || s.is(ItemTags.SHOVELS)
                || s.is(ItemTags.HOES) || s.is(Items.MACE) || s.is(Items.TOTEM_OF_UNDYING);
    }

    private static int hotbarSlot(net.minecraft.world.item.Item item) {
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().getItem(i).is(item)) return i;
        }
        return -1;
    }

    private static boolean hasItem(net.minecraft.world.item.Item item) {
        return hotbarSlot(item) >= 0 || mc.player.getOffhandItem().is(item);
    }

    /**
     * This throw's pearl near where it was thrown from, or null. The oldest one still flying: one thrown by hand
     * after the click is younger, and must never stand in for it.
     */
    private net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl ownPearl() {
        AABB around = mc.player.getBoundingBox().inflate(24);
        net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl oldest = null;
        for (var e : mc.level.getEntitiesOfClass(net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl.class,
                around)) {
            if (e.getOwner() == mc.player && e.tickCount < 30 && !olderPearls.contains(e.getId())
                    && (oldest == null || e.tickCount > oldest.tickCount)) oldest = e;
        }
        return oldest;
    }

    /** Every pearl of ours in the air right now, for the throw about to go out to be told apart from them. */
    private java.util.Set<Integer> ownPearlIds() {
        java.util.Set<Integer> ids = new java.util.HashSet<>();
        for (var e : mc.level.getEntitiesOfClass(net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl.class,
                mc.player.getBoundingBox().inflate(24))) {
            if (e.getOwner() == mc.player) ids.add(e.getId());
        }
        return ids;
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
    // Render
    // =====================================================================================================

    @Override
    public void onRenderWorld(WorldRender ctx) {
        PearlPlanner.Plan p = plan;
        if (!showPath.get() || p == null || (stage != Stage.AIM && stage != Stage.FLY)) return;
        int c = pathColor.get();
        double[] path = p.path();
        if (path != null) {
            for (int i = 3; i + 2 < path.length; i += 3) {
                Gizmos.line(new Vec3(path[i - 3], path[i - 2], path[i - 1]), new Vec3(path[i], path[i + 1], path[i + 2]), c, 2f)
                        .setAlwaysOnTop();
            }
        }
        Vec3 f = p.landing().feet();
        float w = mc.player == null ? 0.3f : mc.player.getBbWidth() / 2, h = mc.player == null ? 1.8f : mc.player.getBbHeight();
        AABB box = new AABB(f.x - w, f.y, f.z - w, f.x + w, f.y + h, f.z + w);
        dev.erebus.client.render.Visuals.glowBox(box, c, 1.8f, 0x50);
        if (p.landing().base() != null) {
            dev.erebus.client.render.Visuals.brackets(new AABB(p.landing().base()).inflate(0.04), 0xFFC084FC, 1.8f);
        }
    }

    @Override
    public void onRenderOverlay(dev.erebus.client.gui.Ui ui) {
        PearlPlanner.Plan p = plan;
        if (!visuals() || p == null || mc.gui.hud.isHidden() || (stage != Stage.AIM && stage != Stage.FLY)) return;
        PearlPlanner.Landing l = p.landing();
        String cover = l.cover() == 4 ? " · hole" : l.cover() == 3 ? " · covered" : "";
        String detail = String.format(java.util.Locale.ROOT, "reach %.1f · %s%.1f high%s%s", l.reach(), l.height() >= 0 ? "+" : "",
                l.height(), cover, l.base() != null ? " · crystal spot" : "");
        dev.erebus.client.render.Visuals.label(ui, l.feet().add(0, 2.3, 0), dev.erebus.client.render.font.Icon.TARGET, "Pearl", detail,
                pathColor.get());
    }

    @Override
    public String suffix() {
        if (info != null) return info;
        return stage == null ? null : switch (stage) {
            case PLAN -> "planning";
            case AIM -> "aiming";
            case FLY -> "in flight";
            case ENGAGE -> target != null ? target.getName().getString() : "hit";
        };
    }
}
