package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.mixin.MinecraftAccess;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

/**
 * Breaks a raised shield with mace smashes while you fall onto it: very short bursts of attack clicks, each a whole
 * smash on the shield, until it breaks. Why that works is in {@link NukerMath}. Once the shield is down, Auto Mace (or
 * the next click) lands the smash that is left on them.
 *
 * <p>It shares the moment with Auto Stun Slam, which takes a shield down with an axe instead: the two can't both work
 * one fall. Always takes every fall onto a shield; Chance rolls once per player and fall and leaves the misses to the
 * stun slam; Fall speed nukes only while you fall slowly enough for a good few clicks in reach, the slower the more,
 * and leaves faster falls to the stun slam. Without the stun slam to hand (off, no axe), it takes the fall either way.
 *
 * <p>It never aims: the crosshair is yours or Auto Mace's, which keeps turning onto them and leaves the clicks to this
 * module. Real input only: the mace's number key and attack clicks, through the game's own input step.
 */
public final class ShieldNuker extends Module {
    private static ShieldNuker instance;
    /** How high your feet are over their head when the head comes into reach, as a fall from straight above goes. */
    private static final double CONTACT_ABOVE = 1.4;

    private final ModeSetting mode;
    private final NumberSetting chance;
    private final NumberSetting maxSpeed;
    private final RangeSetting perTick;
    private final RangeSetting burst;
    private final RangeSetting pause;
    private final NumberSetting minFall;
    private final BoolSetting swapBack;

    /** Players rolled for in this fall, and the ones whose roll passed. Forgotten when you land. */
    private final Set<Integer> rolled = new HashSet<>();
    private final Set<Integer> rolledIn = new HashSet<>();
    /** Players it has clicked on in this fall: a fall that speeds up past Max fall speed keeps going on them. */
    private final Set<Integer> latched = new HashSet<>();
    private NukerMath.Bursts bursts;
    private Player target;
    /** The slot you had before it picked the mace, to go back to when you land, and the mace's. */
    private int originalSlot = -1, maceSlot = -1;
    /** The fall the server has, which the client's own does not follow after a rise ({@link ServerFall}). */
    private final ServerFall serverTrack = new ServerFall();
    private double serverFall;
    private int clicks;
    private String why;

    public ShieldNuker() {
        super("Shield Nuker", "Breaks your opponent's raised shield with bursts of mace smashes while you fall onto "
                + "it.", Category.COMBAT);
        group("When");
        mode = add(new ModeSetting("Mode", "Always: every fall onto a raised shield. Chance: a share of them, the rest "
                + "left to Auto Stun Slam. Fall speed: only while you fall slowly enough for a good few hits, faster "
                + "falls left to Auto Stun Slam.", "Chance", "Always", "Chance", "Fall speed"));
        chance = add(new NumberSetting("Chance", "How often it takes a fall onto a raised shield, rolled once per "
                + "player and fall. The others go to Auto Stun Slam, or, without it, to this module anyway.",
                50, 0, 100, 5).unit("%").visibleWhen(() -> mode.is("Chance")));
        maxSpeed = add(new NumberSetting("Max fall speed", "The fastest you may be falling for it to start. Slower is "
                + "better: you stay in reach for more hits on the shield.", 20, 5, 60, 1).unit(" blocks/s")
                .visibleWhen(() -> mode.is("Fall speed")));

        group("Bursts");
        perTick = add(new RangeSetting("Clicks per tick", "How many attack clicks go out in each tick of a burst. "
                + "Each one is a whole smash on the shield.", 2, 3, 1, 4, 1).unit(" clicks"));
        burst = add(new RangeSetting("Burst", "How many ticks a burst lasts. Each one is random in this range.",
                2, 3, 1, 8, 1).unit(" ticks"));
        pause = add(new RangeSetting("Pause", "How many ticks between bursts. Each one is random in this range.",
                1, 2, 0, 6, 1).unit(" ticks"));
        minFall = add(new NumberSetting("Min fall", "How far you must have fallen. Past 1.5 blocks every hit is a "
                + "smash, which wears a shield down by its whole damage. Shorter falls are left to "
                + "the other modules.", 1.5, 1.5, 10, 0.5).unit(" blocks"));

        group("Hands");
        swapBack = add(new BoolSetting("Swap back", "Return to your previous slot if it switched to the mace.", true));
        advanced("Clicks per tick", "Burst", "Pause", "Min fall");
        instance = this;
    }

    @Override
    public String modernOnly() {
        return "Shields and maces need 1.21, so there is nothing to nuke on a 1.8 server.";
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
        stop();
        if (mc.player != null) swapBack(true);
        reset();
    }

    private void reset() {
        rolled.clear();
        rolledIn.clear();
        latched.clear();
        target = null;
        bursts = null;
        why = null;
        originalSlot = maceSlot = -1; // a slot from the world you left is not one to go back to in the next
        serverTrack.reset();
        serverFall = 0;
    }

    // ------------------------------------------------------------------------------------------------ for the others

    /**
     * Whether this module takes the fall onto this player's raised shield: Auto Stun Slam then leaves it alone, Auto
     * Mace leaves the clicks to it, and Hit Select lets them all through (a blocked hit leaves a hurt window with
     * nothing taken, which it would otherwise hold the next clicks for).
     */
    public static boolean takes(Player p) {
        ShieldNuker m = instance;
        return m != null && m.isEnabled() && mc.player != null && p != null && m.wants(p);
    }

    /** {@link #takes} for any entity. */
    public static boolean handles(Entity e) {
        return e instanceof Player p && takes(p);
    }

    /** Whether the fall onto this player is one to nuke: falling, a mace at hand, their shield up, and the mode. */
    private boolean wants(Player p) {
        if (!p.isAlive() || p.isCreative() || TriggerBot.spared(p)) return false;
        if (!AutoStunSlam.airborne() || mc.player.getDeltaMovement().y >= 0) return false;
        if (findMace() < 0 || !AutoStunSlam.shieldUpAt(p)) return false;
        // your feet are about 1.4 above their head when it comes into reach
        double drop = mc.player.getY() - (p.getBoundingBox().maxY + CONTACT_ABOVE);
        if (!NukerMath.farEnough(serverFall, drop, minFall.get())) return false;
        if (rolled.add(p.getId()) && ThreadLocalRandom.current().nextDouble() * 100 < chance.get()) {
            rolledIn.add(p.getId()); // once per player and fall: a miss stays a miss until you land
        }
        // the speed the fall will have once their head is in reach, not the speed now
        double speed = NukerMath.speedAt(mc.player.getDeltaMovement().y, drop) * 20;
        return NukerMath.takes(NukerMath.Mode.of(mode.get()), rolledIn.contains(p.getId()), AutoStunSlam.canSlam(),
                speed, maxSpeed.get(), latched.contains(p.getId()));
    }

    // ------------------------------------------------------------------------------------------------ the tick

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            stop();
            reset();
            return;
        }
        serverFall = serverTrack.update(mc.player, serverFall, AutoMace.keyPush());
        if (landed()) {
            stop();
            swapBack(false);
            newFall();
            why = null;
            return;
        }
        // a rise in the air (a Wind Burst bounce, a wind charge) ends the fall too: the next one rolls afresh
        if (mc.player.getDeltaMovement().y > 0) newFall();
        Player p = AutoStunSlam.planTarget();
        if (p == null || !wants(p)) {
            if (target != null) {
                why = target.isAlive() && !AutoStunSlam.shieldUpAt(target) ? "shield down" : null;
                stop();
            }
            return;
        }
        // the server's fall: after a rise the client's still holds the last one, and a click on it is a plain hit
        if (serverFall <= Math.max(StunSlamMath.SMASH_FALL, minFall.get())) {
            why = "falling";
            letGo();
            return;
        }
        if (AutoStunSlam.crosshairPlayer() != p) {
            why = "aim at them"; // Auto Mace turns onto them, which it only does while the hands are free
            letGo();
            return;
        }
        if (!free()) {
            letGo();
            return;
        }
        if (target != p) {
            target = p;
            bursts = new NukerMath.Bursts(range(burst), range(pause), range(perTick));
            clicks = 0;
        }
        int n = bursts.next(() -> ThreadLocalRandom.current().nextDouble());
        if (n == 0) {
            why = "nuking (" + clicks + ")";
            letGo(); // a pause between bursts: Auto Mace keeps the crosshair on them meanwhile
            return;
        }
        // claimed on every tick that clicks: a module that took the hands by force may still have them, or may have
        // let go, and without the lock a module after this one could pick its own slot in this same input step
        if (!InputLock.tryClaim(this)) {
            why = InputLock.holderName() + " has the hands";
            return;
        }
        int mace = findMace();
        if (originalSlot < 0) originalSlot = InputSim.selectedSlot();
        maceSlot = mace;
        // the number key is read before the clicks in the same input step: the mace is what hits
        if (InputSim.selectedSlot() != mace) InputSim.selectSlot(mace);
        latched.add(p.getId());
        for (int i = 0; i < n; i++) {
            if (!InputSim.click(mc.options.keyAttack)) {
                why = "bind attack";
                stop();
                return;
            }
            clicks++;
        }
        why = "nuking (" + clicks + ")";
    }

    /** Whether the fall is over: on the ground, in water or lava, on a ladder, or dead. */
    private boolean landed() {
        var me = mc.player;
        return me.onGround() || me.isInLiquid() || me.onClimbable() || me.isDeadOrDying();
    }

    /** A new fall: each player is rolled for again, and none is being nuked yet. */
    private void newFall() {
        rolled.clear();
        rolledIn.clear();
        latched.clear();
    }

    /** Lets go of the hands for a tick it doesn't click, keeping the target and its bursts. */
    private void letGo() {
        InputLock.release(this);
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
        if (mc.player.isHandsBusy()) {
            why = "hands busy";
            return false;
        }
        // the game drops attack clicks while its miss cooldown runs (ten ticks after a swing that hit nothing)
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

    /**
     * Done with this target: the hands are free again. The mace stays in hand for the rest of the fall: with the shield
     * down, the smash that is left on them is the point of it all.
     */
    private void stop() {
        target = null;
        bursts = null;
        InputLock.release(this);
    }

    /**
     * Landed: your slot goes back if it switched to the mace and you still hold it. While another module has the
     * hands (Auto Mace finishing its smash) or a screen is open, it waits and tries again on the next tick, unless this
     * is the {@code last} try (switching off).
     */
    private void swapBack(boolean last) {
        if (originalSlot < 0) return;
        if (!swapBack.get() || originalSlot == maceSlot || InputSim.selectedSlot() != maceSlot) {
            originalSlot = -1; // nothing to give back, or you picked a slot yourself since
            return;
        }
        if (mc.gui.screen() != null || InputLock.heldByOther(this)) {
            if (last) originalSlot = -1;
            return;
        }
        InputSim.selectSlot(originalSlot);
        originalSlot = -1;
    }

    private int findMace() {
        if (mc.player.getMainHandItem().is(Items.MACE)) return InputSim.selectedSlot();
        for (int i = 0; i < 9; i++) if (mc.player.getInventory().getItem(i).is(Items.MACE)) return i;
        return -1;
    }

    private static int[] range(RangeSetting r) {
        return new int[]{r.lowInt(), r.highInt()};
    }
}
