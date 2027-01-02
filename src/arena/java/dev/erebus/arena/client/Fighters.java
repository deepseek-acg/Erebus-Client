package dev.erebus.arena.client;

import dev.erebus.client.bot.Footwork;
import dev.erebus.client.bot.PearlMoves;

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
            case "pearl" -> new PearlFighter(name, new PearlMoves.Weights(true, true, true));
            case "pearl-down" -> new PearlFighter(name, new PearlMoves.Weights(true, false, false));
            case "pearl-shield" -> new PearlFighter(name, new PearlMoves.Weights(false, true, false));
            case "pearl-close" -> new PearlFighter(name, new PearlMoves.Weights(false, false, true));
            case "pearl-away" -> new PearlFighter(name, new PearlMoves.Weights(false, false, false),
                    s -> s.me().distanceTo(s.foe()) <= 4);
            case "reset" -> new ResetFighter(name);
            case "eat" -> new EatFighter();
            default -> throw new IllegalArgumentException("no fighter called " + name);
        };
    }
}
