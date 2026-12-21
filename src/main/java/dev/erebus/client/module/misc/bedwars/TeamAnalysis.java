package dev.erebus.client.module.misc.bedwars;

import dev.erebus.client.module.render.bedesp.BedEspRules;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reviews a whole team and advises whether attacking it is a good idea. The team assessment blends every known
 * member's skill (weighted by confidence), adds the team's observed gear, upgrades, bed state and totals, and lists
 * habits, strengths and weaknesses with the evidence behind them. Attack advice compares that with your own team's
 * skill and gear, numbers alive, the target's bed defence and your own bed state; when too little was seen it says
 * "Scout first" and lowers confidence instead of giving a false "go".
 */
public final class TeamAnalysis {
    private static final long FRESH = 60_000;
    private static final double PRIOR = 40;
    private static final PlayerSkill.Metric NO_METRIC = new PlayerSkill.Metric(40, 0);

    private TeamAnalysis() {
    }

    /** One team member with their skill assessment. */
    public record Member(PlayerIntel player, PlayerSkill.Assessment skill) {
    }

    /** The whole team read: skill, gear, bed, habits, strengths, weaknesses, totals and per-part metrics. */
    public record TeamAssessment(String team, boolean yours, int overall, double confidence, String tier,
                                 int alive, int capacity, int knownLife, int avgArmour, int avgSword, int knownGear,
                                 int upgrades, int specials, boolean bedAlive, boolean weakDefence,
                                 boolean strongDefence, int defenceLayers, List<Member> members,
                                 List<String> habits, List<String> strengths, List<String> weaknesses,
                                 Map<String, Integer> resources, Map<String, Integer> purchases,
                                 PlayerSkill.Metric gathering, PlayerSkill.Metric fighting,
                                 PlayerSkill.Metric bridging, PlayerSkill.Metric survival,
                                 PlayerSkill.Metric gear, int teamKills, int teamFinals, int teamDeaths,
                                 int bedBreaks) {
        public boolean aliveKnown() {
            return knownLife > 0;
        }
    }

    /** Attack advice: verdict phrase ("Good attack", "Even fight", "Risky", "Avoid", "Scout first"), score 0..100. */
    public record AttackAdvice(String verdict, int score, double confidence, String summary, List<String> reasons) {
        public boolean good() {
            return verdict.equals("Good attack") && confidence >= 0.35;
        }
    }

    public static TeamAssessment assess(TeamIntel t, IntelModel model, long now) {
        if (t == null) {
            return new TeamAssessment("", false, 0, 0, "Unknown", 0, 1, 0, 0, 0, 0, 0, 0, false, false, false, -1,
                    List.of(), List.of(), List.of(), List.of(), Map.of(), Map.of(), NO_METRIC, NO_METRIC, NO_METRIC,
                    NO_METRIC, NO_METRIC, 0, 0, 0, 0);
        }
        int capacity = Math.max(Math.max(1, t.players.size()), model == null ? 1 : model.teamSize());
        boolean out = t.bed != null && t.bed.value() == BedwarsTexts.Status.OUT;
        List<Member> members = new ArrayList<>();
        List<PlayerSkill.Assessment> skills = new ArrayList<>();
        int alive = 0, knownLife = 0, knownGear = 0, specials = 0;
        double armourSum = 0, swordSum = 0;
        int teamKills = 0, teamFinals = 0, teamDeaths = 0, bedBreaks = 0;
        Map<String, Integer> resources = new LinkedHashMap<>();
        Map<String, Integer> purchases = new LinkedHashMap<>();
        double confSum = 0, overallWeight = 0, overallSum = 0;
        for (PlayerIntel p : t.players.values()) {
            PlayerSkill.Assessment skill = PlayerSkill.assess(p, now);
            members.add(new Member(p, skill));
            skills.add(skill);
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
                for (String s : g.specials()) {
                    if (s.equals("fire charge") || s.equals("tnt") || s.equals("ender pearl")) specials++;
                }
            }
            teamKills += p.kills;
            teamFinals += p.finals;
            teamDeaths += p.deaths;
            bedBreaks += p.bedBreaks;
            for (Map.Entry<String, Integer> e : p.collectedTotals.entrySet()) {
                if (ItemCatalog.isResource(e.getKey())) resources.merge(e.getKey(), e.getValue(), Integer::sum);
            }
            for (Map.Entry<String, Integer> e : p.boughtTotals.entrySet()) {
                purchases.merge(e.getKey(), e.getValue(), Integer::sum);
            }
            double weight = Math.max(0.15, skill.confidence());
            confSum += skill.confidence();
            overallSum += skill.overall() * weight;
            overallWeight += weight;
        }
        int exactLeft = ThreatRules.exactLeft(t, now);
        if (out) {
            alive = 0;
            knownLife = capacity;
        } else if (exactLeft >= 0) {
            alive = Math.min(exactLeft, capacity);
            knownLife = capacity;
        }
        double raw = overallWeight > 0 ? overallSum / overallWeight : PRIOR;
        double confidence = members.isEmpty() ? 0 : confSum / members.size();
        double blend = Math.min(1, confidence / 0.45);
        int overall = members.isEmpty() ? 0 : (int) Math.round(PRIOR + (raw - PRIOR) * blend);
        String tier = tier(overall, confidence, members.isEmpty());
        int avgArmour = knownGear > 0 ? (int) Math.round(armourSum / knownGear) : 0;
        int avgSword = knownGear > 0 ? (int) Math.round(swordSum / knownGear) : 0;
        int upgrades = 0;
        for (Fact<String> f : t.upgrades.values()) {
            if (f.fresh(now, FRESH)) upgrades++;
        }
        boolean bedAlive = t.bedAlive();
        int layers = t.defence == null ? -1 : BedEspRules.defenceLayers(t.defence.value().layers());
        boolean weak = bedAlive && t.defence != null && t.defence.fresh(now, FRESH)
                && ThreatRules.weak(t.defence.value());
        boolean strong = bedAlive && layers >= 2 && !weak;
        List<String> habits = teamHabits(t, skills, members.size(), weak, strong, alive, knownLife, out);
        List<String> strengths = strengths(t, members, avgArmour, avgSword, knownGear, upgrades, specials, layers,
                strong, alive, knownLife);
        List<String> weaknesses = weaknesses(t, members, avgArmour, avgSword, knownGear, upgrades, knownLife,
                capacity, alive, layers, weak, strong, confidence, out);
        PlayerSkill.Metric gathering = average(skills, 0);
        PlayerSkill.Metric fighting = average(skills, 1);
        PlayerSkill.Metric bridging = average(skills, 2);
        PlayerSkill.Metric survival = average(skills, 3);
        PlayerSkill.Metric gearMetric = average(skills, 4);
        sortByCount(resources);
        sortByCount(purchases);
        return new TeamAssessment(t.name, t.yours, overall, confidence, tier, alive, capacity, knownLife, avgArmour,
                avgSword, knownGear, upgrades, specials, bedAlive, weak, strong, layers, List.copyOf(members),
                List.copyOf(habits), List.copyOf(strengths), List.copyOf(weaknesses),
                Collections.unmodifiableMap(new LinkedHashMap<>(resources)),
                Collections.unmodifiableMap(new LinkedHashMap<>(purchases)), gathering, fighting, bridging, survival,
                gearMetric, teamKills, teamFinals, teamDeaths, bedBreaks);
    }

    public static AttackAdvice advise(TeamIntel target, TeamIntel mine, IntelModel model, long now) {
        if (target == null) {
            return new AttackAdvice("Eliminated", 100, 1, "No team to attack", List.of("No team selected"));
        }
        TeamAssessment ta = assess(target, model, now);
        boolean out = target.bed != null && target.bed.value() == BedwarsTexts.Status.OUT;
        if (out || (ta.aliveKnown() && ta.alive() == 0 && !ta.bedAlive())) {
            List<String> reasons = new ArrayList<>();
            reasons.add(target.name + " is out of the match");
            if (ta.aliveKnown()) reasons.add("0 of " + ta.capacity() + " alive");
            return new AttackAdvice("Eliminated", 100, 1, "Nothing left to attack", List.copyOf(reasons));
        }
        boolean mineKnown = mine != null && target != mine;
        TeamAssessment ma = mineKnown ? assess(mine, model, now) : null;
        int mineSkill = ma == null || ma.members().isEmpty() ? 40 : ma.overall();
        int targetSkill = ta.members().isEmpty() ? 40 : ta.overall();
        boolean mineGearKnown = gearKnown(ma);
        boolean targetGearKnown = gearKnown(ta);
        double mineGear = gearPower(ma);
        double targetGear = gearPower(ta);
        double gearDiff;
        if (mineGearKnown && targetGearKnown) gearDiff = mineGear - targetGear;
        else if (mineGearKnown) gearDiff = Math.max(0, mineGear - PRIOR) * 0.3;
        else if (targetGearKnown) gearDiff = -Math.max(0, targetGear - PRIOR) * 0.3;
        else gearDiff = 0;
        double mineAlive = activeFraction(mine, ma, now);
        double targetAlive = activeFraction(target, ta, now);
        double bedScore = 0;
        List<String> reasons = new ArrayList<>();
        reasons.add("Skill: yours " + mineSkill + " vs " + target.name + " " + targetSkill
                + " (" + ta.tier().toLowerCase(Locale.ROOT) + ")");
        reasons.add("Gear: yours " + (mineGearKnown ? Math.round(mineGear) : "?")
                + " vs " + target.name + " " + (targetGearKnown ? Math.round(targetGear) : "?"));
        if (ta.aliveKnown() || ma != null && ma.aliveKnown()) {
            reasons.add("Alive: " + aliveText(ma) + " vs " + aliveText(ta));
        }
        boolean targetNoBed = target.bed != null && target.bed.value() == BedwarsTexts.Status.NO_BED;
        if (targetNoBed) {
            bedScore += 8;
            reasons.add(target.name + " has no bed: kills finish them");
        } else if (ta.weakDefence()) {
            bedScore += 10;
            reasons.add(target.name + " bed: thin or gapped defence");
        } else if (ta.strongDefence()) {
            bedScore -= 10;
            reasons.add(target.name + " bed: " + ta.defenceLayers() + " measured defence layers");
        } else if (ta.defenceLayers() < 0) {
            reasons.add(target.name + " bed defence not measured yet");
        }
        if (ta.upgrades() >= 2) {
            bedScore -= 3;
            reasons.add(target.name + " has " + ta.upgrades() + " team upgrades");
        } else if (ta.upgrades() == 0 && ta.members().size() >= 2) {
            bedScore += 2;
            reasons.add("No " + target.name + " upgrades seen");
        }
        boolean mineNoBed = mineKnown && mine.bed != null
                && mine.bed.value() != BedwarsTexts.Status.BED;
        if (mineNoBed) {
            bedScore -= 5;
            reasons.add("Your bed is gone: a failed attack can end your game");
        }
        double score = 50 + (mineSkill - targetSkill) * 0.40 + gearDiff * 0.35
                + (mineAlive - targetAlive) * 12 + bedScore;
        int finalScore = (int) Math.round(Math.max(0, Math.min(100, score)));
        double confidence = attackConfidence(ma, ta, mineKnown, mine, target, now);
        if (!mineKnown || ma == null || ma.members().isEmpty()) {
            confidence = Math.min(confidence, 0.20);
            reasons.add("Your team has not been seen enough yet");
        }
        if (ta.members().isEmpty()) {
            confidence = Math.min(confidence, 0.20);
            reasons.add(target.name + " has no players seen yet");
        }
        if (confidence < 0.25) {
            reasons.add("Low intel: " + Math.round(confidence * 100) + "% confidence");
            return new AttackAdvice("Scout first", finalScore, confidence, "Scout the team before you commit",
                    List.copyOf(compact(reasons)));
        }
        String verdict;
        String summary;
        if (finalScore >= 68) {
            verdict = "Good attack";
            summary = "Worth attacking now";
        } else if (finalScore >= 48) {
            verdict = "Even fight";
            summary = "Close fight: needs an edge";
        } else if (finalScore >= 36) {
            verdict = "Risky";
            summary = "Not favoured: wait for a better moment";
        } else {
            verdict = "Avoid";
            summary = "Bad idea now";
        }
        return new AttackAdvice(verdict, finalScore, confidence, summary, List.copyOf(compact(reasons)));
    }

    private static double attackConfidence(TeamAssessment ma, TeamAssessment ta, boolean mineKnown,
                                           TeamIntel mine, TeamIntel target, long now) {
        double conf = 0.15;
        if (mineKnown && ma != null) {
            conf += 0.18 * rosterRead(mine, now, ma.capacity()) + 0.15 * ma.confidence();
            if (ma.knownGear() > 0) conf += 0.05;
        }
        conf += 0.22 * rosterRead(target, now, ta.capacity()) + 0.20 * ta.confidence();
        if (ta.knownGear() > 0) conf += 0.05;
        return Math.max(0, Math.min(1, conf));
    }

    /** Share of the roster with any fresh fact (tab listing, life, gear or position); works from match start. */
    private static double rosterRead(TeamIntel t, long now, int capacity) {
        if (t == null) return 0;
        int known = 0;
        for (PlayerIntel p : t.players.values()) {
            if (p.listed != null && p.listed.fresh(now, FRESH)
                    || p.life != null && p.life.fresh(now, FRESH)
                    || p.gear != null && p.gear.fresh(now, FRESH)
                    || p.pos != null && p.pos.fresh(now, FRESH)) {
                known++;
            }
        }
        return Math.max(0, Math.min(1, known / (double) Math.max(1, capacity)));
    }

    private static boolean gearKnown(TeamAssessment a) {
        return a != null && !a.members().isEmpty() && (a.knownGear() > 0 || a.upgrades() > 0);
    }

    private static double gearPower(TeamAssessment a) {
        if (a == null || a.members().isEmpty()) return PRIOR;
        if (a.knownGear() == 0 && a.upgrades() == 0) return PRIOR;
        double score = a.avgArmour() * 13.0 + a.avgSword() * 11.0 + a.upgrades() * 7.0
                + Math.min(3, a.specials()) * 4.0;
        return Math.max(0, Math.min(100, score));
    }

    /** Active players as a share of capacity, using tab-list presence before anyone is seen in the world. */
    private static double activeFraction(TeamIntel t, TeamAssessment a, long now) {
        if (t == null || a == null) return 0.5;
        boolean anyPresence = false;
        for (PlayerIntel p : t.players.values()) {
            if (p.listed != null && p.listed.fresh(now, FRESH) || p.life != null && p.life.fresh(now, FRESH)) {
                anyPresence = true;
                break;
            }
        }
        if (!anyPresence && a.aliveKnown()) return Math.max(0, Math.min(1, a.alive() / (double) a.capacity()));
        if (!anyPresence) return 0.5;
        double active = ThreatRules.activeCount(t, now, a.capacity());
        return Math.max(0, Math.min(1, active / a.capacity()));
    }

    private static String aliveText(TeamAssessment a) {
        if (a == null || !a.aliveKnown()) return "not fully seen";
        return a.alive() + " of " + a.capacity();
    }

    private static List<String> compact(List<String> reasons) {
        return reasons.size() <= 6 ? reasons : reasons.subList(0, 6);
    }

    private static PlayerSkill.Metric average(List<PlayerSkill.Assessment> skills, int which) {
        double sum = 0, weights = 0, conf = 0;
        for (PlayerSkill.Assessment s : skills) {
            PlayerSkill.Metric m = switch (which) {
                case 0 -> s.gathering();
                case 1 -> s.fighting();
                case 2 -> s.bridging();
                case 3 -> s.survival();
                default -> s.gear();
            };
            if (!m.known()) continue;
            double w = m.confidence();
            sum += m.score() * w;
            weights += w;
            conf += w;
        }
        if (weights == 0) return NO_METRIC;
        double c = Math.min(1, conf / Math.max(1, skills.size()));
        return new PlayerSkill.Metric((int) Math.round(sum / weights), c);
    }

    private static List<String> teamHabits(TeamIntel t, List<PlayerSkill.Assessment> skills, int memberCount,
                                           boolean weak, boolean strong, int alive, int knownLife, boolean out) {
        List<String> outList = new ArrayList<>();
        Map<String, Integer> counts = PlayerSkill.habitCounts(skills);
        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(counts.entrySet());
        sorted.sort(Comparator.<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue).reversed()
                .thenComparing(Map.Entry::getKey));
        int need = Math.max(1, (memberCount + 1) / 2);
        for (Map.Entry<String, Integer> e : sorted) {
            if (outList.size() >= 3) break;
            if (e.getValue() >= need || memberCount <= 1) outList.add(e.getKey());
        }
        boolean sharp = hasUpgrade(t, "Sharpened");
        boolean prot = hasUpgrade(t, "Reinforced");
        if (sharp && prot) outList.add("Fully upgraded");
        else if (sharp || prot) outList.add("Upgrading");
        if (weak) outList.add("Thin bed defence");
        else if (strong) outList.add("Fortified bed");
        if (out) outList.add("Eliminated");
        else if (!t.bedAlive() && alive > 0) outList.add("Bedless");
        if (knownLife > 0 && alive == 0 && !out) outList.add("All down");
        return outList.size() > 5 ? new ArrayList<>(outList.subList(0, 5)) : outList;
    }

    private static List<String> strengths(TeamIntel t, List<Member> members, int avgArmour, int avgSword,
                                          int knownGear, int upgrades, int specials, int layers, boolean strong,
                                          int alive, int knownLife) {
        List<String> out = new ArrayList<>();
        Member best = null;
        for (Member m : members) {
            if (m.skill().confidence() < 0.2) continue;
            if (best == null || m.skill().overall() > best.skill().overall()) best = m;
        }
        if (best != null) {
            out.add("Best read: " + best.player().name + " · " + best.skill().overall() + " (" + best.skill().tier()
                    + ")");
        }
        if (knownGear > 0) {
            out.add("Average gear: " + GearReader.armourName(avgArmour) + " armour · "
                    + GearReader.swordName(avgSword));
        }
        if (upgrades > 0) out.add(upgrades + " team upgrade" + (upgrades == 1 ? "" : "s") + " seen");
        if (specials > 0) out.add(specials + " fire charge/TNT/pearl held");
        if (strong) out.add("Bed defended with " + layers + " layers");
        if (knownLife > 0 && alive == members.size() && alive > 1) out.add("All " + alive + " alive");
        return out.size() > 4 ? new ArrayList<>(out.subList(0, 4)) : out;
    }

    private static List<String> weaknesses(TeamIntel t, List<Member> members, int avgArmour, int avgSword,
                                           int knownGear, int upgrades, int knownLife, int capacity, int alive,
                                           int layers, boolean weak, boolean strong, double confidence, boolean out) {
        List<String> outList = new ArrayList<>();
        if (out) {
            outList.add("Team is out of the match");
            return outList;
        }
        if (knownLife > 0 && alive < capacity) {
            outList.add(alive + " of " + capacity + " alive"
                    + (knownLife < capacity ? " (" + (capacity - knownLife) + " not seen)" : ""));
        } else if (knownLife == 0) {
            outList.add("Alive count not seen yet");
        }
        if (!t.bedAlive() && t.bed != null && t.bed.value() == BedwarsTexts.Status.NO_BED) {
            outList.add("No bed: kills are final");
        }
        if (weak) outList.add("Thin or gapped bed defence");
        else if (t.bedAlive() && layers < 0) outList.add("Bed defence not measured");
        else if (t.bedAlive() && layers == 0) outList.add("Bed has no measured defence");
        if (knownGear > 0 && avgArmour <= 1 && avgSword <= 1) outList.add("Low gear seen");
        if (upgrades == 0 && members.size() >= 2) outList.add("No team upgrades seen");
        if (confidence < 0.35) outList.add("Little seen yet (" + Math.round(confidence * 100) + "% read)");
        if (outList.isEmpty()) outList.add("No clear weakness seen");
        return outList.size() > 4 ? new ArrayList<>(outList.subList(0, 4)) : outList;
    }

    private static boolean hasUpgrade(TeamIntel t, String prefix) {
        for (String name : t.upgrades.keySet()) {
            if (name.startsWith(prefix)) return true;
        }
        return false;
    }

    private static String tier(int overall, double confidence, boolean noMembers) {
        if (noMembers || confidence < 0.2) return "Low sample";
        if (overall >= 78) return "Very strong";
        if (overall >= 64) return "Strong";
        if (overall >= 48) return "Solid";
        if (overall >= 34) return "Developing";
        return "Weak";
    }

    private static <K> void sortByCount(Map<K, Integer> map) {
        List<Map.Entry<K, Integer>> list = new ArrayList<>(map.entrySet());
        list.sort((a, b) -> {
            int byCount = Integer.compare(b.getValue(), a.getValue());
            return byCount != 0 ? byCount : String.valueOf(a.getKey()).compareTo(String.valueOf(b.getKey()));
        });
        map.clear();
        for (Map.Entry<K, Integer> e : list) map.put(e.getKey(), e.getValue());
    }
}
