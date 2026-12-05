package dev.erebus.client.terminal;

import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.setting.TextSetting;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure: the terminal's name matching, completion and setting values. */
class ParseTest {
    private static final List<String> MODULES = List.of("Auto Totem", "Auto Pot", "Auto", "Trigger Bot");

    private static Parse.Match<String> match(String input) {
        return Parse.match(input, MODULES, List::of);
    }

    @Test
    void matchesNamesWithSpaces() {
        Parse.Match<String> m = match("auto totem mode smart");
        assertEquals("Auto Totem", m.item());
        assertEquals("mode smart", m.rest());
        assertEquals("Auto", match("auto").item()); // a name that's the start of another still matches whole
        assertEquals("Auto Pot", match("AUTO POT").item());
        assertNull(match("trigger b")); // half a name isn't a match
        assertEquals("tot", match("auto tot").rest()); // ...but a whole shorter name is ("Auto", then "tot")
        assertNull(match("autototems"));
    }

    @Test
    void matchesNamesWrittenWithoutSpaces() {
        Parse.Match<String> m = match("autototem delay 80 200");
        assertEquals("Auto Totem", m.item());
        assertEquals("delay 80 200", m.rest());
        assertEquals("Trigger Bot", match("trigger_bot").item());
    }

    @Test
    void completesNamesThenWhatFollows() {
        assertEquals(List.of("Auto Totem ", "Auto Pot ", "Auto "), Parse.complete("auto", MODULES, List::of, (m, r) -> List.of()));
        assertEquals(List.of("Auto Totem"), Parse.complete("auto to", MODULES, List::of, null));
        assertEquals(List.of("Trigger Bot"), Parse.complete("triggerb", MODULES, List::of, null)); // without the space
        List<String> next = Parse.complete("Auto Totem m", MODULES, List::of,
                (m, rest) -> Parse.words(rest, List.of("mode", "delay")));
        assertEquals(List.of("Auto Totem mode"), next);
    }

    @Test
    void suggestsTheClosestName() {
        assertEquals("toggle", Parse.closest("togle", List.of("toggle", "help", "set")));
        assertEquals("set", Parse.closest("sat", List.of("toggle", "help", "set")));
        assertNull(Parse.closest("xyzzy", List.of("toggle", "help")));
    }

    @Test
    void setsSwitches() {
        BoolSetting b = new BoolSetting("Notify", false);
        assertNull(Parse.set(b, "on", s -> null));
        assertTrue(b.get());
        assertNull(Parse.set(b, "toggle", s -> null));
        assertFalse(b.get());
        assertNotNull(Parse.set(b, "maybe", s -> null));
        assertFalse(b.get());
    }

    @Test
    void setsNumbersWithinTheirEnds() {
        NumberSetting n = new NumberSetting("Keep hotbar slot", 0, 0, 9, 1);
        assertNull(Parse.set(n, "4", s -> null));
        assertEquals(4.0, n.get());
        assertNull(Parse.set(n, "12", s -> null));
        assertEquals(9.0, n.get()); // kept inside
        assertNotNull(Parse.outside(n, "12"));
        assertNull(Parse.outside(n, "3"));
        assertNotNull(Parse.set(n, "four", s -> null));
    }

    @Test
    void setsRangesWrittenAnyWay() {
        RangeSetting r = new RangeSetting("Delay", "", 60, 160, 0, 1000, 5);
        for (String typed : new String[]{"80 200", "80-200", "80..200", "80, 200", "200 80"}) {
            assertNull(Parse.set(r, typed, s -> null), typed);
            assertEquals(80.0, r.low(), typed);
            assertEquals(200.0, r.high(), typed);
        }
        assertNull(Parse.set(r, "50", s -> null)); // one number: both ends
        assertEquals(50.0, r.low());
        assertEquals(50.0, r.high());
        assertNotNull(Parse.set(r, "1 2 3", s -> null));
        assertArrayEquals(new String[]{"-5", "10"}, Parse.rangeParts("-5 - 10"));
    }

    @Test
    void setsModesByNameOrUniqueStart() {
        ModeSetting m = new ModeSetting("Mode", "", "Strict", "Strict", "Smart");
        assertNull(Parse.set(m, "smart", s -> null));
        assertEquals("Smart", m.get());
        assertNull(Parse.set(m, "STRICT", s -> null));
        assertEquals("Strict", m.get());
        assertTrue(Parse.set(m, "s", s -> null).contains("could be")); // both start with s
        assertNull(Parse.set(m, "sm", s -> null));
        assertEquals("Smart", m.get());
        assertNotNull(Parse.set(m, "lazy", s -> null));
    }

    @Test
    void setsTextAndShowsIt() {
        TextSetting t = new TextSetting("Friends", "", 64);
        assertEquals("(empty)", Parse.format(t));
        assertNull(Parse.set(t, "\"Alice, Bob\"", s -> null));
        assertEquals("Alice, Bob", t.get());
        assertEquals("\"Alice, Bob\"", Parse.format(t));
    }

    private static void assertArrayEquals(String[] want, String[] got) {
        org.junit.jupiter.api.Assertions.assertArrayEquals(want, got);
    }
}
