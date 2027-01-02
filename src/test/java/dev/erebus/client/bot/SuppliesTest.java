package dev.erebus.client.bot;

import dev.erebus.client.bot.Supplies.Stack;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: what somebody carries, counted for the bot. */
class SuppliesTest {
    private static final Stack TOTEM = new Stack("minecraft:totem_of_undying", 1);
    private static final Stack NOTHING = new Stack("minecraft:air", 0);

    private static Stack of(String item, int count) {
        return new Stack("minecraft:" + item, count);
    }

    @Test
    void totemsAreCountedByPlace() {
        Supplies s = Supplies.of(List.of(TOTEM, of("end_crystal", 1), TOTEM), List.of(TOTEM, TOTEM, TOTEM), TOTEM);
        assertTrue(s.offhandTotem());
        assertEquals(2, s.hotbarTotems());
        assertEquals(6, s.totems());
    }

    @Test
    void anEmptyOffhandIsNoTotem() {
        Supplies s = Supplies.of(List.of(TOTEM), List.of(), NOTHING);
        assertFalse(s.offhandTotem());
        assertEquals(1, s.totems());
    }

    @Test
    void bothKindsOfGoldenAppleCount() {
        assertEquals(7, Supplies.of(List.of(of("golden_apple", 5)), List.of(of("enchanted_golden_apple", 2)), NOTHING)
                .apples());
    }

    @Test
    void stacksAddUp() {
        Supplies s = Supplies.of(List.of(of("end_crystal", 64), of("obsidian", 30), of("respawn_anchor", 3),
                of("glowstone", 9), of("ender_pearl", 16)), List.of(of("end_crystal", 64)), of("end_crystal", 12));
        assertEquals(new Supplies(false, 0, 0, 140, 30, 3, 9, 0, 16), s);
    }
}
