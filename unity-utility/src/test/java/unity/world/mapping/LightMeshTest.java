package unity.world.mapping;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import unity.world.chunks.BlockVolume;
import unity.world.underground.LitSpace;

class LightMeshTest {
    private static final LightMesh.Colors COLORS = new LightMesh.Colors(0xFFFFE08A, 0xFF2FD9D0, 0xFFBFD8FF);

    /** Rock up to y 70, whatever is below: the light is all that counts. */
    private static ChunkMap ground(int cx, int cz) {
        BlockVolume v = new BlockVolume.Builder(-64, 384).fill(0, -64, 0, 15, 319, 15, "minecraft:air").fill(0, 10, 0, 15, 70, 15, "minecraft:stone").build();
        return new ChunkMap(cx, cz, v, new int[v.palette().length], false);
    }

    private static byte[][] dark() {
        byte[][] out = new byte[24][];
        Arrays.setAll(out, i -> new byte[0]);
        return out;
    }

    private static void put(byte[][] light, int x, int y, int z, int level) {
        int s = y + 64 >> 4, i = (y + 64 & 15) << 8 | z << 4 | x;
        if (light[s].length == 0) light[s] = new byte[2048];
        light[s][i >> 1] = (byte) (light[s][i >> 1] & ~(15 << (i & 1) * 4) | level << (i & 1) * 4);
    }

    private static int get(byte[][] light, int x, int y, int z) {
        byte[] s = light[y + 64 >> 4];
        int i = (y + 64 & 15) << 8 | z << 4 | x;
        return s.length == 0 ? 0 : s[i >> 1] >> (i & 1) * 4 & 15;
    }

    /** Lights a box {x0, y0, z0, x1, y1, z1} of open space from a source, one level less with every step. */
    private static byte[][] room(byte[][] light, int[] b, int x, int y, int z, int level) {
        ArrayDeque<int[]> open = new ArrayDeque<>(List.of(new int[] {x, y, z, level}));
        while (!open.isEmpty()) {
            int[] p = open.poll();
            if (p[3] <= 0 || p[0] < b[0] || p[1] < b[1] || p[2] < b[2] || p[0] > b[3] || p[1] > b[4] || p[2] > b[5] || get(light, p[0], p[1], p[2]) >= p[3]) continue;
            put(light, p[0], p[1], p[2], p[3]);
            for (int[] d : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) open.add(new int[] {p[0] + d[0], p[1] + d[1], p[2] + d[2], p[3] - 1});
        }
        return light;
    }

    private static LitSpace space(int cx, int cz, byte[][] block, byte[][] sky, int top) {
        return LitSpace.of(cx, cz, -64, block, sky, top, null, new BitSet(), new BitSet());
    }

    private static LightMesh build(boolean all, List<int[]> lamps, LitSpace... spaces) {
        return LightMesh.build(Arrays.stream(spaces).map(s -> new LightMesh.Column(ground(s.x, s.z), s)).toList(), lamps, all, 8, 80, 8, 64, COLORS);
    }

    /** {x0, y0, z0, x1, y1, z1} of all corners, in the world. */
    private static float[] box(ByteBuffer d) {
        float[] b = {999, 999, 999, -999, -999, -999};
        int[] middle = {8, 80, 8};
        for (int i = 0; i < d.limit(); i += FaceBuffer.STRIDE) for (int k = 0; k < 3; k++) {
            b[k] = Math.min(b[k], d.getFloat(i + k * 4) + middle[k]);
            b[k + 3] = Math.max(b[k + 3], d.getFloat(i + k * 4) + middle[k]);
        }
        return b;
    }

    @Test
    void aRoomThatWasNeverSentShowsInItsShape() {
        byte[][] light = room(dark(), new int[] {4, -30, 5, 9, -28, 8}, 6, -30, 6, 14);
        LightMesh m = build(true, List.of(new int[] {6, -30, 6}), space(0, 0, light, dark(), 9));
        assertEquals(6 * 3 * 4, m.cells);
        assertEquals(m.cells, m.own);
        assertEquals(m.cells, m.unsent);
        assertEquals(0, m.sentFaces());
        // Floor and ceiling, four walls three high, and a line along the foot of each wall.
        assertEquals(24 * 2 + (6 + 6 + 4 + 4) * 3 + 20, m.heldFaces());
        assertArrayEquals(new float[] {4, -30, 5, 10, -27, 9}, box(m.heldData()), 0.05f);
    }

    @Test
    void whereLightRunsOutNoWallIsMadeUp() {
        // A tunnel 40 long, across three chunks: the torch reaches 13 blocks each way.
        byte[][][] light = {dark(), dark(), dark()};
        for (int x = 0; x < 48; x++) {
            int level = 14 - Math.abs(x - 24);
            if (level > 0) put(light[x >> 4], x & 15, -20, 8, level);
        }
        LightMesh m = build(true, List.of(), space(0, 0, light[0], dark(), 9), space(1, 0, light[1], dark(), 9), space(2, 0, light[2], dark(), 9));
        assertEquals(27, m.cells);
        assertEquals(0, m.own);
        float[] box = box(m.heldData());
        // Seen from the side: floor, ceiling and two walls with their line, but nothing across the tunnel.
        assertEquals(25 * 6, m.heldFaces());
        assertEquals(12, box[0], 0.05);
        assertEquals(37, box[3], 0.05);
    }

    @Test
    void theEdgeOfWhatsKnownIsNoWall() {
        // The next chunk isn't there, and the section below came without light data.
        byte[][] light = room(dark(), new int[] {12, -48, 4, 15, -46, 7}, 14, -47, 5, 12);
        light[0] = null;
        LightMesh m = build(true, List.of(), space(0, 0, light, dark(), 9));
        // No floor, so no line at its edge either; and nothing on the side of the missing chunk.
        assertEquals(16 + 4 * 3 * 3, m.heldFaces());
    }

    @Test
    void somebodysLightIsToldFromNatures() {
        byte[][] light = room(room(dark(), new int[] {1, -30, 1, 3, -29, 3}, 2, -30, 2, 14), new int[] {8, -30, 8, 12, -29, 12}, 10, -30, 10, 15);
        LitSpace both = space(0, 0, light, dark(), 9);
        LightMesh all = build(true, List.of(new int[] {2, -30, 2}), both), own = build(false, List.of(new int[] {2, -30, 2}), both);
        assertEquals(18 + 50, all.cells);
        assertEquals(18, all.own);
        assertEquals(18, own.cells);
        assertArrayEquals(new float[] {1, -30, 1, 4, -28, 4}, box(own.heldData()), 0.05f);
    }

    @Test
    void sentAndUnsentGroundAreKeptApart() {
        byte[][] light = room(room(dark(), new int[] {1, 30, 1, 3, 32, 3}, 2, 30, 2, 14), new int[] {1, -30, 1, 3, -28, 3}, 2, -30, 2, 14);
        LightMesh m = build(true, List.of(), space(0, 0, light, dark(), 9));
        assertEquals(m.sentFaces(), m.heldFaces());
        assertTrue(m.sentFaces() > 0);
        assertEquals(27, m.unsent);
        // Above the ground it's a lamp in a house, no cave.
        assertEquals(0, build(true, List.of(), space(0, 0, room(dark(), new int[] {1, 71, 1, 5, 74, 5}, 3, 71, 3, 14), dark(), 9)).cells);
    }

    @Test
    void daylightShowsAShaftOnlyWhereTheGroundWasntSent() {
        byte[][] sky = dark();
        for (int y = -40; y <= 70; y++) put(sky, 7, y, 7, 15);
        LightMesh m = build(true, List.of(), space(0, 0, dark(), sky, 9));
        assertEquals(0, m.sentFaces());
        assertEquals(50, m.unsent);
        assertEquals(-40, box(m.heldData())[1], 0.05);
        assertEquals(0, build(true, List.of(), space(0, 0, dark(), sky, -65)).cells);
    }

    @Test
    void lightWorkedOutAnewDoesntReplaceWhatWasSent() {
        byte[][] sent = room(dark(), new int[] {4, -30, 5, 9, -28, 8}, 6, -30, 6, 14), smeared = room(dark(), new int[] {0, -30, 0, 15, -20, 15}, 6, -30, 6, 14);
        LitSpace first = space(0, 0, sent, dark(), 9);
        // The same again is the same object, so nothing is drawn anew for it.
        assertSame(first, LitSpace.of(0, 0, -64, room(dark(), new int[] {4, -30, 5, 9, -28, 8}, 6, -30, 6, 14), dark(), 9, first, new BitSet(), new BitSet()));
        assertSame(first, LitSpace.of(0, 0, -64, smeared, dark(), 9, first, new BitSet(), new BitSet()));
        BitSet relit = new BitSet();
        relit.set((-30 + 64 >> 4) + 1);
        assertEquals(0, first.level(3, 34, 6));
        assertTrue(LitSpace.of(0, 0, -64, smeared, dark(), 9, first, relit, new BitSet()).level(3, 34, 6) > 0);
        // Looked at before its light had come, nothing is known, and that isn't kept.
        LitSpace early = LitSpace.of(0, 0, -64, new byte[24][], new byte[24][], 9, null, new BitSet(), new BitSet());
        assertEquals(-1, early.lamp(6, 34, 6));
        assertEquals(14, LitSpace.of(0, 0, -64, sent, dark(), 9, early, new BitSet(), new BitSet()).lamp(6, 34, 6));
    }

    @Test
    void theMapDrawsWhatsLitAndSaysWhatWasntSent() {
        LitSpace light = space(0, 0, room(dark(), new int[] {4, -30, 5, 9, -28, 8}, 6, -30, 6, 14), dark(), 9);
        int[] nature = paint(light, null), own = paint(light, build(true, List.of(new int[] {6, -30, 6}), light).somebodys().get(0L));
        assertEquals(MapPainter.HELD, nature[0]);
        assertEquals(24, Arrays.stream(nature).filter(c -> c != MapPainter.HELD).count());
        assertEquals(24, Arrays.stream(own).filter(c -> c != MapPainter.HELD).count());
        // More red than blue is a torch, the other way round it's lava's colour here.
        int a = nature[6 << 4 | 6], b = own[6 << 4 | 6];
        assertTrue((a >> 16 & 255) < (a & 255) && (b >> 16 & 255) > (b & 255));
        // Without it the map stays as it always was.
        assertArrayEquals(MapPainter.paint(ground(0, 0), null, false, MapPainter.Mode.CAVES, -40, 24, 0xFF101030, 0xFFA0C0FF), paint(null, null));
    }

    private static int[] paint(LitSpace light, BitSet somebodys) {
        return MapPainter.paint(ground(0, 0), null, false, MapPainter.Mode.CAVES, -40, 24, 0xFF101030, 0xFFA0C0FF, light, somebodys);
    }
}
