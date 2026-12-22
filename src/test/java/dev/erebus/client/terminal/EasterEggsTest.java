package dev.erebus.client.terminal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The terminal's jokes, and what a refused unlock is told. */
class EasterEggsTest {
    private static final String PIGEON = "You have failed 5 times. We will be sending a carrier pigeon in order to "
            + "revoke your right to use a keyboard :]";

    @BeforeEach
    void clean() {
        EasterEggs.unlocked();
        Terminal.clear();
    }

    /** What the terminal prints for {@code input}, without the echo of the line itself. */
    private static List<String> said(String input) {
        Terminal.clear();
        Terminal.run(input);
        return Terminal.lines().stream().skip(1).map(Terminal.Line::text).toList();
    }

    @ParameterizedTest
    @CsvSource({"Hi,wassup", "Hello,hoi", "Minecraft,minceraft", "Whoareyou,a lemon",
            "Cheat,ur already doing that bro", "Prestige,garbage"})
    void answersInAnyCase(String input, String answer) {
        assertEquals(List.of(answer), said(input));
        assertEquals(List.of(answer), said(input.toLowerCase(java.util.Locale.ROOT)));
        assertEquals(List.of(answer), said("  " + input.toUpperCase(java.util.Locale.ROOT) + " "));
    }

    @Test
    void showsStartWithoutAWord() {
        assertEquals(List.of(), said("Open   sesame"));
        assertEquals(EasterEggs.Show.SESAME, EasterEggs.show());
        assertTrue(EasterEggs.showSeconds() < 5f);
        assertEquals(List.of(), said("Erebus"));
        assertEquals(EasterEggs.Show.LOGO, EasterEggs.show());
    }

    @Test
    void onlyTheWholeLineCounts() {
        assertTrue(said("open").get(0).startsWith("Unknown command: open"));
        assertTrue(said("cheat on").get(0).startsWith("Unknown command: cheat"));
    }

    @Test
    void theyAreNotGivenAway() {
        assertEquals(List.of(), Terminal.complete("prest"));
        assertFalse(said("prestig").get(0).contains("prestige?"));
        assertFalse(String.join("\n", said("help")).contains("sesame"));
    }

    @Test
    void fifthFailedUnlockAndLaterOnesSendThePigeon() {
        assertEquals(List.of("No."), said("unlock"));
        for (int i = 2; i <= 4; i++) assertEquals(List.of("No."), said("unlock wrong " + i), "try " + i);
        assertEquals(List.of(PIGEON), said("unlock wrong"));
        assertEquals(List.of(PIGEON), said("unlock"));
        EasterEggs.unlocked();
        assertEquals(List.of("No."), said("unlock"));
    }

    @Test
    void aWrongPassphraseIsNeverEchoedOrKept() {
        Terminal.run("unlock not the one");
        assertEquals("> unlock " + Terminal.MASK, Terminal.lines().get(0).text());
        assertFalse(Terminal.history().stream().anyMatch(l -> l.contains("not the one")));
    }
}
