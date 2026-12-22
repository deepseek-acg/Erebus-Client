package dev.erebus.client.module.combat.legacy;

import dev.erebus.client.module.combat.select.SelectMath;
import dev.erebus.client.util.Ping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.Map;

/**
 * Your last hit on each opponent, for the legacy side's hurt-window rules: the tick the window it opened started, and
 * whether the strongest hit in that window was a crit. Hit Select records every attack, so Trigger Bot and W Tap can
 * tell a window they opened from one opened by fire or someone else.
 */
public final class LegacyHitMemory {
    private static final Minecraft mc = Minecraft.getInstance();
    private static final int SLACK = 2;
    private static final Map<Integer, Last> HITS = new HashMap<>();

    private LegacyHitMemory() {
    }

    /** A window you opened: the tick it started, and whether the strongest hit in it was a crit. */
    public record Last(int window, boolean crit) {
    }

    /** Records one of your attacks, before it lands: into your running window, or a new one. */
    public static void remember(LivingEntity target, boolean crit) {
        if (mc.player == null) return;
        int now = mc.player.tickCount;
        int ping = LegacyCombat.pingTicks(Ping.lowMs());
        Last prev = HITS.get(target.getId());
        int window = SelectMath.windowOf(now, target.hurtDuration, target.hurtTime,
                prev == null ? SelectMath.NO_HIT : prev.window(), ping, SLACK);
        HITS.entrySet().removeIf(e -> e.getValue().window() > now || now - e.getValue().window() > 40);
        // a hit into a window someone else opened is not yours to remember
        if (window != now && (prev == null || window != prev.window())) return;
        if (prev != null && window == prev.window()) {
            crit |= prev.crit();
        }
        HITS.put(target.getId(), new Last(window, crit));
    }

    /** The strongest hit of yours in the window the target is in now, or null if that window is not yours. */
    public static Last ownWindow(LivingEntity target) {
        if (mc.player == null || target.hurtTime <= 0) return null;
        Last last = HITS.get(target.getId());
        if (last == null) return null;
        int now = mc.player.tickCount;
        int started = SelectMath.windowStart(now, target.hurtDuration, target.hurtTime);
        return SelectMath.openedByHit(started, last.window(), LegacyCombat.pingTicks(Ping.lowMs()), SLACK) ? last : null;
    }

    /**
     * Ticks until a normal hit sent now would count: 0 when one counts already, also in a window that isn't yours (from
     * fire or someone else), which a full hit can still land in.
     */
    public static int ticksToOpen(LivingEntity target) {
        if (ownWindow(target) != null) {
            return LegacyCombat.ticksToOpen(target.hurtTime, LegacyCombat.pingTicks(Ping.lowMs()));
        }
        return windowOnTheWay(target) ? LegacyCombat.ticksToOpenAfterHit(sinceHit(target)) : 0;
    }

    /** Ticks since the hit that opened the last window you opened on them, or a large number for none. */
    public static int sinceHit(LivingEntity target) {
        Last last = HITS.get(target.getId());
        return last == null || mc.player == null ? 1000 : mc.player.tickCount - last.window();
    }

    /** Whether the strongest hit of yours in the window they are in, or are about to be in, was a crit. */
    public static boolean critIn(LivingEntity target) {
        Last last = ownWindow(target);
        if (last == null && windowOnTheWay(target)) last = HITS.get(target.getId());
        return last != null && last.crit();
    }

    /**
     * Whether your last hit's hurt window has not reached you yet: the client sees the answer a round trip later, and
     * a click in between (Trigger Bot's second, or one of your spam clicks while Hit Select is off) lands inside the
     * window it opened and does nothing. On the 1.8 side every attack the memory records is a full hit, so there is no
     * weaker hit to compare.
     */
    public static boolean windowOnTheWay(LivingEntity target) {
        if (mc.player == null || target.hurtTime > 0) return false;
        Last last = HITS.get(target.getId());
        if (last == null) return false;
        return SelectMath.windowOnTheWay(mc.player.tickCount, last.window(), target.hurtTime,
                LegacyCombat.pingTicks(Ping.lowMs()), SLACK);
    }
}
