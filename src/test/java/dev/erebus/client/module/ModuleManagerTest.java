package dev.erebus.client.module;

import dev.erebus.client.setting.KeybindSetting;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
        bound.keybind.set(GLFW.GLFW_KEY_F4);
        manager.register(unbound);
        manager.register(bound);

        manager.onKey(GLFW.GLFW_KEY_UNKNOWN);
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
        bound.keybind.set(GLFW.GLFW_KEY_F4);
        manager.register(unbound);
        manager.register(bound);

        manager.onKey(GLFW.GLFW_KEY_F1);
        assertEquals(0, unbound.toggles);
        assertEquals(0, bound.toggles);

        manager.onKey(GLFW.GLFW_KEY_F4);
        assertEquals(0, unbound.toggles);
        assertEquals(1, bound.toggles);
    }
}
