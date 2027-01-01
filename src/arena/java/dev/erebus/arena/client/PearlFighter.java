package dev.erebus.arena.client;

import dev.erebus.arena.PearlCount;
import dev.erebus.client.bot.PearlMoves;
import dev.erebus.client.bot.PearlSight;
import dev.erebus.client.bot.Picture;
import dev.erebus.client.bot.Toss;
import dev.erebus.client.input.InputLock;
import dev.erebus.client.input.InputSim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * {@link WalkAtThem} in everything, and a pearl whenever {@link PearlMoves} thinks it beats staying. So the matches
 * show what the pearls alone are worth.
 */
final class PearlFighter implements Fighter {
    private final WalkAtThem walk = new WalkAtThem();
    private final String name;
    private final PearlMoves.Weights weights;
    private final PearlSight sight = new PearlSight();
    private final Toss toss = new Toss();
    private final PearlCount count = new PearlCount();
    private FighterRunner runner;
    /** What the throw being aimed is for; null while there is none, and once it is clicked. */
    private PearlMoves.@Nullable Why why;
    /** Ticks since that throw began. */
    private int gone;
    private boolean wasBusy;
    private PearlMoves.@Nullable Scene scene;

    PearlFighter(String name, PearlMoves.Weights weights) {
        this.name = name;
        this.weights = weights;
    }

    @Override
    public void begin(FighterRunner runner) {
        this.runner = runner;
        walk.begin(runner);
    }

    @Override
    public void tick(LocalPlayer me, Player foe) {
        walk.tick(me, foe);
        if (wasBusy && !toss.busy()) debugAfter(me);
        wasBusy = toss.busy();
        // somebody else has the hands, so this throw is over whatever it would look like now
        if (why != null && InputLock.lost(toss)) end("lost the hands");
        long from = System.nanoTime();
        PearlMoves.Move move = choose(runner.picture(), foe);
        count.tick(sight.asked(), System.nanoTime() - from);
        if (toss.busy()) go(me, move);
        else if (move != null && toss.start(move.toss())) begin(me, move);
    }

    /** The throw to begin or to go on with, or null. */
    private PearlMoves.@Nullable Move choose(Picture picture, @Nullable Player foe) {
        if (why != null) gone++;
        scene = sight.look(picture, foe, why == null ? 0 : gone);
        if (scene == null || why == null && !toss.canStart()) return null;
        return PearlMoves.choose(scene, sight, why == null ? weights : only(why));
    }

    private static PearlMoves.Weights only(PearlMoves.Why why) {
        return new PearlMoves.Weights(why == PearlMoves.Why.DOWN, why == PearlMoves.Why.SHIELD,
                why == PearlMoves.Why.CLOSE);
    }

    private void begin(LocalPlayer me, PearlMoves.Move move) {
        why = move.why();
        gone = 0;
        count.begun();
        debug(me, "begins", move);
    }

    /** One more tick of the throw under way, or of giving the sword back after it. */
    private void go(LocalPlayer me, PearlMoves.@Nullable Move move) {
        if (toss.tick(move == null ? null : move.toss())) {
            runner.pearl(move);
            count.thrown();
            debug(me, "throws after " + gone + " ticks", move);
            why = null;
        } else if (why != null && !toss.busy()) {
            end(move == null ? "no longer good" : "never got there");
        }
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

    private void debug(LocalPlayer me, String what, PearlMoves.Move move) {
        if (!FighterRunner.DEBUG) return;
        ArenaClient.LOG.info(String.format(Locale.ROOT, "arena: pearl for %s %s: from %s at %.1f/%.1f to %s in %d "
                        + "ticks at %.1f/%.1f, slot %d, %s", move.why(), what, me.position(), me.getYRot(),
                me.getXRot(), move.toss().lands(), move.toss().ticks(), move.toss().yaw(), move.toss().pitch(),
                InputSim.selectedSlot(), scene));
    }

    @Override
    public void letGo() {
        toss.drop();
        why = null;
        walk.letGo();
    }

    @Override
    public void end(int match) {
        ArenaClient.LOG.info("arena: {}", count.line(match, name));
    }
}
