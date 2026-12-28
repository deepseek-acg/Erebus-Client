package dev.erebus.client.module.combat;

import dev.erebus.client.setting.TextSetting;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The one list of friends made from every module's own. Names are unlike the ones other tests put on their lists. */
class FriendsTest {
    @Test
    void namesAreAddedOnceAndRemovedEverywhere() {
        TextSetting own = Friends.list(new TextSetting("Friends", "", 40));
        TextSetting module = Friends.list(new TextSetting("Ignore names", "", 256));
        module.set("FtAnna,  ftben ,");
        assertTrue(Friends.add(own, " FtCarl, ftanna"));
        assertEquals("FtCarl", own.get()); // the other one is a friend already, on the module's list
        assertFalse(Friends.add(own, "FTBEN"));
        assertFalse(Friends.add(own, " , "));
        assertTrue(Friends.all().containsAll(java.util.List.of("FtCarl", "FtAnna", "ftben")));

        own.set("FtCarl, FtAnna");
        Friends.remove("ftANNA");
        assertEquals("FtCarl", own.get());
        assertEquals("ftben", module.get());
        assertFalse(Friends.all().contains("FtAnna"));
    }

    @Test
    void aNameThatDoesNotFitIsNotCutShort() {
        TextSetting own = Friends.list(new TextSetting("Friends", "", 12));
        assertTrue(Friends.add(own, "FtDora"));
        assertFalse(Friends.add(own, "FtEmilia"));
        assertEquals("FtDora", own.get());
    }
}
