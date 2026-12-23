package dev.erebus.client.module.misc.bedwars;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.world.phys.Vec3;

/**
 * How the match stands right now, one row a team: is the bed up, what covers it and how long that takes to get through,
 * how many are still in, and where their nearest player is. Then the few lines that can't wait: who is at your bed and
 * when the generators drop. It only reads the {@link IntelModel}, so it is as current as the last thing the client saw.
 */
public final class LiveTable {
    /** A player seen this recently is in view: their distance is where they are, not where they were. */
    public static final long IN_VIEW_MS = 1_000;
    /** An enemy this near to your bed is there for it. */
    public static final double AT_BED = 20;
    /** A generator's countdown is trusted this long after its hologram was last in range. */
    private static final long GENERATOR_MS = 60_000;
    /** A death this old is over: they are back, just not seen yet. */
    private static final long DOWN_MS = 10_000;

    public enum Bed { UP, GONE, OUT, UNKNOWN }

    /**
     * One team. {@code in} players are still in the game of {@code total} known ones, {@code down} of them dead this
     * moment; {@code in} is -1 when nobody of the team is known. {@code breakTicks} is -1 when the bed wasn't
     * measured. {@code near} is null when none of them was seen yet, and is always null for your own team.
     */
    public record Row(TeamIntel team, Bed bed, int in, int total, int down, String cover, int breakTicks, Near near) {
        public boolean yours() {
            return team.yours;
        }
    }

    /** The nearest player of a team: how far away they are, or were when last seen. */
    public record Near(PlayerIntel player, int distance, boolean inView, long seenAt) {
    }

    /** Something that matters now, and how much: {@code danger} for an attack on your bed. */
    public record Alert(String text, boolean danger) {
    }

    private LiveTable() {
    }

    public static List<Row> rows(IntelModel model, Vec3 you, long now) {
        List<Row> out = new ArrayList<>();
        if (model == null) return out;
        for (TeamIntel t : model.teams()) out.add(row(t, you, now));
        return out;
    }

    private static Row row(TeamIntel t, Vec3 you, long now) {
        Bed bed = t.bed == null ? Bed.UNKNOWN : switch (t.bed.value()) {
            case BED -> Bed.UP;
            case NO_BED -> Bed.GONE;
            case OUT -> Bed.OUT;
        };
        int total = t.players.size(), in = 0, down = 0;
        for (PlayerIntel p : t.players.values()) {
            PlayerIntel.Life life = p.life == null ? null : p.life.value();
            if (life == PlayerIntel.Life.FINAL) continue;
            in++;
            if ((life == PlayerIntel.Life.DEAD || life == PlayerIntel.Life.RESPAWNING)
                    && now - p.lastDeathAt < DOWN_MS) down++;
        }
        if (bed == Bed.OUT) in = 0;
        else if (bed == Bed.GONE && t.playersLeftAt > 0) in = t.playersLeft; // the sidebar counts them exactly
        else if (total == 0) in = -1;
        total = Math.max(total, in);
        boolean measured = bed == Bed.UP && t.defence != null;
        return new Row(t, bed, in, total, Math.min(down, Math.max(0, in)), measured ? cover(t.defence.value()) : "",
                measured && t.breakTicks != null ? t.breakTicks.value() : -1,
                t.yours || bed == Bed.OUT ? null : nearest(t, you, now));
    }

    /** The nearest one in view, or the nearest last sighting when nobody is. */
    private static Near nearest(TeamIntel t, Vec3 you, long now) {
        Near best = null;
        if (you == null) return null;
        for (PlayerIntel p : t.players.values()) {
            if (p.pos == null || p.life != null && p.life.value() == PlayerIntel.Life.FINAL) continue;
            Near n = new Near(p, (int) Math.round(p.pos.value().distanceTo(you)), p.pos.fresh(now, IN_VIEW_MS),
                    p.pos.seenAt());
            if (best == null || n.inView && !best.inView
                    || n.inView == best.inView && n.distance < best.distance) best = n;
        }
        return best;
    }

    /**
     * What a bed is covered with: the block there is most of in every layer that closes it off, from the inside out,
     * such as "Obsidian + Wool". A layer mostly open is just what the map has around the bed.
     */
    static String cover(BedDefence.Layers layers) {
        List<String> names = new ArrayList<>();
        for (BedDefence.LayerRow r : BedDefence.report(layers).layers()) {
            if (r.fill() < 0.5 || r.blocksById().isEmpty()) break;
            String name = shortName(r.blocksById().get(0).id());
            if (!names.contains(name)) names.add(name);
        }
        return String.join(" + ", names);
    }

    /** "minecraft:red_wool" → "Wool": the colour and the kind of wood say nothing about how hard it is to break. */
    static String shortName(String id) {
        String p = id.substring(id.indexOf(':') + 1);
        for (String kind : new String[]{"wool", "terracotta", "planks", "log", "wood"}) {
            if (p.endsWith("_" + kind)) {
                return kind.equals("wool") ? "Wool" : kind.equals("terracotta") ? "Clay" : "Wood";
            }
        }
        if (p.endsWith("glass")) return "Glass";
        return GearReader.itemName(id);
    }

    /** "open", "4.7 s", or "" when it isn't known. */
    public static String breakTime(int ticks) {
        if (ticks < 0) return "";
        return ticks == 0 ? "open" : String.format(Locale.ROOT, ticks < 200 ? "%.1f s" : "%.0f s", ticks / 20.0);
    }

    /** "Steve 23 m" for someone in view, "Steve ~40 m, 12s ago" for a last sighting. */
    public static String near(Near n, long now) {
        if (n == null) return "";
        if (n.inView()) return n.player().name + " " + n.distance() + " m";
        long sec = Math.max(0, (now - n.seenAt()) / 1000);
        return n.player().name + " ~" + n.distance() + " m, " + (sec < 60 ? sec + "s" : sec / 60 + "m") + " ago";
    }

    /** What can't wait: enemies at your bed, nearest first, then the next drop of each kind of generator. */
    public static List<Alert> alerts(IntelModel model, long now) {
        List<Alert> out = new ArrayList<>();
        if (model == null) return out;
        TeamIntel yours = model.yourTeam();
        if (yours != null && yours.bedPos != null && !yours.bedGone()) {
            Vec3 bed = Vec3.atCenterOf(yours.bedPos.value());
            List<Map.Entry<PlayerIntel, Double>> at = new ArrayList<>();
            for (PlayerIntel p : model.allPlayers()) {
                // someone whose team isn't known may be a mate: no alarm for them
                if (p.team == null || p.team.equalsIgnoreCase(yours.name) || p.pos == null
                        || !p.pos.fresh(now, IN_VIEW_MS)) continue;
                double d = p.pos.value().distanceTo(bed);
                if (d <= AT_BED) at.add(Map.entry(p, d));
            }
            at.sort(Map.Entry.comparingByValue());
            for (Map.Entry<PlayerIntel, Double> e : at) {
                out.add(new Alert(e.getKey().name + " (" + e.getKey().team + ") is " + Math.round(e.getValue())
                        + " m from your bed", true));
            }
        }
        for (String type : new String[]{"Diamond", "Emerald"}) {
            GeneratorIntel next = null;
            for (GeneratorIntel g : model.generators.values()) {
                if (!g.type.equalsIgnoreCase(type) || g.seconds < 0 || !g.fresh(now, GENERATOR_MS)) continue;
                // past its countdown the next one isn't known until the hologram is read again
                if (now - g.seenAt > (g.seconds + 1) * 1000L) continue;
                if (next == null || g.remaining(now) < next.remaining(now)) next = g;
            }
            if (next == null) continue;
            out.add(new Alert(type + (next.tier > 0 ? " " + IntelText.roman(next.tier) : "") + " in "
                    + IntelText.clock(next.remaining(now)), false));
        }
        return out;
    }
}
