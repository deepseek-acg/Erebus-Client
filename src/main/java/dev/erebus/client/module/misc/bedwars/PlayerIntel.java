package dev.erebus.client.module.misc.bedwars;

import net.minecraft.world.phys.Vec3;

/**
 * What the client has seen of one player: their team, gear, last position and health, whether they are alive, and
 * their kills. Every fact keeps the time it was last seen; nothing is cleared just because the player leaves view.
 */
public final class PlayerIntel {
    public enum Life { ALIVE, DEAD, RESPAWNING, FINAL }

    public final String name;
    /** The team's name as the sidebar wrote it, or null when unknown. */
    public String team;
    public Fact<GearReader.Gear> gear;
    public Fact<Vec3> pos;
    public Fact<Float> health;
    public Fact<Life> life;
    public int kills;
    public int finals;

    public PlayerIntel(String name) {
        this.name = name;
    }

    /** Whether any fact of this player was seen within {@code windowMillis} of {@code now}. */
    public boolean knownWithin(long now, long windowMillis) {
        return (gear != null && gear.fresh(now, windowMillis)) || (pos != null && pos.fresh(now, windowMillis))
                || (health != null && health.fresh(now, windowMillis))
                || (life != null && life.fresh(now, windowMillis));
    }

    /** The newest time any fact of this player was seen, or 0 when none was. */
    public long lastSeen() {
        long t = 0;
        if (gear != null) t = Math.max(t, gear.seenAt());
        if (pos != null) t = Math.max(t, pos.seenAt());
        if (health != null) t = Math.max(t, health.seenAt());
        if (life != null) t = Math.max(t, life.seenAt());
        return t;
    }
}
