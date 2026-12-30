package unity.world.mapping;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import unity.world.chunks.BlockVolume;

class MapsTest {
    private static BlockVolume.Builder ground() {
        return new BlockVolume.Builder(-64, 384).fill(0, -64, 0, 15, 319, 15, "minecraft:air").fill(0, -64, 0, 15, 70, 15, "minecraft:stone").fill(0, 60, 0, 3, 70, 3, "minecraft:water");
    }

    private static ChunkMap map(BlockVolume.Builder b, boolean old) {
        BlockVolume v = b.build();
        return new ChunkMap(0, 0, v, new int[v.palette().length], old);
    }

    @Test
    void showsColumnByColumnWhatWasDugAndFilled() {
        ChunkMap before = map(ground().fill(9, 10, 9, 9, 12, 9, "minecraft:air"), true);
        // A tunnel of 2 high along x at z 6, three blocks on top of 12, 13, and the old hole filled up.
        ChunkMap now = map(ground().fill(4, -20, 6, 15, -19, 6, "minecraft:cave_air").fill(12, 71, 13, 12, 73, 13, "minecraft:oak_planks"), false);
        int[] changes = now.changes(before);
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int dug = x >= 4 && z == 6 ? 2 : 0, filled = x == 12 && z == 13 || x == 9 && z == 9 ? 3 : 0;
            assertEquals(dug << 16 | filled, changes[z << 4 | x], x + ", " + z);
        }
        int[] painted = MapPainter.paint(now, before, true, MapPainter.Mode.CHANGES, 0, 16, 0xFF1B4C8C, 0xFF9FD8FF);
        assertEquals(MapPainter.DUG, painted[6 << 4 | 8]);
        assertEquals(MapPainter.FILLED, painted[13 << 4 | 12]);
        assertNotEquals(MapPainter.DUG, painted[0]);
    }

    @Test
    void waterThatMovesIsNoChange() {
        ChunkMap before = map(ground(), true), now = map(ground().fill(0, 65, 0, 3, 70, 3, "minecraft:air"), false);
        for (int n : now.changes(before)) assertEquals(0, n);
    }

    @Test
    void heightGetsLighterAsItRises() {
        int last = -1;
        for (int y = MapPainter.LOW - 10; y <= MapPainter.HIGH + 10; y += 5) {
            int c = MapPainter.ramp(y), light = (c >> 16 & 255) * 3 + (c >> 8 & 255) * 6 + (c & 255);
            assertTrue(light >= last, "darker at " + y);
            last = light;
        }
    }

    @Test
    void remembersWhereYouWere(@TempDir Path folder) {
        long day = 86_400_000L, now = 100 * day;
        ExploredLog log = new ExploredLog(folder.resolve("overworld.explored"));
        log.seen(3, -7, now - 2 * day);
        log.seen(3, -7, now - 2 * day + 60_000);
        assertEquals(1, log.get(3, -7).visits(), "the same visit");
        log.seen(3, -7, now);
        log.seen(-40, 12, now);
        log.known(500, 500, now - 9 * day);
        log.known(3, -7, now - 50 * day);
        log.save();
        ExploredLog again = new ExploredLog(folder.resolve("overworld.explored"));
        // Seen again before the file is read: both count.
        again.seen(3, -7, now + ExploredLog.SAME * 3);
        again.open();
        assertEquals(3, again.size());
        assertEquals(new ExploredLog.Seen(3, -7, now - 2 * day, now + ExploredLog.SAME * 3, 3), again.get(3, -7));
        assertEquals(now - 9 * day, again.since());
        assertArrayEquals(new int[] {1, 0, 0, 0, 0, 0, 0, 1, 0, 1}, again.discovered(now - 9 * day, now + day, 10));
        assertNull(again.get(0, 0));
    }
}
