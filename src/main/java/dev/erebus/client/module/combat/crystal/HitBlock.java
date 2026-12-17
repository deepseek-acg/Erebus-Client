package dev.erebus.client.module.combat.crystal;

/**
 * When a hit's one free obsidian block may be placed, as a plain function so it can be tested: through the whole hit
 * window, only for the opponent that was hit, once, and never while an earlier free block's click is still waiting
 * for the server to answer.
 *
 * <p>It used to stop being offered as soon as the first crystal's break went out, so a second base for the follow-up
 * crystal had to wait for an existing one.
 */
public final class HitBlock {
    private HitBlock() {
    }

    /**
     * @param windowOpen the hit window is still open
     * @param sameTarget the spot is for the opponent that was hit
     * @param used       the hit's free block has already been placed
     * @param inFlight   a free block's click is still waiting for the server
     */
    public static boolean free(boolean windowOpen, boolean sameTarget, boolean used, boolean inFlight) {
        return windowOpen && sameTarget && !used && !inFlight;
    }
}
