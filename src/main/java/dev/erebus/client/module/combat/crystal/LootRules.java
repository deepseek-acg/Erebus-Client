package dev.erebus.client.module.combat.crystal;

/**
 * Pure: the arithmetic behind Protect loot. An item on the ground has 5 health, and a blast takes at least 1 of it
 * from every item within twice its power, walls or not (MC ServerExplosion.hurtEntities, ItemEntity.hurtServer): one
 * in the open destroys them, and a handful behind cover does too. So the only blast that spares the loot is one that
 * doesn't reach it at all.
 */
public final class LootRules {
    /** Ticks after a death in which its items show up here: they are thrown at once, and a ping can delay them. */
    static final int DROP_WINDOW = 20;
    /** Ticks before we hear of the death that its items may already be here. */
    static final int DROP_EARLY = 3;
    /** How far from where someone died their items can be when they first count, in blocks. */
    static final double DROP_RADIUS = 6;
    /** Added to a blast's reach: the items are still rolling, and the server's copy is a little further along. */
    private static final double MARGIN = 0.5;
    /** Up to this many of a common block is rubble from the blast rather than a stack someone carried. */
    private static final int RUBBLE = 16;

    private LootRules() {
    }

    /** Whether an item first seen {@code sinceDeath} ticks after a death, {@code distance} away from it, fell there. */
    static boolean dropped(int sinceDeath, double distance) {
        return sinceDeath >= -DROP_EARLY && sinceDeath <= DROP_WINDOW && distance <= DROP_RADIUS;
    }

    /** Whether a stack is worth holding a blast for: anything but the few blocks the killing blast itself broke. */
    static boolean worthKeeping(boolean block, int count, int maxStack) {
        return !block || maxStack < 64 || count > RUBBLE;
    }

    /** Whether a blast of this power touches an item this far from it (squared). */
    static boolean reaches(double distanceSq, float power) {
        double reach = power * 2 + MARGIN;
        return distanceSq <= reach * reach;
    }

    /** Whether the spot of a death is itself kept clear: only until its items are here, within {@code keep} ticks. */
    static boolean spotCounts(int sinceDeath, int keep) {
        return sinceDeath <= DROP_WINDOW && sinceDeath <= keep;
    }
}
