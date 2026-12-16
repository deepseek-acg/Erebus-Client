package dev.erebus.client.module.combat.blink;

/** Pure rules for Blink, kept apart from game state so they can be tested. */
public final class BlinkMath {
    private BlinkMath() {
    }

    /**
     * Whether Auto Send should let the held packets go: once at least {@code threshold} outgoing packets are waiting.
     * A threshold below one is treated as one, so Auto Send never fires on an empty queue.
     */
    public static boolean shouldSend(int pending, double threshold) {
        long t = Math.max(1, Math.round(threshold));
        return pending >= t;
    }
}
