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
 * <p>Every term uses only facts the client has seen within the last minute. Tab-list presence counts as a likely
 * active player (at reduced weight), so threat and confidence are useful from the first seconds of a match instead
 * of waiting for in-world sightings; unknown gear and bed data still add nothing and lower confidence. A sidebar
 * players-left count on a bedless team is treated as exact while it is fresh. Threat weighs active players out of
 * the arena team size (1, 2, 3 or 4, read from rosters), known armour and swords, team upgrades, fire charges and
 * TNT, and players near your bed. Opportunity weighs a weak bed defence, players down, poor known armour, no
 * Protection and a clear player advantage. Suggestions cover defending, rushing, hunting a bedless team, upgrading,
 * and scouting the enemy team when the read is even; "Scout" is only the blind fallback when no score has enough
 * data to judge.
 */
public final class ThreatRules {
    private static final double NEAR_BED = 30;
    private static final long NEAR_WINDOW = 20_000;
    private static final long FRESH = 60_000;
    private static final long UPGRADE_WINDOW = 60_000;
    /** Tab-list presence is strong evidence that a player is still in the match, but not proof they are alive. */
    private static final double LISTED_ACTIVE = 0.7;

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
        boolean out = t.bed != null && t.bed.value() == BedwarsTexts.Status.OUT;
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
            if (!mine && p.pos != null && p.pos.fresh(now, NEAR_WINDOW)
                    && (p.life == null || p.life.value() != PlayerIntel.Life.FINAL)
                    && yourBed != null && p.pos.value().distanceTo(yourBed) <= NEAR_BED) {
                near++;
            }
        }
        int exactLeft = exactLeft(t, now);
        if (exactLeft >= 0) {
            alive = Math.min(exactLeft, capacity);
            knownLife = Math.max(knownLife, 1);
        }
        double active = activeCount(t, now, capacity);
        double meanArmour = knownGear > 0 ? armourSum / knownGear : 0;
        double meanSword = knownGear > 0 ? swordSum / knownGear : 0;

        double threat = 0;
        threat += 0.30 * active / capacity;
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
        if (yours != null && yours != t) {
            double yourActive = activeCount(yours, now, capacity(yours, arenaTeamSize));
            if (yourActive >= active + 0.75) opportunity += 0.25;
        }
        if (!bedAlive && aliveOf(t, now, capacity) == 0) opportunity = 0;
        opportunity = clamp(opportunity);
        if (out) {
            threat = 0;
            opportunity = 0;
        }
        return new Score(t.name, threat, opportunity, confidence(t, now, ps.size()));
    }

    /** How many players on this team are probably active: confirmed alive plus weighted tab-list presence. */
    public static double activeCount(TeamIntel t, long now, int capacity) {
        if (t == null) return 0;
        if (t.bed != null && t.bed.value() == BedwarsTexts.Status.OUT) return 0;
        int exact = exactLeft(t, now);
        if (exact >= 0) return Math.min(exact, capacity);
        int alive = 0;
        double listed = 0;
        for (PlayerIntel p : t.players.values()) {
            boolean lifeFresh = p.life != null && p.life.fresh(now, FRESH);
            if (lifeFresh) {
                if (p.life.value() == PlayerIntel.Life.ALIVE) alive++;
            } else if (p.listed != null && p.listed.fresh(now, FRESH)) {
                listed += LISTED_ACTIVE;
            }
        }
        return Math.min(capacity, alive + listed);
    }

    /** The sidebar's exact players-left count on a bedless team, or -1 when no exact count is fresh. */
    static int exactLeft(TeamIntel t, long now) {
        if (t.bed == null || t.bed.value() == BedwarsTexts.Status.BED) return -1;
        if (t.playersLeftAt <= 0 || now - t.playersLeftAt > FRESH) return -1;
        return Math.max(0, t.playersLeft);
    }

    /** Team read confidence: bed facts plus per-player facts, with tab-list presence worth half a sighting. */
    private static double confidence(TeamIntel t, long now, int rosterSize) {
        double slots = 2.0 + 2.0 * rosterSize;
        double known = 0;
        if (t.bed != null && t.bed.fresh(now, FRESH)) known += 1.0;
        if (t.bedPos != null && t.bedPos.fresh(now, FRESH)) known += 0.5;
        if (t.defence != null && t.defence.fresh(now, FRESH)) known += 0.5;
        for (PlayerIntel p : t.players.values()) {
            double pk = 0;
            if (p.listed != null && p.listed.fresh(now, FRESH)) pk += 0.5;
            if (p.life != null && p.life.fresh(now, FRESH)) pk += 0.5;
            if (p.gear != null && p.gear.fresh(now, FRESH)) pk += 0.75;
            if (p.pos != null && p.pos.fresh(now, FRESH)) pk += 0.5;
            if (p.health != null && p.health.fresh(now, FRESH)) pk += 0.25;
            known += Math.min(2.0, pk);
        }
        return slots <= 0 ? 0 : clamp(known / slots);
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
        for (Score s : scores) blind &= s.confidence() < 0.2;
        if (blind) return List.of(new Suggestion("Scout", "too little seen to judge", 1.0));
        Vec3 yourBed = yours != null && yours.bedPos != null ? Vec3.atCenterOf(yours.bedPos.value()) : null;
        List<Suggestion> out = new ArrayList<>();

        // Defend: an enemy with players at your bed right now; the strongest such team wins.
        Score bestThreat = null;
        TeamIntel bestTeam = null;
        int bestNear = 0;
        String bestCarry = "";
        for (Score s : scores) {
            if (yours != null && s.team().equalsIgnoreCase(yours.name)) continue;
            TeamIntel t = m.team(s.team());
            if (t == null || yourBed == null) continue;
            int near = 0;
            StringBuilder carry = new StringBuilder();
            for (PlayerIntel p : t.players.values()) {
                if (p.pos == null || !p.pos.fresh(now, NEAR_WINDOW) || p.pos.value().distanceTo(yourBed) > NEAR_BED) {
                    continue;
                }
                if (p.life != null && p.life.fresh(now, FRESH)
                        && p.life.value() != PlayerIntel.Life.ALIVE) {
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
            out.add(new Suggestion("Defend", reason, Math.max(0.5, bestThreat.threat()) + 0.25));
        }

        // Rush: a weak-looking bed or a clearly good attack, checked against the attack read.
        Score bestRush = null;
        TeamIntel rushTeam = null;
        TeamAnalysis.AttackAdvice rushAdvice = null;
        for (Score s : scores) {
            TeamIntel t = m.team(s.team());
            if (t == null || !t.bedAlive() || t.yours) continue;
            TeamAnalysis.AttackAdvice advice = TeamAnalysis.advise(t, yours, m, now);
            boolean opening = s.opportunity() >= 0.30 || advice.good();
            if (!opening) continue;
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
            double weight = clamp(Math.max(0.35, bestRush.opportunity() + (rushAdvice.score() - 50) / 250.0));
            out.add(new Suggestion("Rush " + rushTeam.name, rushReason(rushTeam, now, m.teamSize(), rushAdvice),
                    weight));
        }

        // Hunt: a team with no bed left and players still alive, the fewest first.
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

        // Upgrade: your team is missing a team upgrade and the next diamond event is close.
        if (yours != null && m.nextEvent != null && m.nextEvent.fresh(now, FRESH)) {
            BedwarsTexts.NextEvent ev = m.nextEvent.value();
            boolean diamond = ev.name().equals("Diamond II") || ev.name().equals("Diamond III");
            boolean lacks = !hasUpgrade(yours, "Sharpened") || !hasUpgrade(yours, "Reinforced");
            if (diamond && ev.seconds() <= 60 && lacks) {
                out.add(new Suggestion("Upgrade", ev.name() + " in " + ev.seconds() + " s",
                        0.5 + (UPGRADE_WINDOW / 1000.0 - ev.seconds()) / 1000.0));
            }
        }

        if (out.isEmpty()) {
            Score pick = null;
            TeamIntel pickTeam = null;
            for (Score s : scores) {
                TeamIntel t = m.team(s.team());
                if (t == null || t.yours) continue;
                if (t.bed != null && t.bed.value() == BedwarsTexts.Status.OUT) continue;
                if (pick == null || s.threat() > pick.threat()) {
                    pick = s;
                    pickTeam = t;
                }
            }
            if (pickTeam == null) {
                out.add(new Suggestion("Hold", "no enemy team listed yet", 0.1));
            } else {
                String reason = scoutReason(pickTeam, yours, m, now, m.teamSize());
                out.add(new Suggestion("Scout " + pickTeam.name, reason, 0.25));
            }
        }
        out.sort(Comparator.comparingDouble(Suggestion::weight).reversed());
        return new ArrayList<>(out.subList(0, Math.min(3, out.size())));
    }

    private static String scoutReason(TeamIntel t, TeamIntel yours, IntelModel m, long now,
                                      int arenaTeamSize) {
        TeamAnalysis.AttackAdvice advice = TeamAnalysis.advise(t, yours, m, now);
        StringBuilder sb = new StringBuilder();
        if (advice.confidence() >= 0.25) {
            sb.append(advice.verdict().toLowerCase(Locale.ROOT)).append(" · ");
        }
        int listed = 0;
        for (PlayerIntel p : t.players.values()) {
            if (p.listed != null && p.listed.fresh(now, FRESH)) listed++;
        }
        int capacity = capacity(t, arenaTeamSize);
        if (listed > 0) sb.append(listed).append(" of ").append(capacity).append(" listed");
        else sb.append("roster not read yet");
        if (t.defence == null || !t.defence.fresh(now, FRESH)) sb.append(" · bed defence unknown");
        boolean anyGear = false;
        for (PlayerIntel p : t.players.values()) {
            if (p.gear != null && p.gear.fresh(now, FRESH)) anyGear = true;
        }
        if (!anyGear) sb.append(" · gear unknown");
        return sb.toString();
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

    /** Likely alive players: the same weighted read as activeCount, rounded, and exact from a fresh sidebar count. */
    private static int aliveOf(TeamIntel t, long now, int capacity) {
        return Math.min(capacity, (int) Math.round(activeCount(t, now, capacity)));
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
