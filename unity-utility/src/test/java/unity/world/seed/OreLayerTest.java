package unity.world.seed;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import unity.world.chunks.BlockVolume;
import unity.world.seed.OreLayer.Kind;

class OreLayerTest {
    @Test void ignoresStoneAndKeepsNegativeHeights() {
        short[] cells = new short[384 * 256];
        cells[BlockVolume.index(15, 2, 8)] = 1;
        cells[cells.length - 1] = 2;
        var result = OreLayer.extract(new BlockVolume(-64, 384, cells,
            new String[]{"minecraft:stone", "minecraft:deepslate_diamond_ore", "minecraft:emerald_ore"}));
        assertEquals(2, result.cells().length);
        assertEquals(-62, result.y(result.cells()[0]));
        assertEquals(319, result.y(result.cells()[1]));
        assertEquals(Kind.EMERALD.ordinal(), result.cells()[1] >>> 24);
        assertEquals(15, result.cells()[0] & 15);
        assertEquals(8, (result.cells()[0] >> 4) & 15);
    }
    @Test void handlesDenseNetherChunks() {
        short[] cells = new short[512];
        for (int i = 0; i < cells.length; i++) cells[i] = (short)(i % 3);
        var result = OreLayer.extract(new BlockVolume(0, 2, cells,
            new String[]{"minecraft:ancient_debris","minecraft:nether_gold_ore","minecraft:nether_quartz_ore"}));
        assertEquals(512, result.cells().length);
        assertEquals(Kind.DEBRIS.ordinal(), result.cells()[0] >>> 24);
        assertEquals(Kind.GOLD.ordinal(), result.cells()[1] >>> 24);
        assertEquals(Kind.QUARTZ.ordinal(), result.cells()[2] >>> 24);
    }

    @Test void recognizesBothRockVariantsAndIgnoresOtherNamespaces() {
        String[] names = {"diamond", "emerald", "gold", "iron", "redstone", "lapis", "copper", "coal"};
        for (String name : names) {
            short[] cells = new short[256];
            cells[0] = 1;
            cells[1] = 2;
            var layer = OreLayer.extract(new BlockVolume(0, 1, cells, new String[]{
                "example:" + name + "_ore", "minecraft:" + name + "_ore",
                "minecraft:deepslate_" + name + "_ore"}));
            int ordinal = Kind.valueOf(name.toUpperCase(java.util.Locale.ROOT)).ordinal();
            assertArrayEquals(new int[]{ordinal << 24, (ordinal << 24) | 1}, layer.cells());
        }
    }
}
