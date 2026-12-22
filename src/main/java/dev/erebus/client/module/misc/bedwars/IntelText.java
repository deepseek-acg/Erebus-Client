package dev.erebus.client.module.misc.bedwars;

import java.util.Locale;

/**
 * Plain one-line wording for Bedwars Intel events, generator readings and timers. The board and the tests use the same
 * words, so a line the model understood reads the same everywhere.
 */
public final class IntelText {
    private IntelText() {
    }

    /** A short line for the live feed, such as "Red bed broken by Alex" or "Sam fireballed Alex · FINAL". */
    public static String event(BedwarsTexts.Event e) {
        if (e == null) return "";
        if (e instanceof BedwarsTexts.Event.BedBroken b) {
            return (b.team() == null ? "Your" : b.team()) + " bed broken by " + b.by();
        }
        if (e instanceof BedwarsTexts.Event.Kill k) {
            String text;
            if (k.killer() == null) {
                text = k.victim() + switch (k.cause()) {
                    case "void" -> " fell into the void";
                    case "bomb" -> " was hit off by a bomb";
                    default -> " died";
                };
            } else {
                text = switch (k.cause()) {
                    case "bedbug", "golem" -> k.victim() + " was killed by " + k.killer();
                    case "knock" -> k.killer() + " knocked " + k.victim() + " into the void";
                    case "pushed" -> k.killer() + " pushed " + k.victim() + " off";
                    case "love bomb" -> k.killer() + " hit " + k.victim() + " with a love bomb";
                    case "fireball" -> k.killer() + " fireballed " + k.victim();
                    case "disconnected" -> k.victim() + " disconnected while fighting " + k.killer();
                    case "shot" -> k.killer() + " shot " + k.victim();
                    default -> k.killer() + " killed " + k.victim();
                };
            }
            return text + (k.fin() ? " · FINAL" : "");
        }
        if (e instanceof BedwarsTexts.Event.TeamOut t) return t.team() + " team eliminated";
        if (e instanceof BedwarsTexts.Event.Upgrade u) return u.player() + " bought " + u.name();
        if (e instanceof BedwarsTexts.Event.Pickup p) return p.player() + " collected " + p.item();
        if (e instanceof BedwarsTexts.Event.GeneratorTier g) {
            return g.type() + " generators upgraded to tier " + roman(g.tier());
        }
        if (e instanceof BedwarsTexts.Event.Trap t) {
            return t.trap() + " triggered" + (t.byPlayer() == null ? ""
                    : " by " + t.byPlayer() + (t.byTeam() == null ? "" : " (" + t.byTeam() + ")"));
        }
        return "";
    }

    /** The next sidebar event's time left from its last reading, as m:ss; zero when it has passed. */
    public static String countdown(BedwarsTexts.NextEvent ev, long seenAt, long now) {
        if (ev == null) return "0:00";
        long elapsed = Math.max(0, now - seenAt) / 1000;
        return clock((int) Math.max(0, ev.seconds() - elapsed));
    }

    /** "452" → "7:32". */
    public static String clock(int seconds) {
        int s = Math.max(0, seconds);
        return (s / 60) + ":" + String.format(Locale.ROOT, "%02d", s % 60);
    }

    /** A generator's type, tier and countdown (when fresh) or its age, such as "Diamond II · 0:12". */
    public static String generator(GeneratorIntel g, long now) {
        if (g == null) return "";
        String name = g.type + (g.tier > 0 ? " " + roman(g.tier) : "");
        if (g.seconds < 0) return name + " · next ?";
        if (g.fresh(now, 15_000)) {
            int left = g.remaining(now);
            return name + (left <= 0 ? " · spawning" : " · " + clock(left));
        }
        return name + " · seen " + new Fact<>(name, g.seenAt).age(now);
    }

    /** "1", "2", "3" → "I", "II", "III"; other numbers stay digits. */
    public static String roman(int n) {
        return switch (n) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> String.valueOf(n);
        };
    }

    /** Arena mode name from the observed team size: Solo, Doubles, Triples or Squads; empty when no roster is known. */
    public static String modeName(int teamSize, int knownPlayers) {
        if (knownPlayers <= 0) return "";
        return switch (teamSize) {
            case 1 -> "Solo";
            case 2 -> "Doubles";
            case 3 -> "Triples";
            case 4 -> "Squads";
            default -> teamSize + "v" + teamSize;
        };
    }

    /** A distance in blocks: "34m", "1.2k" past 1000. */
    public static String distance(double blocks) {
        if (blocks >= 1000) return String.format(Locale.ROOT, "%.1fk", blocks / 1000.0);
        return Math.round(blocks) + "m";
    }
}
