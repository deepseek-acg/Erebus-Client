package dev.erebus.client.module.misc.bedwars;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;

/**
 * What the client has seen of one team: its colour and letter, bed state and position, the measured bed defence, who
 * broke the bed and when, its upgrades, and its players by name. Facts keep the time they were last seen; an unknown
 * fact is null, never a guess.
 */
public final class TeamIntel {
    public final String name;
    public String letter = "";
    /** The team's colour as 0xRRGGBB, or 0 when not seen yet. */
    public int color;
    public boolean yours;
    public Fact<BedwarsTexts.Status> bed;
    public int playersLeft = -1;
    /** When the sidebar last gave the exact players-left count, or 0 when the count is not exact. */
    public long playersLeftAt;
    public Fact<BlockPos> bedPos;
    public Fact<BedDefence.Layers> defence;
    /** The mining ticks on the quickest way through the cover ({@link BedPath}). */
    public Fact<Integer> breakTicks;
    public String brokenBy;
    public long brokenAt;
    /** Upgrades seen bought for this team, one entry each at its highest level: name to the fact of its name. */
    public final Map<String, Fact<String>> upgrades = new LinkedHashMap<>();
    /** The team's known players by name, in the order they were first seen. */
    public final Map<String, PlayerIntel> players = new LinkedHashMap<>();

    public TeamIntel(String name) {
        this.name = name;
    }

    /**
     * Records an upgrade the team has. Chat and enchanted gear tell of the same one in different words and once per
     * level, so it takes the place of a lower level, and a level already known is only seen again.
     */
    public void addUpgrade(String upgrade, long now) {
        ItemCatalog.TeamUpgrade added = ItemCatalog.teamUpgrade(upgrade);
        for (String had : List.copyOf(upgrades.keySet())) {
            ItemCatalog.TeamUpgrade old = ItemCatalog.teamUpgrade(had);
            if (!old.family().equals(added.family())) continue;
            if (old.level() >= added.level()) {
                upgrades.put(had, new Fact<>(had, now));
                return;
            }
            upgrades.remove(had);
        }
        upgrades.put(upgrade, new Fact<>(upgrade, now));
    }

    /** Whether the bed stands: a BED line was seen. */
    public boolean bedAlive() {
        return bed != null && bed.value() == BedwarsTexts.Status.BED;
    }

    /** Whether the bed is known to be gone (broken or the team eliminated). */
    public boolean bedGone() {
        return bed != null && bed.value() != BedwarsTexts.Status.BED;
    }
}
