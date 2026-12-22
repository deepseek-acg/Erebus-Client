package dev.erebus.client.module.movement.antivoid;

import org.junit.jupiter.api.Nested;

/**
 * Every fall of {@link VoidReplayTest} with islands as thick as those of real maps. Their sides are full of block tops
 * nobody can stand on, and they stop players and pearls.
 */
class VoidReplayThickTest {
    @Nested
    class Deep12 extends VoidReplayTest {
        @Override
        int depth() {
            return 12;
        }
    }

    @Nested
    class Deep20 extends VoidReplayTest {
        @Override
        int depth() {
            return 20;
        }
    }

    @Nested
    class Deep60 extends VoidReplayTest {
        @Override
        int depth() {
            return 60;
        }
    }
}
