package dev.erebus.client.module.combat.crystal;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Pure: whether a target's hitbox can take a click ray before it reaches the block or crystal the click is for. A
 * base behind the opponent may still show a clear corner, but the click is easily taken by their hitbox. Crystal Aura
 * drops such spots before rating them so the view solves go to spots that can be clicked reliably. The boxes are the
 * engine's target boxes, which hold every body the opponent may have around the click's arrival.
 */
public final class ClickOcclusion {
    private ClickOcclusion() {
    }

    /**
     * Whether any of {@code bodies} blocks the straight line from {@code eye} to {@code point}. A body that contains the
     * eye counts as blocking, since the game's ray starts inside it and never reaches the point.
     */
    public static boolean blocked(Vec3 eye, Vec3 point, List<AABB> bodies) {
        if (eye == null || point == null || bodies == null) return false;
        for (AABB b : bodies) {
            if (b.contains(eye)) return true;
            if (b.clip(eye, point).isPresent()) return true;
        }
        return false;
    }

    /**
     * Whether the occlusion rule drops a spot: only a new candidate is dropped. The spot already being worked keeps its
     * working view and lets the view solver look for another view when the opponent steps across it, instead of being
     * released the same tick.
     */
    public static boolean blocksNewSpot(boolean current, Vec3 eye, Vec3 point, List<AABB> bodies) {
        return !current && blocked(eye, point, bodies);
    }
}
