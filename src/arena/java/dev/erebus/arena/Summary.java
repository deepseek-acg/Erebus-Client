package dev.erebus.arena;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

/** Prints a results file as a short report. */
public final class Summary {
    private Summary() {
    }

    public static void main(String[] args) throws IOException {
        System.out.print(of(Files.readAllLines(Path.of(args[0]))));
    }

    static String of(List<String> lines) {
        List<MatchResult> all = new ArrayList<>();
        int bad = 0;
        for (String line : lines) {
            if (line.isBlank()) continue;
            try {
                all.add(MatchResult.fromJson(line));
            } catch (RuntimeException e) {
                bad++; // a run stopped in the middle of writing
            }
        }
        StringBuilder out = new StringBuilder();
        if (all.isEmpty()) {
            out.append("0 matches\n");
        } else {
            report(out, all);
        }
        if (bad > 0) out.append(bad).append(bad == 1 ? " line" : " lines").append(" could not be read\n");
        return out.toString();
    }

    private static void report(StringBuilder out, List<MatchResult> all) {
        Tally t = Tally.of(all);
        MatchResult one = all.getFirst();
        line(out, "%d matches, %s (A) against %s (B)", all.size(), one.a(), one.b());
        line(out, "A won %d, B won %d, draws %d (%.0f%%)", t.aWins(), t.bWins(), t.draws(),
                100.0 * t.draws() / all.size());
        share(out, "A's share of decided matches", t.aWins(), t.decided());
        share(out, "First client's share", t.firstWins(), t.decided());
        share(out, "West side's share", t.westWins(), t.decided());
        line(out, "Median length %.0f s, server %.1f ms a tick", t.medianTicks() / 20.0,
                mean(all, MatchResult::tickMs));
        side(out, "A", all, MatchResult::sideA);
        side(out, "B", all, MatchResult::sideB);
        difference(out, all);
        // the clients, whoever played on them: a slow one would show here and nowhere else
        side(out, "First client", all, r -> r.aOnFirst() ? r.sideA() : r.sideB());
        side(out, "Second client", all, r -> r.aOnFirst() ? r.sideB() : r.sideA());
    }

    private static void share(StringBuilder out, String what, int wins, int games) {
        double[] range = Tally.wilson(wins, games);
        line(out, "%s: %.1f%% (%.1f%% to %.1f%%)", what, games == 0 ? 0 : 100.0 * wins / games, 100 * range[0],
                100 * range[1]);
    }

    /** Damage says more with few matches than wins do: every match adds a number and not only a yes or a no. */
    private static void difference(StringBuilder out, List<MatchResult> all) {
        double mean = mean(all, Summary::more);
        if (all.size() == 1) {
            line(out, "Lost by B minus lost by A: %+.1f a match (one match has no range)", mean);
            return;
        }
        double squares = all.stream().mapToDouble(r -> (more(r) - mean) * (more(r) - mean)).sum();
        double error = Math.sqrt(squares / (all.size() - 1) / all.size());
        line(out, "Lost by B minus lost by A: %+.1f a match (%+.1f to %+.1f)", mean, mean - Tally.Z * error,
                mean + Tally.Z * error);
    }

    /**
     * How much more health B lost than A. What each did to itself is in both, so equal fighters come out at 0. Dealt
     * minus taken doesn't: it holds A's own blasts against it and leaves out B's.
     */
    private static double more(MatchResult r) {
        return r.sideB().taken() - r.sideA().taken();
    }

    private static void side(StringBuilder out, String name, List<MatchResult> all,
                             Function<MatchResult, MatchResult.Side> of) {
        line(out, "%-13s dealt %.1f, taken %.1f, self %.1f, pops %.1f, fps %.0f (lowest %.0f), ping %.0f ms", name,
                mean(all, r -> of.apply(r).dealt()), mean(all, r -> of.apply(r).taken()),
                mean(all, r -> of.apply(r).self()), mean(all, r -> of.apply(r).pops()),
                mean(all, r -> of.apply(r).fps()),
                all.stream().mapToInt(r -> of.apply(r).minFps()).min().orElse(0) * 1.0,
                mean(all, r -> of.apply(r).ping()));
    }

    private static double mean(List<MatchResult> all, ToDoubleFunction<MatchResult> of) {
        return all.stream().mapToDouble(of).average().orElse(0);
    }

    private static void line(StringBuilder out, String format, Object... args) {
        out.append(String.format(Locale.ROOT, format, args)).append('\n');
    }
}
