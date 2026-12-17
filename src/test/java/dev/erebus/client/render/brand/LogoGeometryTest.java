package dev.erebus.client.render.brand;

import dev.erebus.client.render.brand.LogoGeometry.Glyph;
import dev.erebus.client.render.brand.LogoGeometry.MarkPart;
import dev.erebus.client.render.brand.LogoGeometry.Poly;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Guards the drawn logo's contract: everything fits its box, the widths agree, and no letter has lost a stroke. */
class LogoGeometryTest {
    @Test
    void markStaysInItsBoxAndHasOneEmber() {
        for (MarkPart part : LogoGeometry.MARK) {
            assertTrue(part.polys().length > 0, "mark part has no polygons");
            for (Poly poly : part.polys()) {
                assertTrue(poly.xs().length >= 3, "degenerate polygon");
                assertEquals(poly.xs().length, poly.ys().length);
                for (float x : poly.xs()) {
                    assertTrue(x >= 0f && x <= LogoGeometry.BOX, "x outside the box: " + x);
                }
                for (float y : poly.ys()) {
                    assertTrue(y >= 0f && y <= LogoGeometry.BOX, "y outside the box: " + y);
                }
            }
        }
        assertEquals(1, Arrays.stream(LogoGeometry.MARK).filter(MarkPart::pop).count(), "one ember");
        assertTrue(Arrays.stream(LogoGeometry.WORDMARK)
                        .flatMap(g -> Arrays.stream(g.polys()))
                        .anyMatch(p -> p.xs().length > 4),
                "the chamfered letters kept their extra points");
    }

    @Test
    void wordmarkWidthAgreesWithItsLetters() {
        float sum = 0f;
        for (Glyph glyph : LogoGeometry.WORDMARK) {
            sum += glyph.advance();
        }
        assertEquals(sum + LogoGeometry.TRACKING * (LogoGeometry.WORDMARK.length - 1),
                LogoGeometry.WORDMARK_WIDTH, 1e-4f);

        assertEquals(LogoGeometry.WORDMARK_WIDTH, ErebusLogo.wordmarkWidth(LogoGeometry.CAP), 1e-4f);
        assertEquals(LogoGeometry.WORDMARK_WIDTH * 1.5f,
                ErebusLogo.wordmarkWidth(LogoGeometry.CAP * 1.5f), 1e-3f);
        assertEquals(ErebusLogo.wordmarkWidth(LogoGeometry.CAP) + 2.5f * (LogoGeometry.WORDMARK.length - 1),
                ErebusLogo.wordmarkWidth(LogoGeometry.CAP, 2.5f), 1e-4f);
    }

    @Test
    void everyLetterSpansTheFullCapHeight() {
        for (int i = 0; i < LogoGeometry.WORDMARK.length; i++) {
            float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
            for (Poly poly : LogoGeometry.WORDMARK[i].polys()) {
                for (float y : poly.ys()) {
                    min = Math.min(min, y);
                    max = Math.max(max, y);
                }
            }
            assertEquals(0f, min, 1e-4f, "glyph " + i + " does not start at the cap line");
            assertEquals(LogoGeometry.CAP, max, 1e-4f, "glyph " + i + " does not reach the baseline");
        }
    }
}
