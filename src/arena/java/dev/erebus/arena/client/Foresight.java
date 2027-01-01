package dev.erebus.arena.client;

import dev.erebus.arena.BlastCheck;
import dev.erebus.arena.Payloads;
import dev.erebus.arena.PictureCost;
import dev.erebus.client.bot.Danger;
import dev.erebus.client.bot.Picture;
import dev.erebus.client.bot.PictureTaker;
import dev.erebus.client.module.combat.crystal.BlastMath;
import dev.erebus.client.module.combat.crystal.Protection;
import dev.erebus.client.module.combat.crystal.ThreatSearch;
import dev.erebus.client.module.combat.crystal.Threats;
import dev.erebus.client.util.ExplosionDamage;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Takes the bot's picture of the fight every tick, for every fighter, and compares it with the blasts the server
 * reports. Writes {@code foresight.jsonl} in the client's folder.
 */
final class Foresight {
    /** Pictures kept: enough to look ten ticks back. */
    private static final int KEPT = 20;

    private final Minecraft mc;
    private final Path out;
    private final PictureTaker taker = new PictureTaker();
    private final Deque<Picture> pictures = new ArrayDeque<>();
    private final List<String> lines = new ArrayList<>();
    private int ticks, shortTicks, slowTicks;
    private long nanos, worst, worstWork;
    private final ThreadMXBean threads = ManagementFactory.getThreadMXBean();

    Foresight(Minecraft mc) {
        this.mc = mc;
        out = mc.gameDirectory.toPath().resolve("foresight.jsonl");
    }

    void start() {
        taker.reset();
        pictures.clear();
        lines.clear();
        ticks = shortTicks = slowTicks = 0;
        nanos = worst = worstWork = 0;
    }

    /** Takes this tick's picture and hands it out, so a fighter needs none of its own. */
    Picture tick(@Nullable Player foe) {
        long from = System.nanoTime(), workFrom = threads.getCurrentThreadCpuTime();
        Picture p = taker.take(foe);
        long took = System.nanoTime() - from;
        long work = threads.getCurrentThreadCpuTime() - workFrom;
        worstWork = Math.max(worstWork, work);
        if (work > PictureCost.SLOW_MS * 1e6) slowTicks++;
        nanos += took;
        worst = Math.max(worst, took);
        ticks++;
        if (cutShort(p.onMe()) || cutShort(p.onThem())) shortTicks++;
        pictures.addLast(p);
        if (pictures.size() > KEPT) pictures.removeFirst();
        return p;
    }

    private static boolean cutShort(Danger d) {
        return cutShort(d.asIs()) || cutShort(d.soon());
    }

    private static boolean cutShort(Threats t) {
        return t.atMost() > (t.best() == null ? 0 : t.best().damage());
    }

    void blast(Payloads.Blast b, @Nullable Player foe) {
        if (mc.player == null || mc.level == null || foe == null || pictures.isEmpty()) return;
        boolean onMe = b.victim().equals(mc.player.getGameProfile().name());
        Player victim = onMe ? mc.player : foe;
        Protection armor = Protection.of(victim, -1, false);
        AABB box = victim.getBoundingBox().move(b.feet().subtract(victim.position()));
        // an anchor is gone when it goes off, but this client only hears that after the blast
        BlockPos gone = b.anchor() ? BlockPos.containing(b.center()) : null;
        double seen = ExplosionDamage.exposure(b.center(), box, null, gone);
        float ours = BlastMath.raw(b.feet().distanceTo(b.center()), seen,
                b.anchor() ? ExplosionDamage.ANCHOR_POWER : ExplosionDamage.CRYSTAL_POWER);
        Danger before = threats(onMe, 5);
        lines.add(new BlastCheck(b.match(), b.anchor(), onMe, b.own(), b.fresh(), b.deadly(), b.raw(), ours, b.lost(),
                ThreatSearch.whole(b.raw(), armor), best(threats(onMe, 1)), best(before), best(threats(onMe, 10)),
                before == null ? -1 : before.atMost(),
                before == null || before.worst() == null ? "" : before.worst().kind().name(),
                foe.distanceTo(mc.player), rise(onMe, b.feet().y)).toJson());
    }

    /** What the picture {@code ago} ticks before the newest said, or null when there was none. */
    private @Nullable Danger threats(boolean onMe, int ago) {
        int tick = pictures.getLast().tick() - ago;
        for (Picture p : pictures) if (p.tick() == tick) return onMe ? p.onMe() : p.onThem();
        return null;
    }

    private float rise(boolean onMe, double y) {
        int tick = pictures.getLast().tick() - 5;
        for (Picture p : pictures) {
            if (p.tick() == tick && p.them() != null) return (float) (y - (onMe ? p.me().feet() : p.them().feet()).y);
        }
        return 0;
    }

    private static float best(@Nullable Danger d) {
        return d == null ? -1 : d.worst() == null ? 0 : d.worst().damage();
    }

    void stop(int match) {
        if (ticks > 0) lines.add(new PictureCost(match, ticks, nanos / 1e6 / ticks, worst / 1e6,
                worstWork / 1e6, slowTicks, shortTicks).toJson());
        try {
            Files.write(out, lines, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            ArenaClient.LOG.error("arena: could not write {}", out, e);
        }
        lines.clear();
    }
}
