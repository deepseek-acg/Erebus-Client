package dev.erebus.client.module.combat.cpvptweaks;

/**
 * One kind of item Auto Regear watches. Having few of it says nothing by itself: a kit without healing potions has none
 * from the first second to the last. It is running low only when you had enough of it before and used it up.
 */
final class Supply {
    private int most;

    /** Notes how many you carry. */
    void see(int count) {
        most = Math.max(most, count);
    }

    /**
     * Whether you carried {@code enough} of it since the last {@link #forget} and have less than that now. 0 means it
     * isn't watched.
     */
    boolean low(int count, int enough) {
        return enough > 0 && most >= enough && count < enough;
    }

    /** A new life or another server: what you had before says nothing about this kit. */
    void forget() {
        most = 0;
    }
}
