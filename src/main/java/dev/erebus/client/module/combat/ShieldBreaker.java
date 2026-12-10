package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Breaks a raised shield: when the player under your crosshair blocks with a shield facing you, it picks the axe from
 * your hotbar, hits once (an axe hit on a shield disables it for 5 seconds, whatever its charge), and goes back to the
 * slot you had. Real input only: the hotbar key for the swap, the attack key for the hit.
 *
 * <p>The swap reaches the server at the end of the tick it is made, so the hit waits a tick for it, the same as the
 * game needs from a player; meanwhile the hands are held, so Trigger Bot and Auto Clicker don't send a sword hit into
 * the shield on the same tick.
 */
public final class ShieldBreaker extends Module {
    private static ShieldBreaker instance;
    /** What the break is doing at a time. */
    private enum Stage { IDLE, REACTING, SWAPPED, HIT, BACK }

    private final RangeSetting reaction;
    private final BoolSetting swapBack;
    private final NumberSetting backDelay;
    private final BoolSetting onlyFacing;

    private Stage stage = Stage.IDLE;
    private long dueAt;
    private int wait;
    private int originalSlot = -1;
    private int axeSlot = -1;
    private Player target;
    /** No new break until this tick: a shield that was just hit is disabled for 5 s anyway. */
    private int cooldownUntil;
    private int ticks;
    private String why;

    public ShieldBreaker() {
        super("Shield Breaker", "When the player you're aiming at raises a shield towards you, swaps to the axe in your hotbar, "
                + "hits once to disable the shield for 5 seconds, and swaps back. Real hotbar and attack key presses.",
                Category.COMBAT);
        reaction = add(new RangeSetting("Reaction", "Random time between seeing the shield go up and starting the swap.", 60, 140,
                0, 400, 5).unit(" ms"));
        swapBack = add(new BoolSetting("Swap back", "Go back to the slot you had after the hit.", true));
        backDelay = add(new NumberSetting("Swap back after", "Ticks after the hit before swapping back.", 2, 1, 10, 1).unit(" ticks")
                .visibleWhen(swapBack::get));
        onlyFacing = add(new BoolSetting("Only facing you", "Only when the shield faces you: a shield only blocks hits from in front.",
                true));
        instance = this;
    }

    /** Whether it's breaking this player's shield right now: Trigger Bot holds its sword hit, which the shield would eat. */
    public static boolean busyWith(net.minecraft.world.entity.Entity e) {
        ShieldBreaker m = instance;
        return m != null && m.isEnabled() && m.stage != Stage.IDLE && m.target == e;
    }

    @Override
    public String modernOnly() {
        return "A 1.8 server has no shields: there is nothing for it to break.";
    }

    @Override
    protected void onEnable() {
        stage = Stage.IDLE;
        originalSlot = -1;
        target = null;
        why = null;
    }

    @Override
    protected void onDisable() {
        if (stage != Stage.IDLE) finish();
        InputLock.release(this);
    }

    @Override
    public String suffix() {
        return why;
    }

    @Override
    public void onPreTick() {
        ticks++;
        if (mc.player == null || mc.level == null) {
            stage = Stage.IDLE;
            InputLock.release(this);
            return;
        }
        switch (stage) {
            case IDLE -> look();
            case REACTING -> {
                if (!stillBlocking()) {
                    abort(null);
                    return;
                }
                if (System.nanoTime() < dueAt) return;
                if (!free() || !InputLock.tryClaim(this)) {
                    abort(null);
                    return;
                }
                originalSlot = InputSim.selectedSlot();
                if (originalSlot != axeSlot) InputSim.selectSlot(axeSlot);
                stage = Stage.SWAPPED; // the hit goes out next tick, once the server has the axe in hand
            }
            case SWAPPED -> {
                if (InputLock.lost(this) || !free()) {
                    finish();
                    return;
                }
                if (InputSim.selectedSlot() != axeSlot || !isAxe(mc.player.getMainHandItem())) {
                    finish(); // the swap didn't happen (or the axe is gone)
                    return;
                }
                if (!stillBlocking() || !aimedAt(target)) {
                    finish(); // they lowered it or you looked away: nothing to break
                    return;
                }
                if (!InputSim.click(mc.options.keyAttack)) {
                    why = "bind attack";
                    finish();
                    return;
                }
                why = "broke " + target.getName().getString() + "'s shield";
                cooldownUntil = ticks + 20;
                stage = Stage.HIT;
                wait = Jitter.ticks(backDelay.intValue());
            }
            case HIT -> {
                if (--wait > 0) return;
                finish();
            }
            default -> finish();
        }
    }

    /** Waits for a player under the crosshair to raise a shield at you. */
    private void look() {
        if (ticks < cooldownUntil || !free()) return;
        HitResult hit = crosshair();
        if (!(hit instanceof EntityHitResult e) || !(e.getEntity() instanceof Player p) || p == mc.player) return;
        if (!blocking(p) || TriggerBot.spared(p) || p.isCreative()) return;
        if (AutoStunSlam.handles(p)) return; // a stun slam is coming: its own axe hit breaks the shield
        int slot = findAxe();
        if (slot < 0) {
            why = "no axe in hotbar";
            return;
        }
        why = null;
        target = p;
        axeSlot = slot;
        double lo = reaction.low(), hi = reaction.high();
        dueAt = System.nanoTime() + Jitter.nanos((long) ((lo + ThreadLocalRandom.current().nextDouble() * (hi - lo)) * 1e6));
        stage = Stage.REACTING;
    }

    private HitResult crosshair() {
        var camera = mc.getCameraEntity();
        return camera == null ? null : mc.player.raycastHitResult(1f, camera);
    }

    private boolean aimedAt(Player p) {
        return crosshair() instanceof EntityHitResult e && e.getEntity() == p;
    }

    private boolean stillBlocking() {
        return target != null && target.isAlive() && blocking(target);
    }

    /** Whether they're holding a shield up, towards you if Only facing you is on. */
    private boolean blocking(Player p) {
        ItemStack using = p.getUseItem();
        if (!p.isUsingItem() || !using.has(DataComponents.BLOCKS_ATTACKS)) return false;
        if (!onlyFacing.get()) return true;
        Vec3 look = p.getViewVector(1f);
        Vec3 toYou = mc.player.position().subtract(p.position());
        return look.x * toYou.x + look.z * toYou.z > 0; // in front of them
    }

    /** Whether the hands, the view and the screen are free for the swap and the hit. */
    private boolean free() {
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed() || Freecam.active() != null) return false;
        if (mc.player.isUsingItem() || mc.player.isHandsBusy() || mc.player.isDeadOrDying()) return false;
        if (MouseSim.active()) return false;
        return !InputLock.heldByOther(this);
    }

    private static boolean isAxe(ItemStack s) {
        return s.is(ItemTags.AXES);
    }

    private int findAxe() {
        if (isAxe(mc.player.getMainHandItem())) return InputSim.selectedSlot();
        for (int i = 0; i < 9; i++) if (isAxe(mc.player.getInventory().getItem(i))) return i;
        return -1;
    }

    private void abort(String reason) {
        why = reason;
        stage = Stage.IDLE;
        target = null;
    }

    /** Swaps back (if it swapped) and frees the hands. */
    private void finish() {
        if (swapBack.get() && originalSlot >= 0 && originalSlot != axeSlot && InputSim.selectedSlot() == axeSlot && mc.screen == null) {
            InputSim.selectSlot(originalSlot);
        }
        originalSlot = -1;
        stage = Stage.IDLE;
        target = null;
        InputLock.release(this);
    }
}
