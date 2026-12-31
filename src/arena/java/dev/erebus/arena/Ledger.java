package dev.erebus.arena;

/** Who took how much off whom in one match. Players are 0 and 1. */
public final class Ledger {
    /** For damage no player did: a fall, fire. */
    public static final int NOBODY = -1;

    private final float[] dealt = new float[2], taken = new float[2], self = new float[2];

    /**
     * @param victim who lost it
     * @param by     who did it, or {@link #NOBODY}
     * @param lost   health and absorption, in half hearts
     */
    public void hurt(int victim, int by, float lost) {
        taken[victim] += lost;
        if (by == victim) self[victim] += lost;
        else if (by != NOBODY) dealt[by] += lost;
    }

    public float dealt(int who) {
        return dealt[who];
    }

    public float taken(int who) {
        return taken[who];
    }

    public float self(int who) {
        return self[who];
    }

    public void clear() {
        for (int who = 0; who < 2; who++) dealt[who] = taken[who] = self[who] = 0;
    }
}
