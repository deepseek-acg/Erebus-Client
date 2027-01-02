package dev.erebus.client.module.combat.crystal;

import dev.erebus.client.util.Pops;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * One opponent as the server sees it (design §2.2-2.5): its latest server position and velocity, its hurt window, what
 * it holds, a guess at its Resistance, and the lift our own hit gave it. Updated once per pre-tick; every tick value is
 * the module's own counter.
 */
public final class TargetTrack {
    /** No hit of ours yet. */
    public static final int NEVER = Integer.MIN_VALUE;
    /** Server velocity is zeroed when no new position has arrived for longer than this. */
    private static final int STALE_TICKS = 4;
    /** An enchanted golden apple's Resistance I lasts 6000 ticks (MC world/item/component/Consumables.java:30-33). */
    private static final int GAPPLE_RESISTANCE_TICKS = 6000;
    /** Eating one takes 32 ticks; 30 seen in a row means it was eaten, not just raised. */
    private static final int GAPPLE_EAT_TICKS = 30;
    /** A totem gives Absorption II = 8; only an enchanted golden apple gives more (Absorption IV = 16). */
    private static final float TOTEM_ABSORPTION = 8.01f;
    /** How far below them the ground is looked for. */
    private static final double GROUND_SEARCH = 6;

    private final LivingEntity e;
    private int updatedAt = NEVER;

    // server position: the interpolation target, which is the last move packet (MC InterpolationHandler.java:40-42)
    private Vec3 serverFeet;
    private int serverFeetTick;
    private Vec3 serverVel = Vec3.ZERO;
    private boolean onGround;
    // the ground flag before the latest move: vanilla picks the move's horizontal drag from it
    private boolean groundBeforeMove;
    private float hpTotal;
    private boolean inHole;
    private Protection protection;
    private int victimRtt;

    // hurt window, and our recent provisional actions to attribute observed hurts to
    /**
     * Ticks added to the end of every hurt window. Packets reach the server anywhere inside a tick and the round trip
     * jitters, so the computed end is right only to about a tick: a break clicked on it landed inside the window about
     * half the time, for the excess alone (half its damage). A tick late costs a tick; a tick early costs half the blast.
     */
    private static final int WINDOW_MARGIN = 1;
    /** Ticks a hit has to be inside the hurt window by before it is counted as having done nothing. */
    private static final int LANDED_SLACK = 2;
    private HurtWindow window = HurtWindow.NONE;
    private int lastInvulnerable = -1;
    private record Action(int clickTick, float f) {
    }
    private final Deque<Action> actions = new ArrayDeque<>();

    // Resistance guess
    private int eatingTicks;
    private int gappleEatenAt = NEVER;
    private long guessSince = -1; // System.currentTimeMillis of the evidence, to compare with Pops
    private int resistanceGuess = -1;

    // our hit
    private int hitTick = NEVER;
    private Vec3 preHitFeet;
    // the last server sample on the ground after our hit and before the lift, and the walking the victim may have
    // done between it and the knock (two moves at its speed: a player's position comes every second tick)
    private Vec3 knockFrom;
    private double knockSlack;
    // the push of the keys they were walking with then, carried on through the flight
    private double inputX, inputZ;
    private Vec3 priorVelocity;
    private int hitVictimRtt;
    private int liftGrace;
    /** Our round trip (ticks) at the hit, for when its lift can first be expected back. */
    private int hitOurRtt;
    private boolean liftObserved;
    private int liftSeenAt = NEVER;
    private boolean seenAirborne;
    private boolean landed;
    /** Still coming down from before our hit, which finds them on the ground: that landing isn't the hit's. */
    private boolean comingDown;

    public TargetTrack(LivingEntity e) {
        this.e = e;
        this.serverFeet = serverPosition(e);
        this.onGround = e.onGround();
        this.hpTotal = e.getHealth() + e.getAbsorptionAmount();
    }

    /** The tracked entity. */
    public LivingEntity entity() {
        return e;
    }

    /**
     * Once per pre-tick (CrystalEngine calls it lazily; a second call in the same tick does nothing): the server
     * sample, a fresh hurt ({@code damageCooldownTime} jumped up, normally to 20: the client sets it on each damage
     * event, MC LivingEntity.java:2071-2075, and counts it down in baseTick, :472-473), hands, the Resistance guess,
     * landing and the victim's ping.
     */
    public void update(int now, Latency lat) {
        if (updatedAt == now) return;
        boolean first = updatedAt == NEVER;
        updatedAt = now;

        Vec3 pos = serverPosition(e);
        if (first) {
            serverFeet = pos;
            serverFeetTick = now;
        } else if (pos.distanceToSqr(serverFeet) > 1e-10) {
            int dt = Math.max(1, Math.min(STALE_TICKS, now - serverFeetTick));
            serverVel = pos.subtract(serverFeet).scale(1.0 / dt);
            groundBeforeMove = onGround;
            serverFeet = pos;
            serverFeetTick = now;
        } else if (now - serverFeetTick > STALE_TICKS) {
            serverVel = Vec3.ZERO;
        }
        onGround = e.onGround();
        hpTotal = e.getHealth() + e.getAbsorptionAmount();
        inHole = PlaceRules.inHole(e.level(), serverFeet);
        victimRtt = victimPing(e);

        // fresh hurt: the window ends 10 server ticks after the event, which is as of about now − down; a click at C
        // arrives at C + up, so it is fresh from now + 10 − rtt
        int inv = e.damageCooldownTime;
        boolean freshHurt = first ? inv == 20 : inv > lastInvulnerable;
        lastInvulnerable = inv;
        while (!actions.isEmpty() && now - actions.peekFirst().clickTick() > 40) actions.removeFirst();
        if (freshHurt) {
            float f = Float.NaN;
            for (Action a : actions) {
                double receipt = a.clickTick() + lat.answer();
                if (receipt >= now - 2 && receipt <= now + 1) f = a.f();
            }
            window = new HurtWindow(now + 10 + WINDOW_MARGIN - (int) Math.round(lat.rtt()), f);
        }

        updateResistanceGuess(now);
        protection = Protection.of(e, resistanceGuess, false);

        if (hitTick != NEVER && !liftObserved && onGround && serverFeetTick == now && now - hitTick <= 40) knockFrom(true);
        if (hitTick != NEVER) {
            if (!liftObserved && now - hitTick <= 40
                    && (serverVel.y > 0.05 || serverFeet.y > preHitFeet.y + 0.1)) {
                liftObserved = true;
                liftSeenAt = now;
            }
            if (onGround || liftObserved) comingDown = false;
            if (!onGround) seenAirborne |= !comingDown;
            else if (seenAirborne) landed = true;
        }
    }

    private void updateResistanceGuess(int now) {
        boolean eating = e.isUsingItem() && e.getItemInHand(e.getUsedItemHand()).is(Items.ENCHANTED_GOLDEN_APPLE);
        if (eating) eatingTicks++;
        else {
            if (eatingTicks >= GAPPLE_EAT_TICKS) {
                gappleEatenAt = now;
                guessSince = System.currentTimeMillis();
            }
            eatingTicks = 0;
        }
        boolean absorption = e.getAbsorptionAmount() > TOTEM_ABSORPTION;
        if (absorption) guessSince = System.currentTimeMillis();
        boolean apple = gappleEatenAt != NEVER && now - gappleEatenAt <= GAPPLE_RESISTANCE_TICKS;
        // a totem pop clears every effect (DeathProtection, MC world/item/component/DeathProtection.java:25-36)
        if (e instanceof Player p && guessSince >= 0) {
            long since = Pops.sinceLast(p);
            if (since >= 0 && System.currentTimeMillis() - since > guessSince) {
                gappleEatenAt = NEVER;
                apple = false;
                guessSince = -1;
            }
        }
        resistanceGuess = absorption || apple ? 0 : -1;
    }

    /**
     * Our melee hit at client tick {@code tick} (committed at AttackMixin TAIL). Sets the hurt window provisionally and,
     * when the hit lifts ({@link KnockbackPrior#applies}: a fresh unblocked hit; for a mob also one inside the window that
     * beats lastHurt), the lift prior. A hit a raised shield takes whole still starts a window, with lastHurt 0
     * (f is 0 after the block, MC LivingEntity.java:1182-1184, 1207-1209).
     *
     * @param smash a mace smash ({@link Smash#liftGrace})
     */
    public Landed ourHit(int tick, KnockbackPrior.Hit hit, float swordF, boolean smash, Latency lat) {
        Protection p = protection != null ? protection : Protection.of(e, resistanceGuess, false);
        boolean fresh = window.freshAt(tick);
        boolean beats = !Float.isNaN(window.lastHurt()) && swordF > window.lastHurt();
        // inside the window even a couple of ticks later (the window carries a tick of margin the other way, for
        // damage): a player isn't moved at all then, a mob only by a hit that beats the last
        boolean surelyInside = !window.freshAt(tick + LANDED_SLACK) && (e instanceof Player || !beats);
        boolean blocked = p.shieldBlocks(new Vec3(hit.attackerX(), serverFeet.y, hit.attackerZ()), serverFeet);
        KnockbackPrior.Applies kb = KnockbackPrior.applies(e instanceof Player, fresh, beats, blocked);
        provisional(tick, blocked ? 0f : swordF);
        // the game lifts who is on the ground when the hit gets there: someone about to land is, by then
        boolean grounded = !airborneIn(tick, (int) Math.ceil(lat.rtt()));
        boolean newLift = hitTick == NEVER || landed || grounded;
        hitTick = tick;
        hitVictimRtt = victimRtt;
        liftGrace = Smash.liftGrace(smash);
        hitOurRtt = Math.max(0, (int) Math.round(lat.rtt()));
        knockFrom(onGround);
        if (kb.any()) {
            preHitFeet = serverFeet;
            Vec3 v0 = grounded ? Vec3.ZERO : serverVel;
            priorVelocity = KnockbackPrior.velocity(serverFeet, v0, grounded, hit, p.knockbackResistance(), kb.hurt(),
                    kb.extra());
        } else {
            priorVelocity = null;
            if (preHitFeet == null) preHitFeet = serverFeet;
        }
        if (newLift) {
            liftObserved = false;
            seenAirborne = !grounded;
            comingDown = grounded && !onGround;
            landed = false;
        }
        return blocked ? Landed.BLOCKED : surelyInside ? Landed.HURT_TIME : Landed.YES;
    }

    /**
     * What one of our hits did on the server. A player's raised shield that takes it whole, or their hurt time, leaves
     * them as they were: no knockback reaches them ({@link KnockbackPrior#applies}), and inside the hurt time no damage
     * either unless it beats the last.
     */
    public enum Landed { YES, BLOCKED, HURT_TIME }

    /** Our crystal break, sent at client tick {@code clickTick}, with the blast's f: the same window rule as a hit. */
    public void ourBlast(int clickTick, float f, Latency lat) {
        provisional(clickTick, f);
    }

    private void provisional(int clickTick, float f) {
        if (window.freshAt(clickTick)) window = new HurtWindow(clickTick + 10 + WINDOW_MARGIN, f);
        else if (f > window.lastHurt()) window = new HurtWindow(window.freeClickTick(), f);
        actions.addLast(new Action(clickTick, f));
        while (actions.size() > 8) actions.removeFirst();
    }

    /** The latest server position (the last move packet). */
    public Vec3 serverFeet() {
        return serverFeet;
    }

    /** Per-tick velocity between the last two distinct server positions; zero once they are more than 4 ticks old. */
    public Vec3 serverVelocity() {
        return serverVel;
    }

    /** Client tick at which {@link #serverFeet} last changed. */
    public int serverFeetTick() {
        return serverFeetTick;
    }

    /** The ground flag the body had before its latest move (the drag that move's velocity gets next). */
    boolean groundBeforeMove() {
        return groundBeforeMove;
    }

    /** The ground flag from the last move packet. */
    public boolean onGround() {
        return onGround;
    }

    /** Whether they are in the air now and still will be in {@code ticks}, going on as they were last seen. */
    private boolean airborneIn(int now, int ticks) {
        if (onGround) return false;
        int age = Math.max(0, now - serverFeetTick);
        var ground = e.level().clip(new ClipContext(serverFeet, serverFeet.add(0, -GROUND_SEARCH, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e));
        double height = ground.getType() == HitResult.Type.MISS ? GROUND_SEARCH
                : serverFeet.y - ground.getLocation().y;
        return FlightModel.staysUp(height, serverVel.y, ticks + age);
    }

    /** Whether the server position stands in a 1×1 hole ({@link PlaceRules#inHole}), as of this tick. */
    public boolean inHole() {
        return inHole;
    }

    /** Health + absorption. */
    public float hpTotal() {
        return hpTotal;
    }

    /** The hurt window as of this tick. */
    public HurtWindow hurtWindow() {
        return window;
    }

    /** This tick's protection (immune as the entity really is; see {@link Protection#mortal}). */
    public Protection protection() {
        if (protection == null) protection = Protection.of(e, resistanceGuess, false);
        return protection;
    }

    /** The victim's round trip in ticks (tab ping / 50); 0 for mobs, which the server simulates itself. */
    public int victimRttTicks() {
        return victimRtt;
    }

    /**
     * True while our hit's lift is still in the air (the prior exists, {@code now − H ≤ 15 + victimRtt + 1}, and the
     * target hasn't landed since), or while the target is seen going up ({@code serverVel.y > 0.05}).
     */
    public boolean liftLive(int now) {
        if (priorVelocity != null && hitTick != NEVER && now - hitTick <= 15 + hitVictimRtt + 1 && !landed) return true;
        return !onGround && serverVel.y > 0.05;
    }

    /**
     * Whether waiting for the target's own body to leave a cell or a crystal's column can pay at all: a lift is carrying
     * it off. {@link #liftLive} stays true for the whole hit window even when the hit never lifted them (netherite's
     * knockback resistance, a shielded hit), so once the knock has had time to reach the server and the lift's first
     * position update to reach us (our ping, theirs, and the server's update interval: the hit's grace) a target still
     * on the ground and never seen rising is standing there, not clearing.
     */
    public boolean clearing(int now) {
        if (!liftLive(now)) return false;
        if (liftObserved || !onGround) return true;
        if (hitTick == NEVER || priorVelocity == null) return false;
        return now - hitTick <= hitVictimRtt + hitOurRtt + liftGrace;
    }

    /** Client tick of our last hit on this target, {@link #NEVER} if none. */
    public int hitTick() {
        return hitTick;
    }

    /** The lift prior's velocity right after our hit, or null when the hit didn't lift. */
    Vec3 priorVelocity() {
        return priorVelocity;
    }

    /** The latest server sample as the knock's start, with the walk it shows (none off the ground). */
    private void knockFrom(boolean walking) {
        knockFrom = serverFeet;
        double h = walking ? Math.sqrt(serverVel.x * serverVel.x + serverVel.z * serverVel.z) : 0;
        double scale = h > Predictor.WALK_CAP ? Predictor.WALK_CAP / h : 1;
        knockSlack = 2 * h * scale;
        inputX = walking ? serverVel.x * scale / FlightModel.WALK_MOVE_PER_INPUT : 0;
        inputZ = walking ? serverVel.z * scale / FlightModel.WALK_MOVE_PER_INPUT : 0;
    }

    /**
     * Where the knock starts from: the last server sample on the ground since our hit, before the lift (the feet at the
     * hit if none came). The victim walks on until the knockback reaches them, a strafe's quarter block a move.
     */
    Vec3 knockFrom() {
        return knockFrom != null ? knockFrom : preHitFeet;
    }

    /** How far the victim may have walked between {@link #knockFrom} and the knock: two moves at its speed then. */
    double knockSlack() {
        return knockSlack;
    }

    /**
     * The push on ordinary ground of the keys the victim was walking with at {@link #knockFrom}, read off its speed: a
     * steady walk moves {@link FlightModel#WALK_MOVE_PER_INPUT} pushes a tick. The knock replaces their velocity, not their
     * keys: a strafing player strafes on through the flight (the take-off tick at the full push, the air at a fifth, about
     * a tenth of a block a move), which is enough to carry them into the cell beside them, or turns back (A and D
     * spammed). Which they do isn't known, so a placement counts all of them ({@link CrystalEngine#extraBoxes}).
     */
    double inputX() {
        return inputX;
    }

    /** See {@link #inputX}. */
    double inputZ() {
        return inputZ;
    }

    /** Victim round trip at the time of our hit. */
    int hitVictimRtt() {
        return hitVictimRtt;
    }

    /** A rise was seen on the server after our hit. */
    boolean liftObserved() {
        return liftObserved;
    }

    /**
     * The tick the server first showed our hit's lift (its first move up after the hit), {@link #NEVER} if it hasn't.
     * Until then a prediction of the knock-up is the hit's prior alone.
     */
    public int liftSeenAt() {
        return liftSeenAt;
    }

    /** On the ground again after being seen airborne since our hit. */
    boolean landed() {
        return landed;
    }

    private static Vec3 serverPosition(LivingEntity e) {
        InterpolationHandler h = e.getInterpolation();
        if (h == null) return e.position();
        var target = h.target();
        return target == null ? e.position() : target.position();
    }

    private static int victimPing(LivingEntity e) {
        if (!(e instanceof Player)) return 0;
        ClientPacketListener conn = Minecraft.getInstance().getConnection();
        if (conn == null) return 0;
        PlayerInfo info = conn.getPlayerInfo(e.getUUID());
        return info == null ? 0 : Math.max(0, Math.round(info.getLatency() / 50f));
    }
}
