package dev.erebus.client.render.brand;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The sampling grid must reach every GUI scale Minecraft can pick, including automatic scales above 4. */
class LogoRasterScaleTest {
    @Test
    void cellsPerGuiCoversAutomaticScales() {
        assertEquals(1f, LogoRaster.cellsPerGui(0.5f));
        assertEquals(1f, LogoRaster.cellsPerGui(1f));
        assertEquals(5f, LogoRaster.cellsPerGui(5f), "automatic GUI scale 5 must stay native");
        assertEquals(8f, LogoRaster.cellsPerGui(8f));
        assertEquals(16f, LogoRaster.cellsPerGui(99f), "the cap only guards absurd inputs");
    }
}
