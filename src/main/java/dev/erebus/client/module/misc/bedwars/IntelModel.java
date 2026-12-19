package dev.erebus.client.module.misc.bedwars;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Everything the client has learned about the current match, kept per team and player with a timestamp on every
 * fact. Sidebar lines, chat events, players seen in the world and beds found in chunks all feed it; the sheet reads
 * it. It knows nothing it was not told, and {@link #reset()} clears it on a world change so a past match never shows.
 */
public final class IntelModel {
    private static final int MAX_EVENTS = 40;

    /** Teams in the order their sidebar lines arrived (yours is listed first by {@link #teams()}). */
    private final Map<String, TeamIntel> teams = new LinkedHashMap<>();
    private final Map<String, PlayerIntel> players = new LinkedHashMap<>();
    private final Deque<TimedEvent> events = new ArrayDeque<>();
    /** The next sidebar event line, or null. */
    public Fact<BedwarsTexts.NextEvent> nextEvent;
    /** Generator holograms seen, by type ("Diamond", "Emerald"). */
    public final Map<String, Fact<BedwarsTexts.Hologram>> holograms = new LinkedHashMap<>();
    /** Generator tiers from upgrade chat lines, by type. */
    public final Map<String, Fact<Integer>> generatorTiers = new LinkedHashMap<>();
    /** When a sidebar team line was last seen, 0 when none was. */
    public long sidebarSeenAt;

    private record TimedEvent(BedwarsTexts.Event event, long at) {
    }

    /** Applies a sidebar team line. */
    public void apply(BedwarsTexts.TeamLine l, long now) {
        if (l == null) return;
        TeamIntel t = teamOrCreate(l.team());
        t.letter = l.letter();
        if (l.yours()) {
            for (TeamIntel other : teams.values()) other.yours = false;
            t.yours = true;
        }
        switch (l.status()) {
            case BED -> t.bed = new Fact<>(BedwarsTexts.Status.BED, now);
            case NO_BED -> {
                t.bed = new Fact<>(BedwarsTexts.Status.NO_BED, now);
                t.playersLeft = l.playersLeft();
            }
            case OUT -> {
                t.bed = new Fact<>(BedwarsTexts.Status.OUT, now);
                t.playersLeft = 0;
                for (PlayerIntel p : t.players.values()) finalDeath(p, now);
            }
        }
        sidebarSeenAt = now;
    }

    /** Applies a chat event. */
    public void apply(BedwarsTexts.Event e, long now) {
        if (e == null) return;
        events.addLast(new TimedEvent(e, now));
        while (events.size() > MAX_EVENTS) events.removeFirst();
        if (e instanceof BedwarsTexts.Event.BedBroken b) {
            TeamIntel t = b.team() == null ? yourTeam() : team(b.team());
            if (t == null) return;
            t.bed = new Fact<>(BedwarsTexts.Status.NO_BED, now);
            t.brokenBy = b.by();
            t.brokenAt = now;
            t.playersLeft = 0;
        } else if (e instanceof BedwarsTexts.Event.Kill k) {
            PlayerIntel victim = playerOrCreate(k.victim());
            if (k.killer() != null) {
                PlayerIntel killer = playerOrCreate(k.killer());
                if (k.fin()) killer.finals++;
                else killer.kills++;
            }
            if (k.fin()) {
                finalDeath(victim, now);
            } else {
                TeamIntel t = victim.team == null ? null : team(victim.team);
                boolean respawns = t != null && t.bedAlive();
                victim.life = new Fact<>(respawns ? PlayerIntel.Life.RESPAWNING : PlayerIntel.Life.DEAD, now);
            }
        } else if (e instanceof BedwarsTexts.Event.TeamOut out) {
            TeamIntel t = teamOrCreate(out.team());
            t.bed = new Fact<>(BedwarsTexts.Status.OUT, now);
            t.playersLeft = 0;
            for (PlayerIntel p : t.players.values()) finalDeath(p, now);
            for (PlayerIntel p : players.values()) {
                if (p.team != null && p.team.equalsIgnoreCase(t.name)) finalDeath(p, now);
            }
        } else if (e instanceof BedwarsTexts.Event.Upgrade u) {
            PlayerIntel p = player(u.player());
            TeamIntel t = p == null || p.team == null ? null : team(p.team);
            if (t != null) t.upgrades.put(u.name(), new Fact<>(u.name(), now));
        } else if (e instanceof BedwarsTexts.Event.GeneratorTier g) {
            generatorTiers.put(g.type(), new Fact<>(g.tier(), now));
        }
    }

    /** Records a player seen in the world: their gear, position and health, and that they are alive. */
    public void seePlayer(String name, String teamName, GearReader.Gear g, Vec3 pos, float health, long now) {
        if (name == null || name.isEmpty()) return;
        PlayerIntel p = playerOrCreate(name);
        if (teamName != null && !teamName.isEmpty()) {
            TeamIntel t = teamOrCreate(teamName);
            if (p.team == null || !p.team.equalsIgnoreCase(t.name)) {
                TeamIntel old = p.team == null ? null : team(p.team);
                if (old != null) old.players.remove(p.name, p);
                t.players.put(p.name, p);
            }
            p.team = t.name;
        }
        if (g != null) p.gear = new Fact<>(g, now);
        TeamIntel t = p.team == null ? null : team(p.team);
        if (t != null && g != null) {
            // enchanted team gear is the only way the client sees a team upgrade: infer it from what they carry
            if (g.sharpness() > 0) t.upgrades.put("Sharpened Swords", new Fact<>("Sharpened Swords", now));
            if (g.protection() > 0) {
                String upgrade = "Reinforced Armor " + g.protection();
                t.upgrades.put(upgrade, new Fact<>(upgrade, now));
            }
        }
        if (pos != null) p.pos = new Fact<>(pos, now);
        p.health = new Fact<>(health, now);
        p.life = new Fact<>(PlayerIntel.Life.ALIVE, now);
    }

    /** Records a bed found in the world and its measured defence, for the team whose name is given. */
    public void seeBed(String teamName, BlockPos pos, BedDefence.Layers layers, long now) {
        TeamIntel t = teamName == null ? null : team(teamName);
        if (t == null || pos == null) return;
        t.bedPos = new Fact<>(pos, now);
        if (layers != null) t.defence = new Fact<>(layers, now);
        if (t.bed == null) t.bed = new Fact<>(BedwarsTexts.Status.BED, now);
    }

    public void setNextEvent(BedwarsTexts.NextEvent e, long now) {
        nextEvent = e == null ? null : new Fact<>(e, now);
    }

    /** Records a generator hologram seen. */
    public void setHologram(BedwarsTexts.Hologram h, long now) {
        if (h != null) holograms.put(h.type(), new Fact<>(h, now));
    }

    /** Forgets everything: a new world or server means a new match. */
    public void reset() {
        teams.clear();
        players.clear();
        events.clear();
        nextEvent = null;
        holograms.clear();
        generatorTiers.clear();
        sidebarSeenAt = 0;
    }

    /** Teams: yours first (when one is marked), then the rest in sidebar order. */
    public List<TeamIntel> teams() {
        List<TeamIntel> out = new ArrayList<>(teams.size());
        TeamIntel mine = yourTeam();
        if (mine != null) out.add(mine);
        for (TeamIntel t : teams.values()) {
            if (t != mine) out.add(t);
        }
        return out;
    }

    /** The most recent events, oldest first: at most {@code n}, and never more than kept. */
    public List<BedwarsTexts.Event> recent(int n) {
        List<BedwarsTexts.Event> all = new ArrayList<>(events.size());
        for (TimedEvent te : events) all.add(te.event());
        int from = Math.max(0, all.size() - Math.max(0, n));
        return new ArrayList<>(all.subList(from, all.size()));
    }

    /** The times of the recent events, oldest first, matching {@link #recent(int)}. */
    public List<Long> recentTimes() {
        List<Long> out = new ArrayList<>(events.size());
        for (TimedEvent te : events) out.add(te.at());
        return out;
    }

    /** The team with this name (any case), or null. */
    public TeamIntel team(String name) {
        return name == null ? null : teams.get(key(name));
    }

    /** The player with this name (any case), or null. */
    public PlayerIntel player(String name) {
        return name == null ? null : players.get(key(name));
    }

    /** The team marked YOU, or null before a sidebar line says which one is yours. */
    public TeamIntel yourTeam() {
        for (TeamIntel t : teams.values()) {
            if (t.yours) return t;
        }
        return null;
    }

    /** Whether a sidebar team line was seen within {@code windowMillis} of {@code now}. */
    public boolean sidebarFresh(long now, long windowMillis) {
        return sidebarSeenAt > 0 && now - sidebarSeenAt <= windowMillis;
    }

    /** Drops facts older than {@code cutoff}: whole players with nothing newer, old upgrades, holograms and events. */
    public void prune(long cutoff) {
        events.removeIf(e -> e.at() < cutoff);
        for (TeamIntel t : teams.values()) {
            t.players.values().removeIf(p -> prunePlayer(p, cutoff));
            t.upgrades.values().removeIf(f -> f.seenAt() < cutoff);
        }
        players.values().removeIf(p -> prunePlayer(p, cutoff));
        holograms.values().removeIf(f -> f.seenAt() < cutoff);
        generatorTiers.values().removeIf(f -> f.seenAt() < cutoff);
        if (nextEvent != null && nextEvent.seenAt() < cutoff) nextEvent = null;
    }

    private static boolean prunePlayer(PlayerIntel p, long cutoff) {
        if (p.lastSeen() >= cutoff) return false;
        p.gear = null;
        p.pos = null;
        p.health = null;
        p.life = null;
        return true;
    }

    private void finalDeath(PlayerIntel p, long now) {
        p.life = new Fact<>(PlayerIntel.Life.FINAL, now);
        p.gear = null; // what they carried is gone with them
    }

    private PlayerIntel playerOrCreate(String name) {
        return players.computeIfAbsent(key(name), k -> new PlayerIntel(name));
    }

    private TeamIntel teamOrCreate(String name) {
        return teams.computeIfAbsent(key(name), k -> new TeamIntel(name));
    }

    private static String key(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }
}
