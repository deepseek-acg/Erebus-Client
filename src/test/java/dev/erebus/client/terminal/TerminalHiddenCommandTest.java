package dev.erebus.client.terminal;

import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.ModuleManager;
import dev.erebus.client.module.combat.Backtrack;
import dev.erebus.client.module.combat.BlockHit;
import dev.erebus.client.module.combat.FakeLag;
import dev.erebus.client.module.combat.HitFlick;
import dev.erebus.client.module.combat.KnockbackDelay;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The unlock command runs by name but is left out of help, completion and spelling hints. */
class TerminalHiddenCommandTest {
    private static final String NOTICE = "These could be used to bypass anticheat, which we do not condone. "
            + "Use responsibly. Either that or you're a developer, in which case carry on.";

    @Test
    void hiddenCommandIsRunnableButNotCompleted() {
        Command c = Terminal.command("unlock");
        assertNotNull(c);
        assertTrue(c.hidden);
        assertNull(Terminal.command("backtrack"));
        assertEquals(List.of(), Terminal.complete("unl"));
        assertEquals(List.of(), Terminal.complete("backtr"));
        assertEquals(NOTICE, Commands.UNLOCK_MESSAGE);
    }

    @Test
    void unlockUnlocksHiddenModulesForTheSession() {
        ModuleManager manager = new ModuleManager();
        HiddenModule hidden = new HiddenModule();
        manager.register(hidden);
        assertFalse(hidden.isAvailable());
        assertTrue(manager.all().isEmpty());

        manager.unlockAll();

        assertTrue(hidden.isAvailable());
        assertEquals(1, manager.all().size());
    }

    @Test
    void packetModulesAreHiddenUntilUnlocked() {
        ModuleManager manager = new ModuleManager();
        manager.register(new Backtrack());
        manager.register(new FakeLag());
        manager.register(new BlockHit());
        manager.register(new HitFlick());
        manager.register(new KnockbackDelay());
        assertTrue(manager.all().isEmpty());
        assertTrue(manager.search("FakeLag", false).isEmpty());

        manager.unlockAll();

        assertEquals(5, manager.all().size());
        assertEquals(1, manager.search("FakeLag", false).size());
    }

    @Test
    void oldCommandAndNearMissesDoNotSuggestTheHiddenCommand() {
        Terminal.clear();
        Terminal.run("backtrack");
        String old = Terminal.lines().stream().map(Terminal.Line::text).reduce("", (a, b) -> a + "\n" + b);
        assertTrue(old.contains("Unknown command: backtrack."));

        Terminal.clear();
        Terminal.run("unlok");
        String typo = Terminal.lines().stream().map(Terminal.Line::text).reduce("", (a, b) -> a + "\n" + b);
        assertTrue(typo.contains("Unknown command: unlok."));
        assertFalse(typo.contains("unlock"));
    }

    /** Everything on the screen after running {@code input} on an empty one. */
    private static List<String> shown(String input) {
        Terminal.clear();
        Terminal.run(input);
        return Terminal.lines().stream().map(Terminal.Line::text).toList();
    }

    @ParameterizedTest
    @ValueSource(strings = {"unlock\u00a0open says me", "unlock\topen says me", "\u00a0unlock\u202f open says me"})
    void anyWhiteSpaceEndsTheName(String input) {
        EasterEggs.unlocked();
        assertEquals(List.of("> unlock " + Terminal.MASK, EasterEggs.REFUSED), shown(input));
        assertFalse(Terminal.history().stream().anyMatch(l -> l.contains("says me")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"unlokc", "UNLOK", "/unlock", ".-:unlock", "/Unlokc", "unlock:"})
    void aMistypedNameHidesWhatFollowsIt(String typed) {
        for (String space : new String[]{" ", "\u00a0"}) {
            List<String> lines = shown(typed + space + "open says me");
            assertEquals(List.of("> " + typed + " " + Terminal.MASK,
                    "Unknown command: " + typed + ". Type help for the list."), lines);
        }
        assertFalse(Terminal.history().stream().anyMatch(l -> l.contains("says me")));
    }

    @Test
    void aSignStandingAloneInFrontHidesItToo() {
        assertEquals("> / unlock " + Terminal.MASK, shown("/ unlock open says me").get(0));
        assertFalse(Terminal.history().stream().anyMatch(l -> l.contains("says me")));
    }

    @Test
    void aMistypedNameAloneAndOtherWordsAreShownAndKept() {
        for (String line : List.of("/unlock", "unlokc", "/toggle auto totem", "nothing like it", "open sesame")) {
            assertEquals("> " + line, shown(line).get(0));
            assertEquals(line, Terminal.history().get(Terminal.history().size() - 1));
        }
        assertEquals("Unknown command: /unlock. Type help for the list.", shown("/unlock").get(1));
    }

    private static final class HiddenModule extends Module {
        HiddenModule() {
            super("Hidden test", "", Category.COMBAT);
            hide();
        }
    }

    @Test
    void helpDoesNotListOrExplainTheHiddenCommand() {
        Terminal.clear();
        Terminal.run("help");
        for (Terminal.Line line : Terminal.lines()) {
            assertFalse(line.text().contains("unlock"), line.text());
        }

        Terminal.clear();
        Terminal.run("help unlock");
        String output = Terminal.lines().stream().map(Terminal.Line::text).reduce("", (a, b) -> a + "\n" + b);
        assertTrue(output.contains("No command named \"unlock\"."));
        assertFalse(output.contains("Usage:"));
    }
}
