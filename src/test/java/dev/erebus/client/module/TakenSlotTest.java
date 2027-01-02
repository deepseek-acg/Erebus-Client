package dev.erebus.client.module;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A module that takes the hands from another finds that one's item in them: a crystal where the player had a sword.
 * Remembering that as the slot to go back to left the player holding the crystal. The modules need a running game to be
 * built, so this reads their sources; the rule itself is tested in {@code LentHandTest}.
 */
class TakenSlotTest {
    private static final Path MODULES = Path.of("src/main/java/dev/erebus/client/module");

    @Test
    void whoTakesTheHandsAsksForThePlayersSlot() throws IOException {
        List<String> wrong = new ArrayList<>();
        int takers = 0;
        try (Stream<Path> files = Files.walk(MODULES)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String source = Files.readString(file);
                if (!source.contains("InputLock.take(")) continue;
                takers++;
                if (source.contains("originalSlot = InputSim.selectedSlot()")) wrong.add(file.getFileName().toString());
            }
        }
        assertTrue(takers > 10, "found only " + takers + " modules that take the hands");
        assertEquals(List.of(), wrong, "use InputSim.slotToGiveBack or playerSlot");
    }
}
