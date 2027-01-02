package dev.erebus.arena.client;

/**
 * Whose turn it is for a fighter that opens with anchors. Anchor Aura and Crystal Aura can't both be on: they keep
 * taking the hands from each other, and no anchor ever goes off.
 */
final class AnchorTurns {
    enum Phase {
        /** Anchor Aura places and charges one. */
        ANCHOR,
        /** It is charged: time to set it off. */
        BLAST,
        /** The blast threw them out of reach: a pearl after them. */
        PEARL,
        /** Sword and crystals. */
        PRESS
    }

    private static final int BLAST_TICKS = 8, PEARL_TICKS = 25, GIVE_UP_TICKS = 80, PRESS_TICKS = 60;
    /** Blocks between the two: within reach of crystals, and room enough for another anchor. */
    private static final double REACH = 4.5, ROOM = 3.2;

    private Phase phase = Phase.ANCHOR;
    private int ticks;

    /**
     * Once a tick.
     *
     * @param charged  an anchor was charged since the last tick
     * @param distance blocks to the opponent
     */
    Phase tick(boolean charged, double distance) {
        ticks++;
        switch (phase) {
            case ANCHOR -> {
                if (charged) go(Phase.BLAST);
                else if (ticks > GIVE_UP_TICKS) go(Phase.PRESS);
            }
            case BLAST -> {
                if (ticks >= BLAST_TICKS) go(distance > REACH ? Phase.PEARL : Phase.PRESS);
            }
            case PEARL -> {
                if (distance <= REACH || ticks >= PEARL_TICKS) go(Phase.PRESS);
            }
            case PRESS -> {
                if (ticks >= PRESS_TICKS && distance > ROOM) go(Phase.ANCHOR);
            }
        }
        return phase;
    }

    private void go(Phase next) {
        phase = next;
        ticks = 0;
    }
}
