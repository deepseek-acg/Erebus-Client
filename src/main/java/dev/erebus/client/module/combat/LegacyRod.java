package dev.erebus.client.module.combat;

import com.mojang.blaze3d.platform.InputConstants;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.PlayerActs;
import dev.erebus.client.module.combat.legacy.LegacyCombat;
import dev.erebus.client.module.combat.legacy.LegacyHitMemory;
import dev.erebus.client.module.combat.legacy.ThrowPath;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.util.Ping;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * Throws a fishing rod, snowball or egg at someone just out of reach, then goes back to the sword. In 1.8 these knock
 * back like a hit: the first one starts a combo from outside their reach, and one in the middle keeps a combo going when
 * they have been knocked too far for the sword.
 *
 * <p>It never turns the camera. It throws only while the flight from your own view hits them where they are going to be
 * ({@link ThrowPath}), with no block in the way, and not while your last hit still protects them on arrival. A rod is
 * held until its hook has had time to arrive, since putting it away takes the hook back; the others go at once.
 *
 * <p>Who it throws at follows Auto Clicker's Targets settings. Your own slot pick stops it, and so does an attack press
 * at someone in reach: the sword is back in hand for that click.
 */
public final class LegacyRod extends LegacyModule {
    /** The longest flight worth starting, in ticks: past this they have moved somewhere else. */
    private static final int MAX_FLIGHT = 14;
    /** Ticks a remote player is drawn behind where the server has them, on top of the ping. */
    private static final int DRAWN_BEHIND = 2;
    /** Within this many ticks of your last hit you are in a combo with them; after it, a throw starts a new one. */
    private static final int COMBO = 30;
    /** They move steadily when no step differs from the one before by more than this (blocks), for so many ticks. */
    private static final double STEADY = 0.06;
    private static final int STEADY_TICKS = 4;

    private final BoolSetting starts;
    private final BoolSetting extend;
    private final RangeSetting distance;
    private final RangeSetting pause;
    private final KeybindSetting key;
    private final BoolSetting rods;
    private final BoolSetting snowballs;
    private final BoolSetting eggs;

    private final PlayerActs.Watch hands = new PlayerActs.Watch();
    private final SlotLoan slot = new SlotLoan();
    private int ticks;
    private long nextAt;
    private boolean keyWasDown;
    /** Whether a throw is out and its item still in hand, until which tick, and whether it is a rod. */
    private boolean out, hook, seenHook;
    private int until;
    /** How each player nearby moved on the last tick, and for how many ticks it has been about the same. */
    private final Map<Integer, Pace> paces = new HashMap<>();
    private LivingEntity lastHit;
    private int lastHitAt = -1000;
    private String why;

    private record Pace(Vec3 step, int steady) {
    }

    public LegacyRod() {
        super("Auto Rod", "Throws a rod, snowball or egg at opponents just out of reach to start or extend a combo, "
                + "then goes back to your sword. You still have to aim.");
        starts = add(new BoolSetting("Start combos", "Throw at an opponent you haven't hit in the last 1.5 seconds.", true));
        extend = add(new BoolSetting("Extend combos", "Throw at an opponent you just hit who was knocked out of reach.",
                true));
        distance = add(new RangeSetting("Distance", "How far away they must be, from your eyes to their hitbox.", 3.4, 7, 3,
                12, 0.1).unit(" blocks"));
        pause = add(new RangeSetting("Pause", "Time between throws.", 900, 1400, 200, 5000, 50).unit(" ms"));
        key = add(new KeybindSetting("Throw key", "Throws right away wherever you look, without the checks above.",
                KeybindSetting.NONE));
        group("Items");
        rods = add(new BoolSetting("Fishing rods", "Throw fishing rods.", true));
        snowballs = add(new BoolSetting("Snowballs", "Throw snowballs. On some BedWars servers they spawn a silverfish.",
                true));
        eggs = add(new BoolSetting("Eggs", "Throw eggs. On some BedWars servers they build a bridge.", false));
    }

    @Override
    public String[] formerNames() {
        return new String[]{"Rod"};
    }

    @Override
    protected void onEnable() {
        hands.reset();
        nextAt = 0;
        keyWasDown = true; // the key may be down from binding or toggling: wait for a fresh press
        why = null;
        lastHit = null;
    }

    @Override
    protected void onDisable() {
        finish(true);
    }

    @Override
    public String suffix() {
        return out ? "thrown" : why;
    }

    @Override
    protected void onHit(LivingEntity target, boolean counts) {
        if (!counts) return;
        lastHit = target;
        lastHitAt = ticks;
    }

    @Override
    public void onPreTick() {
        ticks++;
        hands.poll();
        boolean down = keyDown();
        boolean asked = down && !keyWasDown;
        keyWasDown = down;
        watch();
        if (out) {
            follow();
            return;
        }
        why = null;
        if (!playing()) return;
        int item = item();
        if (item < 0) {
            why = "nothing to throw";
            return;
        }
        if (handsTaken() != null || mc.player.isUsingItem() || PlayerActs.work() != null || hands.picked()
                || InputSim.clickOrSlotQueued()) return;
        if (usesBlock()) return;
        boolean isHook = mc.player.getInventory().getItem(item).is(Items.FISHING_ROD);
        if (asked) {
            throwIt(item, isHook, MAX_FLIGHT);
            return;
        }
        if (System.nanoTime() < nextAt || Crosshair.current() instanceof EntityHitResult) return; // someone is in reach
        int flight = flightToTarget(isHook);
        if (flight > 0) throwIt(item, isHook, flight);
    }

    /**
     * Follows how they move. Someone turning around is, for a moment, standing still in the crosshair, and a throw made
     * then lands where they were: only a steady movement says where they will be when it arrives.
     */
    private void watch() {
        if (mc.level == null || mc.player == null) {
            paces.clear();
            return;
        }
        Map<Integer, Pace> now = new HashMap<>();
        for (Player p : mc.level.players()) {
            if (p == mc.player || p.distanceTo(mc.player) > 16) continue;
            Vec3 step = new Vec3(p.getX() - p.xo, 0, p.getZ() - p.zo);
            Pace old = paces.get(p.getId());
            boolean same = old != null && step.distanceTo(old.step()) <= STEADY;
            now.put(p.getId(), new Pace(step, same ? old.steady() + 1 : 0));
        }
        paces.clear();
        paces.putAll(now);
    }

    /** Ticks of the flight that hits the nearest opponent it may throw at, or -1 for none. */
    private int flightToTarget(boolean isHook) {
        TargetFilter rules = TargetFilter.current();
        int best = -1;
        double nearest = Double.MAX_VALUE;
        for (Player p : mc.level.players()) {
            if (p == mc.player || !p.isAlive() || p.isSpectator()) continue;
            double gap = gap(p);
            if (gap < distance.low() || gap > distance.high() || gap >= nearest) continue;
            boolean combo = p == lastHit && ticks - lastHitAt <= COMBO;
            if (!(combo ? extend.get() : starts.get()) || rules != null && rules.skips(p)) continue;
            Pace pace = paces.get(p.getId());
            if (pace == null || pace.steady() < STEADY_TICKS) continue;
            int flight = flight(p, pace.step(), isHook);
            if (flight < 0 || flight < LegacyHitMemory.ticksToOpen(p)) continue; // arrives in their hurt window
            best = flight;
            nearest = gap;
        }
        return best;
    }

    private int flight(Player p, Vec3 step, boolean isHook) {
        int behind = DRAWN_BEHIND + LegacyCombat.pingTicks(Ping.lowMs());
        double fall = p.onGround() ? 0 : p.getY() - p.yo;
        double floor = fall == 0 ? p.getY() : floorUnder(p);
        AABB box = p.getBoundingBox();
        Vec3 eye = mc.player.getEyePosition();
        Vec3 own = mc.player.position().subtract(mc.player.xo, mc.player.yo, mc.player.zo);
        if (mc.player.onGround()) own = new Vec3(own.x, 0, own.z);
        int flight = ThrowPath.hitTick(isHook, eye, mc.player.getYRot(), mc.player.getXRot(), own,
                t -> at(box, step, fall, floor - p.getY(), t + behind), MAX_FLIGHT);
        if (flight < 0) return -1;
        Vec3 there = at(box, step, fall, floor - p.getY(), flight + behind).getCenter();
        boolean clear = mc.level.clip(new ClipContext(eye, there, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                mc.player)).getType() == HitResult.Type.MISS;
        return clear ? flight : -1;
    }

    /** Their hitbox {@code t} ticks on: walking the same way, and falling no lower than the ground under them. */
    private static AABB at(AABB box, Vec3 step, double fall, double lowest, int t) {
        double y = 0, v = fall;
        if (fall != 0) {
            for (int i = 0; i < t; i++) {
                v = (v - 0.08) * 0.98;
                y += v;
            }
            y = Math.max(lowest, y);
        }
        return box.move(step.x * t, y, step.z * t);
    }

    private static double floorUnder(Player p) {
        Vec3 from = p.position();
        HitResult down = mc.level.clip(new ClipContext(from, from.add(0, -6, 0), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p));
        return down.getLocation().y;
    }

    /** Picks the item and uses it in this tick: the game handles the number key before the use key. */
    private void throwIt(int item, boolean isHook, int flight) {
        if (!InputLock.tryClaim(this)) return;
        slot.take(item);
        if (!InputSim.click(mc.options.keyUse)) {
            why = "bind use";
            finish(true);
            return;
        }
        out = true;
        hook = isHook;
        seenHook = false;
        // a hook goes back with the rod, so the rod stays out for its flight and the way there and back
        until = ticks + (isHook ? flight + LegacyCombat.pingTicks(Ping.ms()) + 2 : Math.max(1, Jitter.ticks(1)));
        double ms = pause.low() + ThreadLocalRandom.current().nextDouble() * (pause.high() - pause.low());
        nextAt = System.nanoTime() + (long) (Jitter.ms(ms) * 1e6);
    }

    private void follow() {
        if (mc.player == null || mc.level == null || mc.player.isDeadOrDying() || InputLock.lost(this) || hands.picked()) {
            finish(false); // your own pick stands
            return;
        }
        if (mc.screen != null) return; // no key works in a screen: put it back after
        FishingHook line = mc.player.fishing;
        boolean arrived = hook && (seenHook && line == null || line != null && line.getHookedIn() != null);
        seenHook |= line != null;
        boolean fight = hands.attacked() && Crosshair.current() instanceof EntityHitResult;
        if (arrived || fight || ticks >= until) finish(true);
    }

    private void finish(boolean giveBack) {
        if (!out && InputLock.holder() != this) return;
        out = false;
        if (giveBack && mc.player != null) slot.giveBack();
        else slot.drop();
        InputLock.release(this);
    }

    /** The hotbar slot of the item to throw: a rod first, as it comes back. */
    private int item() {
        int best = rods.get() ? find(s -> s.is(Items.FISHING_ROD)) : -1;
        if (best < 0 && snowballs.get()) best = find(s -> s.is(Items.SNOWBALL));
        if (best < 0 && eggs.get()) best = find(s -> s.is(ItemTags.EGGS));
        return best;
    }

    private static int find(Predicate<ItemStack> item) {
        for (int i = 0; i < 9; i++) {
            ItemStack s = mc.player.getInventory().getItem(i);
            if (item.test(s) && !mc.player.getCooldowns().isOnCooldown(s)) return i;
        }
        return -1;
    }

    private static boolean usesBlock() {
        return Crosshair.current() instanceof BlockHitResult b && b.getType() == HitResult.Type.BLOCK
                && AutoPot.clickable(mc.level.getBlockState(b.getBlockPos()));
    }

    private boolean keyDown() {
        int k = key.get();
        return k >= 0 && mc.player != null && mc.screen == null && InputConstants.isKeyDown(mc.getWindow(), k);
    }
}
