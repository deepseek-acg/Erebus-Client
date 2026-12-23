package dev.erebus.client.hud.elements;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The module list keeps its order while the text next to the names changes. */
class ModuleListOrderTest {
    private record Line(String name, String suffix) {
        /** Every letter counts as one. */
        int nameWidth() {
            return name.length();
        }
    }

    private static List<String> sorted(boolean byWidth, Line... lines) {
        return List.of(lines).stream().sorted(ModuleListOrder.of(byWidth, Line::nameWidth, Line::name))
                .map(Line::name).toList();
    }

    @Test
    void aSuffixNeverMovesALine() {
        List<String> before = sorted(true, new Line("Silent Aura", null), new Line("Auto Totem", "3/5"),
                new Line("W Tap", null));
        List<String> after = sorted(true, new Line("Silent Aura", null), new Line("Auto Totem", null),
                new Line("W Tap", "SomeLongPlayerName 12.4m"));
        assertEquals(List.of("Silent Aura", "Auto Totem", "W Tap"), before);
        assertEquals(before, after);
    }

    @Test
    void namesOfTheSameWidthGoByTheAlphabet() {
        // turning a module off and on again must not swap it with another of the same width
        assertEquals(List.of("Alpha", "Bravo"), sorted(true, new Line("Bravo", null), new Line("Alpha", null)));
        assertEquals(List.of("Alpha", "Bravo"), sorted(true, new Line("Alpha", null), new Line("Bravo", null)));
    }

    @Test
    void alphabeticalIgnoresWidthAndCase() {
        assertEquals(List.of("auto Totem", "Silent Aura", "W Tap"), sorted(false, new Line("W Tap", null),
                new Line("Silent Aura", null), new Line("auto Totem", null)));
    }
}
