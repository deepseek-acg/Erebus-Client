package dev.erebus.client.module.combat.crystal;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * One blast a player could do to another ({@link ThreatSearch}).
 *
 * @param kind   what it would be
 * @param block  the block the crystal stands on, or the anchor's own; placed already or not
 * @param center where it goes off
 * @param damage what a fresh, unshielded hit would take from the victim, in half hearts
 */
public record Threat(Kind kind, BlockPos block, Vec3 center, float damage) {
    /** What is there already, which decides how many clicks the blast is away. */
    public enum Kind {
        /** A crystal that stands: hit it. */
        STANDING(1),
        /** Obsidian or bedrock: a crystal, then hit it. */
        CRYSTAL(2),
        /** Room for obsidian: that, a crystal, then hit it. */
        OBSIDIAN(3),
        /** A charged anchor: set it off. */
        CHARGED(1),
        /** An anchor without a charge: glowstone, then set it off. */
        EMPTY_ANCHOR(2),
        /** Room for an anchor: that, glowstone, then set it off. */
        ANCHOR(3);

        private final int clicks;

        Kind(int clicks) {
            this.clicks = clicks;
        }

        /** The clicks it takes until it goes off. */
        public int clicks() {
            return clicks;
        }
    }
}
