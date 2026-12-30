package unity.world.bases;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class OutlineTest {
    private static List<int[]> box(int x, int y, int z, int w, int h, int d) {
        List<int[]> out = new ArrayList<>();
        for (int i = 0; i < w; i++) for (int j = 0; j < h; j++) for (int k = 0; k < d; k++) out.add(new int[] {x + i, y + j, z + k});
        return out;
    }

    private static int length(Outline o) {
        int sum = 0;
        for (int i = 0; i < o.lines().length; i += 6) for (int a = 0; a < 3; a++) sum += Math.abs(o.lines()[i + a + 3] - o.lines()[i + a]);
        return sum;
    }

    private static int area(Outline o) {
        int sum = 0;
        for (int i = 0; i < o.faces().length; i += 6) {
            int area = 1, flat = 0;
            for (int a = 0; a < 3; a++) {
                int side = o.faces()[i + a + 3] - o.faces()[i + a];
                assertTrue(side >= 0);
                if (side == 0) flat++;
                else area *= side;
            }
            assertEquals(1, flat, "a face is flat along one axis");
            sum += area;
        }
        return sum;
    }

    @Test
    void oneBlock() {
        Outline o = Outline.of(box(0, 0, 0, 1, 1, 1));
        assertEquals(12, o.lines().length / 6);
        assertEquals(12, length(o));
        assertEquals(6, area(o));
    }

    @Test
    void aWallOfBlocksIsOneBox() {
        Outline o = Outline.of(box(-5, 3, 7, 20, 6, 1));
        assertEquals(12, o.lines().length / 6, "no lines between the blocks");
        assertEquals(4 * (20 + 6 + 1), length(o));
        assertEquals(2 * (20 * 6 + 20 + 6), area(o));
    }

    @Test
    void anLShapeHasAnInnerEdge() {
        List<int[]> cells = box(0, 0, 0, 3, 1, 1);
        cells.add(new int[] {0, 1, 0});
        Outline o = Outline.of(cells);
        assertEquals(18, area(o));
        // The outline of an L (3 + 1 + 2 + 1 + 1 + 2 = 10) on both sides, and its six corners across.
        assertEquals(2 * 10 + 6, length(o));
    }

    @Test
    void blocksThatOnlyTouchAtAnEdgeKeepIt() {
        Outline o = Outline.of(List.of(new int[] {0, 0, 0}, new int[] {1, 1, 0}));
        assertEquals(12, area(o));
        assertEquals(23, length(o), "the edge they share is drawn once");
    }

    @Test
    void separateBlocksStayApart() {
        assertEquals(24, Outline.of(List.of(new int[] {0, 0, 0}, new int[] {5, 0, 0})).lines().length / 6);
    }
}
