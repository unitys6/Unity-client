package unity.world.seed;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class ShellTest {
    private static int cell(int x, int y, int z) {
        return y << 8 | z << 4 | x;
    }

    /** How much of the outside there is, counted block by block. */
    private static int bare(int[] cells) {
        java.util.Set<Integer> in = new java.util.HashSet<>();
        for (int c : cells) in.add(c);
        int n = 0;
        for (int c : cells) {
            int x = c & 15, z = c >> 4 & 15, y = c >> 8;
            int[][] around = {{x - 1, y, z}, {x + 1, y, z}, {x, y - 1, z}, {x, y + 1, z}, {x, y, z - 1}, {x, y, z + 1}};
            for (int[] a : around) if (a[0] < 0 || a[0] > 15 || a[2] < 0 || a[2] > 15 || a[1] < 0 || !in.contains(cell(a[0], a[1], a[2]))) n++;
        }
        return n;
    }

    private static int area(List<Shell.Face> faces) {
        int n = 0;
        for (Shell.Face f : faces) {
            int x = f.x1() - f.x0(), y = f.y1() - f.y0(), z = f.z1() - f.z0();
            assertEquals(1, (x == 0 ? 1 : 0) + (y == 0 ? 1 : 0) + (z == 0 ? 1 : 0), "flat along one axis: " + f);
            n += x == 0 ? y * z : y == 0 ? x * z : x * y;
        }
        return n;
    }

    @Test
    void aBoxHasSixFaces() {
        List<Integer> cells = new ArrayList<>();
        for (int x = 3; x < 9; x++) for (int y = 10; y < 13; y++) for (int z = 2; z < 6; z++) cells.add(cell(x, y, z));
        List<Shell.Face> faces = Shell.of(cells.stream().mapToInt(i -> i).toArray(), 100);
        assertEquals(6, faces.size());
        assertEquals(2 * (6 * 3 + 6 * 4 + 3 * 4), area(faces));
    }

    @Test
    void coversTheOutsideExactlyOnceInAnyShape() {
        Random random = new Random(7);
        for (int run = 0; run < 40; run++) {
            java.util.Set<Integer> cells = new java.util.HashSet<>();
            int full = 5 + random.nextInt(900);
            // Up to the edges of the chunk and the bottom of the world.
            for (int i = 0; i < full; i++) cells.add(cell(random.nextInt(16), random.nextInt(5), random.nextInt(16)));
            int[] all = cells.stream().mapToInt(i -> i).toArray();
            assertEquals(bare(all), area(Shell.of(all, 100_000)));
        }
    }

    @Test
    void stopsAtTheMost() {
        int[] cells = new int[60];
        for (int i = 0; i < 60; i++) cells[i] = cell(i % 8 * 2, i / 8 * 2, 4);
        assertEquals(25, Shell.of(cells, 25).size());
    }
}
