package dev.erebus.client;

import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.ModuleCatalog;
import dev.erebus.client.module.ModuleManager;
import dev.erebus.client.module.Modules;
import dev.erebus.client.sets.ModuleSets;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Blatant section's rules: off to start with, confirmed by the player, and off again on a new server. */
class BlatantModeTest {
    private List<Module> blatant;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        BlatantMode.state().enter(new Object(), List.of()); // disarmed, as on a fresh server
        ModuleManager manager = new ModuleManager();
        Modules.registerAll(manager);
        blatant = manager.all().stream().filter(m -> m.category == Category.BLATANT).toList();
    }

    @AfterEach
    void tearDown() {
        BlatantMode.state().enter(new Object(), List.of()); // leave nothing confirmed for other tests
    }

    @Test
    void blatantModulesStartOffAndNeedConfirming() {
        assertEquals(Set.of("HardLock", "Flight", "NoFall", "Speed", "HighJump"),
                blatant.stream().map(m -> m.name).collect(Collectors.toSet()));
        for (Module m : blatant) {
            assertFalse(m.isEnabled(), m.name + " must start off");
            assertFalse(m.savedEnabled(), m.name + " must never be saved as on");
            assertFalse(ModuleSets.selectable(m), m.name + " must not be in module sets");
            assertTrue(ModuleCatalog.icon(m.name) != null, m.name + " needs its own icon");
            assertNull(ModuleCatalog.group(m.name), m.name + " is not part of a combat group");
            // a config or a set trying to turn it on without the player's confirmation leaves it off
            m.loadEnabled(true);
            assertFalse(m.isEnabled(), m.name + " must stay off when loaded from a config");
            m.setEnabled(true, false);
            assertFalse(m.isEnabled(), m.name + " must stay off when turned on silently");
            // a person pressing its switch: the warning is requested (there is no screen in a test), it stays off
            m.setEnabled(true);
            assertFalse(m.isEnabled(), m.name + " must wait for the player's confirmation");
        }
        assertFalse(BlatantMode.confirmed());
    }

    @Test
    void confirmationBelongsToOneServer() {
        Object serverA = new Object();
        assertTrue(BlatantMode.state().enter(serverA, blatant)); // first tick on server A: the section is off
        assertFalse(BlatantMode.confirmed());

        BlatantMode.state().confirm(); // the player said yes in the warning
        assertTrue(BlatantMode.confirmed());
        Module hardLock = blatant.stream().filter(m -> m.name.equals("HardLock")).findFirst().orElseThrow();
        hardLock.setEnabled(true, false); // confirmed: turning one on goes through
        assertTrue(hardLock.isEnabled());
        assertFalse(hardLock.savedEnabled(), "even while on, it is never saved as on");

        // the same server keeps the confirmation and the module
        assertFalse(BlatantMode.state().enter(serverA, blatant));
        assertTrue(BlatantMode.confirmed());
        assertTrue(hardLock.isEnabled());

        // a new server clears the confirmation and turns every Blatant module off
        assertTrue(BlatantMode.state().enter(new Object(), blatant));
        assertFalse(BlatantMode.confirmed());
        assertFalse(hardLock.isEnabled());
        // and the next one has to be confirmed again
        hardLock.setEnabled(true, false);
        assertFalse(hardLock.isEnabled());
    }

    @Test
    void pendingWarningStaysOnItsServerAndIsDroppedOnANewOne() {
        Object serverA = new Object();
        BlatantMode.state().enter(serverA, blatant);
        Module noFall = blatant.stream().filter(m -> m.name.equals("NoFall")).findFirst().orElseThrow();
        BlatantMode.state().ask(noFall, null);
        assertEquals(noFall, BlatantMode.state().waiting());
        // still server A: the pending warning is kept for the next tick to open
        assertFalse(BlatantMode.state().enter(serverA, blatant));
        assertEquals(noFall, BlatantMode.state().waiting());
        // a new server drops it
        assertTrue(BlatantMode.state().enter(new Object(), blatant));
        assertNull(BlatantMode.state().waiting());
        assertNull(BlatantMode.state().returnTo());

        BlatantMode.state().ask(noFall, null);
        BlatantMode.state().clearWaiting();
        assertNull(BlatantMode.state().waiting());
    }
}
