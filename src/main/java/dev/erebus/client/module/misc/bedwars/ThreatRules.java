package dev.erebus.client.module.misc.bedwars;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.world.phys.Vec3;

/**
 * Scores each team and turns the scores into at most three suggestions with their reasons.
 *
 * <p>Every term uses only facts the client has seen within the last minute; a fact it has not seen counts as zero
 * and lowers the team's confidence instead of being guessed. Threat weighs how many of a team's players are alive
 * out of the arena team size (1, 2, 3 or 4, read from the rosters), their armour and swords, their team upgrades,
 * fire charges and TNT, and how many are near your bed. Opportunity weighs a weak bed defence, players down, poor
 * armour and no Protection. The rules then suggest defending, rushing, hunting a bedless team, or upgrading, and
 * say "Scout" when too little has been seen. Rush weight also follows the team review's attack advice.
 */
public final class ThreatRules {
    private static final double NEAR_BED = 30;
    private static final long NEAR_WINDOW = 20_000;
    private static final long FRESH = 60_000;
    private static final long UPGRADE_WINDOW = 60_000;

    private ThreatRules() {
    }

    /** A team's scores, each from 0 to 1. */
    public record Score(String team, double threat, double opportunity, double confidence) {
    }

    /** A recommended move, why, and how strongly it is recommended (higher comes first). */
    public record Suggestion(String action, String reason, double weight) {
    }

    /** Scores a team as if its known roster were the whole team size; use the overload with the arena size. */
    public static Score score(TeamIntel t, TeamIntel yours, Vec3 yourBed, long now) {
        return score(t, yours, yourBed, now, Math.max(1, t == null ? 1 : t.players.size()));
    }

    /** Scores a team against an arena team size of 1, 2, 3 or 4; a larger roster raises the size. */
    public static Score score(TeamIntel t, TeamIntel yours, Vec3 yourBed, long now, int arenaTeamSize) {
        if (t == null) return new Score("", 0, 0, 0);
        int capacity = capacity(t, arenaTeamSize);
        Collection<PlayerIntel> ps = t.players.values();
        boolean mine = t == yours;
        // alive players: only counted from life facts seen recently; an eliminated team has none
        int knownLife = 0, alive = 0, knownGear = 0, near = 0;
        double armourSum = 0, swordSum = 0, protection = 0;
        boolean carry = false;
        for (PlayerIntel p : ps) {
            boolean lifeFresh = p.life != null && p.life.fresh(now, FRESH);
            if (lifeFresh) {
                knownLife++;
                if (p.life.value() == PlayerIntel.Life.ALIVE) alive++;
            }
            boolean gearFresh = p.gear != null && p.gear.fresh(now, FRESH);
            if (gearFresh) {
                knownGear++;
                GearReader.Gear g = p.gear.value();
                armourSum += g.armour();
                swordSum += g.sword();
                protection = Math.max(protection, g.protection());
                carry |= g.specials().contains("fire charge") || g.specials().contains("tnt");
            }
            if (!mine && yourBed != null && p.pos != null && p.pos.fresh(now, NEAR_WINDOW)
                    && p.pos.value().distanceTo(yourBed) <= NEAR_BED) {
                near++;
            }
        }
        if (t.bed != null && t.bed.value() == BedwarsTexts.Status.OUT) alive = 0;
        int knownAlive = knownLife > 0 ? Math.min(alive, capacity) : 0;
        double meanArmour = knownGear > 0 ? armourSum / knownGear : 0;
        double meanSword = knownGear > 0 ? swordSum / knownGear : 0;

        double threat = 0;
        threat += 0.30 * knownAlive / capacity;
        if (knownGear > 0) threat += 0.20 * meanArmour / 3.0;
        if (knownGear > 0) threat += 0.15 * meanSword / 3.0;
        int upgrades = 0;
        for (Map.Entry<String, Fact<String>> u : t.upgrades.entrySet()) {
            if (!u.getValue().fresh(now, FRESH)) continue;
            if (u.getKey().startsWith("Sharpened")) upgrades |= 1;
            if (u.getKey().startsWith("Reinforced")) upgrades |= 2;
        }
        threat += 0.05 * Integer.bitCount(upgrades);
        if (knownGear > 0 && carry) threat += 0.10;
        if (near > 0) threat += 0.15;
        threat = clamp(threat);

        double opportunity = 0;
        boolean bedAlive = t.bedAlive();
        boolean weakDefence = t.defence != null && t.defence.fresh(now, FRESH) && weak(t.defence.value());
        if (bedAlive && weakDefence) opportunity += 0.40;
        if (knownLife > 0 && alive * 2 <= capacity) opportunity += 0.30;
        if (knownGear > 0 && meanArmour <= 1.0) opportunity += 0.20;
        if (knownGear > 0 && protection <= 0) opportunity += 0.10;
        if (!bedAlive && alive == 0) opportunity = 0;
        opportunity = clamp(opportunity);

        int slots = 3 + 4 * ps.size();
        int known = 0;
        if (t.bed != null && t.bed.fresh(now, FRESH)) known++;
        if (t.bedPos != null && t.bedPos.fresh(now, FRESH)) known++;
        if (t.defence != null && t.defence.fresh(now, FRESH)) known++;
        for (PlayerIntel p : ps) {
            if (p.gear != null && p.gear.fresh(now, FRESH)) known++;
            if (p.pos != null && p.pos.fresh(now, FRESH)) known++;
            if (p.health != null && p.health.fresh(now, FRESH)) known++;
            if (p.life != null && p.life.fresh(now, FRESH)) known++;
        }
        double confidence = slots == 0 ? 0 : clamp(known / (double) slots);
        return new Score(t.name, threat, opportunity, confidence);
    }

    /** A team's capacity for score fractions: the arena size, never smaller than the roster already seen. */
    public static int capacity(TeamIntel t, int arenaTeamSize) {
        return Math.max(1, Math.max(arenaTeamSize, t == null ? 0 : t.players.size()));
    }

    /** Whether a bed defence is weak: layer 1 is only wool, or has gaps in it. */
    public static boolean weak(BedDefence.Layers l) {
        if (l == null || l.layers().isEmpty() || l.gaps().isEmpty()) return false;
        if (l.gaps().get(0) > 0) return true;
        Map<String, Integer> first = l.layers().get(0);
        if (first.isEmpty()) return false;
        for (String id : first.keySet()) {
            if (!id.contains("wool")) return false;
        }
        return true;
    }

    public static List<Suggestion> suggest(List<Score> scores, TeamIntel yours, IntelModel m, long now) {
        boolean blind = scores.isEmpty();
        for (Score s : scores) blind &= s.confidence() < 0.3;
        if (blind) return List.of(new Suggestion("Scout", "too little seen to judge", 1.0));
        Vec3 yourBed = yours != null && yours.bedPos != null ? Vec3.atCenterOf(yours.bedPos.value()) : null;
        List<Suggestion> out = new ArrayList<>();

        // Defend: the strongest team that threatens at 0.6 or more and has players at your bed right now
        Score bestThreat = null;
        TeamIntel bestTeam = null;
        int bestNear = 0;
        String bestCarry = "";
        for (Score s : scores) {
            if (s.threat() < 0.6 || (yours != null && s.team().equalsIgnoreCase(yours.name))) continue;
            TeamIntel t = m.team(s.team());
            if (t == null || yourBed == null) continue;
            int near = 0;
            StringBuilder carry = new StringBuilder();
            for (PlayerIntel p : t.players.values()) {
                if (p.pos == null || !p.pos.fresh(now, NEAR_WINDOW) || p.pos.value().distanceTo(yourBed) > NEAR_BED) {
                    continue;
                }
                near++;
                if (p.gear != null && p.gear.fresh(now, FRESH)) {
                    for (String sp : p.gear.value().specials()) {
                        if (!sp.equals("fire charge") && !sp.equals("tnt")) continue;
                        if (carry.indexOf(sp) < 0) carry.append(carry.length() > 0 ? ", " : "").append(sp);
                    }
                }
            }
            if (near == 0) continue;
            if (bestThreat == null || s.threat() > bestThreat.threat()) {
                bestThreat = s;
                bestTeam = t;
                bestNear = near;
                bestCarry = carry.toString();
            }
        }
        if (bestThreat != null) {
            String reason = bestTeam.name + " has " + bestNear + (bestNear == 1 ? " player" : " players")
                    + " near your bed"
                    + (bestCarry.isEmpty() ? "" : " with " + bestCarry);
            out.add(new Suggestion("Defend", reason, bestThreat.threat() + 0.25));
        }

        // Rush: the weakest-looking bed that still stands, checked against the attack read
        Score bestRush = null;
        TeamIntel rushTeam = null;
        TeamAnalysis.AttackAdvice rushAdvice = null;
        for (Score s : scores) {
            if (s.opportunity() < 0.5) continue;
            TeamIntel t = m.team(s.team());
            if (t == null || !t.bedAlive() || t.yours) continue;
            TeamAnalysis.AttackAdvice advice = TeamAnalysis.advise(t, yours, m, now);
            if (advice.verdict().equals("Avoid") && advice.confidence() >= 0.35) continue;
            boolean better = bestRush == null || s.opportunity() > bestRush.opportunity()
                    || (s.opportunity() == bestRush.opportunity() && advice.score() > rushAdvice.score());
            if (better) {
                bestRush = s;
                rushTeam = t;
                rushAdvice = advice;
            }
        }
        if (bestRush != null) {
            double weight = clamp(bestRush.opportunity() + (rushAdvice.score() - 50) / 250.0);
            out.add(new Suggestion("Rush " + rushTeam.name, rushReason(rushTeam, now, m.teamSize(), rushAdvice),
                    weight));
        }

        // Hunt: a team with no bed left and players still alive, the fewest first
        TeamIntel hunt = null;
        int huntAlive = Integer.MAX_VALUE;
        int huntCapacity = 1;
        for (Score s : scores) {
            TeamIntel t = m.team(s.team());
            if (t == null || t.yours || !t.bedGone()) continue;
            int capacity = capacity(t, m.teamSize());
            int alive = aliveOf(t, now, capacity);
            if (alive > 0 && alive < huntAlive) {
                hunt = t;
                huntAlive = alive;
                huntCapacity = capacity;
            }
        }
        if (hunt != null) {
            out.add(new Suggestion("Hunt " + hunt.name,
                    "no bed, " + huntAlive + " of " + huntCapacity + " alive", 0.55 - 0.05 * huntAlive));
        }

        // Upgrade: your team is missing a team upgrade and the next diamond event is close
        if (yours != null && m.nextEvent != null && m.nextEvent.fresh(now, FRESH)) {
            BedwarsTexts.NextEvent ev = m.nextEvent.value();
            boolean diamond = ev.name().equals("Diamond II") || ev.name().equals("Diamond III");
            boolean lacks = !hasUpgrade(yours, "Sharpened") || !hasUpgrade(yours, "Reinforced");
            if (diamond && ev.seconds() <= 60 && lacks) {
                out.add(new Suggestion("Upgrade", ev.name() + " in " + ev.seconds() + " s",
                        0.5 + (UPGRADE_WINDOW / 1000.0 - ev.seconds()) / 1000.0));
            }
        }

        if (out.isEmpty()) return List.of(new Suggestion("Hold", "no clear threat or opening seen", 0.1));
        out.sort(Comparator.comparingDouble(Suggestion::weight).reversed());
        return new ArrayList<>(out.subList(0, Math.min(3, out.size())));
    }

    private static String rushReason(TeamIntel t, long now, int arenaTeamSize, TeamAnalysis.AttackAdvice advice) {
        StringBuilder sb = new StringBuilder();
        if (t.defence != null && t.defence.fresh(now, FRESH)) {
            if (t.defence.value().gaps().isEmpty() || t.defence.value().gaps().get(0) > 0) {
                sb.append("bed defence has gaps");
            } else if (weak(t.defence.value())) {
                sb.append("wool-only bed");
            } else {
                sb.append("bed defended");
            }
        } else {
            sb.append("bed defence unknown");
        }
        int capacity = capacity(t, arenaTeamSize);
        int alive = aliveOf(t, now, capacity);
        sb.append(", ").append(alive).append(" of ").append(capacity).append(" alive");
        if (!hasUpgrade(t, "Sharpened") && !hasUpgrade(t, "Reinforced")) sb.append(", no upgrades seen");
        else if (!hasUpgrade(t, "Sharpened")) sb.append(", no Sharpened Swords");
        else if (!hasUpgrade(t, "Reinforced")) sb.append(", no Reinforced Armor");
        if (advice != null && advice.confidence() >= 0.25) {
            sb.append(" · ").append(advice.verdict().toLowerCase(Locale.ROOT));
        }
        return sb.toString();
    }

    private static int aliveOf(TeamIntel t, long now, int capacity) {
        if (t.bed != null && t.bed.value() == BedwarsTexts.Status.OUT) return 0;
        int alive = 0;
        for (PlayerIntel p : t.players.values()) {
            if (p.life != null && p.life.fresh(now, FRESH) && p.life.value() == PlayerIntel.Life.ALIVE) alive++;
        }
        return Math.min(alive, capacity);
    }

    private static boolean hasUpgrade(TeamIntel t, String prefix) {
        for (String name : t.upgrades.keySet()) {
            if (name.startsWith(prefix)) return true;
        }
        return false;
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
