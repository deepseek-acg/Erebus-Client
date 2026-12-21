package dev.erebus.client.module.combat.crystal;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: a Thorns memory lasts 10 s, applies only to that player, and cannot be inherited by another player. */
class ThornsMemoryTest {
    @Test
    void rememberedPlayerIsActiveUntilTheMemoryExpires() {
        ThornsMemory memory = new ThornsMemory();
        UUID wearer = new UUID(0, 1);
        memory.note(wearer, 100);
        assertTrue(memory.active(wearer, 100));
        assertTrue(memory.active(wearer, 100 + ThornsMemory.MEMORY_TICKS));
        assertFalse(memory.active(wearer, 101 + ThornsMemory.MEMORY_TICKS));
        memory.expire(100 + ThornsMemory.MEMORY_TICKS);
        assertTrue(memory.active(wearer, 100 + ThornsMemory.MEMORY_TICKS));
        memory.expire(101 + ThornsMemory.MEMORY_TICKS);
        assertFalse(memory.active(wearer, 100 + ThornsMemory.MEMORY_TICKS));
    }

    @Test
    void onlyThePlayerWhoseThornsHitIsRemembered() {
        ThornsMemory memory = new ThornsMemory();
        UUID wearer = new UUID(0, 1), other = new UUID(0, 2);
        memory.note(wearer, 50);
        assertTrue(memory.active(wearer, 50));
        assertFalse(memory.active(other, 50));
        assertFalse(memory.active(null, 50));
    }

    @Test
    void clearForgetsEveryone() {
        ThornsMemory memory = new ThornsMemory();
        UUID wearer = new UUID(0, 1);
        memory.note(wearer, 50);
        memory.clear();
        assertFalse(memory.active(wearer, 50));
    }
}
