package dev.erebus.client.bot;

import dev.erebus.client.module.combat.crystal.FlightModel;
import dev.erebus.client.module.combat.pearl.PearlPhysics;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the opponent's body will be on each tick of a pearl's flight, and whether the pearl runs into it there. Pure.
 *
 * <p>They were seen where the server had them, and it has the pearl only after the lead.
 *
 * <p>A hit of ours knocks them along our view, which is where a pearl right after it goes too, and shows on them only a
 * few ticks later. Until then there is no telling whether it will: they may have been in hurt time. So both count, them
 * going on and them knocked ({@link #knocked}), and a throw is only good if it gets past either. Somebody close also
 * often walks some other way than they did ({@link #otherwise}).
 */
final class FoePath {
    private final Vec3 move;
    private final AABB us;
    private final int lead;
    /** Their body so many ticks after it was seen, going on as they moved then. Grows as it is asked for. */
    private final List<AABB> seen = new ArrayList<>();
    /** The same with our hit, from the move before the first one with it on; empty without such a hit. */
    private final List<FlightModel.State> knocked = new ArrayList<>();
    private int knockedFrom;
    private FlightModel.Floor floor;
    private boolean otherwise;

    /**
     * @param now  their body as it was last seen
     * @param move how far it moves a tick; only the flat part counts
     * @param lead ticks before the pearl leaves
     * @param us   our own body
     */
    FoePath(AABB now, Vec3 move, int lead, AABB us) {
        this.move = move.multiply(1, 0, 1);
        this.lead = lead;
        this.us = us;
        seen.add(now);
    }

    /**
     * A hit of ours is on its way to them and doesn't show yet.
     *
     * @param velocity what it gives them
     * @param ground   whether they stand when it gets there
     * @param first    the tick after they were seen in which they make the first move with it; before 1 when by our
     *                 count they already should have
     * @param floor    what they come down on
     */
    void knocked(Vec3 velocity, boolean ground, int first, FlightModel.Floor floor) {
        AABB from = after(Math.max(0, first - 1));
        Vec3 feet = from.getBottomCenter();
        knocked.clear();
        knocked.add(new FlightModel.State(feet.x, feet.y, feet.z, velocity.x, velocity.y, velocity.z, ground));
        knockedFrom = first - 1;
        this.floor = floor;
    }

    /** Whether them staying where they were seen and them going on past us count too, from now on. */
    void otherwise(boolean counts) {
        otherwise = counts;
    }

    /** Whether they may be in one of several places, so that a pearl that runs into one of them may also miss them. */
    boolean inDoubt() {
        return otherwise || !knocked.isEmpty();
    }

    /**
     * Where along a pearl's move on that tick of its flight, 0 to 1, it runs into them; -1 for not at all.
     *
     * @param margin how much wider than they are the game makes them for it
     */
    double met(Vec3 from, Vec3 to, int tick, double margin) {
        double met = enters(from, to, after(lead + tick).inflate(margin));
        if (otherwise) {
            AABB now = seen.getFirst();
            met = first(met, enters(from, to, now.inflate(margin)));
            met = first(met, enters(from, to, now.move(move.scale(lead + tick)).inflate(margin)));
        }
        if (knocked.isEmpty()) return met;
        // the click can come a tick before the lead says, and the knock is then a move behind
        for (int ticks = lead + tick - 1; ticks <= lead + tick; ticks++) {
            if (ticks <= knockedFrom) continue;
            met = first(met, enters(from, to, afterKnock(ticks).inflate(margin)));
        }
        return met;
    }

    /** The earlier of two, either of which may be -1 for never. */
    private static double first(double a, double b) {
        return a < 0 ? b : b < 0 ? a : Math.min(a, b);
    }

    private AABB afterKnock(int ticks) {
        while (knocked.size() <= ticks - knockedFrom) knocked.add(FlightModel.step(knocked.getLast(), floor));
        FlightModel.State s = knocked.get(ticks - knockedFrom);
        return seen.getFirst().move(new Vec3(s.x(), s.y(), s.z()).subtract(seen.getFirst().getBottomCenter()));
    }

    private AABB after(int ticks) {
        while (seen.size() <= ticks) seen.add(step(seen.getLast()));
        return seen.get(ticks);
    }

    /** A tick further. Who walks at us stops at us, and doesn't come out on the other side. */
    private AABB step(AABB box) {
        AABB next = box.move(move);
        boolean nearer = next.getCenter().distanceToSqr(us.getCenter()) < box.getCenter().distanceToSqr(us.getCenter());
        return nearer && next.intersects(us) ? box : next;
    }

    /**
     * As the game has it ({@code AABB.clip}): it only looks at the sides a move comes in through, so one that begins
     * inside goes out unhindered, on any tick of a flight.
     */
    static double enters(Vec3 from, Vec3 to, AABB box) {
        return box.contains(from) ? -1 : touches(from, to, box);
    }

    /** The same, with 0 for a move that begins inside. */
    static double touches(Vec3 from, Vec3 to, AABB box) {
        return PearlPhysics.segmentBox(from.x, from.y, from.z, to.x - from.x, to.y - from.y, to.z - from.z,
                box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
    }
}
