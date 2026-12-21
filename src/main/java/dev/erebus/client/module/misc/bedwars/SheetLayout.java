package dev.erebus.client.module.misc.bedwars;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Turns the intel model, the team scores and the suggestions into the sheet's lines: a summary first (the biggest
 * threat and the suggested moves with their reasons), then your team and every other team in sidebar order, each
 * with its bed, defence layers, players, upgrades, generator times and scores. Unknown values print "?" and every
 * fact shows its age.
 */
public final class SheetLayout {
    public static final int COLOUR_TITLE = 0xFFFFFFFF;
    public static final int COLOUR_TEXT = 0xFFE6E6E6;
    public static final int COLOUR_DIM = 0xFF9AA0A6;
    public static final int COLOUR_ACCENT = 0xFF8AB4FF;

    public enum Kind { TITLE, HEADING, TEXT, BAR, DIAGRAM }

    /** One line of the sheet: its text, colour (ARGB), indent level and kind. */
    public record Line(String text, int colour, int indent, Kind kind) {
    }

    private SheetLayout() {
    }

    public static List<Line> build(IntelModel m, List<ThreatRules.Score> scores,
                                   List<ThreatRules.Suggestion> suggestions, long now) {
        List<Line> out = new ArrayList<>();
        out.add(new Line("Bedwars Intel", COLOUR_TITLE, 0, Kind.TITLE));
        out.add(new Line("Summary", COLOUR_DIM, 0, Kind.HEADING));
        ThreatRules.Score biggest = null;
        for (ThreatRules.Score s : scores) {
            TeamIntel st = m.team(s.team());
            if (st != null && st.yours) continue;
            if (biggest == null || s.threat() > biggest.threat()) biggest = s;
        }
        if (biggest == null) {
            out.add(new Line("Biggest threat: none seen", COLOUR_TEXT, 0, Kind.TEXT));
        } else {
            out.add(new Line("Biggest threat: " + biggest.team() + " (threat " + fmt(biggest.threat()) + ", "
                    + Math.round(biggest.confidence() * 100) + "% read)", COLOUR_TEXT, 0, Kind.TEXT));
        }
        for (ThreatRules.Suggestion s : suggestions) {
            out.add(new Line(s.action() + " — " + s.reason(), COLOUR_ACCENT, 0, Kind.TEXT));
        }
        if (m.teams().isEmpty()) {
            out.add(new Line("No teams seen yet", COLOUR_DIM, 0, Kind.TEXT));
        }
        for (TeamIntel t : m.teams()) {
            int colour = t.color != 0 ? 0xFF000000 | (t.color & 0xFFFFFF) : COLOUR_TITLE;
            out.add(new Line(t.name + (t.yours ? " (you)" : ""), colour, 0, Kind.HEADING));
            out.add(new Line(bedLine(t, now), COLOUR_TEXT, 1, Kind.TEXT));
            if (t.defence == null) {
                out.add(new Line("Defence: ?", COLOUR_DIM, 1, Kind.TEXT));
            } else {
                List<Map<String, Integer>> layers = t.defence.value().layers();
                List<Integer> gaps = t.defence.value().gaps();
                for (int k = 0; k < layers.size(); k++) {
                    String cells = cells(layers.get(k), k < gaps.size() ? gaps.get(k) : 0);
                    out.add(new Line("L" + (k + 1) + " " + cells + " (" + t.defence.age(now) + ")", COLOUR_TEXT, 1,
                            Kind.DIAGRAM));
                }
            }
            if (t.players.isEmpty()) {
                out.add(new Line("No players seen", COLOUR_DIM, 1, Kind.TEXT));
            }
            for (PlayerIntel p : t.players.values()) {
                out.add(new Line(playerLine(p, now), COLOUR_TEXT, 1, Kind.TEXT));
            }
            out.add(new Line(upgradesLine(t, now), COLOUR_TEXT, 1, Kind.TEXT));
            ThreatRules.Score sc = null;
            for (ThreatRules.Score s : scores) {
                if (s.team().equalsIgnoreCase(t.name)) sc = s;
            }
            if (sc != null) {
                out.add(new Line(fmt(sc.threat()), sc.threat() >= 0.6 ? 0xFFFF5C6C : COLOUR_ACCENT, 1, Kind.BAR));
                out.add(new Line("Threat " + fmt(sc.threat()) + " · Opportunity " + fmt(sc.opportunity())
                        + " · Confidence " + Math.round(sc.confidence() * 100) + "%", COLOUR_TEXT, 1, Kind.TEXT));
            } else {
                out.add(new Line("Threat ?", COLOUR_DIM, 1, Kind.TEXT));
            }
        }
        if (!m.holograms.isEmpty()) {
            out.add(new Line("Generators", COLOUR_DIM, 0, Kind.HEADING));
            for (Map.Entry<String, Fact<BedwarsTexts.Hologram>> e : m.holograms.entrySet()) {
                BedwarsTexts.Hologram h = e.getValue().value();
                String tier = h.tier() > 0 ? "Tier " + roman(h.tier()) : "tier ?";
                String next = h.seconds() >= 0 ? "next in " + h.seconds() + " s" : "spawn ?";
                out.add(new Line(h.type() + ": " + tier + ", " + next + " (seen " + e.getValue().age(now) + ")",
                        COLOUR_TEXT, 0, Kind.TEXT));
            }
        }
        return out;
    }

    private static String bedLine(TeamIntel t, long now) {
        if (t.bed == null) return "Bed: unknown";
        return switch (t.bed.value()) {
            case BED -> "Bed: alive";
            case NO_BED -> t.brokenBy == null ? "Bed: broken" : "Bed: broken by " + t.brokenBy + " "
                    + new Fact<>(t.brokenBy, t.brokenAt).age(now);
            case OUT -> "Bed: eliminated";
        };
    }

    private static String playerLine(PlayerIntel p, long now) {
        StringBuilder sb = new StringBuilder(p.name).append(": ");
        sb.append(p.life == null ? "?" : p.life.value().name());
        if (p.gear == null) {
            sb.append(", gear ?");
        } else {
            GearReader.Gear g = p.gear.value();
            sb.append(", ").append(armourName(g.armour())).append(" armour, ").append(swordName(g.sword()));
            if (g.sharpness() > 0) sb.append(" (Sharp ").append(g.sharpness()).append(")");
            if (g.protection() > 0) sb.append(" (Prot ").append(g.protection()).append(")");
            if (!g.tools().isEmpty()) sb.append(", ").append(String.join("/", g.tools()));
            if (!g.specials().isEmpty()) sb.append(", ").append(String.join("/", g.specials()));
            if (g.invisible()) sb.append(", invisible");
        }
        sb.append(p.health == null ? ", hp ?" : ", " + String.format(Locale.ROOT, "%.1f hp", p.health.value()));
        long seen = p.lastSeen();
        sb.append(seen == 0 ? ", seen ?" : ", seen " + new Fact<>(p.name, seen).age(now));
        return sb.toString();
    }

    private static String upgradesLine(TeamIntel t, long now) {
        if (t.upgrades.isEmpty()) return "Upgrades: none seen";
        StringBuilder sb = new StringBuilder("Upgrades: ");
        boolean first = true;
        for (Fact<String> u : t.upgrades.values()) {
            if (!first) sb.append(", ");
            sb.append(u.value()).append(" (").append(u.age(now)).append(")");
            first = false;
        }
        return sb.toString();
    }

    /** One layer as cells: a letter per block (W wool, E end stone, O obsidian, G glass, P wood) and a dot per gap. */
    private static String cells(Map<String, Integer> layer, int gaps) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : layer.entrySet()) {
            char c = letter(e.getKey());
            for (int i = 0; i < e.getValue(); i++) {
                if (sb.length() > 0) sb.append(' ');
                sb.append(c);
            }
        }
        for (int i = 0; i < gaps; i++) {
            if (sb.length() > 0) sb.append(' ');
            sb.append('.');
        }
        return sb.length() == 0 ? "." : sb.toString();
    }

    private static char letter(String id) {
        if (id.contains("wool")) return 'W';
        if (id.contains("end_stone")) return 'E';
        if (id.contains("obsidian")) return 'O';
        if (id.contains("glass")) return 'G';
        if (id.contains("planks") || id.contains("log") || id.contains("wood")) return 'P';
        int colon = id.indexOf(':');
        String path = colon < 0 ? id : id.substring(colon + 1);
        return path.isEmpty() ? '?' : Character.toUpperCase(path.charAt(0));
    }

    private static String armourName(int tier) {
        return switch (tier) {
            case 0 -> "leather";
            case 1 -> "chainmail";
            case 2 -> "iron";
            case 3 -> "diamond";
            default -> "?";
        };
    }

    private static String swordName(int tier) {
        return switch (tier) {
            case 0 -> "no sword";
            case 1 -> "stone sword";
            case 2 -> "iron sword";
            case 3 -> "diamond sword";
            default -> "?";
        };
    }

    private static String roman(int n) {
        return switch (n) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> String.valueOf(n);
        };
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
