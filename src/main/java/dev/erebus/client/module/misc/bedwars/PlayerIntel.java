package dev.erebus.client.module.misc.bedwars;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.world.phys.Vec3;

/**
 * What the client has seen of one player: their team, exact worn and held items, gear summary, last position and
 * facing, health, whether they are alive or only listed in the tab list, and their match record. Purchases, pickups
 * and every item seen in their hands or armour are kept with the time each was seen. Nothing is cleared just because
 * the player leaves view; a final death clears what they carried.
 */
public final class PlayerIntel {
    public enum Life { ALIVE, DEAD, RESPAWNING, FINAL }

    public final String name;
    /** The team's name as the sidebar wrote it, or null when unknown. */
    public String team;
    public Fact<GearReader.Gear> gear;
    /** The exact armour and held item ids from the last time they were in view. */
    public Fact<GearReader.Seen> worn;
    public Fact<Vec3> pos;
    public Fact<Float> yaw;
    public Fact<Float> health;
    public Fact<Life> life;
    /** Whether the player is in the tab list, and when that was last checked. */
    public Fact<Boolean> listed;
    public int kills;
    public int finals;
    public int deaths;
    public int bedBreaks;
    public int trapsTriggered;
    public String lastDeathCause;
    public long lastDeathAt;
    /** Purchases read from chat for this player, keyed by item or upgrade name. */
    public final Map<String, Fact<String>> bought = new LinkedHashMap<>();
    /** Pickups read from chat for this player, keyed by what was collected. */
    public final Map<String, Fact<String>> collected = new LinkedHashMap<>();
    /** Every item seen in their hands or armour, keyed by its readable name. */
    public final Map<String, Fact<String>> seen = new LinkedHashMap<>();

    public PlayerIntel(String name) {
        this.name = name;
    }

    /** Whether any fact of this player (presence, gear, purchase, pickup or seen item) is fresh. */
    public boolean knownWithin(long now, long windowMillis) {
        return (gear != null && gear.fresh(now, windowMillis)) || (pos != null && pos.fresh(now, windowMillis))
                || (health != null && health.fresh(now, windowMillis))
                || (life != null && life.fresh(now, windowMillis))
                || (listed != null && listed.fresh(now, windowMillis))
                || (worn != null && worn.fresh(now, windowMillis))
                || newest(seen, now, windowMillis) || newest(bought, now, windowMillis)
                || newest(collected, now, windowMillis);
    }

    private static boolean newest(Map<String, Fact<String>> facts, long now, long windowMillis) {
        for (Fact<String> f : facts.values()) {
            if (f.fresh(now, windowMillis)) return true;
        }
        return false;
    }

    /** The newest time any fact of this player was seen, or 0 when none was. */
    public long lastSeen() {
        long t = 0;
        if (gear != null) t = Math.max(t, gear.seenAt());
        if (worn != null) t = Math.max(t, worn.seenAt());
        if (pos != null) t = Math.max(t, pos.seenAt());
        if (health != null) t = Math.max(t, health.seenAt());
        if (life != null) t = Math.max(t, life.seenAt());
        if (listed != null) t = Math.max(t, listed.seenAt());
        for (Fact<String> f : seen.values()) t = Math.max(t, f.seenAt());
        for (Fact<String> f : bought.values()) t = Math.max(t, f.seenAt());
        for (Fact<String> f : collected.values()) t = Math.max(t, f.seenAt());
        return t;
    }
}
