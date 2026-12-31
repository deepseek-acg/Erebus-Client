package dev.erebus.arena.client;

/** The fighters by the names {@code tools/arena/run.sh} takes. */
final class Fighters {
    private Fighters() {
    }

    static Fighter byName(String name) {
        return switch (name) {
            case "still" -> new StandStill();
            case "walk" -> new WalkAtThem();
            default -> throw new IllegalArgumentException("no fighter called " + name);
        };
    }
}
