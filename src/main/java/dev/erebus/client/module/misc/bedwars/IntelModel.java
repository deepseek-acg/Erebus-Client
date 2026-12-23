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
 * fact. Sidebar lines, chat events, tab-list names, players seen in the world, beds found in chunks and generator
 * holograms all feed it; the board reads it. It knows nothing it was not told, and {@link #reset()} clears it on a
 * world change so a past match never shows.
 */
public final class IntelModel {
    private static final int MAX_EVENTS = 40;
    /** After a death line the body stands there armed for a moment, until the entity's own packets arrive. */
    private static final long BODY_MS = 500;

    /** Teams in the order their sidebar lines arrived (yours is listed first by {@link #teams()}). */
    private final Map<String, TeamIntel> teams = new LinkedHashMap<>();
    private final Map<String, PlayerIntel> players = new LinkedHashMap<>();
    private final Deque<Timed> events = new ArrayDeque<>();
    /** The next sidebar event line, or null. */
    public Fact<BedwarsTexts.NextEvent> nextEvent;
    /** Generator holograms seen, by type ("Diamond", "Emerald"); the latest reading of each type. */
    public final Map<String, Fact<BedwarsTexts.Hologram>> holograms = new LinkedHashMap<>();
    /** Generator holograms seen with their position, keyed by type and block position. */
    public final Map<String, GeneratorIntel> generators = new LinkedHashMap<>();
    /** Generator tiers from upgrade chat lines, by type. */
    public final Map<String, Fact<Integer>> generatorTiers = new LinkedHashMap<>();
    /** When a sidebar team line was last seen, 0 when none was. */
    public long sidebarSeenAt;

    /** An event and the time it arrived. */
    public record Timed(BedwarsTexts.Event event, long at) {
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
                t.playersLeftAt = l.playersLeft() >= 0 ? now : 0;
            }
            case OUT -> {
                t.bed = new Fact<>(BedwarsTexts.Status.OUT, now);
                t.playersLeft = 0;
                t.playersLeftAt = now;
                for (PlayerIntel p : t.players.values()) finalDeath(p, now);
            }
        }
        sidebarSeenAt = now;
    }

    /** Applies a chat event. */
    public void apply(BedwarsTexts.Event e, long now) {
        if (e == null) return;
        // a team the sidebar does not have is one a player typed
        if (e instanceof BedwarsTexts.Event.TeamOut out && team(out.team()) == null) return;
        events.addLast(new Timed(e, now));
        while (events.size() > MAX_EVENTS) events.removeFirst();
        if (e instanceof BedwarsTexts.Event.BedBroken b) {
            if (b.by() != null) playerOrCreate(b.by(), now).bedBreaks++;
            TeamIntel t = b.team() == null ? yourTeam() : team(b.team());
            if (t == null) return;
            t.bed = new Fact<>(BedwarsTexts.Status.NO_BED, now);
            t.brokenBy = b.by();
            t.brokenAt = now;
            t.playersLeft = 0;
            t.playersLeftAt = 0; // the exact count comes with the next sidebar line, not from a bed break
        } else if (e instanceof BedwarsTexts.Event.Kill k) {
            PlayerIntel victim = playerOrCreate(k.victim(), now);
            victim.deaths++;
            victim.lastDeathCause = k.cause();
            victim.lastDeathAt = now;
            victim.deathCauses.merge(k.cause(), 1, Integer::sum);
            if (k.killer() != null && !k.cause().equals("bedbug") && !k.cause().equals("golem")) {
                PlayerIntel killer = playerOrCreate(k.killer(), now);
                if (k.fin()) killer.finals++;
                else killer.kills++;
                killer.lastKillAt = now;
                killer.killCauses.merge(k.cause(), 1, Integer::sum);
            }
            if (k.fin()) {
                finalDeath(victim, now);
            } else {
                TeamIntel t = victim.team == null ? null : team(victim.team);
                // one who left does not come back by themselves
                boolean respawns = t != null && t.bedAlive() && !k.cause().equals("disconnected");
                victim.life = new Fact<>(respawns ? PlayerIntel.Life.RESPAWNING : PlayerIntel.Life.DEAD, now);
                // when it was seen stays as it was: a death is no sighting
                if (victim.gear != null) {
                    victim.gear = new Fact<>(GearReader.afterDeath(victim.gear.value()), victim.gear.seenAt());
                }
                if (victim.worn != null) {
                    victim.worn = new Fact<>(GearReader.afterDeath(victim.worn.value()), victim.worn.seenAt());
                }
            }
        } else if (e instanceof BedwarsTexts.Event.TeamOut out) {
            TeamIntel t = team(out.team());
            t.bed = new Fact<>(BedwarsTexts.Status.OUT, now);
            t.playersLeft = 0;
            t.playersLeftAt = now;
            for (PlayerIntel p : t.players.values()) finalDeath(p, now);
            for (PlayerIntel p : players.values()) {
                if (p.team != null && p.team.equalsIgnoreCase(t.name)) finalDeath(p, now);
            }
        } else if (e instanceof BedwarsTexts.Event.Upgrade u) {
            PlayerIntel p = playerOrCreate(u.player(), now);
            p.bought.put(u.name(), new Fact<>(u.name(), now));
            ItemCatalog.Parsed parsed = ItemCatalog.parse(u.name());
            if (!parsed.name().isEmpty()) {
                p.boughtTotals.merge(parsed.name(), parsed.count(), Integer::sum);
                p.addReceipt(parsed.name(), ItemCatalog.purchaseUnits(u.name()), true, now);
            }
            TeamIntel t = p.team == null ? null : team(p.team);
            if (t != null && ItemCatalog.isTeamUpgrade(u.name())) t.addUpgrade(u.name(), now);
        } else if (e instanceof BedwarsTexts.Event.Pickup p) {
            PlayerIntel player = playerOrCreate(p.player(), now);
            player.collected.put(p.item(), new Fact<>(p.item(), now));
            ItemCatalog.Parsed parsed = ItemCatalog.parse(p.item());
            if (!parsed.name().isEmpty()) {
                player.collectedTotals.merge(parsed.name(), parsed.count(), Integer::sum);
                player.addReceipt(parsed.name(), parsed.count(), false, now);
            }
        } else if (e instanceof BedwarsTexts.Event.GeneratorTier g) {
            generatorTiers.put(g.type(), new Fact<>(g.tier(), now));
            for (GeneratorIntel gen : generators.values()) {
                if (gen.type.equalsIgnoreCase(g.type())) gen.tier = Math.max(gen.tier, g.tier());
            }
        } else if (e instanceof BedwarsTexts.Event.Trap t) {
            if (t.byPlayer() != null) playerOrCreate(t.byPlayer(), now).trapsTriggered++;
        }
    }

    /** Records a player in the tab list and their team when the tab prefix names one. No world fact is invented. */
    public void listed(String name, String teamName, long now) {
        if (name == null || name.isEmpty()) return;
        PlayerIntel p = playerOrCreate(name, now);
        putInTeam(p, teamName);
        p.listed = new Fact<>(true, now);
    }

    /** Records a player seen in the world: their gear, position and health, and that they are alive. */
    public void seePlayer(String name, String teamName, GearReader.Gear g, Vec3 pos, float health, long now) {
        seePlayer(name, teamName, null, g, pos, 0f, health, now);
    }

    /** Records a player seen in the world and their exact items, without a facing reading. */
    public void seePlayer(String name, String teamName, GearReader.Seen worn, GearReader.Gear g, Vec3 pos,
                          float health, long now) {
        seePlayer(name, teamName, worn, g, pos, 0f, health, now);
    }

    /** Records a player seen in the world, with the exact items they wear and hold and which way they face. */
    public void seePlayer(String name, String teamName, GearReader.Seen worn, GearReader.Gear g, Vec3 pos, float yaw,
                          float health, long now) {
        seePlayer(name, teamName, worn, g, pos, yaw, health, now, true);
    }

    /**
     * Records where a player is and what they hold, {@code sample} saying whether this sighting also counts for their
     * averages. Those (time near their base, health) expect sightings half a second apart; the ones between only keep
     * the board current.
     */
    public void seePlayer(String name, String teamName, GearReader.Seen worn, GearReader.Gear g, Vec3 pos, float yaw,
                          float health, long now, boolean sample) {
        if (name == null || name.isEmpty()) return;
        PlayerIntel p = playerOrCreate(name, now);
        putInTeam(p, teamName);
        // A final kill ends this player's match: a late entity packet must not bring them back as alive.
        if (p.life != null && p.life.value() == PlayerIntel.Life.FINAL) return;
        if (p.lastDeathAt > 0 && now - p.lastDeathAt < BODY_MS) return;
        if (worn != null) {
            p.worn = new Fact<>(worn, now);
            for (String id : GearReader.itemIds(worn)) {
                String label = GearReader.itemName(id);
                p.seen.put(label, new Fact<>(label, now));
            }
        }
        if (g != null) p.gear = new Fact<>(g, now);
        TeamIntel t = p.team == null ? null : team(p.team);
        if (t != null && g != null) {
            // enchanted team gear is the only way the client sees a team upgrade: infer it from what they carry
            if (g.sharpness() > 0) t.addUpgrade("Sharpened Swords", now);
            if (g.protection() > 0) t.addUpgrade("Reinforced Armor " + g.protection(), now);
        }
        if (pos != null) {
            p.pos = new Fact<>(pos, now);
            p.yaw = new Fact<>(yaw, now);
            if (sample) p.posSamples++;
            if (sample && t != null && t.bedPos != null && pos.distanceTo(Vec3.atCenterOf(t.bedPos.value())) <= 24) {
                p.nearBaseSamples++;
            }
            if (Double.isNaN(p.roamMinX)) {
                p.roamMinX = p.roamMaxX = pos.x;
                p.roamMinZ = p.roamMaxZ = pos.z;
            } else {
                p.roamMinX = Math.min(p.roamMinX, pos.x);
                p.roamMaxX = Math.max(p.roamMaxX, pos.x);
                p.roamMinZ = Math.min(p.roamMinZ, pos.z);
                p.roamMaxZ = Math.max(p.roamMaxZ, pos.z);
            }
        }
        if (sample && health > 0f && health <= 20f) {
            p.healthSamples++;
            p.healthSum += health;
            p.lowestHealth = Math.min(p.lowestHealth, health);
        }
        p.health = new Fact<>(health, now);
        p.life = new Fact<>(PlayerIntel.Life.ALIVE, now);
    }

    /** Adds one movement sample for a known player; the collector calls this when it sees them again. */
    public void observeMovement(String name, Vec3 from, long fromAt, Vec3 to, long now, boolean crouching,
                                boolean sprinting) {
        PlayerIntel p = player(name);
        if (p != null) p.observeMovement(from, fromAt, to, now, crouching, sprinting);
    }

    /** Records a bed found in the world and its measured defence, for the team whose name is given. */
    public void seeBed(String teamName, BlockPos pos, BedDefence.Layers layers, long now) {
        TeamIntel t = teamName == null ? null : team(teamName);
        if (t == null || pos == null) return;
        t.bedPos = new Fact<>(pos, now);
        if (layers != null) t.defence = new Fact<>(layers, now);
        if (t.bed == null) t.bed = new Fact<>(BedwarsTexts.Status.BED, now);
    }

    /** Records how long the quickest way through a team's bed cover takes. */
    public void seeBreakTime(String teamName, int ticks, long now) {
        TeamIntel t = teamName == null ? null : team(teamName);
        if (t != null) t.breakTicks = new Fact<>(ticks, now);
    }

    public void setNextEvent(BedwarsTexts.NextEvent e, long now) {
        nextEvent = e == null ? null : new Fact<>(e, now);
    }

    /** Records a generator hologram seen, without a position (kept for callers that only have the reading). */
    public void setHologram(BedwarsTexts.Hologram h, long now) {
        if (h != null) holograms.put(h.type(), new Fact<>(h, now));
    }

    /** Records a generator hologram seen in the world at {@code pos}; one entry per generator position and type. */
    public void seeGenerator(BedwarsTexts.Hologram h, BlockPos pos, long now) {
        if (h == null) return;
        holograms.put(h.type(), new Fact<>(h, now));
        if (pos == null) return;
        String key = generatorKey(h.type(), pos);
        GeneratorIntel g = generators.get(key);
        if (g == null) {
            g = new GeneratorIntel(h.type(), pos);
            generators.put(key, g);
        }
        // Generator tiers only rise during a match; keep a higher tier read from chat when an old hologram lags.
        g.tier = Math.max(g.tier, h.tier());
        g.seconds = h.seconds();
        g.seenAt = now;
    }

    private static String generatorKey(String type, BlockPos pos) {
        return type + "|" + pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    /** Forgets everything: a new world or server means a new match. */
    public void reset() {
        teams.clear();
        players.clear();
        events.clear();
        nextEvent = null;
        holograms.clear();
        generators.clear();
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
        List<Timed> timed = recentEvents(n);
        List<BedwarsTexts.Event> out = new ArrayList<>(timed.size());
        for (Timed te : timed) out.add(te.event());
        return out;
    }

    /** The newest events with their arrival times, oldest first: at most {@code n}. */
    public List<Timed> recentEvents(int n) {
        List<Timed> all = new ArrayList<>(events);
        int from = Math.max(0, all.size() - Math.max(0, n));
        return new ArrayList<>(all.subList(from, all.size()));
    }

    /** The times of the recent events, oldest first, matching {@link #recent(int)}. */
    public List<Long> recentTimes() {
        List<Timed> timed = recentEvents(Integer.MAX_VALUE);
        List<Long> out = new ArrayList<>(timed.size());
        for (Timed te : timed) out.add(te.at());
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

    /**
     * Arena team size read from the largest roster seen in the tab list: 0 before any player is known, otherwise
     * 1, 2, 3 or 4. This is how solo, doubles, triples and squads are told apart without guessing from the map.
     */
    public int knownTeamSize() {
        int max = 0;
        for (TeamIntel t : teams.values()) max = Math.max(max, t.players.size());
        return Math.min(4, max);
    }

    /** Arena team size for score fractions: 1 when no roster is known yet, else 1 to 4. */
    public int teamSize() {
        return Math.max(1, knownTeamSize());
    }

    /** Every known player, grouped or not, in the order they were first seen. */
    public List<PlayerIntel> allPlayers() {
        return new ArrayList<>(players.values());
    }

    /** Players seen or named in chat whose team is not known, in the order they were first seen. */
    public List<PlayerIntel> unassignedPlayers() {
        List<PlayerIntel> out = new ArrayList<>();
        for (PlayerIntel p : players.values()) {
            if (p.team == null) out.add(p);
        }
        return out;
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

    /**
     * Drops facts older than {@code cutoff}: whole players with nothing newer, old upgrades, generators and events. A
     * final kill stays: it can't become untrue in this match.
     */
    public void prune(long cutoff) {
        events.removeIf(e -> e.at() < cutoff);
        for (TeamIntel t : teams.values()) {
            t.players.values().removeIf(p -> prunePlayer(p, cutoff));
            t.upgrades.values().removeIf(f -> f.seenAt() < cutoff);
        }
        players.values().removeIf(p -> prunePlayer(p, cutoff));
        holograms.values().removeIf(f -> f.seenAt() < cutoff);
        generators.values().removeIf(g -> g.seenAt < cutoff);
        generatorTiers.values().removeIf(f -> f.seenAt() < cutoff);
        if (nextEvent != null && nextEvent.seenAt() < cutoff) nextEvent = null;
    }

    private static boolean prunePlayer(PlayerIntel p, long cutoff) {
        if (p.gear != null && p.gear.seenAt() < cutoff) p.gear = null;
        if (p.worn != null && p.worn.seenAt() < cutoff) p.worn = null;
        if (p.pos != null && p.pos.seenAt() < cutoff) p.pos = null;
        if (p.yaw != null && p.yaw.seenAt() < cutoff) p.yaw = null;
        if (p.health != null && p.health.seenAt() < cutoff) p.health = null;
        boolean out = p.life != null && p.life.value() == PlayerIntel.Life.FINAL;
        if (p.life != null && !out && p.life.seenAt() < cutoff) p.life = null;
        if (p.listed != null && p.listed.seenAt() < cutoff) p.listed = null;
        p.seen.values().removeIf(f -> f.seenAt() < cutoff);
        p.bought.values().removeIf(f -> f.seenAt() < cutoff);
        p.collected.values().removeIf(f -> f.seenAt() < cutoff);
        p.receipts.removeIf(r -> r.at() < cutoff && !keepsForever(r.name()));
        if (p.receipts.isEmpty()) {
            // no receipts left means old totals must not reappear through the legacy fallback
            p.boughtTotals.clear();
            p.collectedTotals.clear();
        }
        return !out && p.lastSeen() < cutoff;
    }

    /** Armour and tools are kept across deaths, so their receipts stay when old loose facts are pruned. */
    private static boolean keepsForever(String name) {
        String category = ItemCatalog.category(name);
        return ItemCatalog.GEAR.equals(category) || ItemCatalog.TOOLS.equals(category);
    }

    private void finalDeath(PlayerIntel p, long now) {
        p.life = new Fact<>(PlayerIntel.Life.FINAL, now);
        p.gear = null; // what they carried is gone with them
        p.worn = null;
    }

    private PlayerIntel playerOrCreate(String name, long now) {
        PlayerIntel p = players.computeIfAbsent(key(name), k -> new PlayerIntel(name));
        p.markSeen(now);
        return p;
    }

    private TeamIntel teamOrCreate(String name) {
        String k = key(name);
        TeamIntel t = teams.get(k);
        if (t == null) {
            t = new TeamIntel(name);
            t.color = TeamColors.of(name);
            teams.put(k, t);
        }
        return t;
    }

    private void putInTeam(PlayerIntel p, String teamName) {
        if (teamName == null || teamName.isEmpty()) return;
        TeamIntel t = teamOrCreate(teamName);
        if (p.team == null || !p.team.equalsIgnoreCase(t.name)) {
            TeamIntel old = p.team == null ? null : team(p.team);
            if (old != null) old.players.remove(p.name, p);
            t.players.put(p.name, p);
        }
        p.team = t.name;
    }

    private static String key(String name) {
        return name.trim().toLowerCase(Locale.ROOT);
    }
}
