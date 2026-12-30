package unity.world.mapping;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import unity.world.chunks.BlockVolume;

class CaveMeshTest {
    private static final int NEAR = 0xFF9FD8FF;

    private static BlockVolume.Builder ground() {
        return new BlockVolume.Builder(-64, 384).fill(0, -64, 0, 15, 319, 15, "minecraft:air").fill(0, -64, 0, 15, 70, 15, "minecraft:stone");
    }

    private static CaveMesh.Column column(BlockVolume.Builder b, int... unsure) {
        BlockVolume v = b.build();
        boolean[] certain = new boolean[24];
        Arrays.fill(certain, true);
        for (int s : unsure) certain[s] = false;
        return new CaveMesh.Column(new ChunkMap(0, 0, v, new int[v.palette().length], false), certain);
    }

    private static CaveMesh build(CaveMesh.Column c, int y, int depth) {
        return CaveMesh.build(List.of(c), 8, y, 8, 64, depth, NEAR);
    }

    @Test
    void drawsTheFloorAndItsWalls() {
        CaveMesh m = build(column(ground().fill(4, 20, 5, 9, 23, 8, "minecraft:cave_air")), 80, 96);
        assertEquals(24, m.floors);
        assertEquals(0, m.wet);
        // One rectangle for the floor; a line and a glow for each of the four walls.
        assertEquals(9, m.faces());
        ByteBuffer d = m.data();
        assertEquals(9 * 4 * CaveMesh.STRIDE, d.remaining());
        float x0 = 99, x1 = -99, z0 = 99, z1 = -99, low = 999, high = -999;
        for (int i = 0; i < d.limit(); i += CaveMesh.STRIDE) {
            x0 = Math.min(x0, d.getFloat(i));
            x1 = Math.max(x1, d.getFloat(i));
            low = Math.min(low, d.getFloat(i + 4));
            high = Math.max(high, d.getFloat(i + 4));
            z0 = Math.min(z0, d.getFloat(i + 8));
            z1 = Math.max(z1, d.getFloat(i + 8));
        }
        assertArrayEquals(new float[] {4 - 8, 10 - 8, 5 - 8, 9 - 8}, new float[] {x0, x1, z0, z1});
        assertEquals(20 - 80, low, 0.1);
        assertTrue(high < 24 - 80, "above the ceiling");
    }

    @Test
    void leavesOutWhatIsNoCave() {
        // Under a tree, under a roof, one block high, and out in the open.
        BlockVolume.Builder b = ground().fill(0, 75, 0, 5, 76, 5, "minecraft:oak_leaves").fill(8, 74, 8, 15, 74, 15, "minecraft:oak_planks").fill(3, 30, 3, 9, 30, 9, "minecraft:air");
        assertEquals(0, build(column(b), 100, 150).faces());
    }

    @Test
    void drawsOnlyBelowAndOnlySoDeep() {
        CaveMesh.Column c = column(ground().fill(2, 50, 2, 3, 52, 3, "minecraft:air").fill(2, 10, 2, 3, 12, 3, "minecraft:air").fill(2, -40, 2, 3, -38, 3, "minecraft:air"));
        assertEquals(12, build(c, 80, 200).floors);
        assertEquals(8, build(c, 80, 96).floors);
        assertEquals(8, build(c, 40, 200).floors);
        assertEquals(0, build(c, 0, 30).floors);
    }

    @Test
    void neverTakesWhatWasHeldBackForACave() {
        // Everything below y 0 came as air: no floor, no walls, no cave, whatever is sent above it.
        BlockVolume.Builder b = ground().fill(0, -64, 0, 15, -1, 15, "minecraft:air").fill(5, 4, 5, 8, 7, 8, "minecraft:cave_air");
        CaveMesh m = build(column(b, 0, 1, 2, 3), 80, 200);
        assertEquals(16, m.floors);
        // And one kind of rock with a hole at the seam: the floor of it is in the part nobody sent.
        CaveMesh seam = build(column(ground().fill(5, 0, 5, 8, 4, 8, "minecraft:cave_air"), 0, 1, 2, 3), 80, 200);
        assertEquals(0, seam.floors);
        // Cut off in the middle of a section, from y 9 down: a cave above the line keeps its floor, one that
        // reaches down to the line has none, and nothing at all turns up below.
        CaveMesh cut = build(column(ground().fill(0, -64, 0, 15, 9, 15, "minecraft:air").fill(1, 12, 1, 4, 15, 4, "minecraft:cave_air").fill(8, 10, 8, 12, 14, 12, "minecraft:cave_air")), 80, 200);
        assertEquals(16, cut.floors);
    }

    @Test
    void tellsPoolsFromFloors() {
        CaveMesh m = build(column(ground().fill(0, 20, 0, 15, 25, 15, "minecraft:cave_air").fill(4, 19, 4, 7, 19, 7, "minecraft:lava")), 80, 96);
        assertEquals(256, m.floors);
        assertEquals(16, m.wet);
    }

    @Test
    void fadesWithDepthAndDistance() {
        CaveMesh.Column high = column(ground().fill(7, 60, 7, 8, 62, 8, "minecraft:air")), low = column(ground().fill(7, -10, 7, 8, -8, 8, "minecraft:air"));
        int near = build(high, 80, 96).data().get(15) & 255, deep = build(low, 80, 96).data().get(15) & 255;
        assertTrue(near > deep * 1.5 && deep > 0, near + " and " + deep);
        ByteBuffer far = CaveMesh.build(List.of(high), 80, 80, 8, 64, 96, NEAR).data();
        for (int i = 0; i < far.limit(); i += CaveMesh.STRIDE) assertEquals(0, far.get(i + 15), "beyond the range");
    }
}
