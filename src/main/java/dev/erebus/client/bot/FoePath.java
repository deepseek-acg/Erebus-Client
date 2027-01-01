package dev.erebus.client.bot;

import dev.erebus.client.module.combat.pearl.PearlPhysics;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the opponent's body will be on each tick of a pearl's flight, and whether the pearl runs into it there. Pure.
 *
 * <p>They were seen where the server had them, and it has the pearl only after the lead.
 */
final class FoePath {
    private final Vec3 move;
    private final AABB us;
    private final int lead;
    /** Their body so many ticks after it was seen, going on as they moved then. Grows as it is asked for. */
    private final List<AABB> seen = new ArrayList<>();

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
     * Where along a pearl's move on that tick of its flight, 0 to 1, it runs into them; -1 for not at all.
     *
     * @param margin how much wider than they are the game makes them for it
     */
    double met(Vec3 from, Vec3 to, int tick, double margin) {
        return enters(from, to, after(lead + tick).inflate(margin));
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
