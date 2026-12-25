package dev.erebus.client.module.combat.trap;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * How fast the players and mobs around you move, from where they were over the last few ticks. Another player's own
 * speed isn't sent to you, only their place, which the game then glides to: a step from one tick is uneven, three are
 * not.
 */
public final class Motion {
    private static final int SPAN = 3;
    /** How far away anyone is followed, in blocks. */
    private static final double RANGE = 24;

    /** Per player: the last places, x and z by turns, oldest first, and how many there are. */
    private final Map<Integer, double[]> places = new HashMap<>();
    private final Map<Integer, Integer> counts = new HashMap<>();
    private int lastTick = Integer.MIN_VALUE;

    /** Notes everyone's place once a tick. */
    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            places.clear();
            counts.clear();
            return;
        }
        if (mc.player.tickCount == lastTick) return;
        lastTick = mc.player.tickCount;
        Map<Integer, double[]> seen = new HashMap<>();
        for (Entity p : mc.level.entitiesForRendering()) {
            // players and the mobs a module may target, near enough to matter
            if (!(p instanceof LivingEntity) || p.distanceToSqr(mc.player) > RANGE * RANGE) continue;
            double[] ring = places.getOrDefault(p.getId(), new double[(SPAN + 1) * 2]);
            int n = counts.getOrDefault(p.getId(), 0);
            System.arraycopy(ring, 2, ring, 0, ring.length - 2);
            ring[ring.length - 2] = p.getX();
            ring[ring.length - 1] = p.getZ();
            seen.put(p.getId(), ring);
            counts.put(p.getId(), Math.min(SPAN + 1, n + 1));
        }
        places.clear();
        places.putAll(seen);
        counts.keySet().retainAll(seen.keySet());
    }

    /** Their speed, x and z in blocks per tick; zero until a few ticks of them have been seen. */
    public double[] velocity(Entity e) {
        double[] ring = places.get(e.getId());
        int n = counts.getOrDefault(e.getId(), 0);
        if (ring == null || n < 2) return new double[]{0, 0};
        int span = n - 1;
        int last = ring.length - 2, first = last - span * 2;
        return new double[]{(ring[last] - ring[first]) / span, (ring[last + 1] - ring[first + 1]) / span};
    }

    public void clear() {
        places.clear();
        counts.clear();
        lastTick = Integer.MIN_VALUE;
    }
}
