package dev.erebus.arena;

import com.google.gson.Gson;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

/** What the pearls of a run were worth, reason by reason. Prints the server's file as a report. */
public final class PearlSummary {
    /** Blocks a landing may be off the plan and still count as on it. */
    private static final double CLOSE = 1;

    private PearlSummary() {
    }

    /**
     * One pearl. Health is in half hearts and what was really lost, so a totem's new health counts for nothing.
     *
     * @param why    what it was thrown for; null when its thrower never announced it
     * @param ticks  ticks it flew
     * @param missed blocks between the planned and the real landing
     * @param hit    what ended its flight: {@code block}, {@code opponent}, {@code crystal} or another entity
     * @param cost   what the landing itself took off the thrower
     * @param taken  what the thrower lost in the 20 ticks after it, to anything else
     * @param dealt  what the opponent lost to the thrower in those ticks
     */
    public record Row(@Nullable String why, int ticks, double missed, String hit, float cost, float taken,
                      float dealt) {
    }

    /**
     * A pearl and whose it was, kept as one line of JSON.
     *
     * @param side   {@code a} or {@code b}, as in {@link MatchResult}: both may play the same fighter
     * @param landed false when the match or its thrower ended first; then only the reason means anything
     */
    public record Line(int match, String side, String fighter, boolean landed, Row pearl) {
        private static final Gson GSON = new Gson();

        public String toJson() {
            return GSON.toJson(this);
        }

        /** Reads a line back; throws a {@link RuntimeException} if it isn't a whole one. */
        public static Line fromJson(String line) {
            Line l = GSON.fromJson(line, Line.class);
            if (l == null || l.side == null || l.fighter == null || l.pearl == null) {
                throw new IllegalArgumentException("not a pearl: " + line);
            }
            return l;
        }
    }

    /** Takes the pearls' file and the results of the same run, which has a line for every match played. */
    public static void main(String[] files) throws IOException {
        long matches = Files.readAllLines(Path.of(files[1])).stream().filter(line -> !line.isBlank()).count();
        System.out.print(report(Files.readAllLines(Path.of(files[0])), (int) matches));
    }

    /** @param matches all that were played, also those without a pearl */
    static String report(List<String> lines, int matches) {
        List<Line> pearls = new ArrayList<>();
        int bad = 0;
        for (String line : lines) {
            if (line.isBlank()) continue;
            try {
                pearls.add(Line.fromJson(line));
            } catch (RuntimeException e) {
                bad++; // a run stopped in the middle of writing
            }
        }
        StringBuilder out = new StringBuilder();
        by(pearls, Line::side).forEach((side, theirs) -> side(out, side, theirs, matches));
        if (bad > 0) line(out, "%d %s could not be read", bad, bad == 1 ? "line" : "lines");
        return out.toString();
    }

    private static Map<String, List<Line>> by(List<Line> pearls, Function<Line, String> what) {
        return pearls.stream().collect(Collectors.groupingBy(what, TreeMap::new, Collectors.toList()));
    }

    private static void side(StringBuilder out, String side, List<Line> pearls, int matches) {
        line(out, "Pearls of %s, %s:", side.toUpperCase(Locale.ROOT), pearls.getFirst().fighter());
        List<Line> announced = pearls.stream().filter(l -> l.pearl().why() != null).toList();
        by(announced, l -> l.pearl().why()).forEach((why, thrown) -> reason(out, why, thrown, matches));
        int silent = pearls.size() - announced.size();
        if (silent > 0) line(out, "never announced, so for no known reason: %d", silent);
    }

    private static void reason(StringBuilder out, String why, List<Line> thrown, int matches) {
        List<Row> landed = landed(thrown);
        out.append(String.format(Locale.ROOT, "%s: %.1f a match", why, (double) thrown.size() / Math.max(1, matches)));
        if (!landed.isEmpty()) {
            out.append(String.format(Locale.ROOT, ", cost %.1f, then dealt %.1f and took %.1f",
                    mean(landed, Row::cost), mean(landed, Row::dealt), mean(landed, Row::taken)));
        }
        int lost = thrown.size() - landed.size();
        if (lost > 0) out.append(", ").append(lost).append(" never landed");
        out.append('\n');
        if (!landed.isEmpty()) onPlan(out, landed);
    }

    /** How many came out where they should, and what stopped those that didn't: the means above can't tell. */
    private static void onPlan(StringBuilder out, List<Row> landed) {
        List<Row> off = landed.stream().filter(r -> r.missed() > CLOSE).toList();
        out.append(String.format(Locale.ROOT, "  within %.0f block of the plan: %d of %d", CLOSE,
                landed.size() - off.size(), landed.size()));
        if (!off.isEmpty()) {
            out.append(String.format(Locale.ROOT, ", the others up to %.1f off and stopped by: %s",
                    off.stream().mapToDouble(Row::missed).max().orElse(0),
                    off.stream().collect(Collectors.groupingBy(Row::hit, TreeMap::new, Collectors.counting()))
                            .entrySet().stream().map(e -> e.getKey() + " " + e.getValue())
                            .collect(Collectors.joining(", "))));
        }
        out.append('\n');
    }

    private static List<Row> landed(List<Line> pearls) {
        return pearls.stream().filter(Line::landed).map(Line::pearl).toList();
    }

    private static double mean(List<Row> rows, ToDoubleFunction<Row> of) {
        return rows.stream().mapToDouble(of).average().orElse(0);
    }

    private static void line(StringBuilder out, String format, Object... args) {
        out.append(String.format(Locale.ROOT, format, args)).append('\n');
    }
}
