package dev.erebus.client.module.misc.bedwars;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Estimates how strong one player looks from what the client has seen: gathering (pickups, purchases and gear
 * gained), fighting (kills, finals, deaths and how kills were made), bridging (speed while crouching and moving),
 * survival (time seen and deaths) and gear. Each part has its own confidence, unknown parts stay at a neutral prior
 * and the overall score is pulled toward that prior when little was seen. Habits are short labels backed by those
 * same numbers: "Fireball user" needs a fireball kill, "Base defender" needs repeated sightings at their own base.
 * Every habit whose threshold is met is kept, so the full-screen player view can show all known habits.
 */
public final class PlayerSkill {
    private static final double PRIOR = 40;
    private static final double[] WEIGHTS = {0.30, 0.20, 0.20, 0.15, 0.15};

    private PlayerSkill() {
    }

    /** A 0..100 estimate and how much evidence there is (0 = none, 1 = plenty). */
    public record Metric(int score, double confidence) {
        public boolean known() {
            return confidence > 0.05;
        }
    }

    /** One player's assessed skill, habits, concrete evidence lines and bridge speed text. */
    public record Assessment(int overall, double confidence, String tier, Metric gathering, Metric fighting,
                             Metric bridging, Metric survival, Metric gear, List<String> habits,
                             List<String> evidence, String bridgingText) {
    }

    public static Assessment assess(PlayerIntel p, long now) {
        if (p == null) {
            Metric empty = new Metric(40, 0);
            return new Assessment(40, 0, "Low sample", empty, empty, empty, empty, empty, List.of(), List.of(),
                    "not seen bridging");
        }
        Metrics m = measure(p, now);
        double reliability = 0;
        double weighted = 0;
        Metric[] metrics = {m.fighting, m.gathering, m.survival, m.bridging, m.gear};
        for (int i = 0; i < metrics.length; i++) {
            double weight = WEIGHTS[i] * metrics[i].confidence();
            reliability += weight;
            weighted += weight * metrics[i].score();
        }
        double raw = reliability > 0 ? weighted / reliability : PRIOR;
        double blend = Math.min(1, reliability / 0.45);
        int overall = clampInt(Math.round(PRIOR + (raw - PRIOR) * blend));
        double confidence = Math.max(0, Math.min(1, reliability));
        String tier = tier(overall, confidence);
        List<String> habits = habits(p, m);
        List<String> evidence = evidence(p, m, now);
        return new Assessment(overall, confidence, tier, m.gathering, m.fighting, m.bridging, m.survival, m.gear,
                List.copyOf(habits), List.copyOf(evidence), m.bridgingText());
    }

    private record Metrics(Metric gathering, Metric fighting, Metric bridging, Metric survival, Metric gear,
                           double gatherPickups, double purchases, double bridgeSpeed, int bridgeSamples,
                           double minutesSeen, double avgHealth, int resourceKinds, String bridgingText) {
    }

    private static Metrics measure(PlayerIntel p, long now) {
        GearReader.Gear g = p.gear == null ? null : p.gear.value();
        // ---- gear ----
        Metric gear;
        if (g == null) {
            gear = new Metric(40, 0);
        } else {
            double score = g.armour() * 14 + g.sword() * 12 + Math.min(2, g.sharpness()) * 4
                    + Math.min(3, g.protection()) * 3 + Math.min(3, g.tools().size()) * 3
                    + Math.min(3, g.specials().size()) * 3;
            double conf = p.gear.fresh(now, 180_000) ? 1 : 0.55;
            gear = new Metric(clampInt(score), conf);
        }
        // ---- gathering ----
        double resourcePickups = 0;
        int resourceKinds = 0;
        for (Map.Entry<String, Integer> e : p.collectedTotals.entrySet()) {
            if (!ItemCatalog.isResource(e.getKey())) continue;
            resourcePickups += e.getValue();
            resourceKinds++;
        }
        double purchases = 0;
        for (int n : p.boughtTotals.values()) purchases += n;
        boolean progression = g != null;
        Metric gathering;
        if (resourcePickups == 0 && purchases == 0 && !progression) {
            gathering = new Metric(40, 0);
        } else {
            double score = 10 + Math.min(35, resourcePickups * 3 + resourceKinds * 4)
                    + Math.min(25, purchases * 5) + Math.min(30,
                    (g == null ? 0 : g.armour() * 4 + g.sword() * 4 + g.tools().size() * 2
                            + g.specials().size() * 2));
            double conf = Math.min(1, (progression ? 0.25 : 0)
                    + (purchases > 0 ? Math.min(0.35, 0.10 + purchases * 0.05) : 0)
                    + (resourcePickups > 0 ? Math.min(0.5, 0.15 + resourcePickups * 0.04) : 0));
            gathering = new Metric(clampInt(score), conf);
        }
        // ---- fighting ----
        int outcomes = p.kills + p.finals + p.deaths;
        Metric fighting;
        if (outcomes == 0) {
            fighting = new Metric(40, 0);
        } else {
            double wins = p.kills + 1.35 * p.finals;
            double edge = (wins - p.deaths) / Math.max(1.5, 0.55 * outcomes + 1.0);
            double score = 50 + 35 * Math.tanh(edge);
            double conf = Math.min(1, 0.20 + outcomes * 0.12);
            fighting = new Metric(clampInt(score), conf);
        }
        // ---- bridging ----
        double bridgeSpeed = p.bridgeSamples > 0 ? p.bridgeSpeedSum / p.bridgeSamples : 0;
        Metric bridging;
        if (p.bridgeSamples == 0) {
            bridging = new Metric(40, 0);
        } else {
            double score = 30 + (bridgeSpeed - 1.0) * 14;
            double conf = Math.min(1, 0.15 + p.bridgeSamples / 8.0 + Math.min(0.25, p.sneakDistance / 50.0));
            bridging = new Metric(clampInt(score), conf);
        }
        // ---- survival ----
        long since = p.firstSeenAt > 0 ? p.firstSeenAt : p.lastSeen();
        double minutes = since > 0 ? Math.max(0, now - since) / 60_000.0 : 0;
        boolean alive = p.life != null && p.life.value() == PlayerIntel.Life.ALIVE;
        boolean ended = p.life != null && (p.life.value() == PlayerIntel.Life.FINAL
                || p.life.value() == PlayerIntel.Life.DEAD);
        boolean hasSurvival = p.life != null || p.deaths > 0 || p.pos != null;
        Metric survival;
        if (!hasSurvival || since <= 0) {
            survival = new Metric(40, 0);
        } else {
            double avgHealth = p.healthSamples > 0 ? p.healthSum / p.healthSamples : -1;
            double score = 68 + 12 * Math.min(1, minutes / 6.0) - 17 * p.deaths - (ended ? 14 : 0)
                    - (p.life != null && p.life.value() == PlayerIntel.Life.RESPAWNING ? 8 : 0);
            if (avgHealth >= 0) score += (avgHealth / 20.0 - 0.6) * 15;
            double conf = Math.min(1, 0.15 + (minutes >= 1 ? 0.25 : 0) + Math.min(0.3, p.deaths * 0.10)
                    + (p.life != null ? 0.2 : 0) + (p.healthSamples >= 3 ? 0.15 : 0));
            survival = new Metric(clampInt(score), conf);
        }
        String bridgeText = p.bridgeSamples == 0 ? "not seen bridging"
                : String.format(Locale.ROOT, "%.1f blocks/s · %d sample%s", bridgeSpeed, p.bridgeSamples,
                p.bridgeSamples == 1 ? "" : "s");
        return new Metrics(gathering, fighting, bridging, survival, gear, resourcePickups, purchases, bridgeSpeed,
                p.bridgeSamples, minutes, p.healthSamples > 0 ? p.healthSum / p.healthSamples : -1, resourceKinds,
                bridgeText);
    }

    private static List<String> habits(PlayerIntel p, Metrics m) {
        List<String> out = new ArrayList<>();
        GearReader.Gear g = p.gear == null ? null : p.gear.value();
        int kills = p.kills + p.finals;
        if (p.bedBreaks >= 2) out.add("Bed hunter");
        else if (p.bedBreaks == 1) out.add("Bed breaker");
        if (kills >= 2 && (p.deaths == 0 || kills >= p.deaths * 1.5)) out.add("Aggressive fighter");
        if (p.killCauses.getOrDefault("fireball", 0) > 0) out.add("Fireball user");
        if (p.killCauses.getOrDefault("knock", 0) > 0) out.add("Void knocker");
        if (p.killCauses.getOrDefault("shot", 0) > 0) out.add("Bow user");
        if (m.bridging.known()) {
            if (m.bridging.score() >= 80) out.add("Fast bridger");
            else if (m.bridging.score() < 52) out.add("Careful bridger");
        }
        if (m.gatherPickups >= 8) out.add("Strong gatherer");
        else if (m.gatherPickups >= 4 || p.collectedTotals.keySet().stream().anyMatch(ItemCatalog::isResource)
                && m.resourceKinds >= 2) {
            out.add("Resource collector");
        }
        if (m.purchases >= 4) out.add("Shop active");
        if (p.posSamples >= 4 && p.nearBaseSamples * 2 >= p.posSamples) out.add("Base defender");
        else if (p.posSamples >= 4 && p.nearBaseSamples * 4 <= p.posSamples && p.roamSpan() >= 40) {
            out.add("Roamer");
        }
        if (p.deathCauses.getOrDefault("void", 0) > 0
                && p.deathCauses.getOrDefault("void", 0) * 2 >= Math.max(1, p.deaths)) {
            out.add("Falls to void");
        }
        if (g != null && g.invisible()) out.add("Invisible");
        if (m.gear.known() && m.gear.score() >= 80) out.add("Well geared");
        return out;
    }

    private static List<String> evidence(PlayerIntel p, Metrics m, long now) {
        List<String> out = new ArrayList<>();
        int outcomes = p.kills + p.finals + p.deaths;
        if (outcomes > 0) {
            out.add("Fight: " + p.kills + " K · " + p.finals + " FK · " + p.deaths + " D");
        }
        if (m.gatherPickups > 0 || m.purchases > 0) {
            out.add("Gather: " + Math.round(m.gatherPickups) + " resources · " + Math.round(m.purchases)
                    + " purchases");
        }
        if (m.bridgeSamples > 0) out.add("Bridge: " + String.format(Locale.ROOT, "%.1f", m.bridgeSpeed)
                + " blocks/s · " + m.bridgeSamples + " samples");
        if (p.life != null || p.deaths > 0) {
            out.add("Survive: seen " + Math.max(0, Math.round(m.minutesSeen)) + " min · " + p.deaths + " deaths"
                    + (m.avgHealth >= 0 ? String.format(Locale.ROOT, " · %.1f avg HP", m.avgHealth) : ""));
        }
        if (p.gear != null) {
            GearReader.Gear g = p.gear.value();
            out.add("Gear: " + GearReader.armourName(g.armour()) + " armour · " + GearReader.swordName(g.sword()));
        }
        if (out.size() > 5) return new ArrayList<>(out.subList(0, 5));
        return out;
    }

    private static String tier(int overall, double confidence) {
        if (confidence < 0.2) return "Low sample";
        if (overall >= 78) return "Very strong";
        if (overall >= 64) return "Strong";
        if (overall >= 48) return "Solid";
        if (overall >= 34) return "Developing";
        return "Weak";
    }

    private static int clampInt(double v) {
        return (int) Math.max(0, Math.min(100, Math.round(v)));
    }

    /** Counts of habits across assessments, used by the team review. */
    public static Map<String, Integer> habitCounts(List<Assessment> assessments) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Assessment a : assessments) {
            for (String h : a.habits()) out.merge(h, 1, Integer::sum);
        }
        return out;
    }
}
