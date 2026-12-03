package dev.erebus.client.module.combat.crystal;
public record Rating(@org.jetbrains.annotations.Nullable Spot spot, Reject reject) { public boolean ok() { return spot != null && reject == Reject.NONE; } }
