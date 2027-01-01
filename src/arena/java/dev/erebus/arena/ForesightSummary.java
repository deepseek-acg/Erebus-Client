package dev.erebus.arena;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/** How often the picture of a fight was right about the blasts that followed. Prints the clients' files as a report. */
public record ForesightSummary(List<BlastCheck> rows) {
    /** Half hearts two numbers may be apart and still count as the same. */
    private static final float CLOSE = 1;
    /** Blasts that do less than this decide nothing. */
    private static final float SMALL = 4;
    /** Before armor: under this a blast only scratches, and two near zeros always agree. */
    private static final float SMALL_RAW = 10;

    /** So many of so many. */
    public record Share(int right, int of) {
        private String percent() {
            return of == 0 ? "-" : String.format(Locale.ROOT, "%.1f%%", 100.0 * right / of);
        }

        private String range() {
            double[] w = Tally.wilson(right, of);
            return String.format(Locale.ROOT, "%.1f%% to %.1f%%", 100 * w[0], 100 * w[1]);
        }
    }

    public static ForesightSummary of(List<BlastCheck> rows) {
        return new ForesightSummary(rows);
    }

    public static void main(String[] files) throws IOException {
        List<String> lines = new ArrayList<>();
        for (String file : files) lines.addAll(Files.readAllLines(Path.of(file)));
        System.out.print(report(lines));
    }

    private Share share(Predicate<BlastCheck> counts, Predicate<BlastCheck> right) {
        List<BlastCheck> counted = rows.stream().filter(counts).toList();
        return new Share((int) counted.stream().filter(right).count(), counted.size());
    }

    /** The client works out the same blast the server did, before armor. */
    public Share sameMoment(boolean anchor) {
        return share(r -> r.anchor() == anchor && Math.max(r.raw(), r.ourRaw()) >= SMALL_RAW,
                r -> Math.abs(r.raw() - r.ourRaw()) <= CLOSE);
    }

    /** What armor leaves of it: only whole hits that didn't pop or kill show that on the health bar. */
    public Share armor() {
        return share(r -> r.fresh() && !r.deadly(), r -> Math.abs(r.lost() - r.full()) <= CLOSE);
    }

    /** The opponent's blasts on us that matter, no worse than the picture {@code ago} ticks earlier expected. */
    public Share foreseen(int ago, boolean anchor) {
        return share(r -> theirs(r) && r.anchor() == anchor && expected(r, ago) >= 0,
                r -> r.full() <= expected(r, ago) + CLOSE);
    }

    private static boolean theirs(BlastCheck r) {
        return r.onMe() && !r.own() && r.full() >= SMALL;
    }

    private static float expected(BlastCheck r, int ago) {
        return switch (ago) {
            case 1 -> r.best1();
            case 5 -> r.best5();
            case 10 -> r.best10();
            default -> throw new IllegalArgumentException("no picture kept from " + ago + " ticks ago");
        };
    }

    /** The middle of expected damage against real, five ticks before: above 1 is how much it cries wolf. */
    public double expectedAgainstReal() {
        double[] all = rows.stream().filter(r -> theirs(r) && r.best5() >= 0).mapToDouble(r -> r.best5() / r.full())
                .sorted().toArray();
        return all.length == 0 ? 0 : all[all.length / 2];
    }

    static String report(List<String> lines) {
        List<BlastCheck> rows = new ArrayList<>();
        int bad = 0, ticks = 0, cut = 0, slow = 0;
        double ms = 0, worst = 0, work = 0;
        for (String line : lines) {
            if (line.isBlank()) continue;
            try {
                if (PictureCost.is(line)) {
                    PictureCost c = PictureCost.fromJson(line);
                    ticks += c.ticks();
                    cut += c.shortTicks();
                    slow += c.slowTicks();
                    ms += c.averageMs() * c.ticks();
                    worst = Math.max(worst, c.worstMs());
                    work = Math.max(work, c.worstWorkMs());
                } else {
                    rows.add(BlastCheck.fromJson(line));
                }
            } catch (RuntimeException e) {
                bad++; // a run stopped in the middle of writing
            }
        }
        ForesightSummary s = of(rows);
        StringBuilder out = new StringBuilder();
        line(out, "Their blasts on us worth %.0f half hearts or more: %d crystal, %d anchor", SMALL,
                s.foreseen(5, false).of(), s.foreseen(5, true).of());
        line(out, "Same moment, within 1 half heart before armor: crystal %s, anchor %s of %d and %d",
                s.sameMoment(false).percent(), s.sameMoment(true).percent(), s.sameMoment(false).of(),
                s.sameMoment(true).of());
        line(out, "After armor, within 1 half heart: %s of %d", s.armor().percent(), s.armor().of());
        for (int ago : new int[]{1, 5, 10}) {
            Share crystal = s.foreseen(ago, false), anchor = s.foreseen(ago, true);
            Share both = new Share(crystal.right() + anchor.right(), crystal.of() + anchor.of());
            line(out, "No worse than expected %d ticks before: %s (%s), crystal %s, anchor %s", ago, both.percent(),
                    both.range(), crystal.percent(), anchor.percent());
        }
        line(out, "Expected against real, middle: %.2f times", s.expectedAgainstReal());
        if (ticks > 0) {
            line(out, "Cost: %.2f ms a tick, worst %.1f ms, out of budget in %.1f%% of ticks", ms / ticks, worst,
                    100.0 * cut / ticks);
            line(out, "Work: worst %.1f ms, over %.0f ms in %d of %d ticks", work, PictureCost.SLOW_MS, slow, ticks);
        }
        if (bad > 0) line(out, "%d %s could not be read", bad, bad == 1 ? "line" : "lines");
        return out.toString();
    }

    private static void line(StringBuilder out, String format, Object... args) {
        out.append(String.format(Locale.ROOT, format, args)).append('\n');
    }
}
