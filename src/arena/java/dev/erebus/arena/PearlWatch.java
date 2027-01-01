package dev.erebus.arena;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Follows every pearl of a match on the server: which throw it was, where it came down, and who lost what in the ticks
 * after. Players are 0 and 1, as in {@link Ledger}.
 *
 * <p>What a pearl is for and where it should land only the thrower's client knows, so that announces it as it clicks.
 * An announcement without a pearl was a click that threw nothing. A pearl without one, such as Auto Pearl's, is
 * followed but gets no line: there is no plan to compare it with.
 */
public final class PearlWatch {
    /** Ticks after a landing that are put down to it. */
    private static final int AFTER = 20;
    /**
     * Ticks between a pearl and its announcement, whichever comes first. They are sent together; the next pearl can't
     * be thrown for 20 ticks, so neither is ever taken for that one's.
     */
    private static final int TOGETHER = 5;

    private record Plan(String why, Vec3 spot, int at) {
    }

    private static final class Pearl {
        private final int who, id, thrownAt;
        private @Nullable Plan plan;
        private @Nullable Vec3 landed;
        private int landedAt, ticks;
        private float cost, taken, dealt;

        private Pearl(int who, int id, int thrownAt) {
            this.who = who;
            this.id = id;
            this.thrownAt = thrownAt;
        }

        private PearlSummary.Row row() {
            return new PearlSummary.Row(plan.why(), ticks, landed == null ? 0 : landed.distanceTo(plan.spot()), cost,
                    taken, dealt);
        }
    }

    private final List<Pearl> pearls = new ArrayList<>();
    /** Each player's newest announcement that no pearl has come for. */
    private final Plan[] waiting = new Plan[2];
    private int now;

    /** A match starts. */
    public void clear() {
        pearls.clear();
        waiting[0] = waiting[1] = null;
        now = 0;
    }

    /** A server tick begins. */
    public void tick() {
        now++;
    }

    /** {@code who}'s client says it is throwing a pearl. */
    public void announced(int who, String why, Vec3 spot) {
        Plan plan = new Plan(why, spot, now);
        for (Pearl p : pearls) {
            if (p.who == who && p.plan == null && now - p.thrownAt <= TOGETHER) {
                p.plan = plan;
                return;
            }
        }
        waiting[who] = plan;
    }

    /** A pearl of {@code who} has really left. */
    public void thrown(int who, int id) {
        Pearl p = new Pearl(who, id, now);
        Plan plan = waiting[who];
        if (plan != null && now - plan.at() <= TOGETHER) p.plan = plan;
        waiting[who] = null;
        pearls.add(p);
    }

    /** A pearl has just put its thrower at {@code at}, after so many ticks of flight. */
    public void landed(int id, int ticks, Vec3 at) {
        for (Pearl p : pearls) {
            if (p.id != id) continue;
            p.landed = at;
            p.landedAt = now;
            p.ticks = ticks;
        }
    }

    /** The landing that just was took this much off {@code who}. */
    public void landingCost(int who, float lost) {
        for (Pearl p : pearls.reversed()) {
            if (p.who != who || p.landed == null) continue;
            p.cost += lost;
            return;
        }
    }

    /** Any other loss of health, as {@link Ledger#hurt} gets it. */
    public void hurt(int victim, int by, float lost) {
        for (Pearl p : pearls) {
            if (p.landed == null || now - p.landedAt > AFTER) continue;
            if (victim == p.who) p.taken += lost;
            else if (by == p.who) p.dealt += lost;
        }
    }

    /** A line for each announced pearl of {@code who} in this match so far, in the order they were thrown. */
    public List<PearlSummary.Line> lines(int match, int who, String side, String fighter) {
        return pearls.stream().filter(p -> p.who == who && p.plan != null)
                .map(p -> new PearlSummary.Line(match, side, fighter, p.landed != null, p.row())).toList();
    }
}
