package dev.erebus.client.hud;

import dev.erebus.client.gui.Ui;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An element that throws while being measured or drawn is taken out of the frame, instead of taking the frame (and the
 * client) down with it. This is the safety net that followed the Hunger element's crash on the first HUD frame in a
 * world: the crash itself is fixed, but no single card should ever be able to close the game again.
 *
 * <p>A test element can throw from {@code measure} without any {@link Ui}, and from {@code draw} with a plain
 * {@code new Ui()} (nothing here touches the graphics, so no client is needed).
 */
class HudElementGuardTest {
    /** Counts how often it was measured, and always blows up. */
    private static final class ThrowingMeasure extends HudElement {
        int measured;

        ThrowingMeasure() {
            super("guard-test-measure", "Throwing measure", "test element", true, HAnchor.LEFT, VAnchor.TOP, 0, 0);
        }

        @Override
        protected int[] measure(Ui ui, boolean preview) {
            measured++;
            throw new IllegalStateException("boom in measure");
        }

        @Override
        protected void draw(Ui ui, int x, int y, boolean preview) {
        }
    }

    /** Lays out fine, then blows up halfway through drawing, after tinting everything after it. */
    private static final class ThrowingDraw extends HudElement {
        int drawn;

        ThrowingDraw() {
            super("guard-test-draw", "Throwing draw", "test element", true, HAnchor.LEFT, VAnchor.TOP, 0, 0);
        }

        @Override
        protected int[] measure(Ui ui, boolean preview) {
            return new int[]{40, 12};
        }

        @Override
        protected void draw(Ui ui, int x, int y, boolean preview) {
            drawn++;
            ui.alpha = 0.1f;
            throw new IllegalStateException("boom in draw");
        }
    }

    /** An element that works, to show the guard leaves healthy elements alone. */
    private static final class Quiet extends HudElement {
        Quiet() {
            super("guard-test-quiet", "Quiet", "test element", true, HAnchor.LEFT, VAnchor.TOP, 3, 4);
        }

        @Override
        protected int[] measure(Ui ui, boolean preview) {
            return new int[]{40, 12};
        }

        @Override
        protected void draw(Ui ui, int x, int y, boolean preview) {
        }
    }

    @Test
    void aThrowingElementIsTakenOutOfTheFrameInsteadOfThrowing() {
        ThrowingMeasure e = new ThrowingMeasure();
        assertDoesNotThrow(() -> e.layout(null, 320, 240, false));
        assertTrue(e.isBroken());
        assertEquals(0, e.width, "a failed element takes no space, so nothing else moves for it");
        assertEquals(0, e.height);
    }

    @Test
    void aTakenOutElementIsNotMeasuredAgain() {
        ThrowingMeasure e = new ThrowingMeasure();
        e.layout(null, 320, 240, false);
        e.layout(null, 320, 240, false);
        assertEquals(1, e.measured, "it is skipped, not retried every frame");
    }

    /** The HUD page's switch is the way back, without restarting the game. */
    @Test
    void turningItBackOnGivesItAnotherTry() {
        ThrowingMeasure e = new ThrowingMeasure();
        e.layout(null, 320, 240, false);
        e.setEnabled(true);
        assertFalse(e.isBroken());
        e.layout(null, 320, 240, false);
        assertEquals(2, e.measured);
    }

    /** A throw halfway through a draw leaves the rest of the HUD as it was: not tinted, not drawn again. */
    @Test
    void aThrowingDrawIsCaughtAndHandsTheFrameBackIntact() {
        Ui ui = new Ui();
        ui.alpha = 0.42f;
        ThrowingDraw e = new ThrowingDraw();
        e.layout(ui, 320, 240, false);
        assertDoesNotThrow(() -> e.render(ui, false));
        assertTrue(e.isBroken());
        assertEquals(0.42f, ui.alpha, 0f, "the tint the element set before throwing is undone");
        e.render(ui, false);
        assertEquals(1, e.drawn, "a hidden element draws nothing more");
    }

    @Test
    void aHealthyElementIsLaidOutNormally() {
        Quiet e = new Quiet();
        e.layout(null, 320, 240, false);
        assertFalse(e.isBroken());
        assertEquals(40, e.width);
        assertEquals(12, e.height);
        assertEquals(3, e.x);
        assertEquals(4, e.y);
    }
}
