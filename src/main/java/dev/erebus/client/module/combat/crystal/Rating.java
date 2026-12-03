package dev.erebus.client.module.combat.crystal;

/** The result of {@link SpotSearch#rate}: a spot, or the reason it was refused. */
public record Rating(@org.jetbrains.annotations.Nullable Spot spot, Reject reject) {
    /** A spot came back with no reject. */
    public boolean ok() {
        return spot != null && reject == Reject.NONE;
    }
}
