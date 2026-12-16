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
