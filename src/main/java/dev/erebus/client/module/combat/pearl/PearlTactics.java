package dev.erebus.client.module.combat.pearl;

/**
 * What a spot is worth in a crystal fight, apart from reach and flight: pure, so it can be tested on its own.
 *
 * <p>Crystal damage is {@code (impact² + impact) / 2 × 84 + 1} with {@code impact = (1 − dist/12) × exposure}, where
 * dist is measured to the feet and exposure is the share of rays from the blast to your hitbox that no block stops.
 * So the fight is about exposure. A crystal at or below someone's feet has a clear line to all of them. A crystal on
 * a block above your feet has to blast through that block and whatever you stand among. That is why the low ground
 * wins in hole fights: one block under the opponent, your crystals still go off at their feet, and theirs have to
 * clear your cover. Standing above them in the open is where a face-place finds you. A deep pit is no better: they
 * place over you, and you can't hit them.
 */
public final class PearlTactics {
    private PearlTactics() {
    }

    /**
     * Where you stand against them by height, about −1.5..1 (scaled by the goal's height weight).
     *
     * @param dy    your feet minus theirs
     * @param cover how many of the four sides at your feet are blast-proof (see {@link #coverValue})
     */
    public static double heightValue(double dy, int cover) {
        boolean covered = cover >= 3;
        if (Math.abs(dy) <= 0.4) return 0; // level with them
        if (dy < 0) {
            double down = -dy;
            if (down <= 1.6) return Math.min(1, (down - 0.4) / 0.6); // one block under them: the spot (a slab is partway)
            if (down <= 2.6) return covered ? 0.5 : 0; // two under: fine in a hole, a pit to be placed over without one
            return Math.max(-1.5, -0.5 * (down - 2.6)); // deeper: they're over you and out of your reach
        }
        if (dy <= 1.6) return covered ? -0.2 : -0.5; // a block above them: exposed unless walled in
        double open = -Math.min(1.5, 0.5 + 0.35 * (dy - 1.6)); // high ground: a face-place in the open
        return covered ? open / 2 : open;
    }

    /**
     * The blast-proof sides at your feet (obsidian, bedrock and the like), 0..4: four is a hole, where a crystal
     * only hurts you from above or from its rim. Open ground (one side or none) costs; scaled by the goal's cover
     * weight.
     */
    public static double coverValue(int sides) {
        return switch (sides) {
            case 4 -> 6;
            case 3 -> 3;
            case 2 -> 1;
            default -> -2;
        };
    }

    /**
     * How much a crystal spot is worth for where it sits around them, seen from where you'll hit them from: a spot on
     * the far side of them (the hit knocks them towards it, and their own body isn't between it and them) is worth a
     * little more than one on your side, which your knockback carries them away from. 0..1.
     *
     * @param fx  the horizontal direction from your feet to theirs
     * @param bx  the horizontal direction from their feet to the crystal
     */
    public static double farSide(double fx, double fz, double bx, double bz) {
        double lf = Math.hypot(fx, fz), lb = Math.hypot(bx, bz);
        if (lf < 1e-6 || lb < 1e-6) return 0.5; // under them, or right on top: either way
        double cos = (fx * bx + fz * bz) / (lf * lb);
        return (cos + 1) / 2;
    }
}
