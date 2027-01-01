package dev.erebus.client.setting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import dev.erebus.client.module.player.layout.Layout;
import dev.erebus.client.module.player.layout.SavedStack;
import org.junit.jupiter.api.Test;

import java.util.Map;

class LayoutSettingTest {
    private static final Layout MACE = new Layout(Map.of(0, new SavedStack("minecraft:mace", "minecraft:density 5"),
            40, new SavedStack("minecraft:totem_of_undying", "")));

    private static LayoutSetting setting() {
        return new LayoutSetting("Layout 1", "", () -> MACE);
    }

    @Test
    void startsEmptyAndSavesWhatYouHave() {
        LayoutSetting s = setting();
        assertTrue(s.get().isEmpty());
        assertTrue(s.capture());
        assertEquals(MACE, s.get());
    }

    @Test
    void withNoInventoryToReadItKeepsWhatItHas() {
        LayoutSetting s = new LayoutSetting("Layout 1", "", () -> null);
        s.set(MACE);
        assertEquals(false, s.capture());
        assertEquals(MACE, s.get());
    }

    @Test
    void isTheSameAfterARestart() {
        LayoutSetting s = setting(), loaded = setting();
        s.set(MACE);
        loaded.fromJson(s.toJson());
        assertEquals(MACE, loaded.get());
        s.reset();
        loaded.fromJson(s.toJson());
        assertTrue(loaded.get().isEmpty());
    }

    @Test
    void skipsWhatItCannotRead() {
        LayoutSetting s = setting();
        s.fromJson(JsonParser.parseString("{\"0\":{\"item\":\"minecraft:mace\"},\"99\":{\"item\":\"minecraft:dirt\"},"
                + "\"x\":{\"item\":\"minecraft:dirt\"},\"3\":7,\"4\":{\"item\":[]},\"5\":{}}"));
        assertEquals(new Layout(Map.of(0, new SavedStack("minecraft:mace", ""))), s.get());
        s.fromJson(JsonParser.parseString("[1]"));
        assertEquals(1, s.get().stacks().size());
    }
}
