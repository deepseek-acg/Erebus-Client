package dev.erebus.client.module.combat;

import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.combat.legacy.KnockPlan;
import dev.erebus.client.module.combat.legacy.VelocityMath;
import dev.erebus.client.module.movement.BlockClutch;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Takes less knockback, in one of two ways.
 *
 * <p><b>Jump reset</b> is real input. A sprint jump pushes you 0.2 blocks a tick the way you look, so one made on the
 * tick a hit's knockback arrives, facing the opponent, cancels about half of its 0.4. The game handles the knockback
 * before the tick, so a jump pressed then goes out on that very tick. In a 1.8 combo the next hit often catches you off
 * the ground, where no jump is possible: with Jump when you land on, the jump comes on the tick you touch down instead,
 * which stops the slide back and closes the gap again. Any other jump only lifts you, so you fly further (measured
 * standing still: 2.13 blocks instead of 1.99), so by default it only jumps while you sprint into the hit. This was a
 * module of its own, Jump Reset, whose saved settings load here ({@code CombatRules.mergeJumpReset}). The key stays
 * down for a random few ticks (Hold), as no finger presses it for exactly one tick every time.
 *
 * <p><b>Packet</b> applies only a share of the knockback the server sends (see {@link #knock} and {@link #blast}). The
 * server knows how far a hit should have moved you, so an anticheat that checks velocity notices it: Jump reset is the
 * default, and Packet is the player's own choice.
 */
public final class Velocity extends Module {
    /** How long a jump waits for you to land: a hit's own arc takes about ten ticks. */
    private static final int LAND_WITHIN = 12;

    private static final String JUMP = "Jump reset", PACKET = "Packet";

    /** Ticks within which a second push still belongs to the same hit. */
    private static final int SAME_HIT = 2;

    private static Velocity instance;

    private final ModeSetting mode;
    private final NumberSetting horizontal;
    private final NumberSetting vertical;
    private final BoolSetting hitsOnly;
    private final BoolSetting explosions;
    private final NumberSetting chance;
    private final RangeSetting delay;
    private final RangeSetting hold;
    private final BoolSetting landing;
    private final BoolSetting playersOnly;
    private final BoolSetting onlyWhenHelps;
    private final NumberSetting minKnockback;

    private Vec3 knock = Vec3.ZERO;
    /** Ticks until the jump, or -1 for none; ticks left to wait for the ground; whether the key is down for a jump. */
    private int dueIn = -1, landWait;
    private boolean pressed;
    /** Ticks the key stays down after this one, for the jump it is down for. */
    private int holdLeft;
    private int jumps, hits;
    /** The tick something last hurt you on, or -1; whether the last knockback was dropped whole. */
    private int hitAt = -1;
    /** The tick an explosion or wind charge that is left alone last hurt you on, or -1. */
    private int sparedAt = -1;
    /** The tick of the last chance roll, or -1, and what it came to. */
    private int rolledAt = -1;
    private boolean rolled;
    private boolean dropped;

    public Velocity() {
        super("Velocity", "Reduces the knockback you take when you get hit. Jumps as the hit lands, which works while "
                + "you sprint at your opponent.", Category.COMBAT);
        instance = this;
        mode = add(new ModeSetting("Mode", "How to take less knockback. Jump reset jumps as you get hit. Packet takes "
                + "it off the knockback itself, which anticheats can notice.", JUMP, JUMP, PACKET));
        horizontal = add(new NumberSetting("Horizontal", "How much sideways knockback to take.", 0, 0, 100, 1).unit("%")
                .visibleWhen(this::packet));
        vertical = add(new NumberSetting("Vertical", "How much upward knockback to take.", 0, 0, 100, 1).unit("%")
                .visibleWhen(this::packet));
        chance = add(new NumberSetting("Chance", "Chance to reduce a hit's knockback.", 100, 0, 100, 5).unit("%"));
        delay = add(new RangeSetting("Delay", "Ticks after the knockback before jumping. 0 takes off the most.", 0, 0, 0,
                3, 1).unit(" ticks").visibleWhen(() -> !packet()));
        hold = add(new RangeSetting("Hold", "How long to hold the jump key. Every jump picks a random length in this "
                + "range.", 1, 3, 1, 8, 1).unit(" ticks").visibleWhen(() -> !packet()));
        landing = add(new BoolSetting("Jump when you land", "If the hit caught you in the air, jump on the tick you touch "
                + "down.", true).visibleWhen(() -> !packet()));
        playersOnly = add(new BoolSetting("Players only", "Only react to hits from players.", true)
                .visibleWhen(() -> !packet()));
        onlyWhenHelps = add(new BoolSetting("Only when it helps", "Only jump while you sprint at the attacker. Other "
                + "jumps can send you even further.", true).visibleWhen(() -> !packet()));
        minKnockback = add(new NumberSetting("Min knockback", "Ignore knockback weaker than this, in blocks per tick.",
                0.15, 0.05, 1, 0.05).visibleWhen(() -> !packet()));
        hitsOnly = add(new BoolSetting("Only from hits", "Leave other pushes alone, such as launch pads and your own mace "
                + "bounces.", true).visibleWhen(this::packet));
        explosions = add(new BoolSetting("Explosions", "Also take less knockback from crystals, anchors and TNT. Wind "
                + "charges always push you as usual.", true).visibleWhen(this::packet));
        advanced("Delay", "Hold", "Only when it helps", "Min knockback");
    }

    private boolean packet() {
        return mode.is(PACKET);
    }

    private static Velocity running() {
        Velocity m = instance;
        return m != null && m.isEnabled() && mc.player != null ? m : null;
    }

    // =====================================================================================================
    // Packet: called by the knockback hook
    // =====================================================================================================

    /** The motion to apply for the one the server just sent you. */
    public static Vec3 knock(Vec3 motion) {
        Velocity m = running();
        if (m == null) return motion;
        m.dropped = false;
        if (!m.packet() || m.hitsOnly.get() && !VelocityMath.fromHit(mc.player.tickCount, m.hitAt)) return motion;
        if (VelocityMath.fromHit(mc.player.tickCount, m.sparedAt) || !m.rolls()) return motion;
        m.dropped = m.horizontal.get() == 0 && m.vertical.get() == 0;
        return VelocityMath.taken(mc.player.getDeltaMovement(), motion, m.horizontal.get(), m.vertical.get());
    }

    /** What is left of an explosion's push. A wind charge's is a jump, not a hit, so it is never touched. */
    public static Vec3 blast(Vec3 push, boolean windCharge) {
        Velocity m = running();
        if (m == null) return push;
        m.dropped = false;
        if (!m.packet() || !m.explosions.get() || windCharge || !m.rolls()) return push;
        m.dropped = m.horizontal.get() == 0 && m.vertical.get() == 0;
        return VelocityMath.push(push, m.horizontal.get(), m.vertical.get());
    }

    /** Whether the knockback that just came in was dropped whole, so no other module should react to it. */
    public static boolean dropped() {
        Velocity m = running();
        return m != null && m.dropped;
    }

    /**
     * The player took damage. Fall damage and the like set your motion too, so only damage from something counts, or
     * the plain kind a server that translates 1.8 sends for every hit. A crystal, TNT or an arrow is often gone from the
     * client before its damage arrives, so those are known by the kind of damage.
     */
    public static void hurt(DamageSource source) {
        Velocity m = running();
        if (m == null) return;
        boolean blast = source.is(DamageTypeTags.IS_EXPLOSION);
        // the server sends the motion it pushed you to after the push itself, so one that is left alone has to be known
        if (source.is(DamageTypes.WIND_CHARGE) || blast && !m.explosions.get()) m.sparedAt = mc.player.tickCount;
        else if (blast || source.is(DamageTypeTags.IS_PROJECTILE) || source.is(DamageTypes.GENERIC)
                || source.getEntity() != null || source.getDirectEntity() != null || source.getSourcePosition() != null) {
            m.hitAt = mc.player.tickCount;
        }
    }

    /** Rolls the chance, once for an explosion's push and the motion that follows it. */
    private boolean rolls() {
        int now = mc.player.tickCount;
        if (rolledAt < 0 || now < rolledAt || now - rolledAt > SAME_HIT) {
            rolledAt = now;
            rolled = ThreadLocalRandom.current().nextDouble() * 100 < chance.get();
        }
        return rolled;
    }

    // =====================================================================================================
    // Jump reset
    // =====================================================================================================

    @Override
    public String[] formerNames() {
        return new String[]{"Knockback", "Jump Reset"};
    }

    @Override
    protected void onEnable() {
        dueIn = -1;
        landWait = 0;
        jumps = hits = 0;
        hitAt = sparedAt = rolledAt = -1;
        dropped = false;
    }

    @Override
    protected void onDisable() {
        release();
        dueIn = -1;
        landWait = 0;
    }

    @Override
    public String suffix() {
        if (packet()) return horizontal.intValue() + "% " + vertical.intValue() + "%";
        return hits == 0 ? null : jumps + "/" + hits;
    }

    /** Called by the knockback hook when the server sets your motion, before the tick that applies it. */
    public static void knocked(Vec3 motion) {
        Velocity m = running();
        if (m != null && !m.packet() && motion.horizontalDistance() >= m.minKnockback.get()) m.plan(motion);
    }

    /** Gets a jump ready for this knockback, now or for when you land. */
    private void plan(Vec3 motion) {
        dueIn = -1;
        landWait = 0;
        hits++;
        if (!rolls()) return;
        knock = motion;
        if (mc.player.onGround()) {
            int span = delay.highInt() - delay.lowInt();
            dueIn = Jitter.ticks(delay.lowInt() + ThreadLocalRandom.current().nextInt(span + 1));
        } else if (landing.get()) {
            landWait = LAND_WITHIN;
        }
    }

    @Override
    public void onPreTick() {
        if (pressed) { // a hit meanwhile still counts down to its own jump, which needs the key to come up first
            if (dueIn > 0) dueIn--;
            if (landWait > 0) landWait--;
            if (VelocityMath.letGo(--holdLeft, mc.player == null || mc.player.onGround())) release();
            return;
        }
        if (dueIn < 0 && landWait <= 0) return;
        if (!LegacyModule.playing()) {
            dueIn = -1;
            landWait = 0;
            return;
        }
        if (dueIn > 0) {
            dueIn--;
            return;
        }
        if (dueIn < 0) {
            landWait--;
            if (!mc.player.onGround()) return;
            landWait = 0;
        }
        dueIn = -1;
        if (!helps()) return;
        InputSim.setKey(mc.options.keyJump, true);
        pressed = true;
        holdLeft = VelocityMath.holdTicks(hold.lowInt(), hold.highInt(), ThreadLocalRandom.current().nextDouble());
        jumps++;
    }

    /** Whether a jump now is a reset: from the ground, after the right kind of hit, and sprinting into it. */
    private boolean helps() {
        if (InputLock.heldByOther(this) || BlockClutch.holdsMovementKeys()) return false;
        if (!mc.player.onGround() || mc.player.isInWater() || mc.player.isInLava() || mc.player.onClimbable()
                || mc.player.isPassenger() || mc.player.getAbilities().flying) return false;
        if (playersOnly.get() && !LegacyModule.hurtByPlayerWithin(LAND_WITHIN)) return false;
        if (!onlyWhenHelps.get()) return true;
        if (!mc.player.isSprinting() || !mc.options.keyUp.isDown()) return false; // no sprint jump, no push back
        Vec3 look = mc.player.getViewVector(1f);
        return KnockPlan.facingInto(look.x, look.z, knock.x, knock.z);
    }

    private void release() {
        if (!pressed) return;
        pressed = false;
        InputSim.handBack(mc.options.keyJump);
    }
}
