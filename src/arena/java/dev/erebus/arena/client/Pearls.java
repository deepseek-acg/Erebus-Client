package dev.erebus.arena.client;

import dev.erebus.arena.PearlCount;
import dev.erebus.client.bot.AwaySpots;
import dev.erebus.client.bot.PearlMoves;
import dev.erebus.client.bot.PearlSight;
import dev.erebus.client.bot.Picture;
import dev.erebus.client.bot.Toss;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.module.combat.pearl.PearlAim.Throw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.function.Predicate;

/**
 * A fighter's pearls: one whenever {@link PearlMoves} thinks it beats staying, or to get away ({@link AwaySpots}) when
 * the fighter wants to leave.
 */
final class Pearls {
    /** Ticks a flight may take longer than worked out, with the game's spread and an uneven connection. */
    private static final int LATE = 2;

    private final String name;
    private final PearlMoves.Weights weights;
    private final Predicate<PearlMoves.Scene> leave;
    private final PearlSight sight = new PearlSight();
    private final Toss toss = new Toss(this::willDo);
    private final PearlCount count = new PearlCount();
    private final AwaySpots away;
    private FighterRunner runner;
    /** What the throw being aimed is for; null while there is none, and once it is clicked. */
    private PearlMoves.@Nullable Why why;
    /** Ticks since that throw began. */
    private int gone;
    /** Where the throw under way came out when it began. A throw away sticks to it. */
    private Vec3 spot;
    /** Ticks until a pearl away has surely landed. */
    private int flying;
    private boolean wasBusy;
    private PearlMoves.@Nullable Scene scene;

    /** @param leave when to get away; that goes before every other reason */
    Pearls(String name, PearlMoves.Weights weights, Predicate<PearlMoves.Scene> leave) {
        this.name = name;
        this.weights = weights;
        this.leave = leave;
        Minecraft mc = Minecraft.getInstance();
        away = new AwaySpots(() -> mc.player == null ? 0 : mc.player.tickCount);
    }

    void begin(FighterRunner runner) {
        this.runner = runner;
    }

    /**
     * Every client tick of the fight, also while something else has the hands: it counts the ticks of a flight.
     *
     * @param mayBegin whether a new throw may begin
     */
    void tick(LocalPlayer me, @Nullable Player foe, boolean mayBegin) {
        if (wasBusy && !toss.busy()) debugAfter(me);
        wasBusy = toss.busy();
        // somebody else has the hands, so this throw is over whatever it would look like now
        if (why != null && InputLock.lost(toss)) end("lost the hands");
        long from = System.nanoTime();
        PearlMoves.Move move = choose(runner.picture(), foe, mayBegin);
        count.tick(sight.asked(), System.nanoTime() - from);
        if (toss.busy()) go(me, move);
        else if (move != null && toss.start(move.toss())) begin(me, move);
    }

    /** Whether a throw has the hands, or is still to give the sword back. */
    boolean busy() {
        return toss.busy();
    }

    /** Whether a pearl away may still be in the air. */
    boolean flying() {
        return flying > 0;
    }

    /** What keeps it from leaving after this tick, in words for the log, or null when a throw away is under way. */
    @Nullable String whyNotAway(LocalPlayer me) {
        if (flying > 0 || why == PearlMoves.Why.AWAY) return null;
        if (toss.busy()) return "another pearl";
        if (me.getInventory().countItem(Items.ENDER_PEARL) == 0) return "no pearl left";
        if (scene == null) return "nobody in sight";
        if (scene.cooldown() > 0) return "cooldown";
        if (!toss.canStart()) {
            return InputLock.holder() == null ? "a rest or a totem in hand" : "hands with " + InputLock.holderName();
        }
        return AwaySpots.affords(scene.health(), scene.cost()) ? "no spot" : "too little health";
    }

    /** The throw to begin or to go on with, or null. */
    private PearlMoves.@Nullable Move choose(Picture picture, @Nullable Player foe, boolean mayBegin) {
        if (why != null) gone++;
        if (flying > 0 && --flying == 0) debugAway(foe);
        scene = sight.look(picture, foe, why == null ? 0 : gone);
        // a flight away outlasts the cooldown, and a second pearl would take us from where the first one puts us
        if (scene == null || why == null && (!mayBegin || flying > 0 || !toss.canStart())) return null;
        if (why == PearlMoves.Why.AWAY || why == null && leave.test(scene)) {
            PearlMoves.Move move = away(scene);
            if (move != null || why != null) return move;
        }
        return PearlMoves.choose(scene, sight, why == null ? weights : only(why));
    }

    private PearlMoves.@Nullable Move away(PearlMoves.Scene s) {
        if (!AwaySpots.affords(s.health(), s.cost())) return null;
        Throw t = why == null ? away.find(s.me(), s.foe(), sight) : AwaySpots.again(spot, s.foe(), sight);
        return t == null ? null : new PearlMoves.Move(PearlMoves.Why.AWAY, t);
    }

    private static PearlMoves.Weights only(PearlMoves.Why why) {
        return new PearlMoves.Weights(why == PearlMoves.Why.DOWN, why == PearlMoves.Why.SHIELD,
                why == PearlMoves.Why.CLOSE);
    }

    private void begin(LocalPlayer me, PearlMoves.Move move) {
        why = move.why();
        spot = move.toss().lands();
        gone = 0;
        count.begun();
        debug(me, "begins", move);
    }

    /** One more tick of the throw under way, or of giving the sword back after it. */
    private void go(LocalPlayer me, PearlMoves.@Nullable Move move) {
        if (toss.tick(move == null ? null : move.toss())) {
            runner.pearl(move);
            count.thrown();
            if (why == PearlMoves.Why.AWAY) flying = scene.lead() + move.toss().ticks() + LATE;
            debug(me, "throws after " + gone + " ticks", move);
            why = null;
        } else if (why != null && !toss.busy()) {
            end(move == null ? "no longer good" : "never got there");
        }
    }

    private boolean willDo(Throw planned, float yaw, float pitch) {
        return sight.willDo(why, planned, yaw, pitch);
    }

    private void end(String how) {
        if (FighterRunner.DEBUG) {
            ArenaClient.LOG.info("arena: pearl for {} dropped after {} ticks: {}, {}", why, gone, how, scene);
        }
        why = null;
    }

    /** A tick after the hands were given back: what is in them. */
    private static void debugAfter(LocalPlayer me) {
        if (!FighterRunner.DEBUG) return;
        ArenaClient.LOG.info("arena: after the pearl holding {}, hands with {}, screen {}",
                me.getMainHandItem().getItem(), InputLock.holderName(), Minecraft.getInstance().gui.screen());
    }

    /** Where we are once a pearl away has surely landed, or should have: now and then one flies on for longer. */
    private void debugAway(@Nullable Player foe) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (!FighterRunner.DEBUG || me == null) return;
        ArenaClient.LOG.info("arena: pearl away should be down: at {}, planned {}, they are {} away", me.position(),
                spot, Meals.distance(me, foe));
    }

    private void debug(LocalPlayer me, String what, PearlMoves.Move move) {
        if (!FighterRunner.DEBUG) return;
        ArenaClient.LOG.info(String.format(Locale.ROOT, "arena: pearl for %s %s: from %s at %.1f/%.1f to %s in %d "
                        + "ticks at %.1f/%.1f, slot %d, %s", move.why(), what, me.position(), me.getYRot(),
                me.getXRot(), move.toss().lands(), move.toss().ticks(), move.toss().yaw(), move.toss().pitch(),
                InputSim.selectedSlot(), scene));
    }

    /** The match is over or we are dead. */
    void letGo() {
        toss.drop();
        why = null;
    }

    /** The match is over, after {@link #letGo}. */
    void end(int match) {
        ArenaClient.LOG.info("arena: {}", count.line(match, name));
    }
}
