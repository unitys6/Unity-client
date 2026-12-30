package unity.travel;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class CellsTest {
    @BeforeAll
    static void start() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static int of(Block block) {
        return Cells.of(block.defaultBlockState());
    }

    @Test
    void readsWhatBlocksAre() {
        assertEquals(Cells.AIR, of(Blocks.AIR));
        assertEquals(Cells.AIR, of(Blocks.CAVE_AIR));
        assertEquals(Cells.FULL, of(Blocks.STONE));
        assertEquals(Cells.FULL, of(Blocks.STONE), "the same the second time");
        assertEquals(8, Cells.top(of(Blocks.STONE_SLAB)));
        assertEquals(24, Cells.top(of(Blocks.OAK_FENCE)));
        assertEquals(0, of(Blocks.OAK_FENCE) & Cells.STAND);
        assertEquals(Cells.AIR, of(Blocks.SHORT_GRASS));
        assertTrue((of(Blocks.OAK_STAIRS) & Cells.STAIR) != 0);
        assertTrue((of(Blocks.LADDER) & Cells.CLIMB) != 0);
        assertTrue((of(Blocks.WATER) & Cells.WATER) != 0);
        assertTrue(Cells.top(Cells.of(Blocks.OAK_DOOR.defaultBlockState())) > 0);
        assertEquals(0, Cells.top(Cells.of(Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.OPEN, true))));
    }

    @Test
    void knowsWhatHurts() {
        assertTrue((of(Blocks.LAVA) & Cells.LAVA) != 0);
        for (Block block : new Block[] {Blocks.FIRE, Blocks.SOUL_FIRE, Blocks.CACTUS, Blocks.MAGMA_BLOCK, Blocks.SWEET_BERRY_BUSH, Blocks.POWDER_SNOW, Blocks.COBWEB, Blocks.CAMPFIRE, Blocks.WITHER_ROSE, Blocks.NETHER_PORTAL, Blocks.END_PORTAL})
            assertTrue((of(block) & Cells.DANGER) != 0, block.toString());
    }
}
