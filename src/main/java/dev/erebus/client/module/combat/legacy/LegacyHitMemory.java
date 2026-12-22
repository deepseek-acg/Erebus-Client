package dev.erebus.client.module.combat.legacy;

import dev.erebus.client.module.combat.select.SelectMath;
import dev.erebus.client.util.Ping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.Map;

/**
 * The hurt windows your hits opened, by opponent (see {@link HitClock}): when a hit on them counts again, for every
 * module that clicks on the legacy side. Hit Select's hook records every attack, whoever clicked it.
 */
public final class LegacyHitMemory {
    private static final Minecraft mc = Minecraft.getInstance();
    private static final Map<Integer, HitClock> HITS = new HashMap<>();
    /** How many ticks the server's answer to a hit takes, from the ones measured, or -1 before the first. */
    private static double answer = -1;
    private static LocalPlayer owner;

    private LegacyHitMemory() {
    }

    /** Records one of your attacks, before it lands. */
    public static void remember(LivingEntity target, boolean crit) {
        if (mc.player == null) return;
        clock(target);
        int now = mc.player.tickCount;
        HITS.values().removeIf(c -> c.since(now) > 40);
        HITS.computeIfAbsent(target.getId(), id -> new HitClock()).hit(now, crit, expected());
    }

    /**
     * Ticks until a normal hit sent now would count: 0 when one counts already, also in a window that isn't yours (from
     * fire or someone else), which a full hit can still land in.
     */
    public static int ticksToOpen(LivingEntity target) {
        HitClock c = clock(target);
        return c == null ? 0 : c.ticksToOpen(mc.player.tickCount, expected());
    }

    /** Ticks since the hit that opened the last window you opened on them, or a large number for none. */
    public static int sinceHit(LivingEntity target) {
        HitClock c = clock(target);
        return c == null ? 1000 : c.since(mc.player.tickCount);
    }

    /** Whether the strongest hit of yours in the window they are in, or are about to be in, was a crit. */
    public static boolean critIn(LivingEntity target) {
        HitClock c = clock(target);
        return c != null && c.crit() && c.ticksToOpen(mc.player.tickCount, expected()) > 0;
    }

    /** Whether the server hasn't shown yet that your last hit landed. */
    public static boolean unanswered(LivingEntity target) {
        HitClock c = clock(target);
        return c != null && c.unanswered(mc.player.tickCount, expected());
    }

    /** Their clock, brought up to date with the hurt animation, or null when you haven't hit them. */
    private static HitClock clock(LivingEntity target) {
        if (mc.player == null) return null;
        if (mc.player != owner) { // a respawn or another server: its ticks start over, and the way there may differ
            owner = mc.player;
            HITS.clear();
            answer = -1;
        }
        HitClock c = HITS.get(target.getId());
        if (c != null && target.hurtTime > 0) {
            int started = SelectMath.windowStart(mc.player.tickCount, target.hurtDuration, target.hurtTime);
            int took = c.hurt(started, expected());
            if (took > 0) answer = answer < 0 ? took : answer + (took - answer) * 0.25;
        }
        return c;
    }

    /** What an answer takes: as measured, or your ping and the tick it is seen on. */
    private static double expected() {
        return answer >= 0 ? answer : LegacyCombat.pingTicks(Ping.lowMs()) + 1;
    }
}
