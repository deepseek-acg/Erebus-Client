package dev.erebus.client.module;

import dev.erebus.client.setting.Setting;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every module can be built, so each name it gives Advanced mode is one of its settings (see Module#advanced). */
class AdvancedModeTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void everyModuleBuilds() {
        ModuleManager manager = new ModuleManager();
        Modules.registerAll(manager);
        int minor = 0;
        for (Module m : manager.all()) {
            for (Setting<?> s : m.settings()) {
                if (s.isAdvanced()) minor++;
            }
        }
        assertTrue(minor > 0);
    }
}
