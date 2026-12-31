package dev.erebus.arena;

import java.util.List;

/**
 * The wins of a run of matches. Draws are counted on their own and left out of the shares: a share answers "who wins
 * when somebody does".
 */
public record Tally(int aWins, int bWins, int draws, int firstWins, int westWins, int medianTicks) {
    /** The width of a 95% interval, in standard deviations. */
    private static final double Z = 1.96;

    public static Tally of(List<MatchResult> matches) {
        int a = 0, b = 0, draws = 0, first = 0, west = 0;
        for (MatchResult r : matches) {
            if (r.winner().equals("draw")) {
                draws++;
                continue;
            }
            boolean aWon = r.winner().equals("a");
            if (aWon) a++;
            else b++;
            if (aWon == r.aOnFirst()) first++;
            if (aWon == r.aWest()) west++;
        }
        int[] ticks = matches.stream().mapToInt(MatchResult::ticks).sorted().toArray();
        return new Tally(a, b, draws, first, west, ticks.length == 0 ? 0 : ticks[ticks.length / 2]);
    }

    /** Matches somebody won. */
    public int decided() {
        return aWins + bWins;
    }

    /**
     * Where the true share of wins lies with 95% certainty (Wilson's interval, which stays inside 0 to 1 and holds up
     * with few matches), as low and high. No matches say nothing: 0 to 1.
     */
    public static double[] wilson(int wins, int games) {
        if (games == 0) return new double[]{0, 1};
        double p = (double) wins / games;
        double z2 = Z * Z;
        double scale = 1 + z2 / games;
        double middle = (p + z2 / (2 * games)) / scale;
        double half = Z / scale * Math.sqrt(p * (1 - p) / games + z2 / (4.0 * games * games));
        return new double[]{middle - half, middle + half};
    }
}
