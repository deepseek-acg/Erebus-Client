package dev.erebus.client.module.misc.bedwars;

import java.util.LinkedHashMap;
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
    public String brokenBy;
    public long brokenAt;
    /** Upgrades seen bought for this team: name to the fact of its name. */
    public final Map<String, Fact<String>> upgrades = new LinkedHashMap<>();
    /** The team's known players by name, in the order they were first seen. */
    public final Map<String, PlayerIntel> players = new LinkedHashMap<>();

    public TeamIntel(String name) {
        this.name = name;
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
