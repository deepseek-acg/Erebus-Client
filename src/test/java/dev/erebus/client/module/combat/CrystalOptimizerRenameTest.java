package dev.erebus.client.module.combat;

import com.google.gson.JsonObject;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Crystal optimizer was saved as Remove on hit: a config from before keeps the player's choice. */
class CrystalOptimizerRenameTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void anOldSaveKeepsItsValue() {
        JsonObject saved = new JsonObject();
        saved.addProperty("remove_on_hit", false);
        new CrystalAura().migrateSettings(saved);
        assertFalse(saved.has("remove_on_hit"));
        assertFalse(saved.get("crystal_optimizer").getAsBoolean());
    }

    @Test
    void aNewSaveIsLeftAlone() {
        JsonObject saved = new JsonObject();
        saved.addProperty("crystal_optimizer", true);
        saved.addProperty("remove_on_hit", false);
        new CrystalAura().migrateSettings(saved);
        assertTrue(saved.get("crystal_optimizer").getAsBoolean());
    }
}
