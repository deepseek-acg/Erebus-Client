package dev.erebus.client.module.combat.pearl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class LandingSpotTest {
    /** Block states only exist once the game is set up. */
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static String hazard(BlockState around, BlockState below) {
        return LandingSpot.hazard(List.of(around), List.of(below));
    }

    @Test
    void lavaIsNamed() {
        BlockState lava = Blocks.LAVA.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        assertEquals("lava", hazard(lava, air));
        assertEquals("lava", hazard(air, lava));
        assertEquals("lava", hazard(lava.setValue(LiquidBlock.LEVEL, 3), air));
    }

    @Test
    void aCobwebIsNamed() {
        BlockState web = Blocks.COBWEB.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        assertEquals("a cobweb", hazard(web, air));
        assertEquals("a cobweb", hazard(air, web));
    }

    @Test
    void magmaOnlyCountsBelow() {
        BlockState magma = Blocks.MAGMA_BLOCK.defaultBlockState();
        BlockState air = Blocks.AIR.defaultBlockState();
        assertNull(hazard(magma, air));
        assertEquals("magma", hazard(air, magma));
    }

    @Test
    void stoneIsFine() {
        BlockState stone = Blocks.STONE.defaultBlockState();
        assertNull(hazard(stone, stone));
    }
}
