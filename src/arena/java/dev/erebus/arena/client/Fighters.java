package dev.erebus.arena.client;

import dev.erebus.client.bot.Footwork;

/** The fighters by the names {@code tools/arena/run.sh} takes. */
final class Fighters {
    private Fighters() {
    }

    static Fighter byName(String name) {
        return switch (name) {
            case "still" -> new StandStill();
            case "walk" -> new WalkAtThem();
            case "anchor" -> new AnchorFirst();
            case "feet" -> new OwnFeet(name, Footwork.Weights.ALL);
            case "feet-timing" -> new OwnFeet(name, Footwork.Weights.TIMING);
            case "feet-dodge" -> new OwnFeet(name, Footwork.Weights.DODGE);
            default -> throw new IllegalArgumentException("no fighter called " + name);
        };
    }
}
