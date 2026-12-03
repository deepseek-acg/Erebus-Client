package dev.erebus.client.module.combat.crystal;

/**
 * One expected blast on one body.
 *
 * @param damage health + absorption removed
 * @param f      after difficulty and shield, before the hurt window and armour: what the server's window compares
 * @param fresh  the click lands outside the hurt window
 * @param lethal damage ≥ health + absorption
 * @param pops   lethal, and a totem in hand
 * @param kills  lethal, and no totem
 */
public record Blast(float damage, float f, boolean fresh, boolean lethal, boolean pops, boolean kills) {
}
