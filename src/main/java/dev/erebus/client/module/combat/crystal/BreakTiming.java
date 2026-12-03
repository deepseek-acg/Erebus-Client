package dev.erebus.client.module.combat.crystal;

/** When to click a break (absolute client tick) and the blast expected then (design §2.5). */
public record BreakTiming(int clickTick, Blast blast) {
}
