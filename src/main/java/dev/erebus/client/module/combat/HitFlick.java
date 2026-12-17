package dev.erebus.client.module.combat;

import dev.erebus.client.module.combat.teams.Teams;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.input.PacketGate;
import dev.erebus.client.mixin.KeyMappingAccess;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.hitflick.HitFlickMath;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.TextSetting;
import dev.erebus.client.util.Ping;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * Flicks off a target and back onto it during an attack, so the server throws the target along a different angle.
 *
 * <p>Real input only: the turn is simulated mouse movement through {@link MouseSim}, and the attack is the game's own
 * attack key. The sequence uses packet order rather than a crafted rotation. The player first turns to the target's
 * view plus the configured angle; once that view has settled, the module keeps the flicked view for that whole tick,
 * so the game's movement packet at the end of the tick carries it to the server. Only at the end of that tick does
 * the return to the target start, with a fast profile that finishes inside a frame. On the next tick the attack is
 * clicked before the tick's movement packet is sent: the server receives the flicked yaw movement packet, then the
 * attack packet, then the returned-rotation movement packet. The hit lands on the target, and its knockback is thrown
 * along the flicked angle.
 *
 * <p>No outgoing packet is ever held. Earlier versions had a Blink option that held every outgoing packet (movement
 * included) during the flick; on Intave that pauses the movement stream and shows up as a blink, timer or combat-lag
 * flag. The order above is now always kept by when the return turn starts, so Blink is a hidden legacy setting with
 * no packet effect. The return turn is still a fast one-frame snap back to the target, which is inherent to sending the
 * attack before the returned rotation; if the return is not complete when the next tick starts, the flick is dropped.
 *
 * <p>A flick started from your own click takes that click. If the flick is dropped before its attack goes out (the
 * return missed, the target left the crosshair, Hit Select or the timeout stopped it), the click is given back on the
 * next tick as a plain attack without a flick, provided the target is under the crosshair again, so a dropped flick
 * never costs the hit. A flick started for Silent Aura gives nothing back: Silent Aura clicks again itself.
 *
 * <p>It starts from a normal attack click on a valid target, and from Silent Aura when its ready click has its target
 * under the crosshair. While Silent Aura holds the view, the flick is hidden from the player; otherwise the camera
 * visibly flicks and snaps back. The return aim is led by one tick of the target's movement, so a strafing target is
 * still under the crosshair when the attack goes out. If the target is not under the crosshair on the attack tick,
 * the flick is dropped rather than sending an attack with the wrong server-side yaw.
 *
 * <p>Hit Flick is hidden until the hidden terminal command <code>unlock</code> unlocks hidden modules for the
 * current session. That command prints a responsibility notice and is not listed by <code>help</code> or Tab
 * completion.
 */
public final class HitFlick extends Module {
    private static HitFlick instance;

    private enum Stage { IDLE, FLICKING_AWAY, RETURNING, ATTACKING }

    /** How long the flick away may take before it is dropped. */
    private static final int FLICK_TIMEOUT_TICKS = 12;
    /** The return must finish between ticks, so the attack click can go before the returned movement packet. */
    private static final int RETURN_TIMEOUT_TICKS = 1;
    /** The queued click is handled in the same tick's key step; this is only a safety bound. */
    private static final int ATTACK_TIMEOUT_TICKS = 1;

    private final BoolSetting players;
    private final BoolSetting mobs;
    private final BoolSetting animals;
    private final BoolSetting ignoreInvisible;
    private final BoolSetting ignoreNaked;
    private final BoolSetting ignoreWalls;
    private final TextSetting friends;
    private final BoolSetting ignoreTeam;
    private final BoolSetting ignoreCreative;
    private final BoolSetting ignoreBots;

    private final NumberSetting angle;
    private final NumberSetting chance;
    private final NumberSetting flickDelay;
    private final BoolSetting randomizeOffset;
    private final NumberSetting randomizeRange;
    private final BoolSetting strafeInvert;
    private final BoolSetting selectHits;
    private final BoolSetting blink;
    private final BoolSetting limitToItems;
    private final TextSetting allowedItems;

    private Stage stage = Stage.IDLE;
    private LivingEntity target;
    /** Silent Aura's aim point for the target, or null for a manual click (the nearest point of the hitbox). */
    private Supplier<Vec3> aimPoint;
    private float originalYaw;
    private float originalPitch;
    private float flickYaw;
    private float flickPitch;
    private float returnYaw;
    private float returnPitch;
    private int stageTicks;
    /** The flicked view has settled and must stay for this tick so its movement packet goes out before the return. */
    private boolean flickSettled;
    /** The click this module queued is the next attack the game handles: let that one through. */
    private boolean ownClick;
    /** The running flick took the player's own click, which must be given back if no attack is sent. */
    private boolean tookPlayerClick;
    /** Target of a dropped flick whose click is given back on the next tick, or null. */
    private LivingEntity giveBackTarget;
    /** The give-back click was queued: let it reach the game as a plain attack without starting a flick. */
    private boolean passClick;
    private long lastFlickAt;
    private String why;

    private MouseSim.Profile awayProfile;
    private MouseSim.Profile returnProfile;

    public HitFlick() {
        super("Hit Flick", "Flicks off and back onto a target during an attack to alter the knockback angle. Works with "
                + "your own clicks and with Silent Aura.", Category.COMBAT);
        group("Targets");
        players = add(new BoolSetting("Players", "Treat players as valid targets.", true));
        mobs = add(new BoolSetting("Mobs", "Treat hostile mobs as valid targets.", true));
        animals = add(new BoolSetting("Animals", "Treat peaceful animals as valid targets.", false));
        ignoreInvisible = add(new BoolSetting("Ignore invisible", "Skip invisible targets.", true));
        ignoreNaked = add(new BoolSetting("Ignore naked", "Skip targets wearing no armor.", false));
        ignoreWalls = add(new BoolSetting("Ignore behind walls", "Skip targets you cannot see.", true));
        friends = add(new TextSetting("Friends", "Player names to never flick for, separated by commas.", "", 256).personal());
        ignoreTeam = add(new BoolSetting("Ignore teammates", "Skip teammates, as recognized under "
                + "Teams on the Client page: a shared leather dye, a matching trimmed set or a scoreboard team.",
                true));
        ignoreCreative = add(new BoolSetting("Ignore creative", "Skip players in creative mode.", true));
        ignoreBots = add(new BoolSetting("Ignore bots", "Skip players not shown in the tab list, such as NPCs and bots.", true));

        group("Flick");
        angle = add(new NumberSetting("Angle", "Flick direction: 0 is no offset, 90 flicks right, 180 pulls toward the "
                + "target, 270 flicks left.", 90, 0, 360, 1).unit("°"));
        chance = add(new NumberSetting("Chance", "Chance that a valid attack starts a flick.", 100, 0, 100, 1).unit("%"));
        flickDelay = add(new NumberSetting("Flick delay", "Minimum time between flick attempts.", 250, 0, 2000, 25)
                .unit(" ms"));
        randomizeOffset = add(new BoolSetting("Randomize offset", "Randomize the angle by half the range either way.",
                false));
        randomizeRange = add(new NumberSetting("Offset range", "Total range around Angle. 10 means Angle plus or minus "
                + "5 degrees.", 10, 0, 180, 1).unit("°").visibleWhen(randomizeOffset::get));
        strafeInvert = add(new BoolSetting("Strafe invert", "Flip the flick angle whenever you strafe sideways.", false));
        selectHits = add(new BoolSetting("Select hits", "Only flick when the target is vulnerable.", true));
        blink = add(new BoolSetting("Blink", "Hidden legacy option, kept for old configs. Hit Flick no longer holds "
                + "outgoing packets: holding movement flags Intave. The flick order is always kept without packet holds.", false)
                .visibleWhen(() -> false));
        limitToItems = add(new BoolSetting("Limit to items", "Only work while holding an allowed item.", false));
        allowedItems = add(new TextSetting("Allowed items", "Items or categories, separated by commas: swords, axes, "
                + "pickaxes, shovels, hoes, spears, mace, trident, shield, bow, crossbow, weapon, blocks, armor, an item "
                + "id, a display name, or slot 1 to slot 9.", "swords", 256).visibleWhen(limitToItems::get));
        instance = this;
        hide();
    }

    // =====================================================================================================
    // Hooks used by the game and by Silent Aura
    // =====================================================================================================

    /**
     * Takes a player's attack click on a valid target, or swallows one made while a flick is running. Called at the
     * head of the game's attack step after Hit Select has allowed the click.
     */
    public static boolean interceptClick(HitResult hit) {
        HitFlick m = instance;
        if (m == null || !m.isEnabled() || mc.player == null) return false;
        if (m.passClick) {
            m.passClick = false; // the click given back after a dropped flick: a plain attack
            return false;
        }
        if (m.stage != Stage.IDLE) {
            if (m.ownClick) {
                m.ownClick = false; // this is the click the flick queued: let it reach the game
                return false;
            }
            return true; // a player's click during the flick: the flick's own click comes later
        }
        if (!(hit instanceof EntityHitResult e) || !(e.getEntity() instanceof LivingEntity le)) return false;
        if (!m.validTarget(le) || !m.canStart(le)) return false;
        if (!InputLock.tryClaim(m)) return false;
        if (!m.start(le, null)) {
            InputLock.release(m);
            return false;
        }
        m.tookPlayerClick = true;
        return true;
    }

    /**
     * Starts a flick for Silent Aura's ready click. The supplier gives the current aim point, so its Target Area and
     * jitter are kept; the return aim is led from that point. True means the flick owns the turn and the click now.
     */
    public static boolean tryStartFromAura(LivingEntity target, Supplier<Vec3> aimPoint) {
        HitFlick m = instance;
        if (m == null || !m.isEnabled() || mc.player == null || target == null) return false;
        if (m.stage != Stage.IDLE || !m.validTarget(target) || !m.canStart(target)) return false;
        // Silent Aura hands the click over: take the hands from it rather than refusing because it holds them
        InputLock.take(m);
        if (!m.start(target, aimPoint)) {
            InputLock.release(m);
            return false;
        }
        return true;
    }

    /** Whether a flick is running: Silent Aura pauses its own aim and click meanwhile. */
    public static boolean busy() {
        HitFlick m = instance;
        return m != null && m.stage != Stage.IDLE;
    }

    /** Called from the attack's tail, after the attack packet has gone out. */
    public static void attacked(Player player, Entity hit) {
        HitFlick m = instance;
        if (m == null || mc.player == null || player != mc.player) return;
        if (m.stage != Stage.ATTACKING) return;
        m.finish();
    }

    // =====================================================================================================
    // The flick
    // =====================================================================================================

    @Override
    protected void onEnable() {
        reset();
        lastFlickAt = 0;
    }

    @Override
    protected void onDisable() {
        abort(null);
        lastFlickAt = 0;
    }

    @Override
    public String suffix() {
        String shown = String.format(Locale.ROOT, "%.0f°", angle.get());
        if (stage != Stage.IDLE) return "flicking " + shown;
        return why == null ? shown : shown + " · " + why;
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            abort(null);
            giveBackTarget = null;
            return;
        }
        giveClickBack();
        if (stage == Stage.IDLE) return;
        if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed()) {
            abort("menu open");
            return;
        }
        if (mc.player.isSpectator() || mc.player.isDeadOrDying() || mc.player.isHandsBusy()
                || mc.player.isUsingItem()) {
            abort("hands busy");
            return;
        }
        if (Freecam.active() != null) {
            abort("freecam");
            return;
        }
        if (InputLock.lost(this)) {
            abort("hands taken");
            return;
        }
        if (!validTarget(target)) {
            abort("target lost");
            return;
        }
        stageTicks++;
        switch (stage) {
            case FLICKING_AWAY -> {
                if (stageTicks > FLICK_TIMEOUT_TICKS) {
                    abort("flick timeout");
                    return;
                }
                if (MouseSim.settled() && MouseSim.aimingAt(flickYaw, flickPitch)) {
                    // Keep this view for the rest of the tick. The movement packet sent at the end of this tick then
                    // carries the flicked yaw; onTick starts the return only after that packet is gone.
                    MouseSim.aim(flickYaw, flickPitch, awayProfile(), true);
                    flickSettled = true;
                } else {
                    flickSettled = false;
                    MouseSim.aim(flickYaw, flickPitch, awayProfile(), true);
                }
            }
            case RETURNING -> {
                // The previous tick's movement packet carried the flicked yaw; frames since then returned the view.
                // If the return did not finish before this tick, do not click: the attack would carry the wrong yaw.
                if (stageTicks > RETURN_TIMEOUT_TICKS || !MouseSim.settled()
                        || !MouseSim.aimingAt(returnYaw, returnPitch)) {
                    abort("return missed");
                    return;
                }
                // The game's own live crosshair is the authority for the click that follows, and the game picks the
                // same view just before the key step in this tick.
                if (!Crosshair.hits(Crosshair.current(), target)) {
                    abort("missed return");
                    return;
                }
                if (((KeyMappingAccess) mc.options.keyAttack).erebus$clickCount() != 0) {
                    abort("click queued");
                    return;
                }
                if (ShieldBreaker.busyWith(target)) {
                    abort("shield breaker");
                    return;
                }
                if (!HitSelect.allows(target, false)) {
                    abort("hit select");
                    return;
                }
                MouseSim.aim(returnYaw, returnPitch, returnProfile(), true);
                if (!InputSim.click(mc.options.keyAttack)) {
                    abort("bind attack");
                    return;
                }
                ownClick = true;
                stage = Stage.ATTACKING;
                stageTicks = 0;
                why = "attacking";
            }
            case ATTACKING -> {
                if (stageTicks > ATTACK_TIMEOUT_TICKS) {
                    abort("attack not sent");
                }
            }
            default -> {
            }
        }
    }

    @Override
    public void onTick() {
        if (stage == Stage.FLICKING_AWAY && flickSettled) {
            // The movement packet for this tick has gone out with the flicked view. Start the return now, so frames
            // before the next tick put the crosshair back on the target for the click.
            beginReturn();
            return;
        }
        if (stage == Stage.ATTACKING) {
            // The queued click was handled in this tick's key step and no attack was sent (for example, the game
            // found no target under the crosshair). Release the hands instead of waiting another tick.
            abort("attack not sent");
        }
    }

    /**
     * Gives back the player's click that a dropped flick took, as a plain attack: only on the tick after the drop,
     * only with the target under the crosshair again and nothing else holding the hands, so it never swings at air.
     */
    private void giveClickBack() {
        LivingEntity t = giveBackTarget;
        giveBackTarget = null;
        passClick = false;
        if (t == null || stage != Stage.IDLE || mc.screen != null || !mc.mouseHandler.isMouseGrabbed()) return;
        if (mc.player.isSpectator() || mc.player.isDeadOrDying() || mc.player.isHandsBusy() || mc.player.isUsingItem()
                || InputLock.heldByOther(this) || !validTarget(t) || !Crosshair.hits(Crosshair.current(), t)) {
            return;
        }
        if (((KeyMappingAccess) mc.options.keyAttack).erebus$clickCount() != 0) return; // a click is already queued
        if (InputSim.click(mc.options.keyAttack)) passClick = true;
    }

    /** Starts the flick: turn to the target's view plus the resolved angle. */
    private boolean start(LivingEntity le, Supplier<Vec3> aimPoint) {
        if (!HitFlickMath.chancePasses(chance.floatValue(), ThreadLocalRandom.current().nextDouble())) return false;
        this.target = le;
        this.aimPoint = aimPoint;
        originalYaw = mc.player.getYRot();
        originalPitch = mc.player.getXRot();
        Vec3 aim = aimPointNow();
        Vec3 eye = mc.player.getEyePosition(1f);
        float[] view = HitFlickMath.rotationTo(eye.x, eye.y, eye.z, aim.x, aim.y, aim.z);
        float resolved = HitFlickMath.resolveAngle(angle.floatValue(), randomizeOffset.get(),
                randomizeRange.floatValue(), ThreadLocalRandom.current().nextFloat(), strafeInvert.get(),
                InputSim.heldPhysically(mc.options.keyLeft), InputSim.heldPhysically(mc.options.keyRight));
        flickYaw = HitFlickMath.flickYaw(view[0], resolved);
        flickPitch = view[1];
        returnYaw = view[0];
        returnPitch = view[1];
        stage = Stage.FLICKING_AWAY;
        stageTicks = 0;
        flickSettled = false;
        ownClick = false;
        why = "flicking";
        lastFlickAt = System.nanoTime();
        // No PacketGate hold: the flick order comes from when the return turn starts, not from choking the stream.
        // Release defensively in case a legacy hold is still registered for this owner.
        PacketGate.release(this);
        MouseSim.aim(flickYaw, flickPitch, awayProfile(), true);
        return true;
    }

    /** The flicked view has gone to the server: turn back to where the target will be at the click. */
    private void beginReturn() {
        Vec3 aim = predictedAimPoint();
        Vec3 eye = mc.player.getEyePosition(1f);
        float[] view = HitFlickMath.rotationTo(eye.x, eye.y, eye.z, aim.x, aim.y, aim.z);
        returnYaw = view[0];
        returnPitch = view[1];
        stage = Stage.RETURNING;
        stageTicks = 0;
        flickSettled = false;
        why = "returning";
        MouseSim.aim(returnYaw, returnPitch, returnProfile(), true);
    }

    /** The current aim point, clamped inside the target's hitbox. */
    private Vec3 aimPointNow() {
        AABB box = target.getBoundingBox();
        Vec3 point = aimPoint == null ? null : aimPoint.get();
        if (point == null) {
            Vec3 eye = mc.player.getEyePosition(1f);
            double[] closest = HitFlickMath.closestPoint(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ,
                    eye.x, eye.y, eye.z);
            point = new Vec3(closest[0], closest[1], closest[2]);
        }
        return new Vec3(Mth.clamp(point.x, box.minX, box.maxX), Mth.clamp(point.y, box.minY, box.maxY),
                Mth.clamp(point.z, box.minZ, box.maxZ));
    }

    /** The aim point led by one tick of the target's movement: where it will be when the attack goes out. */
    private Vec3 predictedAimPoint() {
        Vec3 base = aimPointNow();
        Vec3 delta = target.getDeltaMovement();
        AABB box = target.getBoundingBox().move(delta);
        double[] led = HitFlickMath.leadPoint(base.x, base.y, base.z, delta.x, delta.y, delta.z,
                box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
        return new Vec3(led[0], led[1], led[2]);
    }

    /**
     * The flick away: one to a few ticks at up to 50 degrees per tick, with a slight bow, so the turn is not a single
     * tick snap. It must still finish well inside the flick timeout.
     */
    private MouseSim.Profile awayProfile() {
        if (awayProfile == null) awayProfile = new MouseSim.Profile(1000f, 80f, 80f, 0.05f, 0f, 0f, 1e9f);
        return awayProfile;
    }

    /**
     * The return: 6000 degrees a second finishes any turn of up to 180 degrees inside one frame, even at a low frame
     * rate, so the returned rotation cannot reach the server before the attack packet.
     */
    private MouseSim.Profile returnProfile() {
        if (returnProfile == null) returnProfile = new MouseSim.Profile(6000f, 600f, 30f, 0f, 0f, 0f, 1e9f);
        return returnProfile;
    }

    // =====================================================================================================
    // State and cleanup
    // =====================================================================================================

    private void finish() {
        tookPlayerClick = false;
        PacketGate.release(this);
        InputLock.release(this);
        if (MouseSim.active() && (MouseSim.aimingAt(returnYaw, returnPitch) || MouseSim.aimingAt(flickYaw, flickPitch))) {
            MouseSim.stop();
        }
        stage = Stage.IDLE;
        target = null;
        aimPoint = null;
        flickSettled = false;
        ownClick = false;
        why = null;
    }

    private void abort(String reason) {
        boolean active = stage != Stage.IDLE;
        // A flick dropped before its own click was queued has sent no attack: give the player's click back. In the
        // attacking stage the click has already been handled by the game, so there is nothing to give back.
        if (active && tookPlayerClick && stage != Stage.ATTACKING && reason != null && target != null) {
            giveBackTarget = target;
        }
        tookPlayerClick = false;
        PacketGate.release(this);
        InputLock.release(this);
        if (active && mc.player != null) {
            boolean ours = MouseSim.active() && (MouseSim.aimingAt(flickYaw, flickPitch)
                    || MouseSim.aimingAt(returnYaw, returnPitch) || MouseSim.turningTo(flickYaw, flickPitch)
                    || MouseSim.turningTo(returnYaw, returnPitch));
            boolean away = Math.abs(Mth.wrapDegrees(originalYaw - mc.player.getYRot())) >= 0.5f
                    || Math.abs(originalPitch - mc.player.getXRot()) >= 0.5f;
            if (ours) {
                if (!away) {
                    MouseSim.stop();
                } else {
                    // Give the camera back where it was before the flick, without holding it: the player can move on.
                    MouseSim.aim(originalYaw, originalPitch, returnProfile(), false);
                }
            } else if (!MouseSim.active() && away) {
                // The turn was stopped under us (or timed out): put the camera back rather than leave it flicked.
                MouseSim.aim(originalYaw, originalPitch, returnProfile(), false);
            }
        }
        stage = Stage.IDLE;
        target = null;
        aimPoint = null;
        flickSettled = false;
        ownClick = false;
        why = reason;
    }

    private void reset() {
        tookPlayerClick = false;
        giveBackTarget = null;
        passClick = false;
        PacketGate.release(this);
        InputLock.release(this);
        stage = Stage.IDLE;
        target = null;
        aimPoint = null;
        flickSettled = false;
        ownClick = false;
        why = null;
    }

    // =====================================================================================================
    // Targets and gates
    // =====================================================================================================

    private boolean canStart(LivingEntity le) {
        if (mc.player == null || mc.level == null || mc.screen != null || !mc.mouseHandler.isMouseGrabbed()) return false;
        if (mc.player.isSpectator() || mc.player.isDeadOrDying() || mc.player.isHandsBusy()
                || mc.player.isUsingItem()) return false;
        if (Freecam.active() != null) return false;
        if (!HitFlickMath.hasAngle(angle.floatValue(), randomizeOffset.get(), randomizeRange.floatValue())) return false;
        if (!allowedItem()) return false;
        if (!HitFlickMath.delayReady(lastFlickAt, System.nanoTime(), flickDelay.intValue())) return false;
        if (MouseSim.active() && !MouseSim.settled()) return false;
        if (ShieldBreaker.busyWith(le) || AutoStunSlam.handles(le)) return false;
        return HitFlickMath.selectHit(le.hurtTime, Ping.ticks(2), selectHits.get());
    }

    private boolean validTarget(LivingEntity le) {
        if (le == null || le == mc.player || !le.isAlive() || le.isDeadOrDying() || le.isRemoved()
                || le.isSpectator() || le.level() != mc.level) return false;
        if (le instanceof Player p) {
            if (!players.get()) return false;
            if (Targets.named(friends.get(), p)) return false;
            if (ignoreTeam.get() && Teams.mate(p)) return false;
            if (ignoreCreative.get() && p.isCreative()) return false;
            if (ignoreBots.get() && mc.getConnection() != null && mc.getConnection().getPlayerInfo(p.getUUID()) == null) {
                return false;
            }
        } else if (le instanceof Enemy) {
            if (!mobs.get()) return false;
        } else if (le instanceof Animal) {
            if (!animals.get()) return false;
        } else {
            return false;
        }
        if (ignoreInvisible.get() && le.isInvisibleTo(mc.player)) return false;
        if (ignoreNaked.get() && le instanceof Player p && Targets.naked(p)) return false;
        if (ignoreWalls.get() && !Targets.visible(le)) return false;
        double reach = mc.player.entityInteractionRange();
        return Math.sqrt(le.getBoundingBox().distanceToSqr(mc.player.getEyePosition(1f))) <= reach + 0.5;
    }

    private boolean allowedItem() {
        if (!limitToItems.get()) return true;
        return matchesItem(mc.player.getMainHandItem(), allowedItems.get());
    }

    /** A Limit to Items list: categories, exact ids or display names, {@code *}, and {@code slot 1} to {@code slot 9}. */
    private static boolean matchesItem(ItemStack stack, String list) {
        List<String> tokens = HitFlickMath.itemTokens(list);
        if (tokens.isEmpty()) return false;
        var key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        String id = key.toString();
        String path = key.getPath();
        String display = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
        for (String token : tokens) {
            if (token.equals("*")) return true;
            if (token.startsWith("slot ")) {
                try {
                    int slot = Integer.parseInt(token.substring(5));
                    if (slot >= 1 && slot <= 9 && InputSim.selectedSlot() == slot - 1) return true;
                } catch (NumberFormatException ignored) {
                    // not a slot token: try it as an item below
                }
                continue;
            }
            boolean match = switch (token) {
                case "swords" -> stack.is(ItemTags.SWORDS);
                case "axes" -> stack.is(ItemTags.AXES);
                case "pickaxes" -> stack.is(ItemTags.PICKAXES);
                case "shovels" -> stack.is(ItemTags.SHOVELS);
                case "hoes" -> stack.is(ItemTags.HOES);
                case "spears" -> stack.is(ItemTags.SPEARS);
                case "mace" -> stack.is(Items.MACE);
                case "trident" -> stack.is(Items.TRIDENT);
                case "shield" -> stack.is(Items.SHIELD);
                case "bow" -> stack.is(Items.BOW);
                case "crossbow" -> stack.is(Items.CROSSBOW);
                case "weapon" -> Targets.weapon(stack);
                case "blocks" -> stack.getItem() instanceof BlockItem;
                case "armor" -> stack.is(ItemTags.HEAD_ARMOR) || stack.is(ItemTags.CHEST_ARMOR)
                        || stack.is(ItemTags.LEG_ARMOR) || stack.is(ItemTags.FOOT_ARMOR);
                case "food" -> stack.has(DataComponents.FOOD);
                case "hand" -> !stack.isEmpty();
                default -> false;
            };
            if (match) return true;
            String bare = token.startsWith("minecraft:") ? token.substring("minecraft:".length()) : token;
            if (id.equals(token) || path.equals(bare) || display.equals(token)) return true;
        }
        return false;
    }
}
