package dev.erebus.client.module.combat.crystal;

/** What a spot starts from. */
public enum Kind {
    /** A crystal already stands on the base: break it first. */
    STANDING,
    /** An existing obsidian or bedrock block. */
    BASE,
    /** A cell that needs an obsidian block first. */
    OBSIDIAN
}
