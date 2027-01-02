package dev.erebus.client.module.combat.crystal;

/** Why a spot was refused or dropped; {@link #text} is the status text the module shows. */
public enum Reject {
    NONE(""), NO_TARGET("no target"), NO_BASE("no base in reach"), TOO_WEAK("too little damage"),
    SELF_DAMAGE("too much self damage"), COULD_KILL_YOU("could kill you"), VOID("knockback into the void"),
    SHIELDED("they're blocking with a shield"), BLOCKED("something's in the way"), NO_VIEW("can't aim at it"),
    OUT_OF_REACH("out of reach"), FRIEND("a friend is too close"), LOOT("it would destroy the loot");

    /** Status text, lower case. */
    public final String text;

    Reject(String text) {
        this.text = text;
    }
}
