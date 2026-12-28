package dev.erebus.client.module;

import dev.erebus.client.setting.KeybindSetting;
import org.junit.jupiter.api.Test;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/** The unknown key (-1, the unbound value) must never toggle every module that has no key set. */
class ModuleManagerTest {
    private static final class TestModule extends Module {
        int toggles;

        TestModule() {
            super("Key test", "", Category.COMBAT);
        }

        @Override
        public void toggle() {
            toggles++;
        }
    }

    @Test
    void unknownKeyTogglesNothing() {
        ModuleManager manager = new ModuleManager();
        TestModule unbound = new TestModule();
        TestModule bound = new TestModule();
        bound.keybind.set(InputConstants.KEY_F4);
        manager.register(unbound);
        manager.register(bound);

        manager.onKey(InputConstants.UNKNOWN.getValue());
        manager.onKey(KeybindSetting.NONE);
        manager.onKey(0);

        assertEquals(0, unbound.toggles);
        assertEquals(0, bound.toggles);
    }

    @Test
    void onlyTheModuleBoundToThePressedKeyToggles() {
        ModuleManager manager = new ModuleManager();
        TestModule unbound = new TestModule();
        TestModule bound = new TestModule();
        bound.keybind.set(InputConstants.KEY_F4);
        manager.register(unbound);
        manager.register(bound);

        manager.onKey(InputConstants.KEY_F1);
        assertEquals(0, unbound.toggles);
        assertEquals(0, bound.toggles);

        manager.onKey(InputConstants.KEY_F4);
        assertEquals(0, unbound.toggles);
        assertEquals(1, bound.toggles);
    }

    /** A module renamed twice, newest former name first. */
    private static final class Renamed extends Module {
        Renamed() {
            super("Auto MLG", "Saves you from falls.", Category.RENDER);
        }

        @Override
        public String[] formerNames() {
            return new String[]{"Auto Clutch", "Water Catch"};
        }
    }

    @Test
    void oldNamesStillFindARenamedModule() {
        ModuleManager manager = new ModuleManager();
        TestModule other = new TestModule();
        Renamed renamed = new Renamed();
        manager.register(other);
        manager.register(renamed);

        assertSame(renamed, manager.byName("Auto MLG"));
        assertSame(renamed, manager.byName("auto clutch"));
        assertSame(renamed, manager.byName("Water Catch"));
        assertNull(manager.byName("Clutch"));
        assertEquals(List.of(renamed), manager.search("auto clu", false));
        assertEquals(List.of(renamed), manager.search("mlg", false));
        assertEquals(List.of(), manager.search("scaffold", false));
    }
}
