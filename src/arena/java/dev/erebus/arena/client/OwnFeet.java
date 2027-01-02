package dev.erebus.arena.client;

import dev.erebus.arena.FeetCount;
import dev.erebus.client.bot.Feet;
import dev.erebus.client.bot.Footwork;
import dev.erebus.client.bot.Picture;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * Hits, crystals and totems exactly as {@link WalkAtThem}, but the bot's own {@link Feet} choose where to walk. That
 * is the only difference between the two.
 */
final class OwnFeet implements Fighter {
    /** How far from them it wants to be, in blocks: inside a sword's reach of 3, with a little room. */
    private static final double DISTANCE = 2.5;
    private static final double REACH = 3;

    private final Arms arms = new Arms();
    private final String name;
    private final Feet feet;
    private final FeetCount count = new FeetCount();
    private FighterRunner runner;
    private int ticks;

    OwnFeet(String name, Footwork.Weights weights) {
        this.name = name;
        feet = new Feet(weights, DISTANCE);
    }

    @Override
    public void begin(FighterRunner runner) {
        this.runner = runner;
        Arms.modules(runner);
    }

    @Override
    public void tick(LocalPlayer me, Player foe) {
        arms.tick(foe);
        Picture picture = runner.picture();
        long from = System.nanoTime();
        feet.tick(picture, foe);
        long took = System.nanoTime() - from;
        Footwork.Choice choice = feet.last();
        count.tick(choice == null ? null : choice.step(), inReach(picture.them(), me, foe), feet.keptOff(), took);
        if (FighterRunner.DEBUG && ++ticks % 20 == 0) debug(picture, choice);
    }

    /** Whether they could hit us from where the server has them. */
    private static boolean inReach(Picture.Them them, LocalPlayer me, Player foe) {
        if (them == null) return false;
        Vec3 eye = them.feet().add(0, foe.getEyeHeight(), 0);
        return me.getBoundingBox().distanceToSqr(eye) <= REACH * REACH;
    }

    private void debug(Picture picture, Footwork.Choice c) {
        Picture.Them them = picture.them();
        String what = c == null ? feet.keptOff() ? "kept off" : "without a choice" : describe(c);
        ArenaClient.LOG.info("arena: feet {}; {}", what, them == null ? "nobody in sight" : String.format(Locale.ROOT,
                "charge %.2f, theirs %.2f", picture.me().charge(), them.charge()));
    }

    private static String describe(Footwork.Choice c) {
        return String.format(Locale.ROOT, "forward %d, left %d%s%s, score %.2f: ours %.2f, theirs %.2f, ready %.2f, "
                        + "off %.2f", c.step().forward(), c.step().left(), c.step().jump() ? ", jump" : "",
                c.step().sprint() ? ", sprint" : "", c.score(), c.ours(), c.theirs(), c.ready(), c.off());
    }

    @Override
    public void letGo() {
        feet.release();
        arms.letGo();
    }

    @Override
    public void end(int match) {
        ArenaClient.LOG.info("arena: {}", count.line(match, name));
    }
}
