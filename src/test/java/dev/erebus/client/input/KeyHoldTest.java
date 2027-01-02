package dev.erebus.client.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.ToggleKeyMapping;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeyHoldTest {
    private boolean toggle;
    private final KeyMapping key = new ToggleKeyMapping("erebus.test.sneak", InputConstants.Type.KEYBOARD, 340,
            KeyMapping.Category.MOVEMENT, () -> toggle, true);
    private final List<Boolean> told = new ArrayList<>();
    private final KeyHold hold = new KeyHold((key, down) -> told.add(down));

    @Test
    void aHeldKeyGoesBackToTheFinger() {
        hold.set(key, toggle, true);
        assertTrue(key.isDown());
        hold.handBack(key, toggle, false);
        assertFalse(key.isDown());
        hold.set(key, toggle, false);
        hold.handBack(key, toggle, true); // still pressed for real
        assertTrue(key.isDown());
    }

    /** The key's own setDown stays silent then, and the bot's feet would never know that a module wants the key. */
    @Test
    void settingAKeyToWhatItAlreadyIsIsStillTold() {
        hold.set(key, toggle, true);
        hold.set(key, toggle, true);
        hold.set(key, toggle, false);
        hold.set(key, toggle, false);
        assertEquals(List.of(true, true, false, false), told);
    }

    @Test
    void handingBackIsNotTold() {
        hold.set(key, toggle, true);
        told.clear();
        hold.handBack(key, toggle, true);
        hold.handBack(key, toggle, false);
        assertEquals(List.of(), told);
    }

    @Test
    void aToggledKeyIsReallyLetGo() {
        toggle = true;
        hold.set(key, toggle, true);
        assertTrue(key.isDown());
        hold.set(key, toggle, true); // asked for again every tick: must not flip
        assertTrue(key.isDown());
        hold.handBack(key, toggle, false);
        assertFalse(key.isDown());
    }

    @Test
    void aToggleThePlayerSwitchedOnStaysOn() {
        toggle = true;
        key.setDown(true); // the player's own press
        hold.set(key, toggle, true);
        hold.set(key, toggle, false);
        assertFalse(key.isDown());
        hold.handBack(key, toggle, false); // no finger on it, yet it was on
        assertTrue(key.isDown());
    }

    @Test
    void whatThePlayerWantsIsReadThroughAModulesHold() {
        toggle = true;
        assertFalse(hold.wanted(key, toggle, false));
        hold.set(key, toggle, true);
        assertFalse(hold.wanted(key, toggle, true));
        hold.set(key, toggle, false); // back where it was: the memory ends with it
        key.setDown(true);
        assertTrue(hold.wanted(key, toggle, false));
        toggle = false;
        assertTrue(hold.wanted(key, toggle, true));
        assertFalse(hold.wanted(key, toggle, false));
    }
}
