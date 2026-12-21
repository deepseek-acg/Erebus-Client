package dev.erebus.client.module.misc.bedwars;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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
    /** Total units picked up per clean item name (for example "Emerald" -> 4). */
    public final Map<String, Integer> collectedTotals = new LinkedHashMap<>();
    /** How many times each item or upgrade was bought. */
    public final Map<String, Integer> boughtTotals = new LinkedHashMap<>();
    /**
     * Every purchase and pickup in arrival order: clean name, units received and when. The inventory guess compares
     * these with what the player used and lost; a death drops every loose receipt before it.
     */
    public final List<Receipt> receipts = new ArrayList<>();

    /** One purchase or pickup event: clean item name, how many units arrived, whether it was bought, and when. */
    public record Receipt(String name, int units, boolean bought, long at) {
    }
    /** How this player got their kills: cause -> count (killed, fireball, knock, shot...). */
    public final Map<String, Integer> killCauses = new LinkedHashMap<>();
    /** How this player died: cause -> count (void, fireball, killed...). */
    public final Map<String, Integer> deathCauses = new LinkedHashMap<>();
    /** First time any fact of this player arrived; used for survival and rates. */
    public long firstSeenAt;
    /** Horizontal distance walked or bridged in blocks, and the parts spent sprinting or crouching. */
    public double walkDistance;
    public double sprintDistance;
    public double sneakDistance;
    public long sprintMillis;
    public long sneakMillis;
    /** Crouch-moving speed samples: count, sum of speeds and best speed in blocks per second. */
    public int bridgeSamples;
    public double bridgeSpeedSum;
    public double bestBridgeSpeed;
    /** Bounding box of every position seen, for how far this player roams. */
    public double roamMinX = Double.NaN;
    public double roamMaxX = Double.NaN;
    public double roamMinZ = Double.NaN;
    public double roamMaxZ = Double.NaN;
    public int posSamples;
    public int nearBaseSamples;
    /** Health seen in the world: sum, count and lowest, for pressure and survival estimates. */
    public float healthSum;
    public int healthSamples;
    public float lowestHealth = 20f;
    public long lastKillAt;

    public PlayerIntel(String name) {
        this.name = name;
    }

    /** Records one purchase or pickup for the inventory guess, keeping the receipt list bounded. */
    public void addReceipt(String name, int units, boolean bought, long now) {
        if (name == null || name.isEmpty() || units <= 0) return;
        receipts.add(new Receipt(name, units, bought, now));
        if (receipts.size() > 512) receipts.remove(0);
    }

    /** Notes the first time this player was observed; later timestamps never move it forward. */
    public void markSeen(long now) {
        if (firstSeenAt == 0) firstSeenAt = now;
    }

    /**
     * Adds one movement sample between two world sightings. Teleports, pearls, fireballs and gaps over 2.5 s are
     * ignored, so a burst of speed from a teleport never reads as fast bridging. Crouch-moving samples feed the
     * bridge speed estimate; walking while crouched is how BedWars players bridge.
     */
    public void observeMovement(Vec3 from, long fromAt, Vec3 to, long now, boolean crouching, boolean sprinting) {
        if (from == null || to == null || fromAt <= 0) return;
        long dt = now - fromAt;
        if (dt <= 0 || dt > 2500) return;
        double dx = to.x - from.x;
        double dz = to.z - from.z;
        double dy = to.y - from.y;
        double dist = Math.hypot(dx, dz);
        double sec = dt / 1000.0;
        if (dist > 20 || Math.abs(dy) > 4 || dist / sec > 20) return;
        walkDistance += dist;
        if (crouching) {
            sneakDistance += dist;
            sneakMillis += dt;
            if (dist >= 0.25) {
                double speed = dist / sec;
                bridgeSamples++;
                bridgeSpeedSum += speed;
                bestBridgeSpeed = Math.max(bestBridgeSpeed, speed);
            }
        }
        if (sprinting) {
            sprintDistance += dist;
            sprintMillis += dt;
        }
    }

    /** Diagonal size of the box of all positions seen, in blocks. */
    public double roamSpan() {
        if (Double.isNaN(roamMinX)) return 0;
        return Math.hypot(roamMaxX - roamMinX, roamMaxZ - roamMinZ);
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
