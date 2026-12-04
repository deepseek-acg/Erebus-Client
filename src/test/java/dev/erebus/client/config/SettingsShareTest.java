package dev.erebus.client.config;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: reading a share's text, and telling whether it would change anything. */
class SettingsShareTest {
    @Test
    void readsAShare() {
        SettingsShare.Share s = SettingsShare.read("{\"erebus\":\"settings\",\"version\":1,\"from\":\"0.9.9\","
                + "\"parts\":{\"theme\":{\"base\":\"void\"},\"hud\":{\"elements\":{}}}}", "test");
        assertNull(s.problem);
        assertEquals("0.9.9", s.from);
        assertFalse(s.backup);
        assertTrue(s.has(SettingsShare.Part.THEME));
        assertTrue(s.has(SettingsShare.Part.HUD));
        assertFalse(s.has(SettingsShare.Part.MODULES));
        assertEquals(2, s.present().size());
    }

    @Test
    void refusesWhatIsntAShare() {
        assertNotNull(SettingsShare.read("", "t").problem);
        assertNotNull(SettingsShare.read("hello there", "t").problem);
        assertNotNull(SettingsShare.read("[1, 2]", "t").problem);
        assertNotNull(SettingsShare.read("{\"erebus\":\"settings\",\"parts\":{}}", "t").problem); // nothing in it
        assertNotNull(SettingsShare.read("{\"erebus\":\"settings\",\"parts\":{\"theme\":3}}", "t").problem);
        // a macro export is pointed at the Macro Editor
        assertTrue(SettingsShare.read("{\"erebus\":\"macro\",\"version\":2,\"macro\":{}}", "t").problem.contains("Macro Editor"));
        assertNotNull(SettingsShare.read("{".repeat(10) + "x".repeat(SettingsShare.MAX_CHARS), "t").problem); // too big
    }

    @Test
    void readsABackup() {
        SettingsShare.Share s = SettingsShare.read("{\"erebus\":\"settings\",\"backup\":true,\"parts\":{\"macros\":{\"macros\":[]}}}", "b");
        assertNull(s.problem);
        assertTrue(s.backup);
    }

    @Test
    void onlyWhatTheShareHoldsCountsAsADifference() {
        var mine = JsonParser.parseString("{\"enabled\":true,\"settings\":{\"range\":4.0,\"new\":true}}");
        // an older share without the newer setting, and 4 written as 4: no change
        assertFalse(SettingsShare.differs(JsonParser.parseString("{\"enabled\":true,\"settings\":{\"range\":4}}"), mine));
        assertTrue(SettingsShare.differs(JsonParser.parseString("{\"settings\":{\"range\":4.5}}"), mine));
        assertTrue(SettingsShare.differs(JsonParser.parseString("{\"enabled\":false}"), mine));
        assertTrue(SettingsShare.differs(JsonParser.parseString("{\"settings\":{\"gone\":1}}"), mine));
        assertTrue(SettingsShare.differs(JsonParser.parseString("{}"), null));
    }
}
