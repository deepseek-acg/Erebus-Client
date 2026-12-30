package dev.erebus.client.module.combat;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.PacketGate;
import dev.erebus.client.mixin.KeyMappingAccess;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.blockhit.BlockHitMath;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.util.Ping;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;
import dev.erebus.client.util.Swings;

/**
 * Blocks around your attacks. On a 1.8 server a sword blocks through the hit; on 1.21 a shield cannot stay up while the
 * game sends an attack (the game drops attack clicks while an item is in use), so the shield goes up right after the
 * hit instead. The module never clicks attack itself: it only works the use key. On 1.21 it holds the hands while the
 * shield is up, so the click modules wait for it to come down; on 1.8 it leaves them free because a sword block does
 * not stop a hit.
 *
 * <p>Manual and Lag roll Chance for each click. Require mouse down limits those modes to clicks made while the player
 * holds the use key. Auto pulses a block while the player holds attack on a valid target; on 1.21 it waits for a real
 * attack and blocks after it, because a shield in front of the click would eat the click. Predict watches nearby
 * players who are facing you and whose attack is close to ready, and raises the block ahead of the expected hit,
 * counting your round trip when Include ping is on; on 1.21 it comes down for each charged hit of your own. Lag holds
 * everything you send from the moment the block is released, so the server keeps the block up for the set delay and
 * then gets it all in the order you did it. It used to hold only the release: your next hit and steps went ahead of it,
 * and a server that sees someone hit and run at full speed behind a raised shield knows it's no normal client.
 *
 * <p>Real input only: the use key is pressed and released through the game's own input step, and the lag is the
 * connection's own packets held for a moment. No packet is crafted and no rotation is written.
 *
 * <p>Block Hit is hidden until the hidden terminal command <code>unlock</code> unlocks hidden modules for the
 * current session. That command prints a responsibility notice and is not listed by <code>help</code> or Tab
 * completion.
 */
public final class BlockHit extends Module {
    /** The block a manual click holds, in milliseconds. */
    private static final double HOLD_MS = 50;
    /** How far off a player may look and still be lining up a hit on you. */
    private static final double PREDICT_FACING = 60;
    /** How far away a player is watched for an incoming hit. */
    private static final double PREDICT_RANGE = 5;

    private enum Source { NONE, MANUAL, AUTO, PREDICT, LAG }

    private static BlockHit instance;

    private final NumberSetting chance;
    private final BoolSetting requireMouseDown;
    private final ModeSetting mode;
    private final NumberSetting lagDelay;
    private final NumberSetting predictMaxHurt;
    private final BoolSetting predictIncludePing;
    private final NumberSetting predictHoldAfter;

    private boolean blocking;
    private boolean pressedUse;
    private Source source = Source.NONE;
    private int holdUntil;
    private boolean lagging;
    private long lagReleaseAt;
    private boolean pendingManual;
    private boolean pendingAuto;
    private boolean pendingModule;
    /** The last tick an attack packet really went out, set by the attack hook. */
    private int lastAttackSentTick = -1000;
    /** Predict's shield came down for your hit on this tick, stays down until, and may do so again from. */
    private int wayFrom, wayUntil, nextWay;
    /** Attack clicks taken off the key while a shield was lowered for them; given back on the next tick. */
    private int heldClicks;
    private boolean lowerForClick;
    /** The hands stay ours until the end of the tick the shield went down, so no clicker sends into it. */
    private boolean releaseLockPending;
    private Source pendingSource = Source.NONE;
    private int autoNextStart;
    private int predictHoldUntil;
    private int ticks;
    private String why;

    public BlockHit() {
        super("Block Hit", "Blocks around your hits, with your sword on 1.8 and with your shield on 1.21.",
                Category.COMBAT);
        instance = this;
        hide();
        group("General");
        mode = new ModeSetting("Mode", "How the block is timed.", "Manual", "Manual", "Auto", "Predict", "Lag");
        chance = add(new NumberSetting("Chance", "Chance for a manual or module click to be a block hit.", 70, 0, 100, 1)
                .unit("%").visibleWhen(() -> mode.is("Manual") || mode.is("Lag")));
        requireMouseDown = add(new BoolSetting("Require mouse down", "Only block while you hold right click. This "
                + "only applies to 1.8.",
                true).visibleWhen(() -> mode.is("Manual") || mode.is("Lag")));
        add(mode);
        group("Lag");
        lagDelay = add(new NumberSetting("Delay", "How long your packets are held after the block, so the server "
                + "keeps it up.",
                50, 0, 500, 10).unit(" ms").visibleWhen(() -> mode.is("Lag")));
        group("Predict");
        predictMaxHurt = add(new NumberSetting("Maximum hurt time", "How far ahead an incoming hit is looked for.",
                50, 0, 200, 5).unit(" ms").visibleWhen(() -> mode.is("Predict")));
        predictIncludePing = add(new BoolSetting("Include ping", "Block earlier based on your ping, so your block is "
                + "up in time on the server.", true).visibleWhen(() -> mode.is("Predict")));
        predictHoldAfter = add(new NumberSetting("Hold after", "Ticks the block stays up after the threat is gone.",
                2, 0, 10, 1).unit(" ticks").visibleWhen(() -> mode.is("Predict")));
    }

    @Override
    protected void onEnable() {
        reset();
        ticks = 0;
        autoNextStart = 0;
        predictHoldUntil = 0;
        why = null;
    }

    @Override
    protected void onDisable() {
        releaseBlock(false);
        PacketGate.release(this);
        lagging = false;
        pendingManual = false;
        pendingAuto = false;
        pendingModule = false;
        giveClicksBack();
        InputLock.release(this);
        releaseLockPending = false;
        pendingSource = Source.NONE;
        source = Source.NONE;
        why = null;
    }

    @Override
    public String suffix() {
        if (blocking) {
            return switch (source) {
                case AUTO -> "auto";
                case PREDICT -> "predict";
                case LAG -> "lag";
                default -> "blocking";
            };
        }
        return lagging ? "lag" : why;
    }

    /** Called when the player physically presses attack in game. */
    public static void manualAttackPressed() {
        BlockHit m = instance;
        if (m == null || !m.isEnabled() || mc.player == null || mc.level == null || mc.gui.screen() != null) return;
        if (!LegacyMode.active() && m.blocking) {
            // The shield is up from an earlier block. The game would drop this click; lower the shield and take the
            // click off the key, then give it back next tick with the shield down.
            if (InputSim.heldPhysically(mc.options.keyUse)) {
                m.why = "right mouse held";
                return;
            }
            m.lowerForClick = true;
            return;
        }
        if (m.mode.is("Auto")) {
            // 1.21: the shield goes up after the hit, never in front of the click. 1.8: Auto's own pulse does it.
            if (!LegacyMode.active()) m.pendingAuto = true;
            return;
        }
        if (m.mode.is("Predict")) return;
        if (!m.mode.is("Manual") && !m.mode.is("Lag")) return;
        if (!m.chancePasses() || !m.requireMouse()) return;
        if (!m.free() || !m.canBlock()) return;
        if (LegacyMode.active()) {
            m.startBlock(m.mode.is("Lag") ? Source.LAG : Source.MANUAL, false);
        } else {
            // The game handles the attack first; the shield is raised at the end of this tick.
            m.pendingManual = true;
            m.pendingSource = m.mode.is("Lag") ? Source.LAG : Source.MANUAL;
        }
    }

    /** Called after an attack packet has gone out, so a post-hit shield only follows a real hit. */
    public static void attackedSent(Player player, Entity target) {
        BlockHit m = instance;
        if (m == null || player != mc.player) return;
        m.lastAttackSentTick = m.ticks;
    }

    /** Called just before a module queues an attack click. */
    public static void beforeAttackClick() {
        BlockHit m = instance;
        if (m == null || !m.isEnabled() || mc.player == null || mc.level == null || mc.gui.screen() != null) return;
        if (m.mode.is("Auto")) {
            // 1.8: Auto's own pulse does the blocking while attack is held. 1.21: follow a module click with the shield.
            if (!LegacyMode.active() && !m.blocking && m.autoTarget() != null) {
                m.pendingModule = true;
                m.pendingSource = Source.AUTO;
            }
            return;
        }
        if (!m.mode.is("Manual") && !m.mode.is("Lag")) return;
        if (!LegacyMode.active()) {
            // On 1.21 a shield in front of the click makes the game drop the click. The shield goes up after this
            // click instead, and it holds the hands while it is up, so the click modules wait for it to come down
            // rather than sending a click into it.
            if (m.blocking) return;
            if (!m.chancePasses() || !m.requireMouse()) return;
            if (!m.free() || !m.canBlock()) return;
            m.pendingModule = true;
            m.pendingSource = m.mode.is("Lag") ? Source.LAG : Source.MANUAL;
            return;
        }
        if (!m.chancePasses() || !m.requireMouse()) return;
        if (!m.free() || !m.canBlock()) return;
        m.startBlock(m.mode.is("Lag") ? Source.LAG : Source.MANUAL, false);
    }

    @Override
    public void onPreTick() {
        ticks++;
        if (mc.player == null || mc.level == null) {
            reset();
            return;
        }
        giveClicksBack();
        if (lowerForClick) {
            lowerForClick = false;
            if (blocking) {
                releaseBlock(false);
                holdAttackClicks();
            }
        }
        if (lagging && (!mode.is("Lag") || BlockHitMath.lagDue(lagReleaseAt, System.nanoTime()))) {
            PacketGate.release(this);
            lagging = false;
        }
        // A mode switch ends a block that belonged to the old mode; the new mode starts its own.
        if (blocking && source == Source.AUTO && !mode.is("Auto")) releaseBlock(false);
        if (blocking && source == Source.PREDICT && !mode.is("Predict")) releaseBlock(false);
        if (blocking && (source == Source.MANUAL || source == Source.LAG)) {
            if (mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed() || mc.player.isDeadOrDying()
                    || mc.player.isSpectator() || mc.player.isHandsBusy() || Freecam.active() != null
                    || InputLock.heldByOther(this) || AutoMace.smashComing()
                    || (mc.player.isUsingItem() && !usingShield())) {
                releaseBlock(false);
            } else if (LegacyMode.active() && requireMouseDown.get()
                    && !InputSim.heldPhysically(mc.options.keyUse)) {
                releaseBlock(source == Source.LAG);
            } else if (ticks >= holdUntil) {
                releaseBlock(source == Source.LAG);
            }
        }
        if (mode.is("Auto")) autoTick();
        else if (mode.is("Predict")) predictTick();
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) {
            reset();
            return;
        }
        // The shield went down this tick: the hands stay ours until now, after every clicker has ticked, so none of
        // them sent a click into the shield that was still up when the tick began. Not conditioned on the player's
        // own use key: if they hold right-click themselves, the lock must still come back to them next tick.
        if (releaseLockPending && !blocking) {
            InputLock.release(this);
            releaseLockPending = false;
        }
        if (!pendingManual && !pendingAuto && !pendingModule) return;
        boolean auto = pendingAuto && !pendingManual;
        boolean module = pendingModule && !pendingManual && !pendingAuto;
        Source s = pendingManual ? pendingSource : auto ? Source.AUTO : pendingSource;
        pendingManual = false;
        pendingAuto = false;
        pendingModule = false;
        if (mc.gui.screen() != null || mc.player.isDeadOrDying()) return;
        // On 1.21 the shield goes up only after an attack packet really went out: a click on air, a block break or a
        // click Hit Select held back does not raise it or take the hands.
        if (auto) {
            if (attackSentThisTick() && autoTarget() != null) startBlock(Source.AUTO, true);
        } else if (module) {
            // The module's click went out this tick: the shield follows it and holds the hands, so the next click
            // waits for the shield to come down instead of being eaten by it.
            if (attackSentThisTick()) startBlock(s, true);
        } else if (attackSentThisTick()) {
            startBlock(s, true);
        }
    }

    // =====================================================================================================
    // Modes
    // =====================================================================================================

    /** Auto: on 1.8 a block pulse while attack is held on a valid target; on 1.21 only after a real hit. */
    private void autoTick() {
        if (blocking && source == Source.AUTO && (AutoMace.smashComing() || !free())) {
            releaseBlock(false);
            return;
        }
        if (!LegacyMode.active()) {
            if (blocking && source == Source.AUTO && (autoTarget() == null || ticks >= holdUntil)) releaseBlock(false);
            return;
        }
        LivingEntity target = autoTarget();
        if (target == null) {
            if (blocking && source == Source.AUTO) releaseBlock(false);
            why = "no target";
            return;
        }
        if (!InputSim.heldPhysically(mc.options.keyAttack)) {
            if (blocking && source == Source.AUTO) releaseBlock(false);
            why = "hold attack";
            return;
        }
        if (blocking && source == Source.AUTO) {
            if (ticks >= holdUntil) {
                releaseBlock(false);
                autoNextStart = ticks + 2;
            }
            return;
        }
        if (blocking) return;
        if (ticks < autoNextStart) return;
        if (startBlock(Source.AUTO, false)) autoNextStart = ticks + holdTicks() + 2;
    }

    /**
     * Whether the shield is down, or now comes down, for your own charged hit on whoever is under your crosshair. It
     * goes back up right after the hit.
     */
    private boolean makeWay() {
        if (LegacyMode.active()) return false; // a sword block doesn't stop your hits
        if (ticks < wayUntil) {
            if (lastAttackSentTick < wayFrom) return true;
            wayUntil = nextWay = 0;
            return false;
        }
        boolean wants = (InputSim.attackHeldPhysically() || TriggerBot.running() || SilentAura.running())
                && autoTarget() != null;
        if (!BlockHitMath.makesWay(wants, mc.player.getAttackStrengthScale(0.5f), ticks, nextWay)) return false;
        wayFrom = ticks;
        wayUntil = ticks + BlockHitMath.MAKE_WAY_TICKS;
        nextWay = wayUntil + BlockHitMath.MAKE_WAY_PAUSE;
        if (blocking && source == Source.PREDICT) releaseBlock(false);
        why = "your hit";
        return true;
    }

    /** Predict: block ahead of a player who is facing you and whose attack is nearly ready. */
    private void predictTick() {
        if (AutoMace.smashComing()) {
            if (blocking && source == Source.PREDICT) releaseBlock(false);
            why = "your smash";
            return;
        }
        if (blocking && source == Source.PREDICT && !free()) {
            releaseBlock(false);
            return;
        }
        if (makeWay()) return;
        boolean threat = predictThreat();
        if (threat) {
            predictHoldUntil = ticks + predictHoldAfter.intValue();
            if (!blocking) startBlock(Source.PREDICT, false);
            return;
        }
        if (blocking && source == Source.PREDICT) {
            if (ticks >= predictHoldUntil) releaseBlock(false);
            return;
        }
        if (!blocking) why = null;
    }

    /** Whether a nearby player is lining up a hit that will be ready inside the lead. */
    private boolean predictThreat() {
        // A 1.21 shield takes 5 ticks to come up, so Predict starts that much earlier than an instant 1.8 sword block.
        int lead = BlockHitMath.predictLeadTicks(predictMaxHurt.get(), pingMs(), predictIncludePing.get(),
                LegacyMode.active() ? 0 : BlockHitMath.SHIELD_RAISE_TICKS);
        for (Player p : mc.level.players()) {
            if (p == mc.player || !p.isAlive() || p.isDeadOrDying() || p.isRemoved() || p.isSpectator()
                    || p.isCreative()) continue;
            if (TriggerBot.spared(p) || p.isInvisibleTo(mc.player)) continue;
            if (p.isUsingItem() || p.isBlocking()) continue;
            if (p.distanceTo(mc.player) > PREDICT_RANGE) continue;
            if (!Targets.visible(p)) continue;
            Vec3 to = mc.player.getBoundingBox().getCenter().subtract(p.getEyePosition());
            if (to.lengthSqr() < 1e-6) continue;
            double angle = Math.toDegrees(Math.acos(clamp(to.normalize().dot(p.getViewVector(1f)))));
            if (!BlockHitMath.facing(angle, PREDICT_FACING)) continue;
            // A swing already showing is the clearest sign; otherwise use the bar and the item's cooldown.
            if (Swings.justStarted(p, 2)) return true;
            int ready = BlockHitMath.ticksUntilReady(p.getAttackStrengthScale(0.5f),
                    p.getCurrentItemAttackStrengthDelay());
            if (ready <= lead + 1) return true;
        }
        return false;
    }

    /** The living target under the crosshair, in reach, that Auto may block around. */
    private LivingEntity autoTarget() {
        HitResult hit = Crosshair.current();
        if (!(hit instanceof EntityHitResult e) || !(e.getEntity() instanceof LivingEntity le)) return null;
        if (le == mc.player || !le.isAlive() || le.isDeadOrDying() || le.isRemoved() || le.isSpectator()) return null;
        if (!(le instanceof Player || le instanceof Enemy)) return null;
        if (le instanceof Player p) {
            if (p.isCreative() || TriggerBot.spared(p)) return null;
        }
        if (le.isInvisibleTo(mc.player)) return null;
        if (mc.player.distanceTo(le) > mc.player.entityInteractionRange() + 0.5) return null;
        return Targets.visible(le) ? le : null;
    }

    // =====================================================================================================
    // The use key
    // =====================================================================================================

    /** Whether the use key can be worked now: in game, the hands free, and no other item in use. */
    private boolean free() {
        if (mc.gui.screen() != null || !mc.mouseHandler.isMouseGrabbed()) {
            why = "menu open";
            return false;
        }
        if (Freecam.active() != null) {
            why = "freecam";
            return false;
        }
        if (mc.player.isSpectator() || mc.player.isDeadOrDying() || mc.player.isHandsBusy()) {
            why = "busy";
            return false;
        }
        if (InputLock.heldByOther(this)) {
            why = InputLock.holderName() + " has the hands";
            return false;
        }
        if (mc.player.isUsingItem() && !usingShield()) {
            why = "using an item";
            return false;
        }
        if (mc.options.keyUse.isDown() && !InputSim.heldPhysically(mc.options.keyUse) && !pressedUse) {
            why = "use key held";
            return false;
        }
        return true;
    }

    /** Whether there is something to block with: a sword on 1.8, a shield (with a sword or shield in hand) on 1.21. */
    private boolean canBlock() {
        if (LegacyMode.active()) {
            if (!mc.player.getMainHandItem().is(ItemTags.SWORDS)) {
                why = "need a sword";
                return false;
            }
            return true;
        }
        ItemStack main = mc.player.getMainHandItem();
        ItemStack off = mc.player.getOffhandItem();
        if (isShield(main)) {
            if (mc.player.getCooldowns().isOnCooldown(main)) {
                why = "shield disabled";
                return false;
            }
            return true;
        }
        if (main.is(ItemTags.SWORDS) && isShield(off)) {
            if (mc.player.getCooldowns().isOnCooldown(off)) {
                why = "shield disabled";
                return false;
            }
            return true;
        }
        why = "need a sword and shield";
        return false;
    }

    /**
     * Raises the use key for a block. {@code afterTick} is for a block started at the end of a tick. On 1.21 the hands
     * are taken too, so the click modules wait for the shield to come down instead of sending into it.
     */
    private boolean startBlock(Source s, boolean afterTick) {
        if (blocking) {
            if (s == Source.MANUAL || s == Source.LAG) holdUntil = Math.max(holdUntil, ticks + holdTicks());
            return false;
        }
        if (!free() || !canBlock()) return false;
        if (InputSim.heldPhysically(mc.options.keyUse)) {
            why = "right mouse held";
            return false;
        }
        if (usingShield()) {
            why = "shield up";
            return false;
        }
        if (mc.options.keyUse.isDown()) {
            why = "use key held";
            return false;
        }
        if (AutoMace.smashComing()) {
            why = "your smash";
            return false;
        }
        if (!LegacyMode.active() && !InputLock.tryClaim(this)) {
            why = InputLock.holderName() + " has the hands";
            return false;
        }
        if (LegacyMode.active() && InputLock.holder() == this) InputLock.release(this);
        releaseLockPending = false;
        if (lagging) {
            PacketGate.release(this);
            lagging = false;
        }
        InputSim.click(mc.options.keyUse);
        mc.options.keyUse.setDown(true);
        pressedUse = true;
        blocking = true;
        source = s;
        holdUntil = ticks + holdTicks() + (afterTick ? 1 : 0);
        why = null;
        return true;
    }

    /**
     * Lets the use key go, optionally holding the release packet so the server keeps the block up. On 1.21 the hands
     * stay ours until the end of the tick, after every clicker has ticked, so none of them sends into the shield that
     * was still up when the tick began.
     */
    private void releaseBlock(boolean lag) {
        if (!blocking || !pressedUse) {
            if (pressedUse && mc.options != null) {
                mc.options.keyUse.setDown(InputSim.heldPhysically(mc.options.keyUse));
            }
            blocking = false;
            pressedUse = false;
            source = Source.NONE;
            if (InputLock.holder() == this) releaseLockPending = true;
            return;
        }
        boolean lagNow = lag && mode.is("Lag") && lagDelay.get() > 0
                && !InputSim.heldPhysically(mc.options.keyUse);
        if (lagNow) {
            long nanos = BlockHitMath.lagNanos(lagDelay.get());
            if (nanos > 0) {
                // everything waits behind the release: a hit or a step that overtook it would reach a raised shield
                PacketGate.hold(this, nanos, false, PacketGate.Scope.ALL);
                lagging = true;
                lagReleaseAt = System.nanoTime() + nanos;
            }
        }
        mc.options.keyUse.setDown(InputSim.heldPhysically(mc.options.keyUse));
        pressedUse = false;
        blocking = false;
        source = Source.NONE;
        if (InputLock.holder() == this) releaseLockPending = true;
        if (!lagNow && lagging) {
            PacketGate.release(this);
            lagging = false;
        }
    }

    private void reset() {
        if ((blocking || pressedUse) && mc.player != null && mc.options != null) releaseBlock(false);
        PacketGate.release(this);
        blocking = false;
        pressedUse = false;
        source = Source.NONE;
        holdUntil = 0;
        lagging = false;
        lagReleaseAt = 0;
        pendingManual = false;
        pendingAuto = false;
        pendingModule = false;
        lastAttackSentTick = -1000;
        wayFrom = wayUntil = nextWay = 0;
        heldClicks = 0;
        lowerForClick = false;
        releaseLockPending = false;
        InputLock.release(this);
        pendingSource = Source.NONE;
        autoNextStart = 0;
        predictHoldUntil = 0;
        why = null;
    }

    /** Takes the attack clicks queued for this tick off the key, so a shield being lowered does not eat them. */
    private void holdAttackClicks() {
        KeyMappingAccess key = (KeyMappingAccess) mc.options.keyAttack;
        heldClicks += key.erebus$clickCount();
        key.erebus$setClickCount(0);
    }

    /** Puts held attack clicks back once the shield is down and no screen is open. */
    private void giveClicksBack() {
        if (heldClicks <= 0 || mc.player == null || mc.options == null) return;
        if (mc.gui.screen() != null || blocking) return;
        KeyMappingAccess key = (KeyMappingAccess) mc.options.keyAttack;
        key.erebus$setClickCount(key.erebus$clickCount() + heldClicks);
        heldClicks = 0;
    }

    /** Whether Block Hit is holding the hands while its shield is up (Silent Aura keeps aiming through it). */
    public static boolean holdsHands() {
        BlockHit m = instance;
        return m != null && m.isEnabled() && m.blocking && InputLock.holder() == m;
    }

    private boolean attackSentThisTick() {
        return lastAttackSentTick == ticks;
    }

    private boolean chancePasses() {
        return BlockHitMath.roll(chance.get(), ThreadLocalRandom.current().nextDouble());
    }

    private boolean requireMouse() {
        if (!requireMouseDown.get()) return true;
        // On 1.21 the shield is raised after the hit: a held shield would make the game drop the click, so the setting
        // cannot be honored there and the post-hit block is allowed without it.
        if (!LegacyMode.active()) return true;
        return InputSim.heldPhysically(mc.options.keyUse);
    }

    private int holdTicks() {
        return BlockHitMath.holdTicks(HOLD_MS);
    }

    private double pingMs() {
        double ms = Ping.ms();
        return ms < 0 ? 100 : ms;
    }

    private boolean usingShield() {
        return mc.player.isUsingItem() && isShield(mc.player.getUseItem());
    }

    private static boolean isShield(ItemStack stack) {
        return stack.is(Items.SHIELD) || stack.has(DataComponents.BLOCKS_ATTACKS);
    }

    private static double clamp(double v) {
        return Math.max(-1, Math.min(1, v));
    }
}
