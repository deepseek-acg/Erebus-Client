package dev.erebus.client.module.combat.backtrack;

/**
 * Read access to the interpolation ticks an entity has left before its next tick. Implemented on the game's
 * {@code InterpolationHandler} by {@code InterpolationHandlerMixin}; Backtrack copies the count when a hold starts so
 * its real-position mirror lines up with the client's interpolation.
 */
public interface InterpolationSteps {
    /** Ticks left before the next interpolation step; zero when no interpolation is active. */
    int erebus$remainingSteps();
}
